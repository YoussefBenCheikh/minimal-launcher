package dev.minimal.launcher.data

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Process
import java.time.LocalDate
import java.time.ZoneId

data class ScreenTimeToday(val totalMs: Long, val topLabel: String?, val topMs: Long)

/** Today's screen time from Android's own usage records. Needs "Usage access". */
class ScreenTime(private val context: Context) {

    fun hasAccess(): Boolean {
        val ops = context.getSystemService(AppOpsManager::class.java)
        @Suppress("DEPRECATION")
        val mode = ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        return mode == AppOpsManager.MODE_ALLOWED
    }

    /** Time each app was on screen since midnight, launchers left out. */
    fun today(): ScreenTimeToday? {
        if (!hasAccess()) return null
        val usm = context.getSystemService(UsageStatsManager::class.java)
        val now = System.currentTimeMillis()
        val start = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val events = usm.queryEvents(start, now) ?: return null

        val ignored = launcherPackages() + setOf(context.packageName, "com.android.systemui")
        val openActivities = HashMap<String, MutableSet<String>>() // package -> activities on screen
        val since = HashMap<String, Long>() // package -> when it came on screen
        val total = HashMap<String, Long>()
        val e = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            val pkg = e.packageName ?: continue
            if (pkg in ignored) continue
            val cls = e.className ?: ""
            @Suppress("DEPRECATION")
            when (e.eventType) {
                UsageEvents.Event.MOVE_TO_FOREGROUND -> { // = ACTIVITY_RESUMED
                    val set = openActivities.getOrPut(pkg) { HashSet() }
                    if (set.isEmpty()) since[pkg] = e.timeStamp
                    set += cls
                }
                UsageEvents.Event.MOVE_TO_BACKGROUND -> { // = ACTIVITY_PAUSED
                    val set = openActivities[pkg] ?: continue
                    set -= cls
                    if (set.isEmpty()) {
                        since.remove(pkg)?.let { total[pkg] = (total[pkg] ?: 0) + (e.timeStamp - it) }
                    }
                }
            }
        }
        // Whatever is still on screen counts until now (only the most recent one, realistically).
        since.maxByOrNull { it.value }?.let { (pkg, t) -> total[pkg] = (total[pkg] ?: 0) + (now - t) }

        val top = total.maxByOrNull { it.value }
        val label = top?.let { (pkg, _) ->
            runCatching {
                val pm = context.packageManager
                pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
            }.getOrDefault(pkg)
        }
        return ScreenTimeToday(total.values.sum(), label, top?.value ?: 0)
    }

    private fun launcherPackages(): Set<String> =
        context.packageManager.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_ALL,
        ).map { it.activityInfo.packageName }.toSet()

    companion object {
        fun format(ms: Long): String {
            val m = ms / 60_000
            return if (m < 60) "${m}m" else "${m / 60}h ${"%02d".format(m % 60)}m"
        }
    }
}
