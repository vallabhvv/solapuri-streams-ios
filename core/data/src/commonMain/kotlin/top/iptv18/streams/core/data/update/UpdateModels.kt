package top.iptv18.streams.core.data.update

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
