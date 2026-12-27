package ani.saikou.download

import ani.saikou.media.anime.Episode
import java.io.File
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class DownloadTest {
    @Test fun backfillsSavedSynopsisWithoutChangingFileOrQueueState() {
        val old = Download(77, "Show", false, "010.0", 3, "MULTI", null, 0,
            null, null, "/saved", state = "Saved", episodeTitle = "Source title")
        val details = mapOf("10" to Episode("10", desc = "A new discovery.", seasonNumber = 2,
            seasonEpisodeNumber = 3))
        assertTrue(old.needsSynopsis)
        val updated = old.withEpisodeDetails(details)
        val restored = Json.decodeFromString<Download>(Json.encodeToString(updated))
        assertEquals("A new discovery.", restored.description)
        assertEquals("Source title", restored.episodeTitle)
        assertEquals(2, restored.seasonNumber)
        assertEquals(3, restored.seasonEpisodeNumber)
        assertEquals(old.file, restored.file)
        assertTrue(restored.ready)
        assertFalse(restored.needsSynopsis)
    }

    @Test fun emptyMetadataAndUnrelatedEpisodesDoNotOverwriteExistingDetails() {
        val original = Download(77, "Show", false, "1", 3, "MULTI", null, 0,
            null, null, "/saved", description = "Original synopsis")
        val details = mapOf("1" to Episode("1", title = "Episode one", desc = "Updated"))
        assertEquals(original, original.withEpisodeDetails(mapOf("1" to Episode("1", desc = " "))))
        assertEquals(original, original.withEpisodeDetails(emptyMap()))
        assertEquals("Original synopsis", original.copy(number = "1.5").withEpisodeDetails(details).description)
        assertEquals("Original synopsis", original.copy(manga = true).withEpisodeDetails(details).description)
    }

    @Test fun interleavesUnevenTracksWithoutDroppingSegments() {
        val tracks = listOf(listOf("v1", "v2", "v3"), emptyList(), listOf("a1", "a2"), listOf("b1"))
        assertEquals(listOf("v1", "a1", "b1", "v2", "a2", "v3"), interleaveTracks(tracks))
        assertTrue(interleaveTracks<String>(emptyList()).isEmpty())
    }

    @Test fun meteredConnectionsUseFewerParallelTransfers() {
        assertEquals(4, segmentConcurrency(unmetered = false))
        assertEquals(8, segmentConcurrency(unmetered = true))
    }

    private val stage = File("private", "stage").absoluteFile
    private fun input(name: String) = Input(File(stage, name).absolutePath, emptyMap())
    private fun args(stream: Stream) = arguments(stream, "episode.part", "roots.pem", stage).toList()

    @Test fun localPlaylistsUseFileProtocolsAndMapEveryAudioTrack() {
        val stream = Stream(input("video.m3u8"), listOf(input("jp.m3u8"), input("en.m3u8")), input("sub.vtt"))
        val command = args(stream)
        assertEquals(4, command.count { it == "file,crypto" })
        assertFalse(command.contains("-ca_file"))
        assertTrue(command.containsAll(listOf("1:a:0", "2:a:0", "3:s:0", "matroska")))
        assertEquals("episode.part", command.last())
    }

    @Test fun remoteInputUsesVerifiedTlsAndOneHeaderArgument() {
        val video = Input("https://example.org/video", mapOf("Referer" to "https://example.org/a b"))
        val command = args(Stream(video, emptyList(), null))
        assertEquals("1", command[command.indexOf("-tls_verify") + 1])
        assertEquals("roots.pem", command[command.indexOf("-ca_file") + 1])
        assertEquals("Referer: https://example.org/a b\r\n", command[command.indexOf("-headers") + 1])
    }

    @Test fun rejectsForeignPathsAndInjectedHeaders() {
        for (bad in listOf(Input("/other/path/video", emptyMap()),
            Input("https://example.org/video", mapOf("Referer" to "a\r\nb")))) {
            assertThrows(IllegalArgumentException::class.java) { args(Stream(bad, emptyList(), null)) }
        }
    }

    @Test fun previousQueueEntriesRemainReadable() {
        val saved = Download(1, "Series", false, "1", 3, "MULTI", null, 0,
            "series/1", null, stage.absolutePath, state = "Failed")
        val json = Json.encodeToString(saved)
        assertFalse(json.contains("episodeTitle"))
        val restored = Json.decodeFromString<Download>(json)
        assertEquals(saved.id, restored.id)
        assertEquals(saved.file, restored.file)
        assertFalse(restored.ready)
    }
}
