package ani.saikou.media.collections


import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.MutableLiveData
import ani.saikou.R
import ani.saikou.settings.appearance.panelBackground
import ani.saikou.Refresh
import ani.saikou.compose.LargeMediaCard
import ani.saikou.compose.MediaGridCard
import ani.saikou.compose.mediaEntrance
import ani.saikou.compose.visibleRows
import ani.saikou.compose.SaikouTheme
import ani.saikou.initActivity
import ani.saikou.loadData
import ani.saikou.media.Media
import ani.saikou.media.details.MediaDetailsActivity
import ani.saikou.media.editor.MediaListDialogSmallFragment
import ani.saikou.saveData
import ani.saikou.settings.UserInterfaceSettings
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.math.abs
import kotlinx.coroutines.launch

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
abstract class MediaCollectionActivity : AppCompatActivity() {
    private val panelColor by lazy { Color(panelBackground) }


    protected abstract val calendar: Boolean
    private val model: ListViewModel by viewModels()
    private val anime by lazy { intent.getBooleanExtra("anime", true) }
    private val settings by lazy { loadData<UserInterfaceSettings>("ui_settings") ?: UserInterfaceSettings() }
    private val standard = listOf("Reading", "Watching", "Completed", "Paused", "Dropped",
        "Planning", "Favourites", "Rewatching", "Rereading", "All")
    private val sorts = listOf(R.string.sort_by_score, R.string.sort_by_title,
        R.string.sort_by_release_date, R.string.sort_by_last_updated)

