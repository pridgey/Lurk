package app.lurk.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The latest posts of the people an account follows. Sites like Lemmy can't follow people,
 * so the list is Lurk's own and their posts are read from their profiles: a few at a time,
 * and kept a while so going Home again doesn't ask for them all over.
 */
class FollowedPosts(
    private val scope: CoroutineScope,
    /** Who's followed, read at each use. */
    private val people: () -> List<String>,
    /** Someone's newest posts. */
    private val fetch: suspend (name: String) -> List<Post>,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private class Entry(val staleAt: Long, val fetchedAt: Long, val posts: List<Post>)

    private val cache = HashMap<String, Entry>()
    private var job: Job? = null

    val any: Boolean get() = people().isNotEmpty()

    /** Starts reading whoever's posts are out of date. [refresh]: asked for, so newer ones are read again too. */
    fun load(refresh: Boolean) {
        if (job?.isActive == true) return
        val at = now()
        val todo = people().take(MAX_PEOPLE).filter { name ->
            val e = cache[name.lowercase()] ?: return@filter true
            at >= if (refresh) minOf(e.staleAt, e.fetchedAt + RECHECK_MS) else e.staleAt
        }
        if (todo.isEmpty()) return
        job = scope.launch {
            val gate = Semaphore(AT_ONCE)
            todo.map { name -> launch { gate.withPermit { read(name) } } }.joinAll()
        }
    }

    private suspend fun read(name: String) {
        val key = name.lowercase()
        val posts = try {
            withTimeoutOrNull(TIMEOUT_MS) { fetch(name) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
        val at = now()
        // After a failure, keep what there was and try again soon.
        cache[key] = if (posts != null) Entry(at + KEEP_MS, at, posts) else Entry(at + RECHECK_MS, at, cache[key]?.posts.orEmpty())
    }

    /** Waits for a load under way, but not for long: whoever is slow turns up on a later page. */
    suspend fun await(ms: Long) {
        withTimeoutOrNull(ms) { job?.join() }
    }

    /** Recent posts by everyone followed, newest first, a few each so nobody crowds out the rest. */
    fun recent(): List<Post> {
        val since = now() / 1000 - RECENT_SECONDS
        return people().take(MAX_PEOPLE)
            .flatMap { name ->
                cache[name.lowercase()]?.posts.orEmpty()
                    .filter { it.createdUtc >= since }
                    .sortedByDescending { it.createdUtc }
                    .take(PER_PERSON)
            }
            .sortedByDescending { it.createdUtc }
    }

    companion object {
        /** Each is a request, so there's a limit. */
        const val MAX_PEOPLE = 50
        private const val AT_ONCE = 4
        private const val TIMEOUT_MS = 15_000L
        private const val KEEP_MS = 10 * 60_000L
        /** Soonest a pull to refresh, or a failure, reads someone again. */
        private const val RECHECK_MS = 60_000L
        private const val RECENT_SECONDS = 3 * 24 * 3600L
        private const val PER_PERSON = 3
    }
}

/**
 * Home with followed people's posts given some priority: on the ranked sorts (Active, Hot,
 * Scaled) recent ones not seen yet are slotted in near the top, one every few posts; on New
 * they go in by time. Sorts that ask for something else (Top, ...) are left alone. Once
 * seen, a post has no more pull than any other.
 */
class FollowedBlend(private val source: FollowedPosts, private val wasSeen: (String) -> Boolean) {

    /** Posts on earlier pages. */
    private val shown = HashSet<String>()

    suspend fun page(sort: Sort?, first: Boolean, refresh: Boolean, fetch: suspend () -> FeedPage): FeedPage {
        if (first) shown.clear()
        val ranked = sort?.key in RANKED
        if ((!ranked && sort?.key != NEW) || !source.any) return fetch()
        source.load(refresh && first)
        val page = fetch()
        if (first) source.await(WAIT_MS)
        val base = page.posts.filter { key(it) !in shown }
        val extra = source.recent().filter { key(it) !in shown && !wasSeen(it.name) }.distinctBy(::key)
        val end = page.after == null
        val blended = if (ranked) slotIn(base, extra, end) else byTime(base, extra, end)
        blended.forEach { shown.add(key(it)) }
        return FeedPage(blended, page.after, page.fetchedAt, page.notice)
    }

    companion object {
        private val RANKED = setOf("Active", "Hot", "Scaled")
        private const val NEW = "New"
        /** How long Home's first page holds for followed people's posts. */
        private const val WAIT_MS = 1_500L
        /** Home posts before the first slot, and between slots. */
        const val START = 1
        const val EVERY = 4

        /** The same post whichever instance it was read from. */
        private fun key(p: Post): String = (p.shareUrl ?: p.name).lowercase()

        /** [extra] slotted into [base]. What there's no room for waits, unless this is the [end]. */
        fun slotIn(base: List<Post>, extra: List<Post>, end: Boolean): List<Post> {
            val at = base.withIndex().associate { (i, p) -> key(p) to i }
            val lifted = ArrayList<Post>()
            for (p in extra) {
                val slot = START + lifted.size * EVERY
                if (slot >= base.size && !end) break
                val natural = at[key(p)]
                // Already as high as its slot: leave it. Otherwise Home's own copy moves up.
                if (natural != null && natural <= slot) continue
                lifted += natural?.let { base[it] } ?: p
            }
            val keys = lifted.mapTo(HashSet(), ::key)
            return interleave(base.filter { key(it) !in keys }, lifted, START, EVERY)
        }

        /** [extra] put among [base] by time, newest first; ones older than this page wait, unless it's the [end]. */
        fun byTime(base: List<Post>, extra: List<Post>, end: Boolean): List<Post> {
            val (pinned, rest) = base.partition { it.stickied }
            val have = base.mapTo(HashSet(), ::key)
            val oldest = if (end) 0L else rest.minOfOrNull { it.createdUtc } ?: return base
            val add = extra.filter { key(it) !in have && it.createdUtc >= oldest }
            return pinned + (rest + add).sortedByDescending { it.createdUtc }
        }
    }
}
