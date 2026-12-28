package app.cmhy

import android.Manifest
import android.app.ActivityManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.cmhy.core.GitHubReleases
import app.cmhy.core.NoAccessException
import app.cmhy.core.Release
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data object NeedsKey : UpdateState
    data class Available(val release: Release) : UpdateState
    data class Downloading(val release: Release, val progress: Float) : UpdateState
    data class Installing(val release: Release) : UpdateState
    data class Failed(val message: String, val release: Release?) : UpdateState
}

/**
 * Finds new builds in the GitHub repository and installs them. Android only accepts an update that is signed with the
 * same key as the installed app, so nobody else's file can get in this way.
 */
object Updater {
    val state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    private val lock = Mutex()
    private var lastCheck = 0L

    private fun github(context: Context) = GitHubReleases(BuildConfig.UPDATE_REPO) { context.cmhy.prefs.updateKey }

    /** Returns the newer build, if there is one. Automatic checks run at most once an hour. */
    suspend fun check(context: Context, manual: Boolean): Release? = lock.withLock {
        val now = System.currentTimeMillis()
        if (!manual && now - lastCheck < 3600_000L) return (state.value as? UpdateState.Available)?.release
        if (state.value is UpdateState.Installing && !manual) return null
        state.value = UpdateState.Checking
        try {
            val latest = withContext(Dispatchers.IO) { github(context).latest() }
            lastCheck = now
            val newer = latest?.takeIf { it.build > BuildConfig.VERSION_CODE }
            state.value = if (newer != null) UpdateState.Available(newer) else UpdateState.UpToDate
            newer
        } catch (e: NoAccessException) {
            state.value = UpdateState.NeedsKey
            null
        } catch (e: IOException) {
            state.value = UpdateState.Failed(if (e.javaClass == IOException::class.java) e.message.orEmpty() else "Can't reach GitHub. Check your connection.", null)
            null
        }
    }

    /** Downloads and installs. Android closes the app when the new version goes in. */
    suspend fun install(context: Context, release: Release) = lock.withLock {
        val app = context.applicationContext
        try {
            state.value = UpdateState.Downloading(release, 0f)
            withContext(Dispatchers.IO) {
                val apk = File(app.cacheDir, "update.apk")
                github(app).download(release, apk) { state.value = UpdateState.Downloading(release, it) }
                state.value = UpdateState.Installing(release)
                app.cmhy.prefs.installingNotes = release.notes.lineSequence().firstOrNull()
                commit(app, apk)
                apk.delete()
            }
        } catch (e: NoAccessException) {
            state.value = UpdateState.NeedsKey
        } catch (e: IOException) {
            state.value = UpdateState.Failed(e.message ?: "The update couldn't be installed", release)
        }
    }

    private fun commit(context: Context, apk: File) {
        val installer = context.packageManager.packageInstaller
        installer.mySessions.forEach { runCatching { installer.abandonSession(it.sessionId) } }
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(context.packageName)
        // Android 12 and later install without asking once CMHY has updated itself the first time.
        if (Build.VERSION.SDK_INT >= 31) params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            session.openWrite("CMHY.apk", 0, apk.length()).use { out ->
                apk.inputStream().use { it.copyTo(out) }
                session.fsync(out)
            }
            // Mutable because Android fills in the result.
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            val result = PendingIntent.getBroadcast(context, id, Intent(context, UpdateReceiver::class.java), flags)
            session.commit(result.intentSender)
        }
    }

    fun inForeground(): Boolean {
        val info = ActivityManager.RunningAppProcessInfo()
        ActivityManager.getMyMemoryState(info)
        return info.importance == ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
    }

    fun notify(context: Context, title: String, text: String, open: Intent) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val tap = PendingIntent.getActivity(context, 7, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(context, "updates")
            .setSmallIcon(R.drawable.ic_stat).setContentTitle(title).setContentText(text)
            .setContentIntent(tap).setAutoCancel(true).build()
        context.getSystemService(NotificationManager::class.java).notify(7, n)
    }
}

/** Gets the installer's answer, and a message from Android after the new version is in place. */
class UpdateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val main = Intent(context, MainActivity::class.java)
        if (intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            val notes = context.cmhy.prefs.installingNotes.orEmpty()
            context.cmhy.prefs.installingNotes = null
            Updater.notify(context, "CMHY updated to build ${BuildConfig.VERSION_CODE}", notes.ifBlank { "Tap to open" }, main)
            return
        }
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val ask = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java) ?: return
                ask.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                // Android blocks windows from the background, so ask with a notification there.
                if (Updater.inForeground()) context.startActivity(ask)
                else Updater.notify(context, "CMHY update ready", "Tap to install it", ask)
            }
            PackageInstaller.STATUS_SUCCESS -> Unit
            PackageInstaller.STATUS_FAILURE_ABORTED -> Updater.state.value = UpdateState.Failed("The update was cancelled", null)
            else -> Updater.state.value = UpdateState.Failed(
                "Android didn't install the update: " + (intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "unknown reason"), null,
            )
        }
    }
}

/** On Wi-Fi, looks for a new build a few times a day and installs it while CMHY isn't being used. */
class UpdateWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val prefs = applicationContext.cmhy.prefs
        if (!prefs.autoUpdate) return Result.success()
        val release = Updater.check(applicationContext, manual = true) ?: return Result.success()
        // Installing closes the app, so never do it while something is on screen.
        if (Updater.inForeground()) return Result.success()
        if (prefs.offeredBuild == release.build) return Result.success() // Already asked once about this one.
        prefs.offeredBuild = release.build
        Updater.install(applicationContext, release)
        if (Updater.state.value is UpdateState.Failed) prefs.offeredBuild = 0
        return Result.success()
    }

    companion object {
        fun schedule(context: Context, on: Boolean) {
            val wm = WorkManager.getInstance(context)
            if (!on) {
                wm.cancelUniqueWork("updates")
                return
            }
            val request = PeriodicWorkRequestBuilder<UpdateWorker>(4, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED).build())
                .build()
            wm.enqueueUniquePeriodicWork("updates", ExistingPeriodicWorkPolicy.UPDATE, request)
        }
    }
}
