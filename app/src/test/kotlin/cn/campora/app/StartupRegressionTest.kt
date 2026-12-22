package cn.campora.app

import android.appwidget.AppWidgetManager
import android.content.Intent
import cn.campora.app.school.api.AcademicStartup
import cn.campora.app.school.api.MobileAcademicState
import cn.campora.app.widget.courseWidgetTickAction
import org.junit.Assert.*
import org.junit.Test

class StartupRegressionTest {
    @Test fun glanceAndLocalBroadcastsHaveSeparateOwners() {
        assertFalse(ownsWidgetBroadcast(AppWidgetManager.ACTION_APPWIDGET_UPDATE))
        assertFalse(ownsWidgetBroadcast(AppWidgetManager.ACTION_APPWIDGET_DELETED))
        assertFalse(ownsWidgetBroadcast(null))
        assertTrue(ownsWidgetBroadcast(courseWidgetTickAction))
        assertTrue(ownsWidgetBroadcast(Intent.ACTION_MY_PACKAGE_REPLACED))
        assertTrue(ownsWidgetBroadcast(Intent.ACTION_TIMEZONE_CHANGED))
        assertTrue(ownsWidgetBroadcast(Intent.ACTION_BOOT_COMPLETED))
    }

    @Test fun localWaitIsBounded() {
        assertTrue(holdCampusFrame(false, 399))
        assertFalse(holdCampusFrame(false, 400))
        assertFalse(holdCampusFrame(true, 0))
    }

    @Test fun localRestoreIsDistinctFromNetworkActivity() {
        val state = MobileAcademicState()
        assertEquals(AcademicStartup.DISCONNECTED, state.startup)
        assertEquals(AcademicStartup.RESTORING, state.copy(restoring = true).startup)
        assertEquals(AcademicStartup.ERROR, state.copy(restoreFailed = true).startup)
        assertEquals(AcademicStartup.CONNECTED, state.copy(connected = true, busy = true).startup)
    }
}
