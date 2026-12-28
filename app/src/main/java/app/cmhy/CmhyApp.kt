package app.cmhy

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import app.cmhy.core.SiteRules

class CmhyApp : Application() {
    lateinit var store: Store
        private set
    lateinit var prefs: Prefs
        private set

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        store = Store(this, prefs)
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel("updates", "App updates", NotificationManager.IMPORTANCE_DEFAULT))
        UpdateWorker.schedule(this, prefs.autoUpdate)
    }
}

class Prefs(context: Context) {
    private val p = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    var autoUpdate: Boolean
        get() = p.getBoolean("auto", true)
        set(v) = p.edit().putBoolean("auto", v).apply()
    /** Only needed while the GitHub repository is private. */
    var updateKey: String?
        get() = p.getString("key", null)
        set(v) = p.edit().putString("key", v?.ifBlank { null }).apply()
    /** What the build being installed brings, to show once it is in place. */
    var installingNotes: String?
        get() = p.getString("notes", null)
        set(v) = p.edit().putString("notes", v).apply()
    var offeredBuild: Int
        get() = p.getInt("offered", 0)
        set(v) = p.edit().putInt("offered", v).apply()
    /** When FMHY's pages were last checked. */
    var checked: Long
        get() = p.getLong("checked", 0)
        set(v) = p.edit().putLong("checked", v).apply()

    // The browser
    var ownBrowser: Boolean
        get() = p.getBoolean("ownBrowser", true)
        set(v) = p.edit().putBoolean("ownBrowser", v).apply()
    /** What the user has allowed on which sites. */
    var rules: SiteRules
        get() = SiteRules(set("adsOff"), set("jumpsOn"), set("allowed"))
        set(v) = p.edit().putStringSet("adsOff", v.adsOff).putStringSet("jumpsOn", v.jumpsOn).putStringSet("allowed", v.allowed).apply()

    private fun set(name: String): Set<String> = p.getStringSet(name, null)?.toSet().orEmpty()

    // The second list. Everything about it stays on the phone.
    var hiddenOn: Boolean
        get() = p.getBoolean("hidden", false)
        set(v) = p.edit().putBoolean("hidden", v).apply()
    var pasteLink: String
        get() = p.getString("pasteLink", null).orEmpty()
        set(v) = p.edit().putString("pasteLink", v).apply()
    var pastePassword: String
        get() = p.getString("pastePassword", null).orEmpty()
        set(v) = p.edit().putString("pastePassword", v).apply()
    var pasteChecked: Long
        get() = p.getLong("pasteChecked", 0)
        set(v) = p.edit().putLong("pasteChecked", v).apply()
}

val Context.cmhy: CmhyApp get() = applicationContext as CmhyApp
