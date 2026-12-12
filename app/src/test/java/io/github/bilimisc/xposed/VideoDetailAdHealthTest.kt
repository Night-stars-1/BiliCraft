package io.github.bilimisc.xposed

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoDetailAdHealthTest {
    @Test
    fun legacyRpcCannotMaskMissingKmpHooks() {
        val issue = checkNotNull(
            videoDetailAdIssue(detail = true, kmp = true, legacy = true, request = false, endPage = false),
        )
        assertEquals(1, issue.level)
        assertTrue(issue.missingTargets.contains("#playPause"))
        assertTrue(issue.missingTargets.contains("AdPausedPageApi"))
        assertFalse(issue.activeHooks.contains("PlayPause"))
    }

    @Test
    fun reportsEachMissingKmpRouteSeparately() {
        for (request in listOf(false, true)) {
            val issue = checkNotNull(
                videoDetailAdIssue(detail = true, kmp = true, legacy = false, request = request, endPage = !request),
            )
            assertEquals(1, issue.level)
            assertEquals(!request, issue.missingTargets.contains("#playPause"))
            assertEquals(request, issue.missingTargets.contains("AdPausedPageApi"))
            assertEquals(request, issue.reason.contains("片尾预加载"))
            assertEquals(!request, issue.reason.contains("手动暂停"))
        }
    }

    @Test
    fun detailAndPauseAreIndependent() {
        assertNull(videoDetailAdIssue(detail = true, kmp = true, legacy = false, request = true, endPage = true))
        val pauseOnly = videoDetailAdIssue(detail = false, kmp = true, legacy = false, request = true, endPage = true)
        assertEquals(1, pauseOnly?.level)
        assertEquals("Moss ViewReply", pauseOnly?.missingTargets)
        val none = videoDetailAdIssue(detail = false, kmp = true, legacy = false, request = false, endPage = false)
        assertEquals(2, none?.level)
    }

    @Test
    fun legacyClientsNeedTheirOwnPauseRpc() {
        assertNull(videoDetailAdIssue(detail = true, kmp = false, legacy = true, request = false, endPage = false))
        val issue = videoDetailAdIssue(detail = true, kmp = false, legacy = false, request = false, endPage = false)
        assertEquals(1, issue?.level)
        assertEquals("ViewMoss#executePlayPause", issue?.missingTargets)
    }
}
