package dev.minimal.launcher.data

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.content.pm.ShortcutInfo
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Process
import android.provider.ContactsContract
import android.provider.MediaStore
import android.provider.Settings
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.DecimalFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** One line in the search results. */
sealed interface SearchResult {
    val title: String
    val subtitle: String?

    data class App(val app: AppEntry) : SearchResult {
        override val title get() = app.label
        override val subtitle: String? get() = null
    }
    data class Shortcut(val info: ShortcutInfo, val appLabel: String) : SearchResult {
        override val title get() = (info.shortLabel ?: info.longLabel ?: "").toString()
        override val subtitle get() = appLabel
    }
    data class Contact(val name: String, val uri: Uri, val hasPhone: Boolean) : SearchResult {
        override val title get() = name
        override val subtitle get() = if (hasPhone) "Contact" else "Contact · no number"
    }
    data class SettingPage(val label: String, val action: String) : SearchResult {
        override val title get() = label
        override val subtitle get() = "Settings"
    }
    data class FileItem(val name: String, val path: String, val mime: String?, val modified: Long) : SearchResult {
        override val title get() = name
        override val subtitle: String
            get() {
                val folder = File(path).parentFile?.name ?: ""
                val date = Instant.ofEpochSecond(modified).atZone(ZoneId.systemDefault())
                    .format(DateTimeFormatter.ofPattern("d MMM yyyy"))
                return "$folder · $date"
            }
    }
    data class Calc(val expression: String, val value: String) : SearchResult {
        override val title get() = "= $value"
        override val subtitle get() = "Tap to copy"
    }
    data class Web(val query: String, val suggestion: Boolean) : SearchResult {
        override val title get() = query
        override val subtitle: String? get() = if (suggestion) null else "Search the web"
    }
    /** "Allow …" rows, shown when a source needs a permission first. */
    data class Permission(val kind: String, override val title: String) : SearchResult {
        override val subtitle get() = "Tap to allow"
    }
}

/** Searches apps, app shortcuts, contacts, settings pages, files and the web. */
class Searcher(private val context: Context) {
    private val launcherApps = context.getSystemService(LauncherApps::class.java)
    private var shortcutCache: List<ShortcutInfo>? = null

    // ---------- apps ----------

