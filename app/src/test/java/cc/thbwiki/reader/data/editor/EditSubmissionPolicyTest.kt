package cc.thbwiki.reader.data.editor

import cc.thbwiki.reader.data.auth.AuthUserSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EditSubmissionPolicyTest {

    private val regularUser = AuthUserSession(
        userId = 1001,
        username = "ReimuHakurei",
        groups = listOf("*", "user", "autoconfirmed")
    )

    private val adminUser = AuthUserSession(
        userId = 1002,
        username = "WikiSysop",
        groups = listOf("*", "user", "sysop")
    )

    private val developerUser = AuthUserSession(
        userId = 1003,
        username = "Ariesagittarius",
        groups = listOf("*", "user")
    )

    @Test
    fun regularUserAllowedOnlyOnSandboxPages() {
        val allowedTitles = listOf(
            "沙盒",
            "THBWiki:沙盒",
            "用户:ReimuHakurei/沙盒",
            "User:ReimuHakurei/Sandbox",
            "THBWiki:Sandbox",
            "Sandbox"
        )
        allowedTitles.forEach { title ->
            val decision = EditSubmissionPolicy.evaluate(title, regularUser)
            assertTrue(
                "Expected sandbox title '$title' to be allowed for regular user",
                decision is EditSubmissionDecision.Allowed && decision.reason == AllowedReason.SANDBOX_PAGE
            )
        }

        val restrictedTitles = listOf(
            "博丽灵梦",
            "东方红魔乡",
            "THBWiki:首页",
            "沙盒使用说明",
            "Sandbox guide"
        )
        restrictedTitles.forEach { title ->
            val decision = EditSubmissionPolicy.evaluate(title, regularUser)
            assertTrue(
                "Expected non-sandbox title '$title' to be restricted for regular user",
                decision is EditSubmissionDecision.WebOnlyRestricted
            )
        }
    }

    @Test
    fun adminAndDeveloperAllowedEverywhere() {
        val adminDecision = EditSubmissionPolicy.evaluate("博丽灵梦", adminUser)
        assertEquals(EditSubmissionDecision.Allowed(AllowedReason.ADMIN_GROUP), adminDecision)

        val devDecision = EditSubmissionPolicy.evaluate("博丽灵梦", developerUser)
        assertEquals(EditSubmissionDecision.Allowed(AllowedReason.APP_DEVELOPER), devDecision)

        val devCaseInsensitive = EditSubmissionPolicy.evaluate(
            "东方永夜抄",
            developerUser.copy(username = "ariesagittarius")
        )
        assertEquals(EditSubmissionDecision.Allowed(AllowedReason.APP_DEVELOPER), devCaseInsensitive)
    }

    @Test
    fun loggedOutUserRestrictedOnNormalPages() {
        assertFalse(EditSubmissionPolicy.isPrivilegedEditor(null))
        val decision = EditSubmissionPolicy.evaluate("博丽灵梦", null)
        assertTrue(decision is EditSubmissionDecision.WebOnlyRestricted)
    }

    @Test
    fun buildWebEditUrlEncodesTitleAndOptionalSection() {
        val fullUrl = EditSubmissionPolicy.buildWebEditUrl("Punishment And Girls")
        assertTrue(fullUrl.startsWith("https://thwiki.cc/index.php?title=Punishment_And_Girls&action=edit"))
        assertFalse(fullUrl.contains("&section="))

        val secUrl = EditSubmissionPolicy.buildWebEditUrl("博丽灵梦", section = "2")
        assertTrue(secUrl.contains("&action=edit&section=2"))
    }
}
