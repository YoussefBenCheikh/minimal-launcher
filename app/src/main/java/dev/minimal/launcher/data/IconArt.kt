package dev.minimal.launcher.data

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import androidx.core.graphics.drawable.toBitmap
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin

/** Built-in icon looks. Saved by [id]; an icon pack is saved by its package name instead. */
enum class IconLook(val id: String, val label: String, val blurb: String) {
    ORIGINAL("original", "Original", "Each app's own icon"),
    GREYSCALE("greyscale", "Greyscale", "Each app's own icon, without colour"),
    MONO("mono", "Monochrome", "Glyphs in the theme's text colour on tiles"),
    TINTED("tinted", "Tinted", "Glyphs in the theme's accent colour on tiles"),
    FILLED("filled", "Filled", "Dark glyphs on tiles in the accent colour");

    val glyph get() = this == MONO || this == TINTED || this == FILLED

    companion object {
        fun of(id: String) = entries.firstOrNull { it.id == id }
    }
}

/** The outline icons are cut to. [SYSTEM] keeps whatever the phone gives. */
enum class IconShape(val id: String, val label: String) {
    SYSTEM("system", "Phone default"),
    SQUIRCLE("squircle", "Squircle"),
    CIRCLE("circle", "Circle"),
    ROUNDED("rounded", "Rounded square"),
    SQUARE("square", "Square"),
    NONE("none", "No tile");

    companion object {
        fun of(id: String?) = entries.firstOrNull { it.id == id } ?: SYSTEM
    }
}

/** Colours icons are drawn in, from the launcher theme (ARGB ints). */
data class IconColors(val tile: Int, val ink: Int, val accent: Int, val paper: Int)

/** Draws an app's icon in a [IconLook] and [IconShape]. */
object IconArt {
    fun draw(icon: Drawable, look: IconLook, shape: IconShape, colors: IconColors, size: Int): Bitmap =
        if (look.glyph) glyph(icon, look, shape, colors, size)
        else shaped(icon, shape, grey = look == IconLook.GREYSCALE, size = size)

    /** The outline of [shape] filling a [size] square. */
    fun outline(shape: IconShape, size: Int): Path {
        val s = size.toFloat()
        return Path().apply {
            when (shape) {
                IconShape.CIRCLE -> addOval(0f, 0f, s, s, Path.Direction.CW)
                IconShape.ROUNDED -> addRoundRect(0f, 0f, s, s, s * 0.24f, s * 0.24f, Path.Direction.CW)
                IconShape.SQUARE -> addRoundRect(0f, 0f, s, s, s * 0.08f, s * 0.08f, Path.Direction.CW)
                IconShape.SQUIRCLE -> {
                    // A superellipse, |x|^5 + |y|^5 = 1: rounder than a rounded square, flatter than a circle.
                    val n = 5.0
                    val r = s / 2f
                    for (i in 0..120) {
                        val t = 2 * Math.PI * i / 120
                        val c = cos(t)
                        val sn = sin(t)
                        val x = r + r * (sign(c) * abs(c).pow(2 / n)).toFloat()
                        val y = r + r * (sign(sn) * abs(sn).pow(2 / n)).toFloat()
                        if (i == 0) moveTo(x, y) else lineTo(x, y)
                    }
                    close()
                }
                // The tile the monochrome icons always had.
                IconShape.SYSTEM, IconShape.NONE ->
                    addRoundRect(0f, 0f, s, s, s * 0.3f, s * 0.3f, Path.Direction.CW)
            }
        }
    }

    private fun greyFilter() = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) })

    /** The app's own icon, cut to [shape]. */
    private fun shaped(icon: Drawable, shape: IconShape, grey: Boolean, size: Int): Bitmap {
        val d = icon.mutate()
        val adaptive = d as? AdaptiveIconDrawable
        if (shape == IconShape.SYSTEM || shape == IconShape.NONE || adaptive == null) {
            if (grey) d.colorFilter = greyFilter()
            return d.toBitmap(size, size).also { d.colorFilter = null }
        }
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.clipPath(outline(shape, size))
        // Adaptive layers are 1.5x the visible area; draw them so the visible middle fills the shape.
        val pad = size / 4
        for (layer in listOfNotNull(adaptive.background, adaptive.foreground)) {
            layer.setBounds(-pad, -pad, size + pad, size + pad)
            if (grey) layer.colorFilter = greyFilter()
            layer.draw(canvas)
            layer.colorFilter = null
        }
        return out
    }

    /**
     * The app's monochrome glyph (the layer Android uses for themed icons) on a tile.
     * Apps without one get a greyscale version of their icon instead.
     */
    private fun glyph(icon: Drawable, look: IconLook, shape: IconShape, colors: IconColors, size: Int): Bitmap {
        val d = icon.mutate()
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val tileColor = if (look == IconLook.FILLED) colors.accent else colors.tile
        val glyphColor = when (look) {
            IconLook.FILLED -> colors.paper
            IconLook.TINTED -> colors.accent
            else -> colors.ink
        }
        if (shape != IconShape.NONE) {
            canvas.drawPath(outline(shape, size), Paint(Paint.ANTI_ALIAS_FLAG).apply { color = tileColor })
        }
        val mono = if (Build.VERSION.SDK_INT >= 33) (d as? AdaptiveIconDrawable)?.monochrome else null
        if (mono != null) {
            // No tile: let the glyph grow into the space the tile took.
            val pad = if (shape == IconShape.NONE) size / 8 else size / 4
            mono.setBounds(-pad, -pad, size + pad, size + pad)
            mono.setTint(glyphColor)
            mono.draw(canvas)
        } else {
            val inset = (size * 0.2f).toInt()
            d.setBounds(inset, inset, size - inset, size - inset)
            d.colorFilter = greyFilter()
            d.draw(canvas)
            d.colorFilter = null
        }
        return out
    }
}
