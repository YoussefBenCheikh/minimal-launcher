package dev.minimal.launcher

import android.Manifest
import android.annotation.SuppressLint
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Intent
import android.content.pm.LauncherApps
import android.graphics.Color as AndroidColor
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.os.UserHandle
import android.provider.AlarmClock
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.minimal.launcher.data.AppEntry
import dev.minimal.launcher.data.Apps
import dev.minimal.launcher.data.Grid
import dev.minimal.launcher.data.HomeItem
import dev.minimal.launcher.data.ItemType
import dev.minimal.launcher.data.Prefs
import dev.minimal.launcher.data.DailyWallpaper
import dev.minimal.launcher.data.IconPack
import dev.minimal.launcher.data.ScreenTime
import dev.minimal.launcher.data.ScreenTimeToday
import dev.minimal.launcher.data.SearchResult
import dev.minimal.launcher.data.Searcher
import android.net.Uri
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import dev.minimal.launcher.ui.AppDrawer
import dev.minimal.launcher.ui.CellSize
import dev.minimal.launcher.ui.LauncherTheme
import dev.minimal.launcher.ui.LocalTheme
import dev.minimal.launcher.ui.Themes
import dev.minimal.launcher.data.IconColors
import dev.minimal.launcher.data.IconShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.toArgb
import androidx.core.view.WindowCompat
import dev.minimal.launcher.ui.Ink
import dev.minimal.launcher.ui.Dim
import dev.minimal.launcher.ui.ClockStyle
import dev.minimal.launcher.ui.ClockStyleSheet
import dev.minimal.launcher.ui.HomeGrid
import dev.minimal.launcher.ui.SettingsSheet
import dev.minimal.launcher.ui.SpanLimits
import dev.minimal.launcher.ui.Tile
import dev.minimal.launcher.ui.WidgetChoice
import dev.minimal.launcher.ui.WidgetPicker
import dev.minimal.launcher.ui.rememberNow
import dev.minimal.launcher.widgets.WidgetHost
import kotlin.math.abs
import kotlin.math.ceil

@OptIn(ExperimentalLayoutApi::class)
class MainActivity : ComponentActivity() {
    private lateinit var prefs: Prefs
    private lateinit var apps: Apps
    private lateinit var widgetHost: WidgetHost
    private lateinit var searcher: Searcher
    private lateinit var screenTime: ScreenTime
    private lateinit var dailyWallpaper: DailyWallpaper
    private var screenOff: android.content.BroadcastReceiver? = null

    // UI state
    private val items = mutableStateListOf<HomeItem>()
    private var appList by mutableStateOf(emptyList<AppEntry>())
    private var editMode by mutableStateOf(false)
    private var drawerOpen by mutableStateOf(false)
    private var searchAll by mutableStateOf(false) // true: opened from the search bar
    private var pickerOpen by mutableStateOf(false)
    private var settingsOpen by mutableStateOf(false)
    /** The clock whose style picker is open. */
    private var styleItemId by mutableStateOf<String?>(null)
    private var location by mutableStateOf<Pair<Double, Double>?>(null)
    private var placeName by mutableStateOf<String?>(null)
    private var swipeLeft by mutableStateOf<String?>(null)
    private var swipeRight by mutableStateOf<String?>(null)
    private var weatherApp by mutableStateOf<String?>(null)
    private var webSuggestions by mutableStateOf(true)
    private var iconStyle by mutableStateOf("original")
    private var iconShape by mutableStateOf(IconShape.SYSTEM)
    private var themeId by mutableStateOf("midnight")
    private var wallpaperMode by mutableStateOf(DailyWallpaper.Mode.OFF)
    private var wallpaperTitle by mutableStateOf<String?>(null)
    private var screenToday by mutableStateOf<ScreenTimeToday?>(null)
    private var refreshTick by mutableIntStateOf(0)
    private var weatherForce by mutableIntStateOf(0)
    private var cellSize: CellSize? = null

