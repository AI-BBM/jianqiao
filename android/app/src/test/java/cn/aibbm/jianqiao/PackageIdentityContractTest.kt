package cn.aibbm.jianqiao

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PackageIdentityContractTest {

    @Test
    fun buildConfigIdentityAndVersion_matchJianqiaoV250Contract() {
        assertTrue(
            "Expected APPLICATION_ID to start with cn.aibbm.jianqiao, got ${BuildConfig.APPLICATION_ID}",
            BuildConfig.APPLICATION_ID == "cn.aibbm.jianqiao" ||
                BuildConfig.APPLICATION_ID == "cn.aibbm.jianqiao.debug"
        )
        assertFalse(BuildConfig.APPLICATION_ID.contains("webchat"))
        assertEquals(36, BuildConfig.VERSION_CODE)
        assertTrue(
            "Expected VERSION_NAME to start with 2.5.16, got ${BuildConfig.VERSION_NAME}",
            BuildConfig.VERSION_NAME == "2.5.16" || BuildConfig.VERSION_NAME == "2.5.16-debug"
        )
    }

    @Test
    fun attachmentProviderAuthority_usesNewApplicationIdWithoutLegacyConflict() {
        val expectedAuthority = "${BuildConfig.APPLICATION_ID}.fileprovider"
        assertEquals(expectedAuthority, AttachmentContentProvider.AUTHORITY)
        assertTrue(AttachmentContentProvider.AUTHORITY.startsWith("cn.aibbm.jianqiao"))
        assertFalse(AttachmentContentProvider.AUTHORITY.contains("webchat"))
    }

    @Test
    fun pushServiceActionsAndClassPackages_useJianqiaoNamespace() {
        assertEquals("cn.aibbm.jianqiao.ACTION_START", ChatPushService.ACTION_START)
        assertEquals("cn.aibbm.jianqiao.ACTION_RECONNECT", ChatPushService.ACTION_RECONNECT)

        assertEquals("cn.aibbm.jianqiao", MainActivity::class.java.`package`?.name)
        assertEquals("cn.aibbm.jianqiao", AttachmentContentProvider::class.java.`package`?.name)
        assertEquals("cn.aibbm.jianqiao", ChatPushService::class.java.`package`?.name)
        assertEquals("cn.aibbm.jianqiao", DocumentViewerActivity::class.java.`package`?.name)
        assertEquals("cn.aibbm.jianqiao", AppUpdater::class.java.`package`?.name)
    }
}
