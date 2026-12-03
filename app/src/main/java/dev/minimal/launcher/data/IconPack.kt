package dev.minimal.launcher.data

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.drawable.Drawable
import androidx.core.graphics.drawable.toBitmap
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory

data class IconPackInfo(val packageName: String, val label: String)

/**
 * Reads a standard Android icon pack (the format Nova, Lawnchair and most Play Store packs use):
 * an appfilter.xml that maps each app to a drawable, plus optional back/mask/top layers and a scale
 * for apps the pack doesn't cover.
 */
class IconPack(context: Context, val packageName: String) {
    private val res: Resources = context.packageManager.getResourcesForApplication(packageName)
    private val map = HashMap<String, String>() // "pkg/cls" -> drawable name
    private val byPackage = HashMap<String, String>() // "pkg" -> drawable name (fallback)
    private var backs = emptyList<String>()
    private var mask: String? = null
    private var upon: String? = null
    private var scale = 1f

    init {
        runCatching { parse() }
    }

    /** The pack's icon for this app, or null if it doesn't cover it. */
    fun icon(cn: ComponentName, size: Int): Bitmap? {
        val name = map[cn.flattenToString()] ?: map[cn.flattenToShortString()] ?: byPackage[cn.packageName]
        return name?.let { drawable(it) }?.toBitmap(size, size)
    }

    /** Fits an uncovered app's own icon into the pack's style (its back plate, mask and scale). */
    fun themed(original: Drawable, size: Int, seed: String): Bitmap? {
        if (backs.isEmpty() && mask == null && upon == null) return null
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val back = backs.takeIf { it.isNotEmpty() }?.let { drawable(it[Math.floorMod(seed.hashCode(), it.size)]) }
        back?.let { it.setBounds(0, 0, size, size); it.draw(canvas) }

        val inner = (size * scale).toInt().coerceAtLeast(1)
        val layer = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val lc = Canvas(layer)
        val off = (size - inner) / 2
        original.setBounds(off, off, off + inner, off + inner)
        original.draw(lc)
        mask?.let { drawable(it) }?.let { m ->
            val maskBmp = m.toBitmap(size, size)
            lc.drawBitmap(maskBmp, 0f, 0f, Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT) })
        }
        canvas.drawBitmap(layer, 0f, 0f, null)
        upon?.let { drawable(it) }?.let { it.setBounds(0, 0, size, size); it.draw(canvas) }
        return out
    }

    @SuppressLint("DiscouragedApi")
    private fun drawable(name: String): Drawable? = runCatching {
        val id = res.getIdentifier(name, "drawable", packageName).takeIf { it != 0 }
            ?: res.getIdentifier(name, "mipmap", packageName).takeIf { it != 0 }
            ?: return null
        @Suppress("DEPRECATION")
        res.getDrawableForDensity(id, android.util.DisplayMetrics.DENSITY_XXXHIGH, null)
    }.getOrNull()

    @SuppressLint("DiscouragedApi")
    private fun parse() {
        val xmlId = res.getIdentifier("appfilter", "xml", packageName)
        val parser: XmlPullParser = if (xmlId != 0) {
            res.getXml(xmlId)
        } else {
            XmlPullParserFactory.newInstance().newPullParser().apply {
                setInput(res.assets.open("appfilter.xml"), "UTF-8")
            }
        }
        while (parser.next() != XmlPullParser.END_DOCUMENT) {
            if (parser.eventType != XmlPullParser.START_TAG) continue
            fun attr(n: String) = parser.getAttributeValue(null, n)
            when (parser.name) {
                "item" -> {
                    val comp = attr("component") ?: continue
                    val draw = attr("drawable") ?: continue
                    val key = comp.removePrefix("ComponentInfo{").removeSuffix("}")
                    if (!key.contains('/')) continue
                    map[key] = draw
                    byPackage.putIfAbsent(key.substringBefore('/'), draw)
                }
                "iconback" -> backs = (0 until parser.attributeCount).map { parser.getAttributeValue(it) }
                "iconmask" -> mask = attr("img1")
                "iconupon" -> upon = attr("img1")
                "scale" -> scale = attr("factor")?.toFloatOrNull() ?: 1f
            }
        }
    }

    companion object {
        /** Installed icon packs: apps that announce themselves the way Nova/ADW/GO launchers expect. */
        fun installed(context: Context): List<IconPackInfo> {
            val pm = context.packageManager
            return listOf("org.adw.launcher.THEMES", "com.novalauncher.THEME", "com.gau.go.launcherex.theme")
                .flatMap { pm.queryIntentActivities(Intent(it), PackageManager.GET_META_DATA) }
                .map { it.activityInfo.packageName }
                .distinct()
                .map { pkg ->
                    IconPackInfo(
                        pkg,
                        runCatching { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg),
                    )
                }
                .sortedBy { it.label.lowercase() }
        }
    }
}
