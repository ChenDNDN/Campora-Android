package cn.campora.app.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetVendorCompatTest {
    @Test fun detectsMajorChineseOemVendors() {
        assertEquals(LauncherVendor.VIVO, WidgetVendorCompat.detect("vivo", "iQOO"))
        assertEquals(LauncherVendor.XIAOMI, WidgetVendorCompat.detect("Xiaomi", "Redmi"))
        assertEquals(LauncherVendor.OPPO, WidgetVendorCompat.detect("OnePlus", "OnePlus"))
        assertEquals(LauncherVendor.HONOR, WidgetVendorCompat.detect("HONOR", "HONOR"))
        assertEquals(LauncherVendor.HUAWEI, WidgetVendorCompat.detect("HUAWEI", "HUAWEI"))
        assertEquals(LauncherVendor.GENERIC, WidgetVendorCompat.detect("Google", "Pixel"))
    }

    @Test fun pinHintsMatchVendorBehavior() {
        val vivoFallback = WidgetVendorCompat.pinResultHint(LauncherVendor.VIVO, requested = false, supported = true)
        assertTrue(vivoFallback.contains("OriginOS"))
        val huaweiHint = WidgetVendorCompat.pinResultHint(LauncherVendor.HUAWEI, requested = true, supported = true)
        assertTrue(huaweiHint.contains("空间不足"))
        val xiaomiHint = WidgetVendorCompat.pinResultHint(LauncherVendor.XIAOMI, requested = true, supported = true)
        assertTrue(xiaomiHint.contains("HyperOS"))
        val oppoHint = WidgetVendorCompat.pinResultHint(LauncherVendor.OPPO, requested = true, supported = true)
        assertTrue(oppoHint.contains("ColorOS"))
    }
}
