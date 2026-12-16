package top.iptv18.streams.core.data.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.intOrNull
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.security.MessageDigest

/** How this app build gets updates. */
data class UpdateConfig(
    /** "mobile" or "tv": which entry of the update manifest applies. */
    val variant: String,
    val versionCode: Long,
    val versionName: String,
    /** True for builds distributed directly (outside Google Play); Play builds are updated by Play. */
    val enabled: Boolean,
    /** HTTPS address of the update manifest (update.json). */
    val manifestUrl: String,
)

/** A newer version published in the update manifest. */
data class AppRelease(
    val versionCode: Long,
    val versionName: String,
    val apkUrl: String,
    val sha256: String,
    val sizeBytes: Long?,
    val notes: String?,
    val minSdk: Int?,
)

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data class UpToDate(val checkedAtMs: Long) : UpdateState
    data class Available(val release: AppRelease) : UpdateState
    /** [progress] 0..1, or null when the size is unknown. */
    data class Downloading(val release: AppRelease, val progress: Float?) : UpdateState
    /** Waiting for the user to allow installs from this app ("Install unknown apps"). */
    data class NeedsPermission(val release: AppRelease) : UpdateState
    data class Installing(val release: AppRelease) : UpdateState
    data class Failed(val message: String, val release: AppRelease? = null) : UpdateState
}

/**
 * In-app updates for directly distributed builds.
 *
 * The app reads a small JSON manifest from the brand's website, compares the version code, downloads the APK,
 * checks its size and SHA-256 against the manifest and installs it with Android's PackageInstaller. Android itself
 * only accepts the update if it is signed with the same key as the installed app, so a tampered file cannot be
 * installed. The user confirms the install in the system dialog; data and settings are kept.
 *
 * Manifest format (one entry per app):
 * ```
 * { "mobile": { "versionCode": 5, "versionName": "0.5.0", "url": "https://…/app-mobile-0.5.0.apk",
 *               "sha256": "…", "size": 21800000, "notes": "What's new…", "minSdk": 24 },
 *   "tv":     { … } }
 * ```
 */
