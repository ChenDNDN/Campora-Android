package cn.campora.app.school.bupt

import org.junit.Assert.*
import org.junit.Test

class BuptWebSessionCoordinatorTest {
    @Test fun recoveryBudgetResetsAfterHealthyPage() {
        val cycle = WebRecoveryCycle()
        repeat(3) {
            assertTrue(cycle.begin())
            assertTrue(cycle.mayRenew())
            assertFalse(cycle.mayRenew())
            assertTrue(cycle.begin())
            assertFalse(cycle.begin())
            cycle.healthy()
        }
    }

    @Test fun onlySchoolWebAndApiSignalsTriggerChecks() {
        assertTrue(WebRecoveryCycle.signal("https://apiucloud.bupt.edu.cn/ykt-site/work/detail", 401))
        assertTrue(WebRecoveryCycle.signal("https://ucloud.bupt.edu.cn/", 403))
        assertFalse(WebRecoveryCycle.signal("https://apiucloud.bupt.edu.cn/", 500))
        assertFalse(WebRecoveryCycle.signal("https://ucloud.bupt.edu.cn.example.com/", 401))
        assertFalse(WebRecoveryCycle.signal("http://ucloud.bupt.edu.cn/", 401))
        assertFalse(WebRecoveryCycle.signal("https://auth.bupt.edu.cn/authserver/login", 401))
    }

    @Test fun permissionAndNetworkFailuresDoNotSubmitCredentials() {
        assertEquals(WebDecision.KEEP_PERMISSION, WebRecoveryCycle.decide(WebVerdict.VALID, false, true))
        assertEquals(WebDecision.RETRY_NETWORK, WebRecoveryCycle.decide(WebVerdict.UNKNOWN, true, true))
        assertEquals(WebDecision.LOGIN, WebRecoveryCycle.decide(WebVerdict.INVALID, false, true))
        assertEquals(WebDecision.LOGIN, WebRecoveryCycle.decide(WebVerdict.VALID, true, false))
        assertEquals(WebDecision.CONTINUE, WebRecoveryCycle.decide(WebVerdict.VALID, false, false))
    }

    @Test fun diagnosticsAreBoundedAndClearable() {
        TeachingWebLog.clear()
        repeat(80) { TeachingWebLog.add(WebEvent.SSO) }
        assertEquals(40, TeachingWebLog.summary().lines().size)
        TeachingWebLog.clear()
        assertEquals("", TeachingWebLog.summary())
    }

    @Test fun portalRequiresStableCompletedContentOnTheOfficialOrigin() {
        val ready = PortalReadiness()
        val home = "https://ucloud.bupt.edu.cn/?ticket=example#/"
        assertFalse(ready.observe(home, true, false))
        assertFalse(ready.observe(home, false, true))
        assertFalse(ready.observe(home, true, true))
        assertTrue(ready.observe(home, true, true))
        assertFalse(ready.observe("https://auth.bupt.edu.cn/authserver/login", true, true))
        assertFalse(ready.observe(home, true, true))
        assertFalse(ready.observe("https://ucloud.bupt.edu.cn/#/student/course", true, true))
        ready.reset()
        assertFalse(ready.observe(home, true, true))
    }
}
