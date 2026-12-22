package cn.campora.app

import android.app.UiModeManager
import android.os.Build
import android.view.ViewTreeObserver
import android.graphics.drawable.ColorDrawable
import androidx.core.view.ViewCompat
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.viewModels
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.*
import androidx.compose.runtime.*
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cn.campora.app.data.*
import cn.campora.app.design.*
import cn.campora.app.reminder.*
import cn.campora.app.widget.CourseWidgetEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import androidx.lifecycle.lifecycleScope

class MainActivity : ComponentActivity() {
    private val campusVm:CampusViewModel by viewModels()
    private var frameMonitor:androidx.metrics.performance.JankStats?=null
    private fun handleSchoolLink(value:Intent?) {
        value?.data?.let { campusVm.schools.acceptSchoolCallback(it) }
        if(value?.action==reminderAction) {
            val route=value.getStringExtra("destination").orEmpty()
            if(route in setOf("bus","assignments","exams","schedule","my/academic","my/school","my/auth") || route.startsWith("course/")) {
                campusVm.reminders.target.value=ReminderTarget(route)
            }
            setIntent(Intent(this,MainActivity::class.java))
        }
        if(value?.data!=null) setIntent(Intent(this,MainActivity::class.java))
    }
    override fun onNewIntent(intent:Intent) {
        super.onNewIntent(intent)
        handleSchoolLink(intent)
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Local debug-only aggregate; no frame telemetry or user data leaves the device.
        if(BuildConfig.DEBUG) {
            var frames=0
            var janky=0
            var maxUiNanos=0L
            frameMonitor=androidx.metrics.performance.JankStats.createAndTrack(window) { frame ->
                frames++
                if(frame.isJank) janky++
                maxUiNanos=maxOf(maxUiNanos,frame.frameDurationUiNanos)
                if(frames==120) {
                    android.util.Log.d("CampusMotion","frames=$frames janky=$janky maxUiMs="+(maxUiNanos/1_000_000.0))
                    frames=0;janky=0;maxUiNanos=0L
                }
            }
        }
        handleSchoolLink(intent)
        // Hold the first real frame until the saved theme and initial system insets
        // have both arrived. Do not draw a transient default theme/layout.
        val decor=window.decorView
        var themeReady=false
        var localReady=false
        var insetsPass=false
        val started=android.os.SystemClock.uptimeMillis()
        decor.viewTreeObserver.addOnPreDrawListener(object:ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw():Boolean {
                val insets=ViewCompat.getRootWindowInsets(decor)
                val timedOut=android.os.SystemClock.uptimeMillis()-started>1500L
                if(!themeReady || (insets==null && !timedOut) ||
                    holdCampusFrame(localReady, android.os.SystemClock.uptimeMillis() - started)) {
                    decor.postInvalidateOnAnimation()
                    return false
                }
                if(!insetsPass) {
                    insetsPass=true
                    decor.postInvalidateOnAnimation()
                    return false
                }
                if(decor.viewTreeObserver.isAlive) decor.viewTreeObserver.removeOnPreDrawListener(this)
                return true
            }
        })
        setContent {
            val vm=campusVm
            val startupReady by remember(vm) { vm.businessContext.map { it.ready }.distinctUntilChanged() }.collectAsStateWithLifecycle(initialValue = vm.businessContext.value.ready)
            val savedMode by vm.theme.collectAsStateWithLifecycle()
            val savedDesign by vm.designTheme.collectAsStateWithLifecycle()
            val mode=savedMode
            if(mode!=null && savedDesign!=null) {
                val design=requireNotNull(savedDesign)
                val dark=mode=="dark" || mode=="system" && isSystemInDarkTheme()
                SideEffect {
                    window.setBackgroundDrawable(ColorDrawable(CampusPalette.background(dark).toArgb()))
                    localReady=startupReady
                    themeReady=true
                }
                LaunchedEffect(mode) {
                    if(Build.VERSION.SDK_INT>=31) {
                        val manager=getSystemService(UiModeManager::class.java)
                        manager?.setApplicationNightMode(when(mode) {
                            "dark" -> UiModeManager.MODE_NIGHT_YES
                            "light" -> UiModeManager.MODE_NIGHT_NO
                            else -> UiModeManager.MODE_NIGHT_AUTO
                        })
                    }
                }
                CampusApp(vm,mode,design)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        frameMonitor?.isTrackingEnabled=true
        campusVm.schools.schoolForeground(true)
        campusVm.reminders.refresh()
        campusVm.qqAccount.foreground()
        lifecycleScope.launch(Dispatchers.IO) {
            runCatching { CourseWidgetEngine.tick(applicationContext) }
        }
    }
    @Deprecated("QQ SDK requires the legacy activity result callback")
    override fun onActivityResult(requestCode:Int,resultCode:Int,data:Intent?) {
        super.onActivityResult(requestCode,resultCode,data)
        campusVm.qqAccount.onActivityResult(requestCode,resultCode,data)
    }
    override fun onPause() {
        frameMonitor?.isTrackingEnabled=false
        campusVm.schools.schoolForeground(false)
        super.onPause()
    }
    override fun onStop() {
        super.onStop()
        AppIconSwitcher.applyStagedIfNeeded(applicationContext)
    }
}

internal fun holdCampusFrame(ready: Boolean, elapsedMs: Long): Boolean = !ready && elapsedMs < 400L
