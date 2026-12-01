package app.lurk.data

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Someone on the site, for their profile and for search results. */
data class PersonInfo(
    /** As posts and comments name them: "alice", "alice@beehaw.org". */
    val name: String,
    /** The name they chose to show, when it isn't just [name]. */
    val displayName: String?,
    /** Their bio as HTML, or null. */
    val bioHtml: String?,
    /** Their bio on one line, for search results. */
    val bio: String,
    val avatar: String?,
    val banner: String?,
    /** Counts as this instance knows them; null when it doesn't say. */
    val posts: Int?,
    val comments: Int?,
    /** When they joined (seconds), or 0. */
    val createdUtc: Long,
    val isAdmin: Boolean,
    val isBot: Boolean,
    val banned: Boolean,
)

/** One of a person's comments, with the post it's on. */
data class PersonComment(
    /** What [Service.thread] takes to open it. */
    val ref: String,
    val bodyHtml: String,
    val images: List<InlineImage>,
    val score: Int,
    val createdUtc: Long,
    val postTitle: String,
    val community: String?,
)

/** Posts and comments page together: [after] is the next page's cursor, or null when both have ended. */
class PersonPage(
    val person: PersonInfo,
    val posts: List<Post>,
    val comments: List<PersonComment>,
    val morePosts: Boolean,
    val moreComments: Boolean,
    val after: String?,
)

/** [after]: the cursor for the next page, or null at the end. */
class PeoplePage(val people: List<PersonInfo>, val after: String?)

enum class PersonTab(val label: String) { Posts("Posts"), Comments("Comments") }

/** A person's profile: who they are, their posts and their comments. */
class PersonScreen(
    val name: String,
    /** The link it was opened from, when that's another site's address. */
    private val link: String?,
    private val service: Service,
    private val scope: CoroutineScope,
) : Screen {
    var person by mutableStateOf<PersonInfo?>(null)
        internal set
    val posts = mutableStateListOf<Post>()
    val comments = mutableStateListOf<PersonComment>()
    var postsEnded by mutableStateOf(false)
        internal set
    var commentsEnded by mutableStateOf(false)
        internal set
    var sort by mutableStateOf(service.personSorts.firstOrNull())
        private set
    var loading by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    /** Pages loaded, so the list can tell a page that added nothing from no page. */
    var pages by mutableIntStateOf(0)
        private set
    val listState = LazyListState()

    /** The tab picked by hand; until then, whichever has something in it. */
    private var picked by mutableStateOf<PersonTab?>(null)
    val tab: PersonTab
        get() = picked ?: if (posts.isEmpty() && postsEnded && comments.isNotEmpty()) PersonTab.Comments else PersonTab.Posts

    /** Whether the tab on screen has everything. */
    val ended: Boolean get() = if (tab == PersonTab.Posts) postsEnded else commentsEnded

    val webUrl: String get() = link ?: service.links.user(name)

    private var after: String? = null
    private var job: Job? = null
    private var generation = 0

    fun pick(newTab: PersonTab) {
        picked = newTab
    }

    fun loadMore() {
        if (loading || ended) return
        val gen = generation
        loading = true
        error = null
        job = scope.launch {
            try {
                val page = service.person(name, sort, after)
                if (gen != generation) return@launch
                if (after == null) person = page.person
                val havePosts = posts.mapTo(HashSet()) { it.name }
                posts.addAll(page.posts.filter { havePosts.add(it.name) })
                val haveComments = comments.mapTo(HashSet()) { it.ref }
                comments.addAll(page.comments.filter { haveComments.add(it.ref) })
                after = page.after
                postsEnded = postsEnded || !page.morePosts || page.after == null
                commentsEnded = commentsEnded || !page.moreComments || page.after == null
                pages++
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (gen == generation) error = e.message ?: "Something went wrong"
            } finally {
                if (gen == generation) loading = false
            }
        }
    }

    fun refresh() {
        cancel()
        posts.clear()
        comments.clear()
        postsEnded = false
        commentsEnded = false
        after = null
        error = null
        loadMore()
    }

    fun changeSort(newSort: Sort) {
        if (newSort == sort) return
        sort = newSort
        refresh()
    }

    /** Stops a load in progress, once the screen is gone. */
    fun cancel() {
        generation++
        job?.cancel()
        loading = false
    }
}
