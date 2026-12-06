package cn.aibbm.jianqiao

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KeepAliveHelperTest {

    @Test
    fun detectVendor_recognizesMajorAndroidManufacturers() {
        assertEquals(KeepAliveHelper.VendorBrand.XIAOMI, KeepAliveHelper.detectVendor("Xiaomi"))
        assertEquals(KeepAliveHelper.VendorBrand.XIAOMI, KeepAliveHelper.detectVendor("Redmi"))
        assertEquals(KeepAliveHelper.VendorBrand.XIAOMI, KeepAliveHelper.detectVendor("POCO"))
        assertEquals(KeepAliveHelper.VendorBrand.HUAWEI, KeepAliveHelper.detectVendor("HUAWEI"))
        assertEquals(KeepAliveHelper.VendorBrand.HUAWEI, KeepAliveHelper.detectVendor("HONOR"))
        assertEquals(KeepAliveHelper.VendorBrand.OPPO, KeepAliveHelper.detectVendor("OPPO"))
        assertEquals(KeepAliveHelper.VendorBrand.OPPO, KeepAliveHelper.detectVendor("OnePlus"))
        assertEquals(KeepAliveHelper.VendorBrand.OPPO, KeepAliveHelper.detectVendor("realme"))
        assertEquals(KeepAliveHelper.VendorBrand.VIVO, KeepAliveHelper.detectVendor("vivo"))
        assertEquals(KeepAliveHelper.VendorBrand.VIVO, KeepAliveHelper.detectVendor("iQOO"))
        assertEquals(KeepAliveHelper.VendorBrand.GENERIC, KeepAliveHelper.detectVendor("Google"))
        assertEquals(KeepAliveHelper.VendorBrand.GENERIC, KeepAliveHelper.detectVendor("samsung"))
        assertEquals(KeepAliveHelper.VendorBrand.GENERIC, KeepAliveHelper.detectVendor(""))
        assertEquals(KeepAliveHelper.VendorBrand.GENERIC, KeepAliveHelper.detectVendor(null))
    }

    @Test
    fun resolveVendorAutoStartTargets_routesXiaomiHuaweiOppoVivoAndGeneric() {
        val xiaomi = KeepAliveHelper.resolveVendorAutoStartTargets("Xiaomi")
        assertTrue(xiaomi.any {
            it.packageName == "com.miui.securitycenter" &&
                it.className == "com.miui.permcenter.autostart.AutoStartManagementActivity"
        })
        assertTrue(xiaomi.any {
            it.packageName == "com.miui.powerkeeper" &&
                it.className == "com.miui.powerkeeper.ui.HiddenAppsConfigActivity"
        })

        val redmi = KeepAliveHelper.resolveVendorAutoStartTargets("Redmi")
        assertEquals(xiaomi, redmi)

        val huawei = KeepAliveHelper.resolveVendorAutoStartTargets("HUAWEI")
        assertTrue(huawei.any { it.packageName == "com.huawei.systemmanager" })

        val oppo = KeepAliveHelper.resolveVendorAutoStartTargets("OPPO")
        assertTrue(oppo.any { it.packageName == "com.coloros.safecenter" })
        assertTrue(oppo.any { it.packageName == "com.oplus.safecenter" })

        val vivo = KeepAliveHelper.resolveVendorAutoStartTargets("vivo")
        assertTrue(vivo.any { it.packageName == "com.iqoo.secure" })
        assertTrue(vivo.any { it.packageName == "com.vivo.permissionmanager" })

        val generic = KeepAliveHelper.resolveVendorAutoStartTargets("Samsung")
        assertTrue(generic.isEmpty())
    }

    @Test
    fun buildVendorAutoStartIntents_alwaysIncludesFallbackAppDetailsIntent() {
        val xiaomiIntents = KeepAliveHelper.buildVendorAutoStartIntents("Xiaomi", "cn.aibbm.jianqiao")
        val xiaomiTargets = KeepAliveHelper.resolveVendorAutoStartTargets("Xiaomi")
        assertEquals(xiaomiTargets.size + 1, xiaomiIntents.size)

        val genericIntents = KeepAliveHelper.buildVendorAutoStartIntents("Google", "cn.aibbm.jianqiao")
        assertEquals(1, genericIntents.size)
    }

    @Test
    fun isSystemNoticeEvent_filtersSystemRoleAndSystemMsgType() {
        assertTrue(KeepAliveHelper.isSystemNoticeEvent("system", "text"))
        assertTrue(KeepAliveHelper.isSystemNoticeEvent("SYSTEM", ""))
        assertTrue(KeepAliveHelper.isSystemNoticeEvent(" system ", null))
        assertTrue(KeepAliveHelper.isSystemNoticeEvent("staff", "system"))
        assertTrue(KeepAliveHelper.isSystemNoticeEvent("", "System"))
        assertTrue(KeepAliveHelper.isSystemNoticeEvent("system", "system"))

        assertFalse(KeepAliveHelper.isSystemNoticeEvent("ai", "text"))
        assertFalse(KeepAliveHelper.isSystemNoticeEvent("staff", "text"))
        assertFalse(KeepAliveHelper.isSystemNoticeEvent("customer", "file"))
        assertFalse(KeepAliveHelper.isSystemNoticeEvent("", ""))
        assertFalse(KeepAliveHelper.isSystemNoticeEvent(null, null))
    }

    @Test
    fun keepAliveConstantsAndBackoff_followExpectedSchedule() {
        assertEquals(15L * 60L * 1000L, KeepAliveHelper.KEEP_ALIVE_INTERVAL_MS)
        assertEquals(3000L, KeepAliveHelper.NOTIFY_WAKELOCK_TIMEOUT_MS)

        assertEquals(2000L, KeepAliveHelper.nextReconnectBackoffMs(0L))
        assertEquals(2000L, KeepAliveHelper.nextReconnectBackoffMs(-100L))
        assertEquals(4000L, KeepAliveHelper.nextReconnectBackoffMs(2000L))
        assertEquals(8000L, KeepAliveHelper.nextReconnectBackoffMs(4000L))
        assertEquals(16000L, KeepAliveHelper.nextReconnectBackoffMs(8000L))
        assertEquals(30000L, KeepAliveHelper.nextReconnectBackoffMs(16000L))
        assertEquals(30000L, KeepAliveHelper.nextReconnectBackoffMs(30000L))
    }

    @Test
    fun buildLockTaskGuideText_returnsActionableGuidanceForXiaomiAndGeneric() {
        val xiaomiGuide = KeepAliveHelper.buildLockTaskGuideText("Xiaomi")
        assertTrue(xiaomiGuide.contains("小米"))
        assertTrue(xiaomiGuide.contains("无限制"))
        assertTrue(xiaomiGuide.contains("自启动"))

        val genericGuide = KeepAliveHelper.buildLockTaskGuideText("Pixel")
        assertTrue(genericGuide.contains("多任务"))
        assertTrue(genericGuide.contains("电池优化"))
    }
}
