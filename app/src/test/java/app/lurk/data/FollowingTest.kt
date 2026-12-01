package app.lurk.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class FollowingTest {
    private val nowMs = 1_800_000_000_000L
    private val nowSec = nowMs / 1000

    private fun post(id: String, ageHours: Long = 1, author: String = "someone", share: String? = null, pinned: Boolean = false) = Post(
        name = id, id = id, title = id, author = author, community = "c", score = 1, likes = null, saved = false,
        numComments = 0, createdUtc = nowSec - ageHours * 3600, threadRef = id, url = "", domain = "", isSelf = true,
        selftext = "", selftextHtml = null, flair = null, over18 = false, spoiler = false, stickied = pinned,
        locked = false, media = null, thumbnail = null, shareUrl = share,
    )

    private fun home(n: Int) = (0 until n).map { post("h$it") }
    private fun names(posts: List<Post>) = posts.map { it.name }

    @Test
    fun slotsAreSpacedAndTheRestWait() {
        val out = names(FollowedBlend.slotIn(home(9), listOf(post("a"), post("b"), post("c"), post("d")), end = false))
        assertEquals(listOf("h0", "a", "h1", "h2", "h3", "h4", "b", "h5", "h6", "h7", "h8"), out)
    }

    @Test
    fun everythingFitsAtTheEnd() {
        assertEquals(listOf("h0", "a", "b"), names(FollowedBlend.slotIn(home(1), listOf(post("a"), post("b")), end = true)))
        assertEquals(listOf("a"), names(FollowedBlend.slotIn(emptyList(), listOf(post("a")), end = true)))
    }

    @Test
    fun homesOwnCopyMovesUpOnce() {
        val base = home(6) + post("p9", share = "https://x/9")
        val out = names(FollowedBlend.slotIn(base, listOf(post("rhttps://x/9", share = "https://x/9")), end = false))
        assertEquals(listOf("h0", "p9", "h1", "h2", "h3", "h4", "h5"), out)
        // Already at the top: not pushed down.
        assertEquals(names(home(6)), names(FollowedBlend.slotIn(home(6), listOf(post("h0")), end = false)))
    }

    @Test
    fun newGoesByTime() {
        val base = listOf(post("pin", 90, pinned = true), post("h0", 1), post("h1", 5))
        val extra = listOf(post("a", 3), post("old", 20))
        assertEquals(listOf("pin", "h0", "a", "h1"), names(FollowedBlend.byTime(base, extra, end = false)))
        assertEquals(listOf("pin", "h0", "a", "h1", "old"), names(FollowedBlend.byTime(base, extra, end = true)))
    }

    @Test
    fun recentIsCappedPerPerson() = runBlocking {
        val source = FollowedPosts(this, { listOf("alice", "bob") }, { name ->
            if (name == "alice") (1L..5L).map { post("a$it", it) } + post("ancient", 24 * 5) else listOf(post("b1", 2))
        }, { nowMs })
        source.load(false)
        source.await(2_000)
        assertEquals(listOf("a1", "a2", "b1", "a3"), names(source.recent()))
    }

    @Test
    fun pagesDontRepeatAndSeenPostsLosePriority() = runBlocking {
        val source = FollowedPosts(this, { listOf("alice") }, { listOf(post("a"), post("seen")) }, { nowMs })
        val blend = FollowedBlend(source) { it == "seen" }
        val hot = Sort("Hot", "Hot")
        val one = blend.page(hot, first = true, refresh = false) { FeedPage(home(3), "2") }
        assertEquals(listOf("h0", "a", "h1", "h2"), names(one.posts))
        // Home gets to "a" itself on the next page: it's been shown.
        val two = blend.page(hot, first = false, refresh = false) { FeedPage(listOf(post("a"), post("h3")), null) }
        assertEquals(listOf("h3"), names(two.posts))
        val top = blend.page(Sort("TopDay", "Top today"), first = true, refresh = false) { FeedPage(home(2), null) }
        assertEquals(listOf("h0", "h1"), names(top.posts))
    }

    @Test
    fun aFailureLeavesHomeAlone() = runBlocking {
        var asked = 0
        val source = FollowedPosts(this, { listOf("alice") }, { asked++; throw ServiceException("down") }, { nowMs })
        val page = FollowedBlend(source) { false }.page(Sort("Hot", "Hot"), first = true, refresh = false) { FeedPage(home(2), null) }
        assertEquals(listOf("h0", "h1"), names(page.posts))
        source.load(true)
        source.await(1_000)
        assertEquals(1, asked) // not asked again so soon
        assertFalse(FollowedPosts(this, { emptyList() }, { emptyList() }).any)
    }
}
