package com.instalock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PolicyAndWebGuardTest {

    private class FakeConfig(
        override var blockReelsTab: Boolean = true,
        override var blockHomeFeed: Boolean = true,
        override var pinSharedMedia: Boolean = true,
        override var allowSharedComments: Boolean = true,
        override var blockExplore: Boolean = true,
    ) : PolicyConfig

    @Test
    fun dmReelAllowsCommentsAndBlocksNextReel() {
        var now = 1_000L
        val cfg = FakeConfig(allowSharedComments = true)
        val policy = Policy(cfg) { now }

        policy.onSurfaceChanged(Surface.DIRECT)
        now += 10_000L
        policy.onSurfaceChanged(Surface.DIRECT)

        now += 300L
        policy.onSurfaceChanged(Surface.REEL_VIEWER)
        assertEquals(Surface.DIRECT, policy.viewerFrom)

        assertTrue(policy.decideWithSignals(Surface.REEL_VIEWER, { "alice|clip1" }, { "alice" }) { null } is Action.Release)

        // Initial settle scroll within 650ms should not bounce.
        policy.onScroll(toIndex = 14, itemCount = 20, scrollDeltaX = 0, scrollDeltaY = 100)
        now += 300L
        policy.onScroll(toIndex = 0, itemCount = 20, scrollDeltaX = 0, scrollDeltaY = 0)
        assertTrue(policy.decideWithSignals(Surface.REEL_VIEWER, { "alice|clip1" }, { "alice" }) { null } is Action.Release)

        now += 1_000L

        // Horizontal carousel swipe should not bounce.
        policy.onScroll(toIndex = 1, itemCount = 4, scrollDeltaX = 320, scrollDeltaY = 0)
        assertTrue(policy.decideWithSignals(Surface.REEL_VIEWER, { "alice|clip1" }, { "alice" }) { null } is Action.Release)

        // Opening and scrolling comments should stay open and keep pin intact.
        now += 8_000L
        policy.onSurfaceChanged(Surface.COMMENTS_SHEET)
        assertTrue(policy.decideWithSignals(Surface.COMMENTS_SHEET, { "" }, { "" }) { null } is Action.Release)
        policy.onScroll(toIndex = 5, itemCount = 50, scrollDeltaX = 0, scrollDeltaY = 600)

        now += 2_000L
        policy.onSurfaceChanged(Surface.UNKNOWN)
        now += 200L
        policy.onSurfaceChanged(Surface.REEL_VIEWER)
        assertEquals(Surface.DIRECT, policy.viewerFrom)
        assertTrue(policy.decideWithSignals(Surface.REEL_VIEWER, { "alice|clip1" }, { "alice" }) { null } is Action.Release)

        // Vertical scroll to next reel bounces.
        policy.onScroll(toIndex = 1, itemCount = 20, scrollDeltaX = 0, scrollDeltaY = 1200)
        assertTrue(policy.decideWithSignals(Surface.REEL_VIEWER, { "bob|clip2" }, { "bob" }) { null } is Action.Bounce)
    }

    @Test
    fun dmReelBouncesOnVerticalDeltaWithoutPagerIndex() {
        var now = 1_000L
        val policy = Policy(FakeConfig()) { now }

        policy.onSurfaceChanged(Surface.DIRECT)
        now += 200L
        policy.onSurfaceChanged(Surface.REEL_VIEWER)
        assertTrue(policy.decideWithSignals(Surface.REEL_VIEWER, { "alice|clip" }, { "alice" }) { null } is Action.Release)

        now += 1_000L
        policy.onScroll(toIndex = -1, itemCount = -1, scrollDeltaX = 0, scrollDeltaY = 85)
        assertTrue(policy.decideWithSignals(Surface.REEL_VIEWER, { "alice|clip" }, { "alice" }) { null } is Action.Bounce)
    }

    @Test
    fun dmReelBouncesOnCreatorChange() {
        var now = 1_000L
        val policy = Policy(FakeConfig()) { now }

        policy.onSurfaceChanged(Surface.DIRECT)
        now += 200L
        policy.onSurfaceChanged(Surface.REEL_VIEWER)
        assertTrue(policy.decideWithSignals(Surface.REEL_VIEWER, { "alice|clip1" }, { "alice" }) { null } is Action.Release)

        assertTrue(policy.decideWithSignals(Surface.REEL_VIEWER, { "bob|clip2" }, { "bob" }) { null } is Action.Bounce)
    }

    @Test
    fun dmReelCommentsBlockedWhenOff() {
        var now = 1_000L
        val policy = Policy(FakeConfig(allowSharedComments = false)) { now }

        policy.onSurfaceChanged(Surface.DIRECT)
        now += 200L
        policy.onSurfaceChanged(Surface.REEL_VIEWER)
        assertTrue(policy.decideWithSignals(Surface.REEL_VIEWER, { "alice|clip" }, { "alice" }) { null } is Action.Release)

        now += 500L
        policy.onSurfaceChanged(Surface.COMMENTS_SHEET)
        assertTrue(policy.decideWithSignals(Surface.COMMENTS_SHEET, { "" }, { "" }) { null } is Action.Bounce)
    }

    @Test
    fun unknownProvenanceReelIsPinned() {
        val policy = Policy(FakeConfig()) { 1_000L }

        policy.onSurfaceChanged(Surface.REEL_VIEWER)
        assertEquals(Surface.UNKNOWN, policy.viewerFrom)
        assertTrue(policy.decideWithSignals(Surface.REEL_VIEWER, { "creator1|cap1" }, { "creator1" }) { null } is Action.Release)
        assertTrue(policy.decideWithSignals(Surface.REEL_VIEWER, { "creator2|cap2" }, { "creator2" }) { null } is Action.Bounce)
    }

    @Test
    fun profileReelAllowsSameCreatorAndBouncesStranger() {
        var now = 1_000L
        val policy = Policy(FakeConfig()) { now }

        policy.onSurfaceChanged(Surface.PROFILE)
        now += 200L
        policy.onSurfaceChanged(Surface.REEL_VIEWER)
        assertEquals(Surface.PROFILE, policy.viewerFrom)

        assertTrue(policy.decideWithSignals(Surface.REEL_VIEWER, { "jane|vid1" }, { "jane" }) { null } is Action.Release)
        assertTrue(policy.decideWithSignals(Surface.REEL_VIEWER, { "jane|vid2" }, { "jane" }) { null } is Action.Release)

        assertTrue(policy.decideWithSignals(Surface.REEL_VIEWER, { "stranger|vid3" }, { "stranger" }) { null } is Action.Release)
        assertTrue(policy.decideWithSignals(Surface.REEL_VIEWER, { "stranger|vid3" }, { "stranger" }) { null } is Action.Bounce)
    }

    @Test
    fun activeSearchIsAllowed() {
        val policy = Policy(FakeConfig(blockExplore = true)) { 1_000L }
        policy.onSurfaceChanged(Surface.SEARCH)
        assertTrue(policy.decideWithSignals(Surface.SEARCH, { "" }, { "" }) { null } is Action.Release)
    }

    @Test
    fun commentsOnBlockedSurfaceBounce() {
        val policy = Policy(FakeConfig(allowSharedComments = true)) { 1_000L }
        policy.onSurfaceChanged(Surface.HOME_FEED)
        policy.onSurfaceChanged(Surface.COMMENTS_SHEET)
        assertTrue(policy.decideWithSignals(Surface.COMMENTS_SHEET, { "" }, { "" }) { null } is Action.Bounce)
    }

    @Test
    fun alternateFeedBouncesWhenHomeBlocked() {
        val policy = Policy(FakeConfig(blockHomeFeed = true)) { 1_000L }
        policy.onSurfaceChanged(Surface.ALT_FEED)
        val action = policy.decideWithSignals(Surface.ALT_FEED, { "" }, { "" }) { null }
        assertTrue(action is Action.Bounce)
        assertEquals(BounceTarget.BACK, (action as Action.Bounce).target)
    }

    @Test
    fun webGuardFiltersInstagramRoutes() {
        assertNotNull(WebGuard.classifyBlockedUrl("https://www.instagram.com/"))
        assertNotNull(WebGuard.classifyBlockedUrl("instagram.com"))
        assertNotNull(WebGuard.classifyBlockedUrl("m.instagram.com/reels/"))
        assertNotNull(WebGuard.classifyBlockedUrl("https://www.instagram.com/reel/CxYz123/"))
        assertNotNull(WebGuard.classifyBlockedUrl("https://instagram.com/explore/"))
        assertNotNull(WebGuard.classifyBlockedUrl("https://instagram.com/someuser/reels/"))

        assertNull(WebGuard.classifyBlockedUrl("https://www.instagram.com/direct/inbox/"))
        assertNull(WebGuard.classifyBlockedUrl("https://www.instagram.com/direct/t/12345"))
        assertNull(WebGuard.classifyBlockedUrl("https://www.instagram.com/accounts/login/"))
        assertNull(WebGuard.classifyBlockedUrl("https://www.instagram.com/stories/friend/123/"))
        assertNull(WebGuard.classifyBlockedUrl("https://www.instagram.com/friend_username/"))
        assertNull(WebGuard.classifyBlockedUrl("https://www.google.com/search?q=instagram.com"))
        assertNull(WebGuard.classifyBlockedUrl("instagram.com reels tutorial"))
    }
}
