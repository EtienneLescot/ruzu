package com.agydots.dot.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeepLinkRouterTest {

    @Test
    fun parsesCustomSchemeAndAppLinkPairRoutes() {
        val custom = "ruzu://pair?u=https%3A%2F%2F203-0-113-42.sslip.io&t=boot_123"
        val appLink = "https://ruzu.me/pair?u=https%3A%2F%2F203-0-113-42.sslip.io&t=boot_123"

        assertEquals(RuzuDestination.Pair(custom), DeepLinkRouter.parse(custom))
        assertEquals(RuzuDestination.Pair(appLink), DeepLinkRouter.parse(appLink))
    }

    @Test
    fun parsesOAuthCallbackRoutes() {
        val custom = DeepLinkRouter.parse("ruzu://oauth-callback?status=ok&code=abc123&state=st99")
        assertTrue(custom is RuzuDestination.OAuthCallback)
        custom as RuzuDestination.OAuthCallback
        assertEquals("ok", custom.status)
        assertEquals("abc123", custom.code)
        assertEquals("st99", custom.state)

        val appLink = DeepLinkRouter.parse("https://ruzu.me/oauth-callback?status=error&error=access_denied")
        assertTrue(appLink is RuzuDestination.OAuthCallback)
        appLink as RuzuDestination.OAuthCallback
        assertEquals("error", appLink.status)
        assertEquals("access_denied", appLink.error)
    }

    @Test
    fun parsesThreadAndApprovalRoutes() {
        assertEquals(
            RuzuDestination.Thread("demo_goal_japan"),
            DeepLinkRouter.parse("ruzu://thread/demo_goal_japan")
        )
        assertEquals(
            RuzuDestination.Thread("goal+123"),
            DeepLinkRouter.parse("https://ruzu.me/open/thread/goal+123")
        )
        assertEquals(
            RuzuDestination.Approval("appr-42-xyz"),
            DeepLinkRouter.parse("ruzu://approval/appr-42-xyz")
        )
        assertEquals(
            RuzuDestination.Approval("appr-42-xyz"),
            DeepLinkRouter.parse("https://ruzu.me/open/approval/appr-42-xyz/")
        )
    }

    @Test
    fun parsesBrowserRoutinesExtensionsPermissionsRoutes() {
        assertEquals(RuzuDestination.LiveBrowser, DeepLinkRouter.parse("ruzu://browser"))
        assertEquals(RuzuDestination.LiveBrowser, DeepLinkRouter.parse("ruzu://takeover"))
        assertEquals(RuzuDestination.LiveBrowser, DeepLinkRouter.parse("https://ruzu.me/open/browser"))

        assertEquals(RuzuDestination.Routines, DeepLinkRouter.parse("ruzu://routines"))
        assertEquals(RuzuDestination.Routines, DeepLinkRouter.parse("ruzu://watchers"))
        assertEquals(RuzuDestination.Routines, DeepLinkRouter.parse("https://ruzu.me/open/routines"))
        assertEquals(RuzuDestination.Routines, DeepLinkRouter.parse("https://ruzu.me/open/watchers"))

        assertEquals(RuzuDestination.Extensions, DeepLinkRouter.parse("ruzu://extensions"))
        assertEquals(RuzuDestination.Extensions, DeepLinkRouter.parse("ruzu://connectors"))
        assertEquals(RuzuDestination.Extensions, DeepLinkRouter.parse("ruzu://channels"))
        assertEquals(RuzuDestination.Extensions, DeepLinkRouter.parse("https://ruzu.me/open/extensions"))
        assertEquals(RuzuDestination.Extensions, DeepLinkRouter.parse("https://ruzu.me/open/channels"))

        assertEquals(RuzuDestination.Permissions, DeepLinkRouter.parse("ruzu://permissions"))
        assertEquals(RuzuDestination.Permissions, DeepLinkRouter.parse("https://ruzu.me/open/permissions"))
    }

    @Test
    fun parsesVoiceAndThreadsGoalRoutes() {
        assertEquals(RuzuDestination.Voice, DeepLinkRouter.parse("ruzu://voice"))
        assertEquals(RuzuDestination.Voice, DeepLinkRouter.parse("ruzu://dictate"))
        assertEquals(RuzuDestination.Voice, DeepLinkRouter.parse("https://ruzu.me/open/voice"))
        assertEquals(RuzuDestination.Voice, DeepLinkRouter.parse("RUZU://VOICE/"))

        assertEquals(RuzuDestination.Threads(openCreateGoal = false), DeepLinkRouter.parse("ruzu://threads"))
        assertEquals(RuzuDestination.Threads(openCreateGoal = true), DeepLinkRouter.parse("ruzu://goals"))
        assertEquals(RuzuDestination.Threads(openCreateGoal = true), DeepLinkRouter.parse("ruzu://threads?new=goal"))
        assertEquals(RuzuDestination.Thread("goal-7"), DeepLinkRouter.parse("ruzu://threads/goal-7"))
    }

    @Test
    fun parsesMemoryActivityArtifactsAndSettingsEnginesTabs() {
        assertEquals(RuzuDestination.Memory(0), DeepLinkRouter.parse("ruzu://memory"))
        assertEquals(RuzuDestination.Memory(1), DeepLinkRouter.parse("ruzu://activity"))
        assertEquals(RuzuDestination.Memory(2), DeepLinkRouter.parse("ruzu://artifacts"))

        assertEquals(RuzuDestination.Memory(0), DeepLinkRouter.parse("https://ruzu.me/open/memory"))
        assertEquals(RuzuDestination.Memory(1), DeepLinkRouter.parse("https://ruzu.me/open/activity"))
        assertEquals(RuzuDestination.Memory(2), DeepLinkRouter.parse("https://ruzu.me/open/artifacts"))

        assertEquals(RuzuDestination.Settings(focusEngines = false), DeepLinkRouter.parse("ruzu://settings"))
        assertEquals(RuzuDestination.Settings(focusEngines = true), DeepLinkRouter.parse("ruzu://engines"))
        assertEquals(RuzuDestination.Settings(focusEngines = false), DeepLinkRouter.parse("https://ruzu.me/open/settings"))
        assertEquals(RuzuDestination.Settings(focusEngines = true), DeepLinkRouter.parse("https://ruzu.me/open/engines"))
    }

    @Test
    fun parsesShareRoutesWithTextAndUrl() {
        assertEquals(
            RuzuDestination.Share("Hello Ruzu\nhttps://ruzu.me"),
            DeepLinkRouter.parse("ruzu://share?text=Hello%20Ruzu&url=https://ruzu.me")
        )
        assertEquals(
            RuzuDestination.Share("Check https://ruzu.me"),
            DeepLinkRouter.parse("https://ruzu.me/share?text=Check%20https%3A%2F%2Fruzu.me&url=https%3A%2F%2Fruzu.me")
        )
        assertEquals(
            RuzuDestination.Share("https://example.com/article"),
            DeepLinkRouter.parse("https://ruzu.me/share?url=https%3A%2F%2Fexample.com%2Farticle")
        )
    }

    @Test
    fun handlesCaseInsensitivityAndRejectsInvalidLinks() {
        assertEquals(RuzuDestination.Permissions, DeepLinkRouter.parse("RUZU://PERMISSIONS/"))
        assertEquals(RuzuDestination.Settings(false), DeepLinkRouter.parse("HTTPS://RUZU.ME/open/Settings/"))

        assertNull(DeepLinkRouter.parse(null))
        assertNull(DeepLinkRouter.parse(""))
        assertNull(DeepLinkRouter.parse("   "))
        assertNull(DeepLinkRouter.parse("http://ruzu.me/open/settings"))
        assertNull(DeepLinkRouter.parse("https://evil.example.com/open/settings"))
        assertNull(DeepLinkRouter.parse("https://ruzu.me/pricing"))
        assertNull(DeepLinkRouter.parse("ruzu://unknown"))
        assertNull(DeepLinkRouter.parse("ruzu://thread/"))
        assertNull(DeepLinkRouter.parse("ruzu://approval/"))
        assertNull(DeepLinkRouter.parse("ruzu://share"))
        assertNull(DeepLinkRouter.parse("ruzu://pair"))
        assertNull(DeepLinkRouter.parse("javascript:alert(1)"))
    }
}