    private fun load() = model.load(calendar, anime, intent.getIntExtra("userId", 0))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        initActivity(this)
        setContent { SaikouTheme { Collection() } }
        val refresh = Refresh.activity.getOrPut(hashCode()) { MutableLiveData(true) }
        refresh.observe(this) {
            if (it) {
                load()
                refresh.value = false
            }
        }
    }

    @Composable
    private fun Collection() {
        var grid by rememberSaveable { mutableStateOf(calendar || loadData<Boolean>("listGrid") != false) }
        var sort by rememberSaveable { mutableIntStateOf(-1) }
        var menu by remember { mutableStateOf(false) }
        val title = if (calendar) stringResource(R.string.release_calendar) else {
            val list = stringResource(if (anime) R.string.anime_list else R.string.manga_list)
            intent.getStringExtra("username")?.takeIf(String::isNotBlank)?.let {
                stringResource(R.string.collection_owner, it, list)
            } ?: list
        }
        val sections = model.sections
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(panelColor)
                        .statusBarsPadding()
                        .heightIn(min = 48.dp)
                        .padding(start = 24.dp, end = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        title,
                        Modifier.weight(1f),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!calendar) {
                        IconButton(onClick = {
                            grid = !grid
                            saveData("listGrid", grid, this@MediaCollectionActivity)
                        }) {
                            Icon(
                                painterResource(if (grid) R.drawable.ic_round_view_list_24 else R.drawable.ic_round_grid_view_24),
                                stringResource(if (grid) R.string.collection_rows else R.string.grid)
                            )
                        }
                        Box {
                            IconButton(onClick = { menu = true }) {
                                Icon(painterResource(R.drawable.ic_round_sort_24), stringResource(R.string.sort_by))
                            }
                            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                sorts.forEachIndexed { i, label ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                stringResource(label),
                                                color = if (sort == i) MaterialTheme.colorScheme.primary else LocalContentColor.current
                                            )
                                        },
                                        onClick = {
                                            sort = if (sort == i) -1 else i
                                            menu = false
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
                if (model.loading && sections.isNotEmpty()) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (sections.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        if (model.loading) CircularProgressIndicator(color = androidx.compose.material3.MaterialTheme.colorScheme.primary)
                        else Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(stringResource(if (model.failed) R.string.collection_failed else R.string.collection_empty))
                            TextButton(onClick = ::load) { Text(stringResource(R.string.collection_retry)) }
                        }
                    }
                } else Pages(sections, grid, sort)
            }
        }
    }

    @Composable
    private fun Pages(sections: Map<String, List<Media>>, grid: Boolean, sort: Int) {
        val keys = sections.keys.toList()
        val labels = stringArrayResource(R.array.keys)
        val formatter = remember { DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL) }
        val scope = rememberCoroutineScope()
        var selected by rememberSaveable { mutableStateOf(if (calendar) LocalDate.now().toString() else keys.first()) }
        val pager = rememberPagerState(initialPage = keys.indexOf(selected).coerceAtLeast(0)) { keys.size }
        LaunchedEffect(keys) {
            pager.scrollToPage(keys.indexOf(selected).coerceAtLeast(0))
            snapshotFlow { pager.settledPage }.collect { keys.getOrNull(it)?.let { name -> selected = name } }
        }
        val current = pager.currentPage.coerceIn(keys.indices)
        PrimaryScrollableTabRow(current, edgePadding = 16.dp, containerColor = panelColor) {
            keys.forEachIndexed { i, key ->
                val label = if (calendar) formatter.format(LocalDate.parse(key)) else
                    labels.getOrNull(standard.indexOf(key)) ?: key
                Tab(
                    selected = i == current,
                    onClick = {
                        scope.launch {
                            if (settings.layoutAnimations && settings.animationSpeed > 0)
                                pager.animateScrollToPage(i, animationSpec = tween((280 * settings.animationSpeed).toInt()))
                            else pager.scrollToPage(i)
                        }
                    },
                    text = {
                        Text(
                            "${label.uppercase()} (${sections.getValue(key).size})",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                )
            }
        }
        HorizontalPager(state = pager, key = { keys[it] }, modifier = Modifier.fillMaxSize()) { page ->
            val items = sections.getValue(keys[page])
            val sorted = remember(items, sort) {
                when (sort) {
                    0 -> items.sortedWith(compareByDescending<Media> { it.userScore }.thenByDescending { it.meanScore })
                    1 -> items.sortedBy { it.userPreferredName }
                    2 -> items.sortedByDescending { it.startDate }
                    3 -> items.sortedByDescending { it.userUpdatedAt }
                    else -> items
                }
            }
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        if (settings.layoutAnimations) {
                            val offset = abs(page - pager.currentPage - pager.currentPageOffsetFraction).coerceAtMost(1f)
                            alpha = 1f - .25f * offset
                            scaleX = 1f - .035f * offset
                            scaleY = scaleX
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                if (sorted.isEmpty()) Text(stringResource(if (calendar) R.string.calendar_empty else R.string.collection_empty))
                else Titles(sorted, grid, sort)
            }
        }
    }

    @Composable
    private fun Titles(titles: List<Media>, grid: Boolean, sort: Int) {
        val state = rememberLazyGridState()
        val rows = state.visibleRows()
        var appliedSort by rememberSaveable { mutableIntStateOf(sort) }
        if (appliedSort != sort) LaunchedEffect(sort) {
            state.scrollToItem(0)
            appliedSort = sort
        }
        val motion = settings.layoutAnimations && settings.animationSpeed > 0
        val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

        LazyVerticalGrid(
            columns = GridCells.Adaptive(if (grid) 86.dp else 340.dp),
            state = state,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 16.dp + navBottom),
            horizontalArrangement = Arrangement.spacedBy(if (grid) 10.dp else 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            itemsIndexed(titles, key = { _, media -> media.id }) { index, media ->
                val modifier = if (motion) Modifier.animateItem(fadeInSpec = null) else Modifier
                val card = modifier.fillMaxWidth().mediaEntrance(settings, media.id, index, rows)
                Box(card, contentAlignment = Alignment.TopCenter) {
                    if (grid) {
                        val entry = if (calendar) media.copy(relation = stringResource(R.string.episode_num, media.relation.orEmpty())) else media
                        MediaGridCard(entry, Modifier.widthIn(max = 108.dp).fillMaxWidth())
                    } else {
                        LargeMediaCard(
                            media,
                            panelColor,
                            MaterialTheme.colorScheme.primary,
                            onClick = { startActivity(Intent(this@MediaCollectionActivity, MediaDetailsActivity::class.java).putExtra("media", media)) },
                            onLongClick = {
                                if (supportFragmentManager.findFragmentByTag("list") == null)
                                    MediaListDialogSmallFragment.newInstance(media).show(supportFragmentManager, "list")
                            }
                        )
                    }
                }
            }
        }
    }
}
