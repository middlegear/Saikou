package ani.saikou.media.anime

import android.annotation.SuppressLint
import android.content.DialogInterface
import android.content.Intent
import android.graphics.Outline
import android.net.Uri
import android.os.Bundle
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import androidx.core.view.updateLayoutParams
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import ani.saikou.*
import ani.saikou.databinding.BottomSheetSelectorBinding
import ani.saikou.databinding.ItemStreamBinding
import ani.saikou.databinding.ItemUrlBinding
import ani.saikou.download.Download
import ani.saikou.download.DownloadButton
import ani.saikou.download.Downloads
import ani.saikou.download.MediaTypeTab
import ani.saikou.download.downloadedCopy
import ani.saikou.download.savedDownload
import ani.saikou.download.torrentInfoHash
import ani.saikou.media.Media
import ani.saikou.media.anime.mpv.MediaBridge
import ani.saikou.media.anime.mpv.PlayerActivity
import ani.saikou.media.details.MediaDetailsViewModel
import ani.saikou.parsers.VideoExtractor
import ani.saikou.parsers.VideoType
import java.text.DecimalFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SelectorDialogFragment : BottomSheetDialogFragment() {
    private var _binding: BottomSheetSelectorBinding? = null
    private val binding get() = _binding!!
    val model: MediaDetailsViewModel by activityViewModels()
    private var media: Media? = null
    private var episode: Episode? = null
    private var prevEpisode: String? = null
    private var makeDefault = false
    private var selected: String? = null
    private var launch: Boolean? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        arguments?.let {
            selected = it.getString("server")
            launch = it.getBoolean("launch", true)
            prevEpisode = it.getString("prev")
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = BottomSheetSelectorBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val scope = viewLifecycleOwner.lifecycleScope
        var loaded = false
        model.getMedia().observe(viewLifecycleOwner) { m ->
            media = m
            if (media != null && !loaded) {
                loaded = true
                val ep = media?.anime?.episodes?.get(media?.anime?.selectedEpisode)
                episode = ep
                if (ep != null) {

                    val app = requireContext().applicationContext
                    fun showServers(saved: Download? = null) {
                        binding.selectorAutoListContainer.visibility = View.GONE
                        binding.selectorListContainer.visibility = View.VISIBLE
                        binding.selectorRecyclerView.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                            bottomMargin = navBarHeight
                        }
                        binding.selectorRecyclerView.itemAnimator = null
                        binding.selectorProgressBar.visibility = View.VISIBLE
                        val download = MutableStateFlow(saved)
                        val mediaId = m.id
                        scope.launch(Dispatchers.IO) {
                            Downloads.items.collect { items ->
                                download.value = items.firstOrNull {
                                    it.tab == MediaTypeTab.ANIME && it.mediaId == mediaId && it.number == ep.number
                                }?.takeIf { !it.ready || it.available }
                            }
                        }
                        binding.selectorRecyclerView.layoutManager = LinearLayoutManager(requireActivity())
                        val adapter = ExtractorAdapter(download, saved?.id)
                        binding.selectorRecyclerView.adapter = adapter
                        if (saved != null) {
                            binding.selectorMakeDefault.visibility = View.GONE
                            val local = ep.downloadedCopy(mediaId) { it.id == saved.id }
                            if (local == null) {
                                dismiss()
                                return
                            }
                            adapter.addAll(local.extractors)
                            adapter.finishLoading()
                            scope.launch {
                                download.collect { item ->
                                    if (item?.id != saved.id || !item.ready) dismiss()
                                }
                            }
                            return
                        }
                        binding.selectorMakeDefault.isEnabled = false
                        scope.launch {
                            makeDefault = withContext(Dispatchers.IO) { loadData<Boolean>("make_default", app, false) ?: true }
                            binding.selectorMakeDefault.isChecked = makeDefault
                            binding.selectorMakeDefault.isEnabled = true
                        }
                        binding.selectorMakeDefault.setOnClickListener {
                            makeDefault = binding.selectorMakeDefault.isChecked
                            val checked = makeDefault
                            requireActivity().lifecycleScope.launch(Dispatchers.IO) { saveData("make_default", checked, app) }
                        }
                        if (!ep.allStreams) {
                            val source = m.selected!!.source
                            scope.launch(Dispatchers.IO) {
                                model.loadEpisodeVideos(ep, source) { server ->
                                    scope.launch { adapter.addAll(listOf(server)) }
                                }
                                withContext(Dispatchers.Main) {
                                    adapter.finishLoading()
                                }
                            }
                        } else {
                            adapter.addAll(ep.extractors)
                            adapter.finishLoading()
                        }
                    }
                    scope.launch {
                        val saved = withContext(Dispatchers.IO) {
                            Downloads.load(app)
                            ep.savedDownload(m.id)
                        }
                        val server = selected
                        if (saved != null) showServers(saved)
                        else if (server == null) showServers()
                        else {
                            binding.selectorListContainer.visibility = View.GONE
                            binding.selectorAutoListContainer.visibility = View.VISIBLE
                            binding.selectorAutoText.text = server
                            val resolving = scope.launch {
                                val match = resolveDefault(m, ep, server)
                                if (match == null) {
                                    showServers()
                                } else {
                                    ep.selectedExtractor = match.server
                                    ep.selectedVideo = match.index
                                    startMPVPlayer(m)
                                }
                            }
                            binding.selectorCancel.setOnClickListener {
                                resolving.cancel()
                                dismiss()
                            }
                        }
                    }
                }
            }
        }

        super.onViewCreated(view, savedInstanceState)
    }

    private suspend fun resolveDefault(m: Media, ep: Episode, server: String): StreamPreference.Match? {
        val source = m.selected?.source ?: return null
        val app = requireContext().applicationContext
        return withContext(Dispatchers.IO) {
            val preference = loadData<StreamPreference>(StreamPreference.key(m.id, source), app, false)
                ?.takeIf { it.server == server } ?: return@withContext null
            val cached = ep.extractors.orEmpty()
            if (ep.allStreams && cached.isNotEmpty()) return@withContext preference.select(cached)

            // Keep single-server loading fast when the preferred release is still there.
            val preferred = cached.find { it.server.name == server } ?: ep.link?.let { link ->
                model.watchSources?.get(source)?.loadSingleVideoServer(server, link, ep.extra, false)
            }
            val exact = preferred?.let { preference.select(listOf(it)) }
            if (exact != null && exact.rank == 0) {
                if (preferred !in cached) ep.extractors = mutableListOf(preferred)
                return@withContext exact
            }

            model.loadEpisodeVideos(ep, source)
            preference.select(ep.extractors.orEmpty())
        }
    }

    fun startMPVPlayer(media: Media, local: Episode? = null) {
        prevEpisode = null
        dismiss()

        if (launch == true) {
            stopAddingToList()

            MediaBridge.setMedia(media, local)

            val intent = Intent(requireActivity(), PlayerActivity::class.java)
            startActivity(intent)
        } else {
            model.setEpisode(
                local ?: media.anime!!.episodes!![media.anime.selectedEpisode!!]!!,
                "startPlayer"
            )
        }
    }

    private fun stopAddingToList() {
        episode?.also {
            it.extractors = it.extractors?.toMutableList()
        }
    }

    private class Server(val extractor: VideoExtractor) {
        private var lastDownload: Download? = null
        private var lastIndex = -1

        fun selectedIndex(download: Download): Int {
            if (lastDownload !== download) {
                lastIndex = releaseIndex(download)
                lastDownload = download
            }
            return lastIndex
        }

        private fun releaseIndex(download: Download): Int {
            val videos = extractor.videos
            val url = download.stream?.video?.url
            // Preserve the selected row for duplicates, even when they share a torrent.
            if (url != null && videos.getOrNull(download.index)?.file?.url == url) return download.index
            if (url != null) {
                val exact = videos.indexOfFirst { it.file.url == url }
                if (exact >= 0) return exact
            }
            // Saved torrents retain only the info hash. Never guess their row by seed order.
            val hash = download.torrentHash ?: url?.torrentInfoHash()
            if (hash != null) {
                if (videos.getOrNull(download.index)?.file?.url?.torrentInfoHash() == hash) return download.index
                return videos.indexOfFirst { it.file.url.torrentInfoHash() == hash }
            }
            if (download.ready && download.torrentio) return -1
            // A refreshed HTTP stream may have a new signed URL.
            if (download.index in videos.indices && videos[download.index].quality == download.quality) {
                return download.index
            }
            return videos.indices.singleOrNull { videos[it].quality == download.quality } ?: -1
        }
    }

    private class Row(val server: Server, val index: Int = -1)

    private inner class ExtractorAdapter(private val download: StateFlow<Download?>, private val savedId: String?) :
        RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        private val rows = mutableListOf<Row>()
        private val sizeFormat = DecimalFormat("#.##")
        private val servers = mutableListOf<Server>()

        private fun matchingServer(item: Download): Server? {
            if (item.source != media?.selected?.source) return null
            return servers.firstOrNull { it.extractor.server.name == item.server && it.selectedIndex(item) >= 0 }
        }

        private fun Row.matches(item: Download): Boolean =
            if (savedId != null) item.id == savedId
            else matchingServer(item) === server && server.selectedIndex(item) == index

        fun finishLoading() {
            binding.selectorProgressBar.visibility = View.GONE
        }

        override fun getItemCount() = rows.size
        override fun getItemViewType(position: Int) = if (rows[position].index < 0) R.layout.item_stream else R.layout.item_url

        fun addAll(extractors: List<VideoExtractor>?) {
            val start = rows.size
            extractors.orEmpty().forEach { extractor ->
                if (extractor.videos.isEmpty()) return@forEach
                val server = Server(extractor)
                servers.add(server)
                rows.add(Row(server))
                extractor.videos.indices.forEach { rows.add(Row(server, it)) }
            }
            if (rows.size > start) {
                notifyItemRangeInserted(start, rows.size - start)
            }
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val inflater = LayoutInflater.from(parent.context)
            return if (viewType == R.layout.item_stream) {
                StreamViewHolder(ItemStreamBinding.inflate(inflater, parent, false))
            } else {
                UrlViewHolder(ItemUrlBinding.inflate(inflater, parent, false))
            }
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            val row = rows[position]
            if (holder is StreamViewHolder) {
                holder.binding.streamName.text = if (savedId != null) getString(R.string.downloads_saved) else row.server.extractor.server.name
            } else if (holder is UrlViewHolder) {
                holder.row = row
                holder.itemView.invalidateOutline()
                bindVideo(holder, row.server, row.index)
            }
        }

        private inner class StreamViewHolder(val binding: ItemStreamBinding) : RecyclerView.ViewHolder(binding.root)

        @SuppressLint("SetTextI18n")
        private fun bindVideo(holder: UrlViewHolder, group: Server, position: Int) {
            val extractor = group.extractor
            val binding = holder.binding
            val video = extractor.videos[position]
            binding.urlQuality.text =
                if (video.quality != null) "${video.quality}p" else "Default Quality"
            if (savedId != null) {
                val saved = download.value
                val bytes = saved?.bytes?.takeIf { it > 0 } ?: saved?.file?.length() ?: 0L
                val size = android.text.format.Formatter.formatFileSize(binding.root.context, bytes)
                binding.urlQuality.append(" · $size")
            }
            binding.urlNote.text = video.extraNote ?: ""
            binding.urlNote.visibility = if (video.extraNote != null) View.VISIBLE else View.GONE
            val magnet = video.file.url.startsWith("magnet:?", true)
            val downloadable = magnet || video.file.url.startsWith("https://", true) ||
                video.file.url.startsWith("http://", true)
            holder.downloadButton.bind(
                MediaTypeTab.ANIME, media?.id.toString(), episode?.number.orEmpty(), downloadable,
                matchesRelease = { holder.row.matches(it) }
            ) {
                val current = media
                val ep = episode
                if (current == null || ep == null || current.selected == null) {
                    binding.urlNote.text = "Episode unavailable. Reopen the server list."
                    binding.urlNote.visibility = View.VISIBLE
                    return@bind
                }
                it.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                val activity = requireActivity()
                val message = ani.saikou.download.downloadEpisode(activity, current, ep, extractor, video, position)
                if (message != null) {
                    binding.urlNote.text = message
                    binding.urlNote.visibility = View.VISIBLE
                } else {
                    dismiss()
                }
            }
            if (video.format == VideoType.CONTAINER) {
                binding.urlSize.visibility = if (video.size != null) View.VISIBLE else View.GONE
                binding.urlSize.text =
                    (if (video.extraNote != null) " : " else "") + sizeFormat.format(
                        video.size ?: 0
                    ).toString() + " MB"
            } else {
                binding.urlQuality.text = "Multi Quality"
                binding.urlSize.visibility = View.GONE
            }
        }

        private inner class UrlViewHolder(val binding: ItemUrlBinding) :
            RecyclerView.ViewHolder(binding.root) {
            lateinit var row: Row
            val downloadButton = DownloadButton(binding.urlDownload, binding.urlProgress, download)
            init {
                val radius = 16f * itemView.resources.displayMetrics.density
                itemView.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                    leftMargin = (radius / 2).toInt()
                    rightMargin = leftMargin
                }
                itemView.clipToOutline = true
                itemView.outlineProvider = object : ViewOutlineProvider() {
                    override fun getOutline(view: View, outline: Outline) {
                        val top = if (row.index == 0) 0 else -radius.toInt()
                        val bottom = if (row.index == row.server.extractor.videos.lastIndex) 0 else radius.toInt()
                        outline.setRoundRect(0, top, view.width, view.height + bottom, radius)
                    }
                }
                itemView.setSafeOnClickListener {
                    if (savedId != null) {
                        val current = media ?: return@setSafeOnClickListener
                        val local = episode?.downloadedCopy(current.id) { it.id == savedId }
                        if (local == null) dismiss() else startMPVPlayer(current, local)
                        return@setSafeOnClickListener
                    }
                    val extractor = row.server.extractor
                    tryWith(true) {
                        media!!.anime!!.episodes!![media!!.anime!!.selectedEpisode!!]?.selectedExtractor =
                            extractor.server.name
                        media!!.anime!!.episodes!![media!!.anime!!.selectedEpisode!!]?.selectedVideo =
                            row.index
                        if (makeDefault) {
                            val current = media!!
                            val preference = StreamPreference.from(extractor.server.name, extractor.videos[row.index])
                            saveData(StreamPreference.key(current.id, current.selected!!.source), preference, requireActivity())
                            media!!.selected!!.server = extractor.server.name
                            media!!.selected!!.video = row.index
                            model.saveSelected(media!!.id, media!!.selected!!, requireActivity())
                        }
                        val current = media!!
                        val local = episode?.downloadedCopy(current.id) { row.matches(it) }
                        startMPVPlayer(current, local)
                    }
                }
                itemView.setOnLongClickListener {
                    if (savedId != null) return@setOnLongClickListener true
                    val video = row.server.extractor.videos[row.index]
                    val intent = Intent(Intent.ACTION_VIEW).apply {
                        setDataAndType(Uri.parse(video.file.url), "video/*")
                    }
                    copyToClipboard(video.file.url, true)
                    dismiss()
                    startActivity(Intent.createChooser(intent, "Open Video in :"))
                    true
                }
            }
        }
    }

    companion object {
        fun newInstance(
            server: String? = null,
            la: Boolean = true,
            prev: String? = null
        ): SelectorDialogFragment =
            SelectorDialogFragment().apply {
                arguments = Bundle().apply {
                    putString("server", server)
                    putBoolean("launch", la)
                    putString("prev", prev)
                }
            }
    }

    override fun onSaveInstanceState(outState: Bundle) {}

    override fun onDismiss(dialog: DialogInterface) {
        if (launch == false) {
            activity?.hideSystemBars()
            model.epChanged.postValue(true)
            if (prevEpisode != null) {
                media?.anime?.selectedEpisode = prevEpisode
                model.setEpisode(media?.anime?.episodes?.get(prevEpisode) ?: return, "prevEp")
            }
        }
        super.onDismiss(dialog)
    }

    override fun onDestroyView() {
        binding.selectorRecyclerView.adapter = null
        super.onDestroyView()
        _binding = null
    }
}
