package dev.minimal.launcher.data

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Process
import android.provider.MediaStore
import android.provider.Settings
import androidx.core.graphics.drawable.toBitmap

data class AppEntry(val label: String, val packageName: String, val className: String) {
    val key: String get() = "$packageName/$className"

    /** The label without accents, lower case: "Ölbaum" sorts and files under O. */
    val sortKey: String by lazy {
        java.text.Normalizer.normalize(label, java.text.Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "").lowercase()
    }
}

/** Reads installed apps and opens them. */
class Apps(private val context: Context) {
    private val launcherApps = context.getSystemService(LauncherApps::class.java)
    private val iconCache = HashMap<String, Bitmap>()

    fun load(): List<AppEntry> =
        launcherApps.getActivityList(null, Process.myUserHandle())
            .filter { it.componentName.packageName != context.packageName }
            .map {
                AppEntry(
                    label = it.label.toString(),
                    packageName = it.componentName.packageName,
                    className = it.componentName.className,
                )
            }
            .sortedBy { it.sortKey }

    /** An [IconLook] id, or an icon pack's package name. */
    var iconStyle: String = STYLE_ORIGINAL
        set(value) {
            field = value
            iconCache.clear()
            pack = if (IconLook.of(value) == null) runCatching { IconPack(context, value) }.getOrNull() else null
        }
    private var pack: IconPack? = null

    var iconShape: IconShape = IconShape.SYSTEM
        set(value) { field = value; iconCache.clear() }

    /** Theme colours for the tiles and glyphs. */
    var iconColors = IconColors(0xE61C1C1C.toInt(), 0xFFF2F2F2.toInt(), 0xFFF2F2F2.toInt(), 0xFF000000.toInt())
        set(value) { if (value != field) { field = value; iconCache.clear() } }

    fun icon(packageName: String, className: String): Bitmap? {
        val key = "$packageName/$className"
        iconCache[key]?.let { return it }
        val cn = ComponentName(packageName, className)
        return runCatching {
            val original = context.packageManager.getActivityIcon(cn)
            val pack = pack
            if (pack != null) {
                pack.icon(cn, SIZE) ?: pack.themed(original, SIZE, packageName) ?: original.toBitmap(SIZE, SIZE)
            } else {
                IconArt.draw(original, IconLook.of(iconStyle) ?: IconLook.ORIGINAL, iconShape, iconColors, SIZE)
            }
        }.getOrNull()?.also { iconCache[key] = it }
    }

    /** One app's icon drawn in a given look and shape, for previews. Not cached. */
    fun preview(key: String, style: String, shape: IconShape): Bitmap? {
        val (pkg, cls) = key.split("/", limit = 2).takeIf { it.size == 2 } ?: return null
        return runCatching {
            val original = context.packageManager.getActivityIcon(ComponentName(pkg, cls))
            IconArt.draw(original, IconLook.of(style) ?: IconLook.ORIGINAL, shape, iconColors, SIZE)
        }.getOrNull()
    }

    fun clearIconCache() = iconCache.clear()

    companion object {
        const val STYLE_ORIGINAL = "original"
        const val STYLE_MONO = "mono"
        private const val SIZE = 144
    }

    fun launch(packageName: String, className: String) {
        runCatching {
            launcherApps.startMainActivity(
                ComponentName(packageName, className), Process.myUserHandle(), null, null,
            )
        }.onFailure {
            context.packageManager.getLaunchIntentForPackage(packageName)?.let {
                context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
    }

    fun launchKey(key: String) {
        val (pkg, cls) = key.split("/", limit = 2).let { it[0] to it.getOrElse(1) { "" } }
        launch(pkg, cls)
    }

    fun openAppInfo(packageName: String) {
        context.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    fun uninstall(packageName: String) {
        context.startActivity(
            Intent(Intent.ACTION_DELETE, Uri.parse("package:$packageName"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    /** A weather app on this phone: the phone maker's own first, then anything with "weather" in its name. */
    fun findWeatherApp(all: List<AppEntry>): AppEntry? {
        val known = listOf(
            "com.miui.weather2", // Xiaomi / Redmi / POCO
            "com.sec.android.daemonapp", // Samsung
            "com.coloros.weather2", "com.oplus.weather2", // Oppo / OnePlus / Realme
            "net.oneplus.weather",
            "com.huawei.android.totemweather", "com.hihonor.android.totemweather",
            "com.vivo.weather",
            "com.google.android.apps.weather",
            "org.breezyweather", "com.accuweather.android", "com.weather.Weather",
        )
        val byPackage = all.groupBy { it.packageName }
        known.firstNotNullOfOrNull { byPackage[it]?.firstOrNull() }?.let { return it }
        val words = listOf("weather", "météo", "meteo", "wetter", "clima", "طقس")
        return all.firstOrNull { app -> words.any { app.label.lowercase().contains(it) } }
    }

    /** The phone's default apps for a starting set of 8 favourites. */
    fun defaultFavorites(all: List<AppEntry>): List<AppEntry> {
        val pm = context.packageManager
        val intents = listOf(
            Intent(Intent.ACTION_DIAL),
            Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MESSAGING),
            Intent(MediaStore.ACTION_IMAGE_CAPTURE),
            Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MAPS),
            Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MUSIC),
            Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_BROWSER),
            Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_EMAIL),
            Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_GALLERY),
        )
        val packages = LinkedHashSet<String>()
        for (intent in intents) {
            val pkg = pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
                ?.activityInfo?.packageName ?: continue
            if (pkg != "android") packages += pkg // "android" means "no default, ask"
        }
        val byPackage = all.groupBy { it.packageName }
        val picked = packages.mapNotNull { byPackage[it]?.firstOrNull() }.toMutableList()
        // Fill up to 8 with other apps if some defaults are missing.
        for (app in all) {
            if (picked.size >= 8) break
            if (app !in picked) picked += app
        }
        return picked.take(8)
    }
}
