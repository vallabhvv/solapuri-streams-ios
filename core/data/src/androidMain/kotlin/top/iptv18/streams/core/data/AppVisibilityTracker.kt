package top.iptv18.streams.core.data

import android.app.Activity
import android.app.Application
import android.os.Bundle

/**
 * Tells [ParentalRepository] when the whole app moves to the background (no started activity) and back,
 * so an unlock session does not outlive a long absence. Rotation does not count: a configuration change
 * starts the new activity before the old one stops.
 */
internal class AppVisibilityTracker(
    private val parental: ParentalRepository,
    private val visible: kotlinx.coroutines.flow.MutableStateFlow<Boolean>,
) : Application.ActivityLifecycleCallbacks {
    private var started = 0

    override fun onActivityStarted(activity: Activity) {
        if (started++ == 0) parental.onAppForeground()
        visible.value = true
    }

    override fun onActivityStopped(activity: Activity) {
        if (--started == 0 && !activity.isChangingConfigurations) {
            parental.onAppBackground()
            visible.value = false
        }
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
    override fun onActivityResumed(activity: Activity) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit
}
