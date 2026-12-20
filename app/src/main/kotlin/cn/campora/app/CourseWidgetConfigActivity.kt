package cn.campora.app

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import cn.campora.app.design.*
import cn.campora.app.widget.*

class CourseWidgetConfigActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val appWidgetId = intent?.extras?.getInt(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            setResult(RESULT_CANCELED)
            finish()
            return
        }
        setResult(
            RESULT_CANCELED,
            Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
        )
        val initialConfig = CourseWidgetStore.readConfig(this, appWidgetId)
        val snapshot = CourseWidgetStore.readSnapshot(this)
        setContent {
            val dark = isSystemInDarkTheme()
            CampusTheme(mode = "system", design = CampusDesignTheme.CLASSIC) {
                var draft by remember { mutableStateOf(initialConfig) }
                val bg = CampusPalette.background(dark)
                val panel = CampusPalette.panel(dark)
                val outline = CampusPalette.divider(dark)
                val ink = CampusPalette.ink(dark)
                val muted = CampusPalette.muted(dark)
                Box(Modifier.fillMaxSize().background(bg)) {
                    Column(
                        Modifier.fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .statusBarsPadding()
                            .navigationBarsPadding()
                            .padding(horizontal = 20.dp)
                            .padding(top = 74.dp, bottom = 28.dp)
                    ) {
                        CourseWidgetConfigContent(
                            config = draft,
                            snapshot = snapshot,
                            panel = panel,
                            outline = outline,
                            ink = ink,
                            muted = muted,
                            onChange = { draft = it },
                            primaryActionLabel = "应用到组件",
                            onPrimaryAction = {
                                CourseWidgetStore.writeConfig(this@CourseWidgetConfigActivity, appWidgetId, draft)
                                CourseWidgetEngine.renderInstanceNow(this@CourseWidgetConfigActivity, appWidgetId)
                                setResult(
                                    RESULT_OK,
                                    Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                                )
                                finish()
                            }
                        )
                    }
                    Box(Modifier.fillMaxWidth().align(Alignment.TopCenter)) {
                        CampusHeaderBackDisc(dark = dark, ink = ink, onClick = { finish() })
                        Box(
                            Modifier.fillMaxWidth().statusBarsPadding().height(68.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("配置课程动态", style = CampusTypography.topBarTitle, color = ink)
                        }
                    }
                }
            }
        }
    }
}
