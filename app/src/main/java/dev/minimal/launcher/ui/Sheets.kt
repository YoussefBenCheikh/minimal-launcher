package dev.minimal.launcher.ui

import android.appwidget.AppWidgetProviderInfo
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn

import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.minimal.launcher.data.AppEntry
import java.util.Locale

/** A choice in the widget picker: one of ours, or another app's widget. */
sealed interface WidgetChoice {
    data object Clock : WidgetChoice
    data object Date : WidgetChoice
    data object Weather : WidgetChoice
    data class System(val info: AppWidgetProviderInfo) : WidgetChoice
}

@Composable
private fun SheetTitle(title: String, onClose: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(title, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Light)
        Text(
            "Close", color = Dim, fontSize = 16.sp,
            modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onClose).padding(8.dp),
        )
    }
}

@Composable
private fun ChoiceRow(title: String, subtitle: String, onClick: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Tile)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Text(title, color = Color.White, fontSize = 16.sp)
        Text(subtitle, color = Dim, fontSize = 13.sp)
    }
}

@Composable
fun WidgetPicker(
    providers: List<AppWidgetProviderInfo>,
    spanOf: (AppWidgetProviderInfo) -> Pair<Int, Int>,
    onPick: (WidgetChoice) -> Unit,
    onClose: () -> Unit,
) {
    BackHandler(onBack = onClose)
    val pm = LocalContext.current.packageManager
    val grouped = remember(providers) {
        providers
            .map { info ->
                val app = runCatching {
                    pm.getApplicationLabel(pm.getApplicationInfo(info.provider.packageName, 0)).toString()
                }.getOrDefault(info.provider.packageName)
                Triple(app, info.loadLabel(pm) ?: info.provider.shortClassName, info)
            }
            .sortedWith(compareBy({ it.first.lowercase(Locale.ROOT) }, { it.second.lowercase(Locale.ROOT) }))
            .groupBy { it.first }
    }

    Column(
        Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding()
            .padding(horizontal = 20.dp),
    ) {
        SheetTitle("Add a widget", onClose)
        LazyColumn(Modifier.fillMaxSize()) {
            item { GroupLabel("Minimal") }
            item { ChoiceRow("Clock", "4×2 · time, next alarm, next prayer") { onPick(WidgetChoice.Clock) } }
            item { ChoiceRow("Date", "2×2 · date and next event") { onPick(WidgetChoice.Date) } }
            item { ChoiceRow("Weather", "2×2 · temperature, rain, wind") { onPick(WidgetChoice.Weather) } }
            for ((app, widgets) in grouped) {
                item(key = "g:$app") { GroupLabel(app) }
                items(widgets, key = { it.third.provider.flattenToString() }) { (_, label, info) ->
                    val (x, y) = spanOf(info)
                    ChoiceRow(label, "$x×$y") { onPick(WidgetChoice.System(info)) }
                }
            }
        }
    }
}

@Composable
private fun GroupLabel(text: String) {
    Text(
        text, color = Dim, fontSize = 13.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(top = 18.dp, bottom = 4.dp),
    )
}