    /** Best matches first: starts with the query, then a word starts with it, then contains it. */
    fun apps(query: String, all: List<AppEntry>): List<AppEntry> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return all
        fun score(label: String): Int {
            val l = label.lowercase()
            val initials = l.split(' ', '-', '.').filter { it.isNotEmpty() }.joinToString("") { it.take(1) }
            return when {
                l.startsWith(q) -> 0
                l.split(' ', '-', '.').any { it.startsWith(q) } -> 1
                initials.startsWith(q) && q.length >= 2 -> 2
                l.contains(q) -> 3
                else -> 99
            }
        }
        return all.map { it to score(it.label) }.filter { it.second < 99 }
            .sortedWith(compareBy({ it.second }, { it.first.label.lowercase() })).map { it.first }
    }

    // ---------- app shortcuts (e.g. "WhatsApp → New chat") ----------

    fun loadShortcuts() {
        shortcutCache = runCatching {
            if (!launcherApps.hasShortcutHostPermission()) return@runCatching emptyList()
            val q = LauncherApps.ShortcutQuery().setQueryFlags(
                LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or
                    LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST or
                    LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED,
            )
            launcherApps.getShortcuts(q, Process.myUserHandle()) ?: emptyList()
        }.getOrDefault(emptyList())
    }

    fun shortcuts(query: String, appsByPackage: Map<String, AppEntry>): List<SearchResult.Shortcut> {
        val q = query.trim().lowercase()
        if (q.length < 2) return emptyList()
        return (shortcutCache ?: emptyList())
            .filter { it.isEnabled }
            .mapNotNull { info ->
                val app = appsByPackage[info.`package`] ?: return@mapNotNull null
                val label = (info.shortLabel ?: info.longLabel ?: return@mapNotNull null).toString()
                val l = label.lowercase()
                val a = app.label.lowercase()
                if (l.contains(q) || a.startsWith(q)) SearchResult.Shortcut(info, app.label) else null
            }
            .distinctBy { it.info.`package` + it.title }
            .take(4)
    }

    fun openShortcut(s: SearchResult.Shortcut) {
        runCatching { launcherApps.startShortcut(s.info, null, null) }
            .onFailure { toast("Couldn't open that shortcut") }
    }

    // ---------- contacts ----------

    fun hasContacts() = granted(Manifest.permission.READ_CONTACTS)

    fun contacts(query: String): List<SearchResult.Contact> {
        if (!hasContacts() || query.isBlank()) return emptyList()
        val uri = Uri.withAppendedPath(ContactsContract.Contacts.CONTENT_FILTER_URI, Uri.encode(query.trim()))
        val out = ArrayList<SearchResult.Contact>()
        runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(
                    ContactsContract.Contacts._ID,
                    ContactsContract.Contacts.LOOKUP_KEY,
                    ContactsContract.Contacts.DISPLAY_NAME_PRIMARY,
                    ContactsContract.Contacts.HAS_PHONE_NUMBER,
                ),
                null, null, null,
            )?.use { c ->
                while (c.moveToNext() && out.size < 4) {
                    val name = c.getString(2) ?: continue
                    val lookup = ContactsContract.Contacts.getLookupUri(c.getLong(0), c.getString(1))
                    out += SearchResult.Contact(name, lookup, c.getInt(3) == 1)
                }
            }
        }
        return out
    }

    fun openContact(c: SearchResult.Contact) = start(Intent(Intent.ACTION_VIEW, c.uri))

    // ---------- settings pages ----------

    private val settingPages = listOf(
        Triple("Wi-Fi", Settings.ACTION_WIFI_SETTINGS, "wifi wi-fi internet network"),
        Triple("Bluetooth", Settings.ACTION_BLUETOOTH_SETTINGS, "bluetooth headphones pair"),
        Triple("Mobile network", Settings.ACTION_NETWORK_OPERATOR_SETTINGS, "mobile data sim network 4g 5g"),
        Triple("Hotspot & network", Settings.ACTION_WIRELESS_SETTINGS, "hotspot tethering network"),
        Triple("Airplane mode", Settings.ACTION_AIRPLANE_MODE_SETTINGS, "airplane flight mode"),
        Triple("Battery", Intent.ACTION_POWER_USAGE_SUMMARY, "battery power"),
        Triple("Display & brightness", Settings.ACTION_DISPLAY_SETTINGS, "display brightness screen dark"),
        Triple("Sound", Settings.ACTION_SOUND_SETTINGS, "sound volume ringtone vibrate"),
        Triple("Location", Settings.ACTION_LOCATION_SOURCE_SETTINGS, "location gps"),
        Triple("Apps", Settings.ACTION_APPLICATION_SETTINGS, "apps applications"),
        Triple("Default apps", Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS, "default apps launcher browser"),
        Triple("Storage", Settings.ACTION_INTERNAL_STORAGE_SETTINGS, "storage space memory"),
        Triple("Date & time", Settings.ACTION_DATE_SETTINGS, "date time clock timezone"),
        Triple("Language & keyboard", Settings.ACTION_LOCALE_SETTINGS, "language keyboard"),
        Triple("Security", Settings.ACTION_SECURITY_SETTINGS, "security lock fingerprint password"),
        Triple("NFC", Settings.ACTION_NFC_SETTINGS, "nfc pay contactless"),
        Triple("Accessibility", Settings.ACTION_ACCESSIBILITY_SETTINGS, "accessibility"),
        Triple("Developer options", Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS, "developer usb debugging"),
        Triple("Wallpaper", Intent.ACTION_SET_WALLPAPER, "wallpaper background"),
        Triple("All settings", Settings.ACTION_SETTINGS, "settings"),
    )

    fun settings(query: String): List<SearchResult.SettingPage> {
        val q = query.trim().lowercase()
        if (q.length < 2) return emptyList()
        return settingPages.filter { (label, _, words) ->
            label.lowercase().contains(q) || words.split(' ').any { it.startsWith(q) }
        }.take(3).map { SearchResult.SettingPage(it.first, it.second) }
    }

    fun openSetting(s: SearchResult.SettingPage) = start(Intent(s.action))

    // ---------- files ----------

    fun hasFiles(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && Environment.isExternalStorageManager()

    suspend fun files(query: String): List<SearchResult.FileItem> = withContext(Dispatchers.IO) {
        val q = query.trim()
        if (!hasFiles() || q.length < 2) return@withContext emptyList()
        val out = ArrayList<SearchResult.FileItem>()
        val uri = MediaStore.Files.getContentUri("external")
        val projection = arrayOf(
            MediaStore.Files.FileColumns.DISPLAY_NAME,
            MediaStore.Files.FileColumns.DATA,
            MediaStore.Files.FileColumns.MIME_TYPE,
            MediaStore.Files.FileColumns.DATE_MODIFIED,
        )
        val selection = "${MediaStore.Files.FileColumns.DISPLAY_NAME} LIKE ? AND " +
            "${MediaStore.Files.FileColumns.MIME_TYPE} IS NOT NULL"
        val args = arrayOf("%$q%")
        val sort = "${MediaStore.Files.FileColumns.DATE_MODIFIED} DESC"
        runCatching {
            val cursor = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                context.contentResolver.query(
                    uri, projection,
                    Bundle().apply {
                        putString(android.content.ContentResolver.QUERY_ARG_SQL_SELECTION, selection)
                        putStringArray(android.content.ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, args)
                        putString(android.content.ContentResolver.QUERY_ARG_SQL_SORT_ORDER, sort)
                        putInt(android.content.ContentResolver.QUERY_ARG_LIMIT, 6)
                    },
                    null,
                )
            } else {
                context.contentResolver.query(uri, projection, selection, args, "$sort LIMIT 6")
            }
            cursor?.use { c ->
                while (c.moveToNext()) {
                    val name = c.getString(0) ?: continue
                    val path = c.getString(1) ?: continue
                    out += SearchResult.FileItem(name, path, c.getString(2), c.getLong(3))
                }
            }
        }
        out
    }

    fun openFile(f: SearchResult.FileItem) {
        runCatching {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", File(f.path))
            val intent = Intent(Intent.ACTION_VIEW).setDataAndType(uri, f.mime ?: "*/*")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            start(Intent.createChooser(intent, f.name))
        }.onFailure { toast("Couldn't open ${f.name}") }
    }

    // ---------- calculator ----------

    fun calc(query: String): SearchResult.Calc? {
        val q = query.trim()
        if (q.none { it.isDigit() } || q.none { it in "+-*/x×÷^%" } || q.any { it.isLetter() && it != 'x' }) return null
        val value = runCatching { Calculator(q).evaluate() }.getOrNull() ?: return null
        if (value.isNaN() || value.isInfinite()) return null
        return SearchResult.Calc(q, DecimalFormat("#,##0.##########").format(value))
    }

    fun copy(text: String) {
        context.getSystemService(ClipboardManager::class.java)
            .setPrimaryClip(ClipData.newPlainText("result", text.replace(",", "")))
        toast("Copied $text")
    }

    // ---------- web ----------

    suspend fun suggestions(query: String): List<String> = withContext(Dispatchers.IO) {
        val q = query.trim()
        if (q.length < 2) return@withContext emptyList()
        runCatching {
            val url = URL("https://suggestqueries.google.com/complete/search?client=firefox&q=" + URLEncoder.encode(q, "UTF-8"))
            val conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 3000
                readTimeout = 3000
            }
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            conn.disconnect()
            val arr = JSONArray(body).getJSONArray(1)
            (0 until arr.length()).map { arr.getString(it) }
                .filter { !it.equals(q, ignoreCase = true) }
                .take(4)
        }.getOrDefault(emptyList())
    }

    fun searchWeb(query: String) {
        start(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + Uri.encode(query.trim()))))
    }

    // ---------- helpers ----------

    private fun granted(p: String) = ContextCompat.checkSelfPermission(context, p) == PackageManager.PERMISSION_GRANTED

    private fun start(intent: Intent) {
        try {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: ActivityNotFoundException) {
            toast("No app can open that")
        } catch (e: SecurityException) {
            toast("Not allowed to open that")
        }
    }

    private fun toast(msg: String) = Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
}

