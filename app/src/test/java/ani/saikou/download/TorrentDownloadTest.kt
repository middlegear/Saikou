package ani.saikou.download

import ani.saikou.torrserver.models.TorrentFile
import java.io.File
import org.junit.Assert.*
import org.junit.Test

class TorrentDownloadTest {
    private val files = listOf(
        TorrentFile(1, "Series/credits.txt", 30),
        TorrentFile(2, "Series/Episode 1.MKV", 5000),
        TorrentFile(3, "Series/Episode 2.mp4", 4000)
    )

    @Test fun matchesPathsWithoutTrustingTorrentioIndexes() {
        assertEquals(files[2], selectTorrentFile(files, "magnet:?dn=Series%2FEpisode+2&index=1"))
        assertNull(selectTorrentFile(files, "magnet:?index=1"))
        assertNull(selectTorrentFile(files, "magnet:?dn=missing.mkv&index=2"))
        val pack = files + TorrentFile(9, "Other/Episode 2.mp4", 4200)
        assertNull(selectTorrentFile(pack, "magnet:?dn=Episode+2.mp4&index=2"))
        assertEquals(pack.last(), selectTorrentFile(pack, "magnet:?dn=Other%2FEpisode+2.mp4&index=2"))
    }

    @Test fun findsEpisodeMarkersWhenFilenameIsMissing() {
        assertEquals(files[2], selectTorrentFile(files, "magnet:?index=1", episode = 2))
        val pack = listOf(TorrentFile(7, "Show.S02E10.mp4", 5000), TorrentFile(9, "Show.S01E10.mkv", 5000))
        assertNull(selectTorrentFile(pack, "magnet:?index=6", 10))
        assertEquals(pack[1], selectTorrentFile(pack, "magnet:?index=6", 10, 1))
        assertNull(selectTorrentFile(pack.take(1), "magnet:?dn=S02E1"))
    }

    @Test fun usesExactDecodedFilenameAndRejectsAmbiguousPacks() {
        assertEquals(files[2], selectTorrentFile(files, "magnet:?dn=Episode+2.mp4"))
        assertNull(selectTorrentFile(files, "magnet:?dn=Series"))
        assertNull(selectTorrentFile(files, "magnet:?index=10"))
        assertNull(selectTorrentFile(files, "magnet:?index=0"))
        assertEquals(files[1], selectTorrentFile(files.take(2), "magnet:?xt=abc"))
    }

    @Test fun identifiesDirectFilesWithoutRelyingOnUrlExtensions() {
        val file = File.createTempFile("episode", ".media")
        try {
            file.writeBytes(byteArrayOf(0x1a, 0x45, 0xdf.toByte(), 0xa3.toByte()) + ByteArray(16))
            assertEquals("mkv", file.containerExtension())
            file.writeBytes(byteArrayOf(0, 0, 0, 24) + "ftypisom".toByteArray())
            assertEquals("mp4", file.containerExtension())
            file.writeText("<html>no video</html>")
            assertNull(file.containerExtension())
            file.writeBytes(byteArrayOf(0x1a, 0x45))
            assertNull(file.containerExtension())
        } finally {
            file.delete()
        }
    }

    @Test fun resumeIdentityIncludesFileAndLength() {
        val first = TorrentSource("abc", 1, 1234)
        assertNotEquals(first.identity, first.copy(index = 2).identity)
        assertNotEquals(first.identity, first.copy(size = 4321).identity)
    }
}
