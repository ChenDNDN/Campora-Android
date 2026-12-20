package cn.campora.app

import android.app.UiModeManager
import android.os.Build
import android.view.ViewTreeObserver
import android.graphics.drawable.ColorDrawable
import androidx.core.view.ViewCompat
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.core.view.WindowCompat
import androidx.compose.ui.platform.LocalView
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.viewModels
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.animation.*
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import cn.campora.app.motion.PageMotion
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalFocusManager
import kotlinx.coroutines.Job
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import cn.campora.app.data.*
import cn.campora.app.design.*
import cn.campora.app.feature.academic.*
import cn.campora.app.feature.account.*
import cn.campora.app.feature.downloads.*
import cn.campora.app.feature.home.*
import cn.campora.app.feature.scanner.*
import cn.campora.app.feature.settings.*
import cn.campora.app.motion.*
import cn.campora.app.navigation.*
import cn.campora.app.reminder.*
import cn.campora.app.school.*

class MainActivity : ComponentActivity() {
    private val campusVm:CampusViewModel by viewModels()
    private var frameMonitor:androidx.metrics.performance.JankStats?=null
    private fun handleSchoolLink(value:Intent?) {
        value?.data?.let { campusVm.schools.acceptSchoolCallback(it) }
        if(value?.action==reminderAction) {
            val route=value.getStringExtra("destination").orEmpty()
            if(route in setOf("bus","assignments","exams","schedule") || route.startsWith("course/")) {
                campusVm.reminders.target.value=ReminderTarget(route,value.getBooleanExtra("fromArchive",false))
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
        var insetsPass=false
        val started=android.os.SystemClock.uptimeMillis()
        decor.viewTreeObserver.addOnPreDrawListener(object:ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw():Boolean {
                val insets=ViewCompat.getRootWindowInsets(decor)
                val timedOut=android.os.SystemClock.uptimeMillis()-started>1500L
                if(!themeReady || (insets==null && !timedOut)) {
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
            val savedMode by vm.theme.collectAsStateWithLifecycle()
            val savedDesign by vm.designTheme.collectAsStateWithLifecycle()
            val mode=savedMode
            if(mode!=null && savedDesign!=null) {
                val design=requireNotNull(savedDesign)
                val dark=mode=="dark" || mode=="system" && isSystemInDarkTheme()
                SideEffect {
                    window.setBackgroundDrawable(ColorDrawable(CampusPalette.background(dark).toArgb()))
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
