package ani.saikou.media.search

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ani.saikou.R
import ani.saikou.compose.BgBlack
import ani.saikou.compose.LargeMediaCard
import ani.saikou.compose.CompactMediaCard
import ani.saikou.compose.mediaEntrance
import ani.saikou.settings.UserInterfaceSettings
import ani.saikou.compose.LocalCustomPalette
import ani.saikou.compose.SaikouTheme
import ani.saikou.compose.surfaceVariantDark
import ani.saikou.connections.anilist.Anilist
import ani.saikou.connections.anilist.AnilistSearch
import ani.saikou.connections.anilist.SearchResults
import ani.saikou.initActivity
import ani.saikou.loadData
import ani.saikou.media.Media
import ani.saikou.media.details.MediaDetailsActivity
import ani.saikou.saveData
import java.io.Serializable
import java.util.Calendar
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class SearchActivity : AppCompatActivity() {
    private val settings by lazy { loadData<UserInterfaceSettings>("ui_settings") ?: UserInterfaceSettings() }
    val model: AnilistSearch by viewModels()

    var style: Int = 0
    lateinit var result: SearchResults

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        initActivity(this)

        style = loadData<Int>("searchStyle") ?: 0
        var listOnly: Boolean? = intent.getBooleanExtra("listOnly", false)
        if (listOnly == false) listOnly = null

        if (model.notSet) {
            model.notSet = false
            model.searchResults = SearchResults(
                type = intent.getStringExtra("type") ?: "ANIME",
                isAdult = if (Anilist.adult) intent.getBooleanExtra("hentai", false) else false,
                onList = listOnly,
                genres = intent.getStringExtra("genre")?.let { mutableListOf(it) },
                tags = intent.getStringExtra("tag")?.let { mutableListOf(it) },
                sort = intent.getStringExtra("sortBy"),
                season = intent.getStringExtra("season"),
                seasonYear = intent.getStringExtra("seasonYear")?.toIntOrNull(),
                results = mutableListOf(),
                hasNextPage = false
            )
        }
        result = model.searchResults

        val autoSearch = model.pendingSearch || !model.searched && (
                intent.getBooleanExtra("search", false) ||
                result.genres != null ||
                result.tags != null ||
                result.sort != null ||
                result.season != null ||
                result.seasonYear != null)

        setContent {
            SaikouTheme {
                SearchScreen(autoSearch = autoSearch)
            }
        }
    }

    private fun openMedia(media: Media) {
        this.startActivity(Intent(this, MediaDetailsActivity::class.java).putExtra("media", media as Serializable),
            null
        )
    }

    @Composable
    private fun SearchScreen(autoSearch: Boolean) {
        val colors = MaterialTheme.colorScheme
        val isDark = colors.background == BgBlack
        val bg = colors.background
        val navBg = if (LocalCustomPalette.current) colors.surfaceContainer else if (isDark) surfaceVariantDark else Color.White
        val primary = colors.primary

        val scope = rememberCoroutineScope()
        val density = LocalDensity.current
        val keyboard = LocalSoftwareKeyboardController.current
        val focusManager = LocalFocusManager.current
        val gridState = rememberLazyGridState()
        val listState = rememberLazyListState()

        var query by remember { mutableStateOf(result.search.orEmpty()) }
        var viewStyle by remember { mutableIntStateOf(style) }
        var adult by remember { mutableStateOf(result.isAdult) }
        var onList by remember { mutableStateOf(result.onList) }
        var chips by remember { mutableStateOf(result.toChipList()) }
        var mediaList by remember { mutableStateOf(result.results.toList()) }
        var hasNextPage by remember { mutableStateOf(result.hasNextPage) }
        var isSearching by remember { mutableStateOf(false) }
        var isLoadingMore by remember { mutableStateOf(false) }
        var hasSearched by remember { mutableStateOf(model.searched || mediaList.isNotEmpty()) }
        var showFilters by remember { mutableStateOf(false) }
        var searchJob by remember { mutableStateOf<Job?>(null) }
        var headerHeightDp by remember { mutableStateOf(220.dp) }

        fun clearSearchFocus() {
            focusManager.clearFocus(force = true)
            keyboard?.hide()
        }

        fun syncResult() {
            result.search = query.trim().ifBlank { null }
            result.isAdult = adult
            result.onList = onList
            chips = result.toChipList()
        }

        val seenIds = remember { result.results.mapTo(HashSet()) { it.id } }

        suspend fun fetchPage(page: Int) {
            val response = model.fetch(result.copy(results = mutableListOf()), page)
            if (page == 1) {
                seenIds.clear()
                result.results.clear()
                model.pendingSearch = false
            }
            if (response != null) {
                result.page = page
                response.results.filterTo(result.results) { seenIds.add(it.id) }
            }
            result.hasNextPage = response?.hasNextPage == true
            mediaList = result.results.toList()
            hasNextPage = result.hasNextPage
            isSearching = false
            isLoadingMore = false
        }

        fun triggerSearch(debounceMs: Long = 0L) {
            searchJob?.cancel()
            model.pendingSearch = true
            result.search = query.trim().ifBlank { null }
            searchJob = scope.launch {
                if (debounceMs > 0L) delay(debounceMs)
                syncResult()
                model.searched = true
                hasSearched = true
                isSearching = true
                isLoadingMore = false
                hasNextPage = false
                if (viewStyle == 0) gridState.requestScrollToItem(0)
                else listState.requestScrollToItem(0)
                fetchPage(1)
            }
        }

        fun loadMore() {
            if (!hasNextPage || isLoadingMore || isSearching || model.pendingSearch || mediaList.isEmpty()) return
            isLoadingMore = true
            searchJob = scope.launch { fetchPage(result.page + 1) }
        }

        LaunchedEffect(Unit) {
            if (autoSearch) {
                triggerSearch(0L)
            }
        }

        val gridNearEnd by remember {
            derivedStateOf {
                val layout = gridState.layoutInfo
                val lastVisible = layout.visibleItemsInfo.lastOrNull()?.index ?: 0
                layout.totalItemsCount > 0 && lastVisible >= layout.totalItemsCount - 6
            }
        }
        LaunchedEffect(gridNearEnd, viewStyle, mediaList.size) {
            if (viewStyle == 0 && gridNearEnd) loadMore()
        }

        val listNearEnd by remember {
            derivedStateOf {
                val layout = listState.layoutInfo
                val lastVisible = layout.visibleItemsInfo.lastOrNull()?.index ?: 0
                layout.totalItemsCount > 0 && lastVisible >= layout.totalItemsCount - 4
            }
        }
        LaunchedEffect(listNearEnd, viewStyle, mediaList.size) {
            if (viewStyle == 1 && listNearEnd) loadMore()
        }

        val isAnime = result.type.equals("ANIME", true)
        val typeLabel = if (isAnime) stringResource(R.string.anime) else stringResource(R.string.manga)
        val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val screenWidthDp = LocalConfiguration.current.screenWidthDp
        val gridColumns = (screenWidthDp / 124).coerceAtLeast(3)

        Surface(
            modifier = Modifier.fillMaxSize(),
            color = bg,
            contentColor = colors.onBackground
        ) {
            val headerContent: @Composable () -> Unit = {
                SearchHeader(
                    query = query,
                    typeLabel = typeLabel,
                    bg = bg,
                    navBg = navBg,
                    primary = primary,
                    adult = adult,
                    onList = onList,
                    chips = chips,
                    viewStyle = viewStyle,
                    modifier = Modifier.onSizeChanged {
                        headerHeightDp = with(density) { it.height.toDp() }
                    },
                    onQueryChange = {
                        query = it
                        triggerSearch(450L)
                    },
                    onClearQuery = {
                        query = ""
                        clearSearchFocus()
                        triggerSearch(0L)
                    },
                    onSearchAction = {
                        clearSearchFocus()
                        triggerSearch(0L)
                    },
                    onToggleAdult = {
                        clearSearchFocus()
                        adult = it
                        triggerSearch(0L)
                    },
                    onCycleList = {
                        clearSearchFocus()
                        onList = when (onList) {
                            null -> true
                            true -> false
                            false -> null
                        }
                        triggerSearch(0L)
                    },
                    onRemoveChip = { chip ->
                        clearSearchFocus()
                        result.removeChip(chip)
                        chips = result.toChipList()
                        triggerSearch(0L)
                    },
                    onOpenFilter = {
                        clearSearchFocus()
                        showFilters = true
                    },
                    onStyleChange = { next ->
                        if (next == viewStyle) return@SearchHeader
                        clearSearchFocus()
                        val oldIdx = if (viewStyle == 0) gridState.firstVisibleItemIndex else listState.firstVisibleItemIndex
                        val oldOff = if (viewStyle == 0) gridState.firstVisibleItemScrollOffset else listState.firstVisibleItemScrollOffset
                        viewStyle = next
                        style = next
                        saveData("searchStyle", next)
                        scope.launch {
                            if (next == 0) {
                                gridState.scrollToItem(if (oldIdx == 0) 0 else 1, if (oldIdx == 0) oldOff else 0)
                            } else {
                                listState.scrollToItem(if (oldIdx == 0) 0 else 1, if (oldIdx == 0) oldOff else 0)
                            }
                        }
                    }
                )
            }

            val sharedPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 4.dp,
                bottom = 80.dp + navBarBottom
            )

            BoxWithConstraints(
                Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
            ) {
                val emptyAreaHeight = (maxHeight - headerHeightDp - navBarBottom - 16.dp)
                    .coerceAtLeast(160.dp)

                if (viewStyle == 0) {
                    LazyVerticalGrid(
                        state = gridState,
                        columns = GridCells.Fixed(gridColumns),
                        contentPadding = sharedPadding,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            headerContent()
                        }

                        when {
                            isSearching && mediaList.isEmpty() -> {
                                item(span = { GridItemSpan(maxLineSpan) }) {
                                    Box(
                                        Modifier
                                            .fillMaxWidth()
                                            .height(emptyAreaHeight),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        CircularProgressIndicator(color = primary, strokeWidth = 3.dp)
                                    }
                                }
                            }
                            !hasSearched && mediaList.isEmpty() -> {
                                item(span = { GridItemSpan(maxLineSpan) }) {
                                    Box(
                                        Modifier
                                            .fillMaxWidth()
                                            .height(emptyAreaHeight),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        EmptyStateMessage(
                                            text = if (isAnime) "Search anime or apply filters" else "Search manga or apply filters"
                                        )
                                    }
                                }
                            }
                            mediaList.isEmpty() -> {
                                item(span = { GridItemSpan(maxLineSpan) }) {
                                    Box(
                                        Modifier
                                            .fillMaxWidth()
                                            .height(emptyAreaHeight),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        EmptyStateMessage("Couldn't find anything X(")
                                    }
                                }
                            }
                            else -> {
                                items(mediaList, key = { it.id }, contentType = { "media" }) { media ->
                                    CompactMediaCard(
                                        media = media,
                                        modifier = Modifier.mediaEntrance(settings, media.id) {
                                            gridState.layoutInfo.visibleItemsInfo.any { it.key == media.id }
                                        },
                                        searchResult = true,

                                        onClick = {
                                            clearSearchFocus()
                                            openMedia(media)
                                        }
                                    )
                                }
                                if (isLoadingMore) {
                                    item(span = { GridItemSpan(maxLineSpan) }) {
                                        Box(
                                            Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 18.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            CircularProgressIndicator(
                                                Modifier.size(28.dp),
                                                color = primary,
                                                strokeWidth = 2.5.dp
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    LazyColumn(
                        state = listState,
                        contentPadding = sharedPadding,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        item { headerContent() }

                        when {
                            isSearching && mediaList.isEmpty() -> {
                                item {
                                    Box(
                                        Modifier
                                            .fillMaxWidth()
                                            .height(emptyAreaHeight),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        CircularProgressIndicator(color = primary, strokeWidth = 3.dp)
                                    }
                                }
                            }
                            !hasSearched && mediaList.isEmpty() -> {
                                item {
                                    Box(
                                        Modifier
                                            .fillMaxWidth()
                                            .height(emptyAreaHeight),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        EmptyStateMessage(
                                            text = if (isAnime) "Search anime or apply filters" else "Search manga or apply filters"
                                        )
                                    }
                                }
                            }
                            mediaList.isEmpty() -> {
                                item {
                                    Box(
                                        Modifier
                                            .fillMaxWidth()
                                            .height(emptyAreaHeight),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        EmptyStateMessage("Couldn't find anything X(")
                                    }
                                }
                            }
                            else -> {
                                items(mediaList, key = { it.id }, contentType = { "media" }) { media ->
                                    LargeMediaCard(
                                        media = media,
                                        modifier = Modifier.mediaEntrance(settings, media.id) {
                                            listState.layoutInfo.visibleItemsInfo.any { it.key == media.id }
                                        },
                                        navBg = navBg,
                                        primary = primary,
                                        onClick = {
                                            clearSearchFocus()
                                            openMedia(media)
                                        }
                                    )
                                }
                                if (isLoadingMore) {
                                    item {
                                        Box(
                                            Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 18.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            CircularProgressIndicator(
                                                Modifier.size(28.dp),
                                                color = primary,
                                                strokeWidth = 2.5.dp
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                if (isSearching && mediaList.isNotEmpty()) {
                    LinearProgressIndicator(Modifier.fillMaxWidth(), color = primary)
                }
            }
        }

        if (showFilters) {
            SaikouFilterSheet(
                result = result,
                navBg = navBg,
                primary = primary,
                onDismiss = {
                    showFilters = false
                    clearSearchFocus()
                },
                onApply = {
                    showFilters = false
                    clearSearchFocus()
                    chips = result.toChipList()
                    triggerSearch(0L)
                }
            )
        }
    }

    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    private fun SearchHeader(
        query: String,
        typeLabel: String,
        bg: Color,
        navBg: Color,
        primary: Color,
        adult: Boolean,
        onList: Boolean?,
        chips: List<SearchResults.SearchChip>,
        viewStyle: Int,
        modifier: Modifier = Modifier,
        onQueryChange: (String) -> Unit,
        onClearQuery: () -> Unit,
        onSearchAction: () -> Unit,
        onToggleAdult: (Boolean) -> Unit,
        onCycleList: () -> Unit,
        onRemoveChip: (SearchResults.SearchChip) -> Unit,
        onOpenFilter: () -> Unit,
        onStyleChange: (Int) -> Unit
    ) {
        val colors = MaterialTheme.colorScheme
        Column(
            modifier
                .fillMaxWidth()
                .padding(top = 8.dp, bottom = 4.dp)
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                modifier = Modifier.fillMaxWidth(),
                label = {
                    Text(
                        typeLabel,
                        fontWeight = FontWeight.Bold
                    )
                },
                textStyle = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = FontWeight.Bold,
                    color = colors.onBackground
                ),
                singleLine = true,
                shape = RoundedCornerShape(28.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = bg,
                    unfocusedContainerColor = bg,
                    focusedBorderColor = primary,
                    unfocusedBorderColor = colors.onSurface.copy(alpha = 0.28f),
                    focusedLabelColor = primary,
                    unfocusedLabelColor = colors.onSurface.copy(alpha = 0.65f),
                    cursorColor = primary,
                    focusedTrailingIconColor = primary,
                    unfocusedTrailingIconColor = colors.onSurface.copy(alpha = 0.65f)
                ),
                trailingIcon = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AnimatedVisibility(
                            visible = query.isNotEmpty(),
                            enter = fadeIn(tween(150)),
                            exit = fadeOut(tween(150))
                        ) {
                            IconButton(onClick = onClearQuery) {
                                Icon(Icons.Rounded.Close, "Clear", Modifier.size(18.dp))
                            }
                        }
                        IconButton(onClick = onSearchAction) {
                            Icon(painterResource(R.drawable.ic_round_search_24), "Search")
                        }
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSearchAction() })
            )

            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (Anilist.userid != null) {
                        Row(
                            Modifier
                                .weight(1f, fill = false)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(onClick = onCycleList)
                                .padding(end = 6.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TriStateCheckbox(
                                state = when (onList) {
                                    true -> ToggleableState.On
                                    false -> ToggleableState.Indeterminate
                                    null -> ToggleableState.Off
                                },
                                onClick = onCycleList,
                                modifier = Modifier.size(34.dp),
                                colors = CheckboxDefaults.colors(
                                    checkedColor = primary,
                                    uncheckedColor = colors.onSurface.copy(alpha = 0.5f)
                                )
                            )
                            Text(
                                stringResource(R.string.list_only),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.onBackground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    if (Anilist.adult) {
                        Row(
                            Modifier
                                .weight(1f, fill = false)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onToggleAdult(!adult) }
                                .padding(end = 6.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = adult,
                                onCheckedChange = onToggleAdult,
                                modifier = Modifier.size(34.dp),
                                colors = CheckboxDefaults.colors(
                                    checkedColor = primary,
                                    uncheckedColor = colors.onSurface.copy(alpha = 0.5f)
                                )
                            )
                            Text(
                                stringResource(R.string.adult),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.onBackground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Row(
                    Modifier
                        .height(50.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(navBg)
                        .clickable(role = Role.Button, onClick = onOpenFilter)
                        .padding(horizontal = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        painterResource(R.drawable.ic_round_filter_alt_24),
                        null,
                        Modifier.size(22.dp),
                        tint = primary
                    )
                    Text(
                        stringResource(R.string.filter),
                        style = MaterialTheme.typography.labelLarge.copy(fontSize = 15.sp),
                        fontWeight = FontWeight.Bold,
                        color = primary,
                        maxLines = 1
                    )
                }
            }

            if (chips.isNotEmpty()) {
                FlowRow(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    chips.forEach { chip ->
                        Row(
                            Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(navBg)
                                .clickable(role = Role.Button) { onRemoveChip(chip) }
                                .padding(start = 10.dp, end = 7.dp, top = 5.dp, bottom = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                chip.text,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.onSurface,
                                maxLines = 1
                            )
                            Icon(
                                Icons.Rounded.Close,
                                null,
                                Modifier.size(14.dp),
                                tint = colors.onSurface.copy(alpha = 0.6f)
                            )
                        }
                    }
                }
            }

            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 18.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    stringResource(R.string.search_results),
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = colors.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                IconButton(
                    onClick = { onStyleChange(1) },
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(
                        painterResource(R.drawable.ic_round_view_list_24),
                        "List view",
                        tint = if (viewStyle == 1) primary else colors.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = { onStyleChange(0) },
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(
                        painterResource(R.drawable.ic_round_grid_view_24),
                        "Grid view",
                        tint = if (viewStyle == 0) primary else colors.onSurfaceVariant
                    )
                }
            }
        }
    }

    @Composable
    private fun EmptyStateMessage(text: String) {
        Text(
            text,
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
            textAlign = TextAlign.Center
        )
    }

    @OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
    @Composable
    private fun SaikouFilterSheet(
        result: SearchResults,
        navBg: Color,
        primary: Color,
        onDismiss: () -> Unit,
        onApply: () -> Unit
    ) {
        val colors = MaterialTheme.colorScheme
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val sortLabels = stringArrayResource(R.array.sort_by).toList()
        val formats = if (result.type == "ANIME") Anilist.anime_formats else Anilist.manga_formats
        val years = remember {
            (1970 until Calendar.getInstance().get(Calendar.YEAR) + 2).toList().reversed()
        }

        var selectedSort by remember { mutableStateOf(result.sort) }
        var selectedFormat by remember { mutableStateOf(result.format) }
        var selectedSeason by remember { mutableStateOf(result.season) }
        var selectedYear by remember { mutableStateOf(result.seasonYear) }
        var selectedGenres by remember { mutableStateOf((result.genres ?: emptyList()).toSet()) }
        var excludedGenres by remember { mutableStateOf((result.excludedGenres ?: emptyList()).toSet()) }
        var selectedTags by remember { mutableStateOf((result.tags ?: emptyList()).toSet()) }
        var excludedTags by remember { mutableStateOf((result.excludedTags ?: emptyList()).toSet()) }
        var genresGrid by remember { mutableStateOf(false) }
        var tagsGrid by remember { mutableStateOf(false) }
        var tagFilter by remember { mutableStateOf("") }

        val sortDisplay = selectedSort?.let { key ->
            val idx = Anilist.sortBy.indexOf(key)
            sortLabels.getOrNull(idx) ?: key
        }.orEmpty()

        ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = sheetState,
            containerColor = navBg,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
            ) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        painterResource(R.drawable.ic_round_filter_alt_24),
                        null,
                        Modifier.size(22.dp),
                        tint = primary
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        stringResource(R.string.filter),
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    TextButton(
                        onClick = {
                            selectedSort = null
                            selectedFormat = null
                            selectedSeason = null
                            selectedYear = null
                            selectedGenres = emptySet()
                            excludedGenres = emptySet()
                            selectedTags = emptySet()
                            excludedTags = emptySet()
                            tagFilter = ""
                        }
                    ) {
                        Text(
                            stringResource(R.string.generic_reset),
                            color = primary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                Column(
                    Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        FilterDropdown(
                            label = stringResource(R.string.sort_by),
                            value = sortDisplay,
                            options = listOf(stringResource(R.string.none)) + sortLabels,
                            navBg = navBg,
                            primary = primary,
                            modifier = Modifier.weight(1f)
                        ) { idx ->
                            selectedSort = if (idx == 0) null else Anilist.sortBy.getOrNull(idx - 1)
                        }

                        FilterDropdown(
                            label = stringResource(R.string.format),
                            value = selectedFormat?.replace('_', ' ').orEmpty(),
                            options = listOf(stringResource(R.string.none)) + formats.map { it.replace('_', ' ') },
                            navBg = navBg,
                            primary = primary,
                            modifier = Modifier.weight(1f)
                        ) { idx ->
                            selectedFormat = if (idx == 0) null else formats.getOrNull(idx - 1)
                        }
                    }

                    if (result.type == "ANIME") {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            FilterDropdown(
                                label = stringResource(R.string.season),
                                value = selectedSeason?.lowercase()?.replaceFirstChar { it.uppercase() }.orEmpty(),
                                options = listOf(stringResource(R.string.none)) + Anilist.seasons.map {
                                    it.lowercase().replaceFirstChar { c -> c.uppercase() }
                                },
                                navBg = navBg,
                                primary = primary,
                                modifier = Modifier.weight(1f)
                            ) { idx ->
                                selectedSeason = if (idx == 0) null else Anilist.seasons.getOrNull(idx - 1)
                            }

                            FilterDropdown(
                                label = stringResource(R.string.year),
                                value = selectedYear?.toString().orEmpty(),
                                options = listOf(stringResource(R.string.none)) + years.map { it.toString() },
                                navBg = navBg,
                                primary = primary,
                                modifier = Modifier.weight(1f)
                            ) { idx ->
                                selectedYear = if (idx == 0) null else years.getOrNull(idx - 1)
                            }
                        }
                    }

                    val genres = Anilist.genres.orEmpty()
                    if (genres.isNotEmpty()) {
                        FilterToggleHeader(
                            title = stringResource(R.string.genres),
                            grid = genresGrid,
                            primary = primary,
                            onToggleGrid = { genresGrid = it }
                        )
                        if (genresGrid) {
                            FlowRow(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                genres.forEach { genre ->
                                    val inc = genre in selectedGenres
                                    val exc = genre in excludedGenres
                                    TriStateFilterChip(
                                        label = genre,
                                        included = inc,
                                        excluded = exc,
                                        primary = primary,
                                        onClick = {
                                            if (inc) selectedGenres = selectedGenres - genre
                                            else {
                                                excludedGenres = excludedGenres - genre
                                                selectedGenres = selectedGenres + genre
                                            }
                                        },
                                        onLongClick = {
                                            if (exc) excludedGenres = excludedGenres - genre
                                            else {
                                                selectedGenres = selectedGenres - genre
                                                excludedGenres = excludedGenres + genre
                                            }
                                        }
                                    )
                                }
                            }
                        } else {
                            Row(
                                Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                genres.forEach { genre ->
                                    val inc = genre in selectedGenres
                                    val exc = genre in excludedGenres
                                    TriStateFilterChip(
                                        label = genre,
                                        included = inc,
                                        excluded = exc,
                                        primary = primary,
                                        onClick = {
                                            if (inc) selectedGenres = selectedGenres - genre
                                            else {
                                                excludedGenres = excludedGenres - genre
                                                selectedGenres = selectedGenres + genre
                                            }
                                        },
                                        onLongClick = {
                                            if (exc) excludedGenres = excludedGenres - genre
                                            else {
                                                selectedGenres = selectedGenres - genre
                                                excludedGenres = excludedGenres + genre
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }

                    val allTags = Anilist.tags?.get(result.isAdult).orEmpty()
                    if (allTags.isNotEmpty()) {
                        val visibleTags = remember(allTags, tagFilter) {
                            if (tagFilter.isBlank()) allTags
                            else allTags.filter { it.contains(tagFilter, ignoreCase = true) }
                        }
                        FilterToggleHeader(
                            title = stringResource(R.string.tags),
                            grid = tagsGrid,
                            primary = primary,
                            onToggleGrid = { tagsGrid = it }
                        )
                        if (tagsGrid) {
                            OutlinedTextField(
                                value = tagFilter,
                                onValueChange = { tagFilter = it },
                                modifier = Modifier.fillMaxWidth(),
                                placeholder = { Text("Filter tags…", style = MaterialTheme.typography.bodySmall) },
                                leadingIcon = { Icon(Icons.Rounded.Search, null, Modifier.size(18.dp)) },
                                trailingIcon = {
                                    if (tagFilter.isNotEmpty()) {
                                        IconButton(onClick = { tagFilter = "" }) {
                                            Icon(Icons.Rounded.Close, null, Modifier.size(16.dp))
                                        }
                                    }
                                },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = primary,
                                    unfocusedBorderColor = colors.onSurface.copy(alpha = 0.2f),
                                    cursorColor = primary
                                )
                            )
                            LazyVerticalGrid(
                                columns = GridCells.Adaptive(144.dp),
                                modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(visibleTags, key = { it }) { tag ->
                                    val inc = tag in selectedTags
                                    val exc = tag in excludedTags
                                    TriStateFilterChip(
                                        label = tag,
                                        included = inc,
                                        excluded = exc,
                                        primary = primary,
                                        onClick = {
                                            if (inc) selectedTags = selectedTags - tag
                                            else {
                                                excludedTags = excludedTags - tag
                                                selectedTags = selectedTags + tag
                                            }
                                        },
                                        onLongClick = {
                                            if (exc) excludedTags = excludedTags - tag
                                            else {
                                                selectedTags = selectedTags - tag
                                                excludedTags = excludedTags + tag
                                            }
                                        }
                                    )
                                }
                            }
                        } else {
                            LazyRow(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(visibleTags, key = { it }) { tag ->
                                    val inc = tag in selectedTags
                                    val exc = tag in excludedTags
                                    TriStateFilterChip(
                                        label = tag,
                                        included = inc,
                                        excluded = exc,
                                        primary = primary,
                                        onClick = {
                                            if (inc) selectedTags = selectedTags - tag
                                            else {
                                                excludedTags = excludedTags - tag
                                                selectedTags = selectedTags + tag
                                            }
                                        },
                                        onLongClick = {
                                            if (exc) excludedTags = excludedTags - tag
                                            else {
                                                selectedTags = selectedTags - tag
                                                excludedTags = excludedTags + tag
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }

                    Text(
                        "Tap a genre or tag to include · Hold to exclude",
                        Modifier.fillMaxWidth(),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurface.copy(alpha = 0.5f),
                        textAlign = TextAlign.Center
                    )
                }

                HorizontalDivider(color = colors.onSurface.copy(alpha = 0.1f))

                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Text(
                            stringResource(R.string.cancel),
                            color = colors.onSurface,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Button(
                        onClick = {
                            result.apply {
                                sort = selectedSort
                                format = selectedFormat
                                season = selectedSeason
                                seasonYear = selectedYear
                                this.genres = selectedGenres.toMutableList().ifEmpty { null }
                                this.excludedGenres = excludedGenres.toMutableList().ifEmpty { null }
                                this.tags = selectedTags.toMutableList().ifEmpty { null }
                                this.excludedTags = excludedTags.toMutableList().ifEmpty { null }
                            }
                            onApply()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = primary)
                    ) {
                        Text(stringResource(R.string.apply), fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    @Composable
    private fun FilterDropdown(
        label: String,
        value: String,
        options: List<String>,
        navBg: Color,
        primary: Color,
        modifier: Modifier = Modifier,
        onSelect: (Int) -> Unit
    ) {
        val colors = MaterialTheme.colorScheme
        var expanded by remember { mutableStateOf(false) }

        Box(modifier) {
            OutlinedTextField(
                value = value,
                onValueChange = {},
                readOnly = true,
                enabled = false,
                singleLine = true,
                label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                textStyle = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                trailingIcon = {
                    Icon(
                        Icons.Rounded.KeyboardArrowDown,
                        null,
                        tint = colors.onSurface.copy(alpha = 0.7f)
                    )
                },
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    disabledTextColor = colors.onSurface,
                    disabledBorderColor = if (value.isNotEmpty()) primary else colors.onSurface.copy(alpha = 0.25f),
                    disabledLabelColor = if (value.isNotEmpty()) primary else colors.onSurface.copy(alpha = 0.65f),
                    disabledTrailingIconColor = colors.onSurface.copy(alpha = 0.7f)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button) { expanded = true }
            )

            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                containerColor = navBg,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.heightIn(max = 280.dp)
            ) {
                options.forEachIndexed { idx, option ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                option,
                                fontWeight = if (option == value || (idx == 0 && value.isEmpty())) {
                                    FontWeight.Bold
                                } else FontWeight.Normal,
                                color = if (option == value) primary else colors.onSurface
                            )
                        },
                        onClick = {
                            expanded = false
                            onSelect(idx)
                        }
                    )
                }
            }
        }
    }

    @Composable
    private fun FilterToggleHeader(
        title: String,
        grid: Boolean,
        primary: Color,
        onToggleGrid: (Boolean) -> Unit
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                title,
                Modifier.weight(1f),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
            Text(
                stringResource(R.string.grid),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
            )
            Spacer(Modifier.width(8.dp))
            Switch(
                checked = grid,
                onCheckedChange = onToggleGrid,
                colors = SwitchDefaults.colors(checkedTrackColor = primary)
            )
        }
    }

    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    private fun TriStateFilterChip(
        label: String,
        included: Boolean,
        excluded: Boolean,
        primary: Color,
        onClick: () -> Unit,
        onLongClick: () -> Unit
    ) {
        val colors = MaterialTheme.colorScheme
        val shape = RoundedCornerShape(12.dp)
        val tint = when {
            excluded -> colors.error
            included -> primary
            else -> colors.onSurface.copy(alpha = 0.8f)
        }
        val bg = when {
            excluded -> colors.error.copy(alpha = 0.16f)
            included -> primary.copy(alpha = 0.18f)
            else -> colors.onSurface.copy(alpha = 0.06f)
        }
        val borderColor = when {
            excluded -> colors.error.copy(alpha = 0.5f)
            included -> primary.copy(alpha = 0.5f)
            else -> Color.Transparent
        }
        Row(
            Modifier
                .clip(shape)
                .background(bg)
                .border(1.dp, borderColor, shape)
                .combinedClickable(onClick = onClick, onLongClick = onLongClick)
                .padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (excluded) Icon(Icons.Rounded.Close, null, Modifier.size(13.dp), tint = tint)
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = tint,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