    /** A widget waiting for the user to allow it or finish its setup screen. */
    private var pendingWidget: Pair<Int, AppWidgetProviderInfo>? = null

    private val locationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
            if (ok) readLocation() else toast("Location not allowed")
        }
    private val contactsPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }
    private val calendarPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { refreshTick++ }

    private val appsChanged = object : LauncherApps.Callback() {
        override fun onPackageRemoved(packageName: String, user: UserHandle) = reloadApps()
        override fun onPackageAdded(packageName: String, user: UserHandle) = reloadApps()
        override fun onPackageChanged(packageName: String, user: UserHandle) = reloadApps()
        override fun onPackagesAvailable(p: Array<out String>, user: UserHandle, replacing: Boolean) = reloadApps()
        override fun onPackagesUnavailable(p: Array<out String>, user: UserHandle, replacing: Boolean) = reloadApps()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        apps = Apps(this)
        widgetHost = WidgetHost(this)
        searcher = Searcher(this)
        screenTime = ScreenTime(this)
        dailyWallpaper = DailyWallpaper(this)
        wallpaperMode = dailyWallpaper.mode
        wallpaperTitle = dailyWallpaper.title
        screenOff = dailyWallpaper.watchScreenOff(this) // the daily change happens with the screen off
        webSuggestions = prefs.webSuggestions
        widgetHost.onLongPress = { if (!editMode) editMode = true }

        location = prefs.location
        placeName = prefs.placeName
        swipeLeft = prefs.swipeLeft
        swipeRight = prefs.swipeRight
        weatherApp = prefs.weatherApp
        iconStyle = prefs.iconStyle
        apps.iconStyle = iconStyle
        iconShape = IconShape.of(prefs.iconShape)
        apps.iconShape = iconShape
        themeId = prefs.theme
        apps.iconColors = iconColorsOf(Themes.of(themeId))
        appList = apps.load()
        items.addAll(prefs.loadLayout() ?: defaultLayout())
        dropMissing()
        addWeatherOnce()

        getSystemService(LauncherApps::class.java).registerCallback(appsChanged)

        setContent {
            val theme = Themes.of(themeId)
            // Dark status-bar icons only over a light theme's own sheets; the wallpaper keeps light ones.
            val sheetOpen = settingsOpen || pickerOpen || drawerOpen || styleItemId != null
            LaunchedEffect(theme, sheetOpen) {
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = theme.light && sheetOpen
                    isAppearanceLightNavigationBars = theme.light && sheetOpen
                }
            }
            CompositionLocalProvider(LocalTheme provides theme) {
                MaterialTheme(colorScheme = darkColorScheme(background = theme.paper, surface = theme.tile)) {
                    LauncherUi()
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        widgetHost.startListening()
    }

    override fun onStop() {
        super.onStop()
        widgetHost.stopListening()
    }

    override fun onResume() {
        super.onResume()
        refreshTick++ // update clock, next alarm and events right away
        refreshScreenTime()
        updateLocationIfDue()
        // Name the place we already have, if it was saved before names existed.
        if (placeName == null) location?.let { (lat, lng) ->
            lifecycleScope.launch {
                withContext(Dispatchers.IO) { placeName(lat, lng) }?.let { placeName = it; prefs.placeName = it }
            }
        }
        wallpaperTitle = dailyWallpaper.title // may have changed while the screen was off
    }

    override fun onDestroy() {
        getSystemService(LauncherApps::class.java).unregisterCallback(appsChanged)
        screenOff?.let { unregisterReceiver(it) }
        super.onDestroy()
    }

    /** Pressing Home while already home closes whatever is open. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        drawerOpen = false
        pickerOpen = false
        settingsOpen = false
        editMode = false
    }

    // ---------- UI ----------

    @Composable
    private fun LauncherUi() {
        val now by rememberNow(refreshTick)
        val appsByKey = remember(appList) { appList.associateBy { it.key } }

        // Home is the root: Back never leaves it.
        BackHandler(enabled = true) { if (editMode) editMode = false }

        Box(Modifier.fillMaxSize().background(LocalTheme.current.scrim)) { // light tint over the wallpaper
            Column(
                Modifier
                    .fillMaxSize()
                    // "IgnoringVisibility": keep room for the bars even while they're briefly hidden
                    // (e.g. while unlocking), so the grid never stretches and then jumps back.
                    .windowInsetsPadding(WindowInsets.statusBarsIgnoringVisibility)
                    .windowInsetsPadding(WindowInsets.navigationBarsIgnoringVisibility)
                    .then(if (editMode) Modifier else Modifier.swipeGestures()),
            ) {
                EditBar()
                HomeGrid(
                    items = items,
                    editMode = editMode,
                    now = now,
                    location = location,
                    apps = apps,
                    appsByKey = appsByKey,
                    widgetHost = widgetHost,
                    onEnterEdit = { editMode = true },
                    onExitEdit = { editMode = false },
                    onMove = ::moveItem,
                    onRemove = ::removeItem,
                    onResize = ::resizeItem,
                    limitsOf = ::limitsOf,
                    onOpen = ::openItem,
                    onEditTap = { if (it.type == ItemType.CLOCK) styleItemId = it.id },
                    onCellSize = { cellSize = it },
                    refresh = refreshTick,
                    // Any change of look, shape or theme redraws the icons.
                    iconStyle = "$iconStyle|${iconShape.id}|$themeId",
                    weatherForce = weatherForce,
                    placeName = placeName,
                    modifier = Modifier.weight(1f).padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                )
            }

            AnimatedVisibility(
                visible = drawerOpen,
                enter = slideInVertically { it / 3 } + fadeIn(),
                exit = slideOutVertically { it / 3 } + fadeOut(),
            ) {
                BackHandler { drawerOpen = false }
                AppDrawer(
                    apps = appList,
                    searcher = searcher,
                    webSuggestions = webSuggestions,
                    appsOnly = !searchAll,
                    onOpen = ::openResult,
                    onAddToHome = { addAppToHome(it); drawerOpen = false },
                    onAppInfo = { apps.openAppInfo(it.packageName) },
                    onUninstall = { apps.uninstall(it.packageName) },
                    onClose = { drawerOpen = false },
                )
            }

            if (pickerOpen) {
                WidgetPicker(
                    providers = remember { widgetHost.providers() },
                    spanOf = ::spanOf,
                    onPick = { pickerOpen = false; addWidget(it) },
                    onClose = { pickerOpen = false },
                )
            }

            items.firstOrNull { it.id == styleItemId }?.let { item ->
                val cell = cellSize
                ClockStyleSheet(
                    current = ClockStyle.of(item.style),
                    now = now,
                    location = location,
                    // The tile's real size: its cells, less the 6dp padding on each side.
                    widthDp = cell?.let { it.widthDp * item.spanX - 12f } ?: 340f,
                    heightDp = cell?.let { it.heightDp * item.spanY - 12f } ?: 160f,
                    onPick = { style ->
                        replace(item.copy(style = style.name))
                        save()
                        styleItemId = null
                    },
                    onClose = { styleItemId = null },
                )
            }

            if (settingsOpen) {
                SettingsSheet(
                    location = location,
                    swipeLeft = swipeLeft,
                    swipeRight = swipeRight,
                    weatherApp = weatherApp,
                    apps = appList,
                    onUseMyLocation = { locationPermission.launch(Manifest.permission.ACCESS_COARSE_LOCATION) },
                    onAllowCalendar = { calendarPermission.launch(Manifest.permission.READ_CALENDAR) },
                    onSetSwipeLeft = { swipeLeft = it; prefs.swipeLeft = it },
                    onSetSwipeRight = { swipeRight = it; prefs.swipeRight = it },
                    onSetWeatherApp = { weatherApp = it; prefs.weatherApp = it },
                    onDefaultLauncher = { startActivity(Intent(Settings.ACTION_HOME_SETTINGS)) },
                    webSuggestions = webSuggestions,
                    onToggleSuggestions = { webSuggestions = !webSuggestions; prefs.webSuggestions = webSuggestions },
                    onContactsAccess = { contactsPermission.launch(Manifest.permission.READ_CONTACTS) },
                    onFilesAccess = ::openAllFilesAccess,
                    onUsageAccess = ::openUsageAccess,
                    screenTimeOn = screenToday != null,
                    wallpaperMode = wallpaperMode,
                    wallpaperTitle = wallpaperTitle,
                    onCycleDailyWallpaper = ::cycleDailyWallpaper,
                    iconStyle = iconStyle,
                    iconPacks = remember(settingsOpen) { IconPack.installed(this@MainActivity) },
                    onSetIconStyle = { style ->
                        apps.iconStyle = style
                        iconStyle = style
                        prefs.iconStyle = style
                    },
                    themeId = themeId,
                    onSetTheme = { id ->
                        themeId = id
                        prefs.theme = id
                        apps.iconColors = iconColorsOf(Themes.of(id))
                    },
                    iconShape = iconShape,
                    onSetIconShape = { shape ->
                        iconShape = shape
                        apps.iconShape = shape
                        prefs.iconShape = shape.id
                    },
                    iconPreview = { style, shape ->
                        items.filter { it.type == ItemType.APP }.take(5)
                            .mapNotNull { apps.preview("${it.packageName}/${it.className}", style, shape) }
                    },
                    onGetIconPacks = {
                        runCatching {
                            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://search?q=icon%20pack&c=apps")))
                        }
                    },
                    onWallpaper = {
                        startActivity(Intent.createChooser(Intent(Intent.ACTION_SET_WALLPAPER), "Choose wallpaper"))
                    },
                    onClose = { settingsOpen = false },
                )
            }
        }
    }

    /** "+ Widget", settings and "Done", shown only in edit mode. The space is kept so nothing jumps. */
    @Composable
    private fun EditBar() {
        Row(
            Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            if (editMode) {
                Pill("+ Widget") { pickerOpen = true }
                Pill("⚙") { settingsOpen = true }
                Pill("Done") { editMode = false }
            } else {
                SearchStrip()
            }
        }
    }

    /** Looks like a search bar; opens search. Today's screen time sits on the right, in grey. */
    @Composable
    private fun SearchStrip() {
        val today = screenToday
        Row(
            Modifier
                .fillMaxWidth()
                .height(44.dp)
                .clip(RoundedCornerShape(50))
                .background(Tile)
                .clickable { searchAll = true; drawerOpen = true }
                .padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Search", color = Dim, fontSize = 15.sp, modifier = Modifier.weight(1f))
            if (today != null && today.totalMs >= 60_000) {
                Text(
                    "${ScreenTime.format(today.totalMs)} today",
                    color = Dim, fontSize = 13.sp,
                )
            }
        }
    }

    private fun refreshScreenTime() {
        lifecycleScope.launch {
            screenToday = withContext(Dispatchers.IO) { runCatching { screenTime.today() }.getOrNull() }
        }
    }

    /** What happens when a search result is tapped (or Enter picks the first one). */
    private fun openResult(r: SearchResult) {
        when (r) {
            is SearchResult.App -> { drawerOpen = false; apps.launch(r.app.packageName, r.app.className) }
            is SearchResult.Shortcut -> { drawerOpen = false; searcher.openShortcut(r) }
            is SearchResult.Contact -> { drawerOpen = false; searcher.openContact(r) }
            is SearchResult.SettingPage -> { drawerOpen = false; searcher.openSetting(r) }
            is SearchResult.FileItem -> { drawerOpen = false; searcher.openFile(r) }
            is SearchResult.Web -> { drawerOpen = false; searcher.searchWeb(r.query) }
            is SearchResult.Calc -> searcher.copy(r.value)
            is SearchResult.Permission -> when (r.kind) {
                "contacts" -> contactsPermission.launch(Manifest.permission.READ_CONTACTS)
                "files" -> openAllFilesAccess()
            }
        }
    }

    /** Off → home screen → home and lock screen → off. Turning it on sets today's photo right away. */
    private fun cycleDailyWallpaper() {
        val next = when (wallpaperMode) {
            DailyWallpaper.Mode.OFF -> DailyWallpaper.Mode.HOME
            DailyWallpaper.Mode.HOME -> DailyWallpaper.Mode.HOME_AND_LOCK
            DailyWallpaper.Mode.HOME_AND_LOCK -> DailyWallpaper.Mode.OFF
        }
        wallpaperMode = next
        dailyWallpaper.mode = next
        if (next == DailyWallpaper.Mode.OFF) return
        toast("Setting today's Bing photo…")
        lifecycleScope.launch {
            val ok = dailyWallpaper.update()
            wallpaperTitle = dailyWallpaper.title
            toast(if (ok) "Wallpaper set" else "Couldn't download today's photo. Will retry later.")
        }
    }

    private fun openAllFilesAccess() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        runCatching {
            startActivity(
                Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName")),
            )
        }.onFailure { startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) }
    }

    private fun openUsageAccess() {
        runCatching {
            startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.parse("package:$packageName")))
        }.onFailure { startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }
    }

    @Composable
    private fun Pill(text: String, onClick: () -> Unit) {
        Text(
            text, color = Ink, fontSize = 15.sp,
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(Tile)
                .clickable(onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 8.dp),
        )
    }

    /**
     * Swipe up: app drawer. Down: notifications. Left/right: the apps chosen in settings.
     * Watches touches before the children do, so a swipe that starts on an icon still counts.
     */
    private fun Modifier.swipeGestures(): Modifier = pointerInput(Unit) {
        val threshold = 64.dp.toPx()
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            var total = Offset.Zero
            var fired = false
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed) break
                total += change.positionChange()
                if (!fired && total.getDistance() > threshold) {
                    fired = true
                    onSwipe(total)
                }
                if (fired) event.changes.forEach { it.consume() }
            }
        }
    }

    private fun onSwipe(d: Offset) {
        if (abs(d.y) > abs(d.x)) {
            if (d.y < 0) { searchAll = false; drawerOpen = true } else expandNotifications()
        } else {
            val key = if (d.x < 0) swipeLeft else swipeRight
            key?.let { apps.launchKey(it) }
        }
    }

    @SuppressLint("WrongConstant")
    private fun expandNotifications() {
        runCatching {
            val statusBar = getSystemService("statusbar")
            Class.forName("android.app.StatusBarManager")
                .getMethod("expandNotificationsPanel")
                .invoke(statusBar)
        }
    }

    // ---------- Home layout ----------

    private fun defaultLayout(): List<HomeItem> = buildList {
        add(HomeItem(type = ItemType.CLOCK, col = 0, row = 0, spanX = 4, spanY = 2))
        add(HomeItem(type = ItemType.DATE, col = 0, row = 2, spanX = 2, spanY = 2))
        add(HomeItem(type = ItemType.WEATHER, col = 2, row = 2, spanX = 2, spanY = 2))
        apps.defaultFavorites(appList).forEachIndexed { i, app ->
            add(
                HomeItem(
                    type = ItemType.APP, col = i % 4, row = 4 + i / 4, spanX = 1, spanY = 1,
                    packageName = app.packageName, className = app.className,
                ),
            )
        }
    }

    private fun save() = prefs.saveLayout(items.toList())

    private fun iconColorsOf(t: LauncherTheme) = IconColors(
        tile = t.tile.copy(alpha = 0.92f).toArgb(),
        ink = t.ink.toArgb(),
        accent = t.accent.toArgb(),
        paper = t.paper.toArgb(),
    )

    /** Layouts saved before the weather widget existed get it once, in the free space by the date. */
    private fun addWeatherOnce() {
        val sp = getSharedPreferences("launcher", MODE_PRIVATE)
        if (sp.getBoolean("weather_added", false)) return
        sp.edit().putBoolean("weather_added", true).apply()
        if (items.any { it.type == ItemType.WEATHER }) return
        val preferred = HomeItem(type = ItemType.WEATHER, col = 2, row = 2, spanX = 2, spanY = 2)
        if (Grid.isFree(items, preferred)) { items.add(preferred); save() } else place(preferred)
    }

    /** Removes icons of uninstalled apps and widgets that no longer exist. */
    private fun dropMissing() {
        val keys = appList.map { it.key }.toSet()
        val gone = items.filter {
            (it.type == ItemType.APP && "${it.packageName}/${it.className}" !in keys) ||
                (it.type == ItemType.WIDGET && widgetHost.info(it.widgetId) == null)
        }
        if (gone.isNotEmpty()) {
            gone.filter { it.type == ItemType.WIDGET }.forEach { widgetHost.deleteId(it.widgetId) }
            items.removeAll(gone)
            save()
        }
    }

    private fun reloadApps() {
        apps.clearIconCache()
        appList = apps.load()
        dropMissing()
    }

    /** Move, pushing whatever is in the way aside (the same plan the drag preview showed). */
    private fun moveItem(item: HomeItem, col: Int, row: Int) {
        if (col == item.col && row == item.row) return
        val plan = Grid.planMove(items, item, col, row)
        if (plan == null) {
            toast("No room there")
            return
        }
        plan.forEach { replace(it) }
        save()
    }

    /** Resize if the new area is free; otherwise it keeps its old size. */
    private fun resizeItem(item: HomeItem, spanX: Int, spanY: Int) {
        if (spanX == item.spanX && spanY == item.spanY) return
        val resized = item.copy(spanX = spanX, spanY = spanY)
        if (!Grid.isFree(items, resized)) {
            toast("Not enough room. Move things out of the way first.")
            return
        }
        replace(resized)
        save()
    }

    /** Which items can be resized, and how far. Apps can't; other apps' widgets follow their own rules. */
    private fun limitsOf(item: HomeItem): SpanLimits? = when (item.type) {
        ItemType.APP -> null
        ItemType.CLOCK, ItemType.DATE, ItemType.WEATHER -> SpanLimits(2, 1, Grid.COLS, Grid.ROWS)
        ItemType.WIDGET -> {
            val info = widgetHost.info(item.widgetId)
            if (info == null || info.resizeMode == AppWidgetProviderInfo.RESIZE_NONE) null
            else {
                val cell = cellSize
                val h = info.resizeMode and AppWidgetProviderInfo.RESIZE_HORIZONTAL != 0
                val v = info.resizeMode and AppWidgetProviderInfo.RESIZE_VERTICAL != 0
                val minX = if (cell != null && info.minResizeWidth > 0) ceil(info.minResizeWidth.toDouble() / cell.widthPx).toInt().coerceAtLeast(1) else 1
                val minY = if (cell != null && info.minResizeHeight > 0) ceil(info.minResizeHeight.toDouble() / cell.heightPx).toInt().coerceAtLeast(1) else 1
                SpanLimits(
                    minX = if (h) minX else item.spanX,
                    minY = if (v) minY else item.spanY,
                    maxX = if (h) Grid.COLS else item.spanX,
                    maxY = if (v) Grid.ROWS else item.spanY,
                )
            }
        }
    }

    private fun replace(item: HomeItem) {
        val i = items.indexOfFirst { it.id == item.id }
        if (i >= 0) items[i] = item
    }

    private fun removeItem(item: HomeItem) {
        if (item.type == ItemType.WIDGET) widgetHost.deleteId(item.widgetId)
        items.removeAll { it.id == item.id }
        save()
    }

    private fun place(item: HomeItem): Boolean {
        val spot = Grid.findSpot(items, item.spanX, item.spanY)
        if (spot == null) {
            toast("No room on the home screen. Remove something first.")
            return false
        }
        items.add(item.copy(col = spot.first, row = spot.second))
        save()
        return true
    }

    private fun addAppToHome(app: AppEntry) {
        place(
            HomeItem(
                type = ItemType.APP, col = 0, row = 0, spanX = 1, spanY = 1,
                packageName = app.packageName, className = app.className,
            ),
        )
    }

    private fun openItem(item: HomeItem) {
        runCatching {
            when (item.type) {
                ItemType.APP -> apps.launch(item.packageName ?: return, item.className ?: return)
                ItemType.CLOCK -> startActivity(
                    Intent(AlarmClock.ACTION_SHOW_ALARMS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
                ItemType.DATE -> startActivity(
                    Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALENDAR)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
                ItemType.WEATHER -> openWeather()
                ItemType.WIDGET -> Unit // the widget handles its own taps
            }
        }.onFailure { toast("No app found for that") }
    }

    /** Opens the chosen weather app, else the phone's own, else a web forecast. */
    private fun openWeather() {
        weatherForce++ // refresh our numbers too, for when you come back
        val key = weatherApp?.takeIf { k -> appList.any { it.key == k } }
            ?: apps.findWeatherApp(appList)?.key
        if (key != null) {
            apps.launchKey(key)
        } else {
            startActivity(
                Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://www.google.com/search?q=weather"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }

    // ---------- Widgets ----------

    /** How many cells a widget wants, from its own size hints. */
    private fun spanOf(info: AppWidgetProviderInfo): Pair<Int, Int> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && info.targetCellWidth > 0 && info.targetCellHeight > 0) {
            return info.targetCellWidth.coerceIn(1, Grid.COLS) to info.targetCellHeight.coerceIn(1, Grid.ROWS)
        }
        val metrics = resources.displayMetrics
        val cell = cellSize ?: CellSize(
            metrics.widthPixels / Grid.COLS, (metrics.heightPixels * 0.8f / Grid.ROWS).toInt(), 0f, 0f,
        )
        val pad = (12 * metrics.density).toInt()
        val x = ceil((info.minWidth + pad).toDouble() / cell.widthPx).toInt()
        val y = ceil((info.minHeight + pad).toDouble() / cell.heightPx).toInt()
        return x.coerceIn(1, Grid.COLS) to y.coerceIn(1, Grid.ROWS)
    }

    private fun addWidget(choice: WidgetChoice) {
        when (choice) {
            WidgetChoice.Clock -> place(HomeItem(type = ItemType.CLOCK, col = 0, row = 0, spanX = 4, spanY = 2))
            WidgetChoice.Date -> place(HomeItem(type = ItemType.DATE, col = 0, row = 0, spanX = 2, spanY = 2))
            WidgetChoice.Weather -> place(HomeItem(type = ItemType.WEATHER, col = 0, row = 0, spanX = 2, spanY = 2))
            is WidgetChoice.System -> addSystemWidget(choice.info)
        }
    }

    private fun addSystemWidget(info: AppWidgetProviderInfo) {
        val (x, y) = spanOf(info)
        if (Grid.findSpot(items, x, y) == null) {
            toast("No room for a $x×$y widget. Remove something first.")
            return
        }
        val id = widgetHost.allocateId()
        pendingWidget = id to info
        if (widgetHost.manager.bindAppWidgetIdIfAllowed(id, info.provider)) {
            configureWidget(id, info)
        } else {
            // Android asks the user once: "Allow Minimal to create widgets?"
            @Suppress("DEPRECATION")
            startActivityForResult(
                Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider),
                REQ_BIND,
            )
        }
    }

    private fun configureWidget(id: Int, info: AppWidgetProviderInfo) {
        val optional = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
            info.widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL != 0
        if (info.configure != null && !optional) {
            runCatching { widgetHost.startConfigure(this, id, REQ_CONFIGURE) }
                .onFailure { placeWidget(id, info) }
        } else {
            placeWidget(id, info)
        }
    }

    private fun placeWidget(id: Int, info: AppWidgetProviderInfo) {
        pendingWidget = null
        val (x, y) = spanOf(info)
        val ok = place(HomeItem(type = ItemType.WIDGET, col = 0, row = 0, spanX = x, spanY = y, widgetId = id))
        if (!ok) widgetHost.deleteId(id)
    }

    @Deprecated("Needed for the widget bind/configure screens")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQ_BIND && requestCode != REQ_CONFIGURE) return
        val (id, info) = pendingWidget ?: return
        if (resultCode != RESULT_OK) {
            widgetHost.deleteId(id)
            pendingWidget = null
            return
        }
        if (requestCode == REQ_BIND) configureWidget(id, info) else placeWidget(id, info)
    }

    // ---------- Location ----------

    /**
     * Gets a fresh position (falling back to the last known one) and saves it for prayer times and
     * weather, along with the town's name. [silent]: the daily automatic update, which shows no messages.
     */
    @SuppressLint("MissingPermission")
    private fun readLocation(silent: Boolean = false) {
        val lm = getSystemService(LocationManager::class.java)
        fun lastKnown(): Location? = listOf(
            LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER, LocationManager.GPS_PROVIDER,
        ).mapNotNull { p -> runCatching { lm.getLastKnownLocation(p) }.getOrNull() }
            .maxByOrNull { it.time }
        fun fallback() {
            val last = lastKnown()
            if (last != null) setLocation(last, silent)
            else if (!silent) toast("Couldn't get your location. Is location on?")
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val provider = if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                LocationManager.NETWORK_PROVIDER
            } else LocationManager.GPS_PROVIDER
            runCatching {
                lm.getCurrentLocation(provider, null, mainExecutor) { loc ->
                    if (loc != null) setLocation(loc, silent) else fallback()
                }
            }.onFailure { fallback() }
        } else {
            fallback()
        }
    }

    private fun setLocation(loc: Location, silent: Boolean) {
        val value = loc.latitude to loc.longitude
        location = value
        prefs.location = value
        prefs.locationDate = java.time.LocalDate.now().toString()
        weatherForce++ // new place: fetch its weather now
        if (!silent) toast("Location saved for prayer times and weather")
        lifecycleScope.launch {
            val name = withContext(Dispatchers.IO) { placeName(loc.latitude, loc.longitude) }
            if (name != null) {
                placeName = name
                prefs.placeName = name
            }
        }
    }

    /** The town's name for a position, worked out by the phone's own geocoder. */
    private fun placeName(lat: Double, lng: Double): String? = runCatching {
        @Suppress("DEPRECATION")
        android.location.Geocoder(this).getFromLocation(lat, lng, 1)?.firstOrNull()?.let {
            it.locality ?: it.subAdminArea ?: it.adminArea
        }
    }.getOrNull()

    /** Once a day, on returning home, update the location quietly (only if it was allowed before). */
    private fun updateLocationIfDue() {
        val allowed = androidx.core.content.ContextCompat.checkSelfPermission(
            this, Manifest.permission.ACCESS_COARSE_LOCATION,
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (!allowed) return
        if (prefs.locationDate == java.time.LocalDate.now().toString()) return
        prefs.locationDate = java.time.LocalDate.now().toString() // one try a day, even if it fails
        readLocation(silent = true)
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

    private companion object {
        const val REQ_BIND = 11
        const val REQ_CONFIGURE = 12
    }
}