class AppUpdater(
    private val context: Context,
    private val http: OkHttpClient,
    private val scope: CoroutineScope,
    val config: UpdateConfig,
) {
    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()
    private var job: Job? = null
    private val prefs = context.getSharedPreferences("app_update", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /** Checks at most every [CHECK_INTERVAL_MS] (app start, home screen); [checkNow] ignores the interval. */
    fun checkIfDue() {
        if (!config.enabled) return
        // An update already offered or in progress stays as it is; after "up to date" or a failed check, look again
        // once the interval has passed (TV apps often stay open for days).
        val s = _state.value
        if (s !is UpdateState.Idle && s !is UpdateState.UpToDate && !(s is UpdateState.Failed && s.release == null)) return
        val last = prefs.getLong(KEY_LAST_CHECK, 0)
        if (System.currentTimeMillis() - last < CHECK_INTERVAL_MS) {
            // Checked recently: restore a known pending update without a network call.
            if (s is UpdateState.Idle) cachedRelease()?.takeIf { it.versionCode > config.versionCode }?.let { _state.value = UpdateState.Available(it) }
            return
        }
        checkNow()
    }

    fun checkNow() {
        if (!config.enabled) return
        if (job?.isActive == true) return
        job = scope.launch {
            _state.value = UpdateState.Checking
            _state.value = try {
                val release = fetchRelease()
                prefs.edit().putLong(KEY_LAST_CHECK, System.currentTimeMillis()).apply()
                if (release != null && release.versionCode > config.versionCode && (release.minSdk ?: 0) <= Build.VERSION.SDK_INT) {
                    cache(release)
                    UpdateState.Available(release)
                } else {
                    UpdateState.UpToDate(System.currentTimeMillis())
                }
            } catch (e: Exception) {
                UpdateState.Failed(e.message ?: "Could not check for updates.")
            }
        }
    }

    /** Downloads, verifies and installs [release]. Asks for the install permission first when needed. */
    fun install(release: AppRelease) {
        if (job?.isActive == true) return
        if (!canInstall()) {
            _state.value = UpdateState.NeedsPermission(release)
            return
        }
        job = scope.launch {
            try {
                val apk = download(release)
                _state.value = UpdateState.Installing(release)
                startInstall(apk)
            } catch (e: Exception) {
                _state.value = UpdateState.Failed(e.message ?: "The update could not be installed.", release)
            }
        }
    }

    /** True when Android lets this app install packages (always below Android 8; per-app setting from 8 on). */
    fun canInstall(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()

    /** Opens Android's "Install unknown apps" page for this app (the user switches it on). */
    fun permissionSettingsIntent(): Intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** Called by the install receiver with the final result. */
    internal fun onInstallResult(status: Int, message: String?) {
        val release = (_state.value as? UpdateState.Installing)?.release
        _state.value = when (status) {
            PackageInstaller.STATUS_SUCCESS -> UpdateState.UpToDate(System.currentTimeMillis())
            PackageInstaller.STATUS_FAILURE_ABORTED -> release?.let { UpdateState.Available(it) } ?: UpdateState.Idle // user cancelled
            PackageInstaller.STATUS_FAILURE_CONFLICT, PackageInstaller.STATUS_FAILURE_INCOMPATIBLE ->
                UpdateState.Failed("This update is signed differently from the installed app, so Android refused it.", release)
            PackageInstaller.STATUS_FAILURE_STORAGE -> UpdateState.Failed("Not enough storage space to install the update.", release)
            else -> UpdateState.Failed(message ?: "The update could not be installed.", release)
        }
    }

    // ---- network ----

    private suspend fun fetchRelease(): AppRelease? = withContext(Dispatchers.IO) {
        val url = checkUrl(config.manifestUrl)
        http.newCall(Request.Builder().url(url).header("Cache-Control", "no-cache").build()).execute().use { r ->
            if (!r.isSuccessful) throw IllegalStateException("The update server answered ${r.code}.")
            val root = json.parseToJsonElement(r.body.string()) as? JsonObject ?: throw IllegalStateException("The update information is not valid.")
            val entry = root[config.variant]?.jsonObject ?: return@withContext null
            AppRelease(
                versionCode = entry["versionCode"]?.jsonPrimitive?.longOrNull ?: return@withContext null,
                versionName = entry["versionName"]?.jsonPrimitive?.content ?: "?",
                apkUrl = entry["url"]?.jsonPrimitive?.content ?: return@withContext null,
                sha256 = entry["sha256"]?.jsonPrimitive?.content?.lowercase() ?: return@withContext null,
                sizeBytes = entry["size"]?.jsonPrimitive?.longOrNull,
                notes = entry["notes"]?.jsonPrimitive?.content,
                minSdk = entry["minSdk"]?.jsonPrimitive?.intOrNull,
            )
        }
    }

    private suspend fun download(release: AppRelease): File = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() } // keep only the update being downloaded
        val file = File(dir, "update-${release.versionCode}.apk")
        val digest = MessageDigest.getInstance("SHA-256")
        _state.value = UpdateState.Downloading(release, 0f)
        http.newCall(Request.Builder().url(checkUrl(release.apkUrl)).build()).execute().use { r ->
            if (!r.isSuccessful) throw IllegalStateException("The update download failed (${r.code}).")
            val total = release.sizeBytes ?: r.body.contentLength().takeIf { it > 0 }
            var done = 0L
            var lastShown = 0f
            r.body.byteStream().use { input ->
                file.outputStream().use { out ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        out.write(buffer, 0, n)
                        digest.update(buffer, 0, n)
                        done += n
                        val progress = total?.let { (done.toFloat() / it).coerceIn(0f, 1f) }
                        if (progress == null || progress - lastShown >= 0.01f) {
                            lastShown = progress ?: 0f
                            _state.value = UpdateState.Downloading(release, progress)
                        }
                    }
                }
            }
            if (release.sizeBytes != null && done != release.sizeBytes) {
                file.delete()
                throw IllegalStateException("The downloaded update is incomplete. Try again.")
            }
        }
        val hash = digest.digest().joinToString("") { "%02x".format(it) }
        if (hash != release.sha256) {
            file.delete()
            throw IllegalStateException("The downloaded update failed its integrity check and was deleted.")
        }
        file
    }

    /** HTTPS only (plain HTTP is accepted for the local test server on 127.0.0.1). */
    private fun checkUrl(url: String): okhttp3.HttpUrl {
        val parsed = url.toHttpUrlOrNull() ?: throw IllegalStateException("The update address is not valid.")
        if (parsed.scheme != "https" && parsed.host != "127.0.0.1") throw IllegalStateException("Updates are only downloaded over HTTPS.")
        return parsed
    }

    // ---- install ----

    private fun startInstall(apk: File) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val sessionId = installer.createSession(params)
        installer.openSession(sessionId).use { session ->
            apk.inputStream().use { input ->
                session.openWrite("base.apk", 0, apk.length()).use { out ->
                    input.copyTo(out)
                    session.fsync(out)
                }
            }
            val intent = Intent(context, InstallResultReceiver::class.java)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0)
            val pending = PendingIntent.getBroadcast(context, sessionId, intent, flags)
            session.commit(pending.intentSender)
        }
    }

    private fun cache(release: AppRelease) {
        prefs.edit()
            .putLong("code", release.versionCode).putString("name", release.versionName).putString("url", release.apkUrl)
            .putString("sha", release.sha256).putLong("size", release.sizeBytes ?: -1).putString("notes", release.notes)
            .putInt("minSdk", release.minSdk ?: 0)
            .apply()
    }

    private fun cachedRelease(): AppRelease? {
        val code = prefs.getLong("code", -1).takeIf { it > 0 } ?: return null
        return AppRelease(
            versionCode = code,
            versionName = prefs.getString("name", null) ?: return null,
            apkUrl = prefs.getString("url", null) ?: return null,
            sha256 = prefs.getString("sha", null) ?: return null,
            sizeBytes = prefs.getLong("size", -1).takeIf { it > 0 },
            notes = prefs.getString("notes", null),
            minSdk = prefs.getInt("minSdk", 0),
        )
    }

    companion object {
        private const val KEY_LAST_CHECK = "lastCheck"
        private const val CHECK_INTERVAL_MS = 30 * 60_000L
    }
}

/** Receives the PackageInstaller result: shows the system confirmation when needed, then reports the outcome. */
class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            @Suppress("DEPRECATION")
            val confirm = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java) else intent.getParcelableExtra(Intent.EXTRA_INTENT)
            confirm?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)?.let { runCatching { context.startActivity(it) } }
            return
        }
        val graph = (context.applicationContext as? top.iptv18.streams.core.data.AppGraphOwner)?.graph ?: return
        graph.updater.onInstallResult(status, intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE))
    }
}
