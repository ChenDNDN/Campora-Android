package cn.campora.app

import android.animation.ValueAnimator
import android.app.UiModeManager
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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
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
    private var frameMonitor:FrameMonitor?=null
    private val launchRevealTrigger = mutableIntStateOf(0)
    private fun shouldPlayLaunchReveal(savedInstanceState: Bundle?, launchIntent: Intent?): Boolean {
        if (savedInstanceState != null) return false
        if (LaunchRevealState.playedInProcess) return false
        if (launchIntent?.action == reminderAction) return false
        if (launchIntent?.data != null) return false
        return ValueAnimator.areAnimatorsEnabled()
    }
    private fun handleSchoolLink(value:Intent?) {
        if(value?.action==ShareImportActivity.ACTION_IMPORT_NEWS) {
            val shared = value.getStringExtra(ShareImportActivity.EXTRA_SHARED_TEXT)?.trim().orEmpty()
            if(shared.isNotEmpty()) campusVm.pendingShareImport.value = shared
            setIntent(Intent(this,MainActivity::class.java))
            return
        }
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
        val playLaunchReveal = shouldPlayLaunchReveal(savedInstanceState, intent)
        if (playLaunchReveal) {
            LaunchRevealState.playedInProcess = true
        }
        campusVm.launchRevealPreset.value?.let { preset ->
            runCatching {
                splashScreen.setSplashScreenTheme(resolveSystemSplashThemeRes(preset))
            }
        }
        splashScreen.setOnExitAnimationListener { splashView ->
            splashView.remove()
            if (playLaunchReveal && launchRevealTrigger.intValue == 0) {
                launchRevealTrigger.intValue = 1
            }
        }
        if (playLaunchReveal) {
            lifecycleScope.launch {
                kotlinx.coroutines.delay(260L)
                if (launchRevealTrigger.intValue == 0) {
                    launchRevealTrigger.intValue = 1
                }
            }
        }
        // Local debug-only aggregate; no frame telemetry or user data leaves the device.
        if(BuildConfig.DEBUG) {
            frameMonitor=FrameMonitor(window)
        }
        handleSchoolLink(intent)
        // Hold the first real frame until theme, design, business context, QQ state,
        // onboarding flag, and initial insets arrive (bounded by a single 700ms timeout).
        val decor=window.decorView
        var gateReady=false
        var gateReleased=false
        var insetsPass=false
        val started=android.os.SystemClock.uptimeMillis()
        val preDrawListener=object:ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw():Boolean {
                val insets=ViewCompat.getRootWindowInsets(decor)
                val elapsed=android.os.SystemClock.uptimeMillis()-started
                val readyNow=gateReady && insets!=null
                if(holdCampusFrame(readyNow, elapsed)) {
                    return false
                }
                if(!insetsPass && elapsed<700L) {
                    insetsPass=true
                    decor.postInvalidateOnAnimation()
                    return false
                }
                gateReleased=true
                if(decor.viewTreeObserver.isAlive) decor.viewTreeObserver.removeOnPreDrawListener(this)
                return true
            }
        }
        decor.viewTreeObserver.addOnPreDrawListener(preDrawListener)
        // Event-driven wakeups: invalidate once when startupReady flips or timeout elapses.
        lifecycleScope.launch {
            campusVm.startupReady.collect { ready ->
                if(ready && !gateReleased) {
                    gateReady=true
                    decor.invalidate()
                }
            }
        }
        lifecycleScope.launch {
            kotlinx.coroutines.delay(720L)
            if(!gateReleased) decor.invalidate()
        }
        setContent {
            val vm=campusVm
            val savedMode by vm.theme.collectAsStateWithLifecycle()
            val savedDesign by vm.designTheme.collectAsStateWithLifecycle()
            val revealPreset by campusVm.launchRevealPreset.collectAsStateWithLifecycle()
            val mode=savedMode
            if(mode!=null && savedDesign!=null && revealPreset!=null) {
                val design=requireNotNull(savedDesign)
                val resolvedRevealPreset=requireNotNull(revealPreset)
                val dark=mode=="dark" || mode=="system" && isSystemInDarkTheme()
                SideEffect {
                    window.setBackgroundDrawable(ColorDrawable(CampusPalette.background(dark).toArgb()))
                }
                LaunchedEffect(mode) {
                    val manager = getSystemService(UiModeManager::class.java)
                    manager?.setApplicationNightMode(when(mode) {
                        "dark" -> UiModeManager.MODE_NIGHT_YES
                        "light" -> UiModeManager.MODE_NIGHT_NO
                        else -> UiModeManager.MODE_NIGHT_AUTO
                    })
                }
                LaunchedEffect(resolvedRevealPreset) {
                    runCatching {
                        splashScreen.setSplashScreenTheme(
                            resolveSystemSplashThemeRes(resolvedRevealPreset)
                        )
                    }
                    // Seamless migration from 2-alias builds: align the active alias on next onStop().
                    if (!AppIconSwitcher.hasStaged() &&
                        AppIconSwitcher.currentActiveSplash(this@MainActivity) != resolvedRevealPreset
                    ) {
                        AppIconSwitcher.stage(
                            AppIconSwitcher.currentActive(this@MainActivity),
                            resolvedRevealPreset
                        )
                    }
                }
                val initialRevealPreset = remember { resolvedRevealPreset }
                var showReveal by remember { mutableStateOf(playLaunchReveal) }
                val startTrigger by launchRevealTrigger
                Box(Modifier.fillMaxSize()) {
                    CampusApp(vm,mode,design)
                    if (showReveal) {
                        LaunchRevealOverlay(
                            startTrigger = startTrigger,
                            preset = initialRevealPreset,
                            onFinished = { showReveal = false }
                        )
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        frameMonitor?.setEnabled(true)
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
        frameMonitor?.setEnabled(false)
        campusVm.schools.schoolForeground(false)
        super.onPause()
    }
    override fun onStop() {
        super.onStop()
        AppIconSwitcher.applyStagedIfNeeded(applicationContext)
    }
}

internal fun holdCampusFrame(ready: Boolean, elapsedMs: Long): Boolean = !ready && elapsedMs < 700L