@Composable
fun SettingsSheet(
    location: Pair<Double, Double>?,
    swipeLeft: String?,
    swipeRight: String?,
    weatherApp: String?,
    apps: List<AppEntry>,
    onUseMyLocation: () -> Unit,
    onAllowCalendar: () -> Unit,
    onSetSwipeLeft: (String?) -> Unit,
    onSetSwipeRight: (String?) -> Unit,
    onSetWeatherApp: (String?) -> Unit,
    onDefaultLauncher: () -> Unit,
    onWallpaper: () -> Unit,
    webSuggestions: Boolean,
    onToggleSuggestions: () -> Unit,
    onContactsAccess: () -> Unit,
    onFilesAccess: () -> Unit,
    onUsageAccess: () -> Unit,
    screenTimeOn: Boolean,
    wallpaperMode: dev.minimal.launcher.data.DailyWallpaper.Mode,
    wallpaperTitle: String?,
    onCycleDailyWallpaper: () -> Unit,
    iconStyle: String,
    iconPacks: List<dev.minimal.launcher.data.IconPackInfo>,
    onSetIconStyle: (String) -> Unit,
    onGetIconPacks: () -> Unit,
    onClose: () -> Unit,
) {
    var choosing by remember { mutableStateOf<String?>(null) } // "left" / "right" / "weather"
    BackHandler { if (choosing != null) choosing = null else onClose() }
    val byKey = remember(apps) { apps.associateBy { it.key } }
    fun name(key: String?) = key?.let { byKey[it]?.label } ?: "Nothing"

    Column(
        Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding()
            .padding(horizontal = 20.dp),
    ) {
        if (choosing == "icons") {
            SheetTitle("Icons") { choosing = null }
            LazyColumn(Modifier.fillMaxSize()) {
                item { ChoiceRow("Original", "Each app's own icon" + if (iconStyle == "original") "  ✓" else "") { onSetIconStyle("original"); choosing = null } }
                item { ChoiceRow("Monochrome", "White line icons on dark tiles" + if (iconStyle == "mono") "  ✓" else "") { onSetIconStyle("mono"); choosing = null } }
                items(iconPacks, key = { it.packageName }) { p ->
                    ChoiceRow(p.label, "Icon pack" + if (iconStyle == p.packageName) "  ✓" else "") { onSetIconStyle(p.packageName); choosing = null }
                }
                item { ChoiceRow("Get icon packs…", "Opens the Play Store", onGetIconPacks) }
            }
            return@Column
        }
        val side = choosing
        if (side != null) {
            SheetTitle(if (side == "weather") "Weather widget opens…" else "Swipe $side opens…") { choosing = null }
            val set = when (side) {
                "left" -> onSetSwipeLeft
                "right" -> onSetSwipeRight
                else -> onSetWeatherApp
            }
            LazyColumn(Modifier.fillMaxSize()) {
                item {
                    if (side == "weather") ChoiceRow("Automatic", "The phone's weather app") { set(null); choosing = null }
                    else ChoiceRow("Nothing", "Do nothing") { set(null); choosing = null }
                }
                items(apps, key = { it.key }) { app ->
                    ChoiceRow(app.label, app.packageName) { set(app.key); choosing = null }
                }
            }
            return@Column
        }

        SheetTitle("Settings", onClose)
        Column(Modifier.verticalScroll(rememberScrollState())) {
            GroupLabel("Look")
            ChoiceRow("Wallpaper", "Pick a photo or one of the phone's wallpapers", onWallpaper)
            ChoiceRow(
                "Icons",
                when (iconStyle) {
                    "original" -> "Original"
                    "mono" -> "Monochrome"
                    else -> iconPacks.firstOrNull { it.packageName == iconStyle }?.label ?: "Icon pack"
                },
            ) { choosing = "icons" }
            ChoiceRow(
                "Daily Bing wallpaper · tap to change",
                when (wallpaperMode) {
                    dev.minimal.launcher.data.DailyWallpaper.Mode.OFF -> "Off"
                    dev.minimal.launcher.data.DailyWallpaper.Mode.HOME -> "Home screen"
                    dev.minimal.launcher.data.DailyWallpaper.Mode.HOME_AND_LOCK -> "Home and lock screen"
                } + (if (wallpaperMode != dev.minimal.launcher.data.DailyWallpaper.Mode.OFF && wallpaperTitle != null) "\nToday: $wallpaperTitle" else ""),
                onCycleDailyWallpaper,
            )
            GroupLabel("Prayer times & weather")
            ChoiceRow(
                "Use my location",
                location?.let { "%.3f, %.3f".format(it.first, it.second) } ?: "Not set",
                onUseMyLocation,
            )
            ChoiceRow("Weather app", weatherApp?.let { byKey[it]?.label } ?: "Automatic") { choosing = "weather" }
            GroupLabel("Date widget")
            ChoiceRow("Show calendar events", "Allow calendar access", onAllowCalendar)
            GroupLabel("Gestures")
            ChoiceRow("Swipe left", name(swipeLeft)) { choosing = "left" }
            ChoiceRow("Swipe right", name(swipeRight)) { choosing = "right" }
            ChoiceRow("Swipe up", "App drawer") {}
            ChoiceRow("Swipe down", "Notifications") {}
            GroupLabel("Search")
            ChoiceRow("Web suggestions", if (webSuggestions) "On · what you type is sent to Google for suggestions" else "Off", onToggleSuggestions)
            ChoiceRow("Search contacts", "Allow contacts access", onContactsAccess)
            ChoiceRow("Search files", "Allow all files access", onFilesAccess)
            ChoiceRow("Screen time in the search bar", if (screenTimeOn) "On" else "Allow usage access", onUsageAccess)
            GroupLabel("System")
            ChoiceRow("Default home app", "Choose which launcher Android uses", onDefaultLauncher)
        }
    }
}

/**
 * Pick how a clock looks. Each style is shown live, at the clock's own size and shape,
 * so what you tap is what you get.
 */
@Composable
fun ClockStyleSheet(
    current: ClockStyle,
    now: java.time.LocalDateTime,
    location: Pair<Double, Double>?,
    widthDp: Float,
    heightDp: Float,
    onPick: (ClockStyle) -> Unit,
    onClose: () -> Unit,
) {
    BackHandler(onBack = onClose)
    Column(
        Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding()
            .padding(horizontal = 20.dp),
    ) {
        SheetTitle("Clock style", onClose)
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
            // Two previews per row for a narrow clock (2 cells wide), shrunk a little if need be.
            val columns = if (widthDp <= maxWidth.value * 0.6f) 2 else 1
            LazyVerticalGrid(
                GridCells.Fixed(columns),
                Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                gridItems(ClockStyle.entries) { style ->
                    val selected = style == current
                    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                        Text(
                            if (selected) "${style.label}  ·  current" else style.label,
                            color = if (selected) Color.White else Dim, fontSize = 14.sp,
                            modifier = Modifier.padding(start = 4.dp, bottom = 6.dp),
                        )
                        androidx.compose.foundation.layout.Box(
                            Modifier
                                .widthIn(max = widthDp.dp)
                                .fillMaxWidth()
                                .aspectRatio(widthDp / heightDp)
                                .clip(RoundedCornerShape(22.dp))
                                .background(Tile)
                                .then(
                                    if (selected) Modifier.border(1.5.dp, Color.White, RoundedCornerShape(22.dp))
                                    else Modifier,
                                )
                                .clickable { onPick(style) },
                        ) {
                            ClockWidget(now, location, style)
                        }
                    }
                }
            }
        }
    }
}
