package cn.campora.app.widget

import android.os.Build

internal enum class LauncherVendor {
    VIVO,
    XIAOMI,
    OPPO,
    HUAWEI,
    HONOR,
    GENERIC
}

internal object WidgetVendorCompat {
    fun detect(
        manufacturer: String = Build.MANUFACTURER.orEmpty(),
        brand: String = Build.BRAND.orEmpty()
    ): LauncherVendor {
        val token = "${manufacturer.lowercase()} ${brand.lowercase()}"
        return when {
            "vivo" in token || "iqoo" in token -> LauncherVendor.VIVO
            "xiaomi" in token || "redmi" in token || "poco" in token -> LauncherVendor.XIAOMI
            "oppo" in token || "realme" in token || "oneplus" in token -> LauncherVendor.OPPO
            "honor" in token -> LauncherVendor.HONOR
            "huawei" in token -> LauncherVendor.HUAWEI
            else -> LauncherVendor.GENERIC
        }
    }

    fun pinResultHint(vendor: LauncherVendor, requested: Boolean, supported: Boolean): String {
        if (!supported || !requested) {
            return when (vendor) {
                LauncherVendor.VIVO -> "当前 OriginOS 桌面未响应一键添加，请长按桌面空白处 →「原子组件 / 小组件」手动添加「Campora · 课程动态」。"
                LauncherVendor.HUAWEI, LauncherVendor.HONOR -> "当前页面可能空间不足或未允许添加，请切换到有空位的桌面页长按添加「Campora · 课程动态」。"
                else -> "当前桌面未允许直接添加，请长按桌面空白处，在「小组件」中添加「Campora · 课程动态」。"
            }
        }
        return when (vendor) {
            LauncherVendor.XIAOMI -> "已向 HyperOS 桌面发送添加请求（部分版本会自动放置并新建桌面页）。"
            LauncherVendor.HUAWEI, LauncherVendor.HONOR -> "请在系统弹窗中确认添加；若提示空间不足，请先切换到有空位的桌面页。"
            LauncherVendor.VIVO -> "已发起添加请求；若桌面未弹出确认，请长按桌面空白处 →「原子组件 / 小组件」手动添加。"
            LauncherVendor.OPPO -> "请在 ColorOS 弹窗中确认添加组件。"
            LauncherVendor.GENERIC -> "请在系统弹窗中确认添加组件。"
        }
    }
}
