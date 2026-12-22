package cn.campora.app.design

import org.junit.Assert.*
import org.junit.Test

class CampusToastTest {
    @Test fun staleResultCannotReplaceCurrentPageMessage() {
        val toast = CampusToastController()
        toast.currentPageKey = "visit1"
        toast.show("刷新中")
        val id = toast.current.value!!.id
        toast.show("刷新中")
        assertEquals(id, toast.current.value!!.id)
        toast.currentPageKey = "visit2"
        toast.show("新页面")
        toast.show("旧结果", pageKey = "visit1")
        toast.dismiss(id)
        assertEquals("新页面", toast.current.value?.message)
        toast.dismissPage()
        assertNull(toast.current.value)
    }

    @Test fun downloadsSurvivePageDismissal() {
        val toast = CampusToastController()
        toast.currentPageKey = "home"
        toast.show("下载完成", pageKey = "")
        toast.dismissPage()
        assertEquals("下载完成", toast.current.value?.message)
    }
}