/** Small calculator: + - * / ^ %, brackets, decimals. "x", "×" and "÷" work too. */
class Calculator(input: String) {
    private val s = input.replace(" ", "").replace('x', '*').replace('×', '*').replace('÷', '/').replace(',', '.')
    private var i = 0

    fun evaluate(): Double {
        val v = expr()
        require(i == s.length)
        return v
    }

    private fun expr(): Double {
        var v = term()
        while (i < s.length && (s[i] == '+' || s[i] == '-')) {
            val op = s[i++]
            val r = term()
            v = if (op == '+') v + r else v - r
        }
        return v
    }

    private fun term(): Double {
        var v = power()
        while (i < s.length && (s[i] == '*' || s[i] == '/')) {
            val op = s[i++]
            val r = power()
            v = if (op == '*') v * r else v / r
        }
        return v
    }

    private fun power(): Double {
        val base = unary()
        if (i < s.length && s[i] == '^') {
            i++
            return Math.pow(base, power())
        }
        return base
    }

    private fun unary(): Double {
        if (i < s.length && s[i] == '-') { i++; return -unary() }
        if (i < s.length && s[i] == '+') { i++; return unary() }
        var v = atom()
        if (i < s.length && s[i] == '%') { i++; v /= 100 }
        return v
    }

    private fun atom(): Double {
        if (i < s.length && s[i] == '(') {
            i++
            val v = expr()
            require(i < s.length && s[i] == ')')
            i++
            return v
        }
        val start = i
        while (i < s.length && (s[i].isDigit() || s[i] == '.')) i++
        require(i > start)
        return s.substring(start, i).toDouble()
    }
}
