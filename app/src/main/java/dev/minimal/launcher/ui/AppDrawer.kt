package dev.minimal.launcher.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.minimal.launcher.data.AppEntry
import dev.minimal.launcher.data.SearchResult
import dev.minimal.launcher.data.Searcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private sealed interface Row {
    data class Header(val text: String) : Row
    data class Result(val result: SearchResult) : Row
}

/**
 * The app list and search in one. Empty: every app, A to Z, text only.
 * Typing: apps, shortcuts, contacts, settings, files, then the web. Enter opens the first result.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AppDrawer(
    apps: List<AppEntry>,
    searcher: Searcher,
    webSuggestions: Boolean,
    /** Swipe-up drawer: apps only. The home search bar: everything. */
    appsOnly: Boolean,
    onOpen: (SearchResult) -> Unit,
    onAddToHome: (AppEntry) -> Unit,
    onAppInfo: (AppEntry) -> Unit,
    onUninstall: (AppEntry) -> Unit,
    onClose: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        runCatching { focus.requestFocus() }
        searcher.loadShortcuts()
    }
    val appsByPackage = remember(apps) { apps.associateBy { it.packageName } }

    // Fast, on-device results update on every key.
    val appResults = remember(apps, query) { searcher.apps(query, apps) }
    val quick = remember(query, apps) {
        if (query.isBlank() || appsOnly) emptyList()
        else buildList {
            searcher.calc(query)?.let { add(it) }
            addAll(searcher.shortcuts(query, appsByPackage))
            addAll(searcher.contacts(query))
            addAll(searcher.settings(query))
        }
    }
    // Slower ones (files, web suggestions) wait until typing pauses.
    var files by remember { mutableStateOf(emptyList<SearchResult.FileItem>()) }
    var suggestions by remember { mutableStateOf(emptyList<String>()) }
    LaunchedEffect(query) {
        files = emptyList()
        suggestions = emptyList()
        if (query.isBlank() || appsOnly) return@LaunchedEffect
        delay(200)
        files = searcher.files(query)
        if (webSuggestions) suggestions = searcher.suggestions(query)
    }

    val rows: List<Row> = remember(query, appResults, quick, files, suggestions) {
        if (query.isBlank() || appsOnly) {
            buildList {
                var last = ""
                for (app in appResults) {
                    if (query.isNotBlank()) { add(Row.Result(SearchResult.App(app))); continue }
                    val letter = app.sortKey.firstOrNull()?.uppercaseChar()
                        ?.let { if (it.isLetter()) it.toString() else "#" } ?: "#"
                    if (letter != last) { add(Row.Header(letter)); last = letter }
                    add(Row.Result(SearchResult.App(app)))
                }
            }
        } else {
            buildList {
                quick.filterIsInstance<SearchResult.Calc>().forEach { add(Row.Result(it)) }
                if (appResults.isNotEmpty()) {
                    add(Row.Header("Apps"))
                    appResults.take(6).forEach { add(Row.Result(SearchResult.App(it))) }
                }
                fun section(title: String, items: List<SearchResult>) {
                    if (items.isEmpty()) return
                    add(Row.Header(title))
                    items.forEach { add(Row.Result(it)) }
                }
                section("Shortcuts", quick.filterIsInstance<SearchResult.Shortcut>())
                section("Contacts", quick.filterIsInstance<SearchResult.Contact>())
                section("Settings", quick.filterIsInstance<SearchResult.SettingPage>())
                section("Files", files)
                section(
                    "Web",
                    listOf(SearchResult.Web(query.trim(), suggestion = false)) +
                        suggestions.map { SearchResult.Web(it, suggestion = true) },
                )
                val missing = if (appsOnly) emptyList() else buildList {
                    if (!searcher.hasContacts()) add(SearchResult.Permission("contacts", "Search contacts too"))
                    if (!searcher.hasFiles()) add(SearchResult.Permission("files", "Search files too"))
                }
                section("More", missing)
            }
        }
    }
    val first = rows.firstNotNullOfOrNull { (it as? Row.Result)?.result }
    // A to Z list only: each letter header and where it sits in the list, for the slider.
    val sections: List<Pair<String, Int>> = remember(rows, query) {
        if (query.isNotBlank()) emptyList()
        else rows.mapIndexedNotNull { i, row -> (row as? Row.Header)?.let { it.text to i } }
    }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current

    Column(
        Modifier
            .fillMaxSize()
            .background(Color(0xEB000000))
            .statusBarsPadding()
            .imePadding()
            .padding(horizontal = 24.dp),
    ) {
        // Search bar; drag it down to close.
        Box(
            Modifier
                .fillMaxWidth()
                .padding(top = 16.dp, bottom = 8.dp)
                .pointerInput(Unit) {
                    detectVerticalDragGestures { _, dy -> if (dy > 25) onClose() }
                }
                .clip(RoundedCornerShape(12.dp))
                .background(Tile)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            if (query.isEmpty()) Text(if (appsOnly) "Search apps…" else "Search apps, files, web…", color = Dim, fontSize = 16.sp)
            BasicTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                textStyle = TextStyle(color = Color.White, fontSize = 16.sp),
                cursorBrush = SolidColor(Color.White),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { first?.let(onOpen) }),
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
        }

        Box(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize().padding(end = if (sections.size > 1) 28.dp else 0.dp),
            state = listState,
        ) {
            items(rows) { row ->
                when (row) {
                    is Row.Header -> Text(
                        row.text, color = Dim, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = 18.dp, bottom = 4.dp),
                    )
                    is Row.Result -> ResultRow(
                        result = row.result,
                        highlighted = false, // Enter still opens the first result
                        onOpen = onOpen,
                        onAddToHome = onAddToHome,
                        onAppInfo = onAppInfo,
                        onUninstall = onUninstall,
                    )
                }
            }
        }
        if (sections.size > 1) {
            LetterSlider(
                letters = sections.map { it.first },
                // Browsing by letter: put the keyboard away so the whole A to Z fits.
                onTouch = { keyboard?.hide(); focusManager.clearFocus() },
                onLetter = { i -> scope.launch { listState.scrollToItem(sections[i].second) } },
                modifier = Modifier.align(Alignment.CenterEnd),
            )
        }
        }
    }
}

