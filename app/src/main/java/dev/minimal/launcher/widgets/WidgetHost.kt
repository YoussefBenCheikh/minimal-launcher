package dev.minimal.launcher.widgets

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.ViewGroup
import kotlin.math.hypot

/**
 * Hosts other apps' widgets (Spotify, Calendar, Weather, ...).
 * Views are cached so moving a widget on the grid doesn't rebuild it.
 */
class WidgetHost(private val context: Context) {
    val manager: AppWidgetManager = AppWidgetManager.getInstance(context)
    private val host = LongPressAppWidgetHost(context, HOST_ID)
    private val views = HashMap<Int, AppWidgetHostView>()

    /** Called when a widget is long-pressed, so the launcher can enter edit mode. */
    var onLongPress: () -> Unit
        get() = host.onLongPress
        set(value) { host.onLongPress = value }

    fun startListening() = runCatching { host.startListening() }
    fun stopListening() = runCatching { host.stopListening() }

    fun allocateId(): Int = host.allocateAppWidgetId()
    fun deleteId(id: Int) {
        host.deleteAppWidgetId(id)
        views.remove(id)
    }

    fun info(id: Int): AppWidgetProviderInfo? = manager.getAppWidgetInfo(id)

    /** Opens the widget's own setup screen; the result comes back to onActivityResult. */
    fun startConfigure(activity: android.app.Activity, id: Int, requestCode: Int) =
        host.startAppWidgetConfigureActivityForResult(activity, id, 0, requestCode, null)

    fun providers(): List<AppWidgetProviderInfo> = manager.installedProviders

    /** The widget's view, detached from any old parent so it can be placed again. */
    fun view(id: Int): AppWidgetHostView? {
        views[id]?.let { v ->
            (v.parent as? ViewGroup)?.removeView(v)
            return v
        }
        val info = info(id) ?: return null
        return host.createView(context.applicationContext, id, info).also { views[id] = it }
    }

    /** Tell the widget how big it is now, in dp, so it can pick a layout. */
    fun updateSize(id: Int, widthDp: Int, heightDp: Int) {
        val options = Bundle().apply {
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, widthDp)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, widthDp)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, heightDp)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, heightDp)
        }
        runCatching { manager.updateAppWidgetOptions(id, options) }
    }

    companion object {
        const val HOST_ID = 1024
    }
}

private class LongPressAppWidgetHost(context: Context, id: Int) : AppWidgetHost(context, id) {
    var onLongPress: () -> Unit = {}

    override fun onCreateView(
        context: Context,
        appWidgetId: Int,
        appWidget: AppWidgetProviderInfo?,
    ): AppWidgetHostView = LongPressHostView(context) { onLongPress() }
}

/** A widget view that reports a long-press instead of letting the widget eat it. */
private class LongPressHostView(context: Context, private val onLong: () -> Unit) :
    AppWidgetHostView(context) {
    private val handler = Handler(Looper.getMainLooper())
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var fired = false

    private val longPress = Runnable {
        fired = true
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        onLong()
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                fired = false
                downX = ev.x
                downY = ev.y
                handler.postDelayed(longPress, ViewConfiguration.getLongPressTimeout().toLong())
            }
            MotionEvent.ACTION_MOVE ->
                if (hypot(ev.x - downX, ev.y - downY) > slop) handler.removeCallbacks(longPress)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> handler.removeCallbacks(longPress)
        }
        return fired
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_UP || ev.actionMasked == MotionEvent.ACTION_CANCEL) {
            handler.removeCallbacks(longPress)
        }
        return fired || super.onTouchEvent(ev)
    }
}
