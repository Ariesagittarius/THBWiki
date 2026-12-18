package cc.thbwiki.reader.data.network

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateNoticeServiceTest {

    private fun sampleNotice(
        enabled: Boolean = true,
        id: String = "upd_171",
        versionName: String = "1.7.1",
        versionCode: Int = 17,
        title: String = "发现新版本 v1.7.1",
        message: String = "模板解耦与排版优化",
        force: Boolean = false
    ) = AppUpdateNotice(
        enabled = enabled,
        id = id,
        versionName = versionName,
        versionCode = versionCode,
        title = title,
        message = message,
        downloadUrl = "https://app.astrolib.cloud/thbwiki/THBWiki-v1.7.1-release.apk",
        force = force
    )

    @Test
    fun showsUpdateWhenRemoteVersionCodeAndSemVerAreNewer() {
        assertTrue(
            UpdateNoticeService.shouldShowUpdate(
                notice = sampleNotice(versionName = "1.7.1", versionCode = 17),
                currentVersionCode = 16,
                currentVersionName = "1.7.0"
            )
        )
    }

    @Test
    fun blocksSameVersionEvenWhenForceIsTrue() {
        assertFalse(
            UpdateNoticeService.shouldShowUpdate(
                notice = sampleNotice(versionName = "1.7.1", versionCode = 17, force = true),
                currentVersionCode = 17,
                currentVersionName = "1.7.1"
            )
        )
    }

    @Test
    fun blocksOlderVersionEvenWhenForceIsTrue() {
        assertFalse(
            UpdateNoticeService.shouldShowUpdate(
                notice = sampleNotice(versionName = "1.7.0", versionCode = 16, force = true),
                currentVersionCode = 17,
                currentVersionName = "1.7.1"
            )
        )
    }

    @Test
    fun blocksVersionlessNoticeWhenCodeIsZero() {
        assertFalse(
            UpdateNoticeService.shouldShowUpdate(
                notice = sampleNotice(versionName = "", versionCode = 0, force = true),
                currentVersionCode = 16,
                currentVersionName = "1.7.0"
            )
        )
    }

    @Test
    fun allowsSemVerFallbackWhenCodeIsZeroAndRemoteSemVerIsStrictlyNewer() {
        assertTrue(
            UpdateNoticeService.shouldShowUpdate(
                notice = sampleNotice(versionName = "1.7.1", versionCode = 0),
                currentVersionCode = 16,
                currentVersionName = "1.7.0-debug"
            )
        )
        assertFalse(
            UpdateNoticeService.shouldShowUpdate(
                notice = sampleNotice(versionName = "1.7.0", versionCode = 0),
                currentVersionCode = 16,
                currentVersionName = "1.7.0"
            )
        )
    }
}