/**
 * The letters down the right edge of the A to Z list. Touch or drag along it to jump;
 * a large bubble beside the finger shows the letter, with a tick each time it changes.
 */
@Composable
private fun LetterSlider(
    letters: List<String>,
    onTouch: () -> Unit,
    onLetter: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    var height by remember { mutableStateOf(1) }
    var active by remember { mutableStateOf(-1) }
    var fingerY by remember { mutableStateOf(0f) }

    BoxWithConstraints(modifier.fillMaxHeight().width(28.dp).padding(vertical = 8.dp)) {
        // Shrink the letters when space is short (keyboard open, many sections).
        val letterSize = with(density) { (maxHeight / letters.size * 0.7f).toSp() }
            .let { if (it.value < 11f) it else 11.sp }
        Column(
            Modifier
                .fillMaxHeight()
                .width(28.dp)
                .onSizeChanged { height = it.height.coerceAtLeast(1) }
                .pointerInput(letters) {
                    fun pick(y: Float) {
                        fingerY = y.coerceIn(0f, height.toFloat())
                        val i = (fingerY / height * letters.size).toInt().coerceIn(0, letters.lastIndex)
                        if (i != active) {
                            active = i
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onLetter(i)
                        }
                    }
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        onTouch()
                        pick(down.position.y)
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break
                            change.consume()
                            pick(change.position.y)
                        }
                        active = -1
                    }
                },
            verticalArrangement = Arrangement.SpaceEvenly,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            letters.forEachIndexed { i, letter ->
                Text(
                    letter,
                    color = if (i == active) Color.White else Dim,
                    fontSize = letterSize,
                    lineHeight = letterSize,
                    fontWeight = if (i == active) FontWeight.Bold else FontWeight.Normal,
                )
            }
        }
        if (active >= 0) {
            val bubble = 64.dp
            val bubblePx = with(density) { bubble.toPx() }
            Box(
                Modifier
                    // Overflows the 28dp strip, centred on it; push it fully left of the letters.
                    .offset { IntOffset(-(bubblePx / 2 + 26.dp.toPx()).roundToInt(), (fingerY - bubblePx / 2).roundToInt()) }
                    .requiredSize(bubble)
                    .clip(CircleShape)
                    .background(Color(0xFF262626)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    letters[active], color = Color.White, fontSize = 30.sp,
                    fontWeight = FontWeight.Light, textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ResultRow(
    result: SearchResult,
    highlighted: Boolean,
    onOpen: (SearchResult) -> Unit,
    onAddToHome: (AppEntry) -> Unit,
    onAppInfo: (AppEntry) -> Unit,
    onUninstall: (AppEntry) -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val app = (result as? SearchResult.App)?.app
    Box {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(if (highlighted) Color(0x22FFFFFF) else Color.Transparent)
                .combinedClickable(
                    onClick = { onOpen(result) },
                    onLongClick = if (app != null) ({ menu = true }) else null,
                )
                .padding(horizontal = if (highlighted) 10.dp else 0.dp, vertical = 8.dp),
        ) {
            Text(
                result.title,
                color = Color.White,
                fontSize = if (result is SearchResult.Calc) 26.sp else 20.sp,
                fontWeight = FontWeight.Light,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            result.subtitle?.let {
                Text(it, color = Dim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (app != null) {
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("Add to home screen") }, onClick = { menu = false; onAddToHome(app) })
                DropdownMenuItem(text = { Text("App info") }, onClick = { menu = false; onAppInfo(app) })
                DropdownMenuItem(text = { Text("Uninstall") }, onClick = { menu = false; onUninstall(app) })
            }
        }
    }
}
