package app.lurk.ui

import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.Lifecycle
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.material.icons.filled.Home
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import app.lurk.data.Post
import app.lurk.data.PostMedia
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import app.lurk.data.Account
import app.lurk.data.Sloota
import app.lurk.data.AccountSession
import app.lurk.data.AccountStore
import app.lurk.data.DebugLog
import app.lurk.data.DiscoverScreen
import app.lurk.data.FeedScreen
import app.lurk.data.GamesScreen
import app.lurk.data.FixedFeed
import app.lurk.data.Naming
import app.lurk.data.RssProbe
import app.lurk.data.RedditRssService
import app.lurk.data.COLLECTED_NAME
import app.lurk.data.CollectedPosts
import app.lurk.data.LocalFeedSync
import app.lurk.data.ServiceKind
import app.lurk.data.RedditAccess
import app.lurk.data.ThreadScreen
import app.lurk.data.UpdateState
import app.lurk.data.Updater
import androidx.compose.runtime.LaunchedEffect
import app.lurk.data.WebScreen
import app.lurk.data.PersonScreen
import app.lurk.data.ReaderScreen
import app.lurk.data.ReadLaterScreen
import app.lurk.data.SettingsScreen
import app.lurk.data.SettingsPage
import app.lurk.data.PostLayout
import app.lurk.data.layoutKey
import app.lurk.web.BrowserController
import app.lurk.web.Scripts
import android.webkit.WebView
import app.lurk.web.detached
import kotlinx.coroutines.launch

@Composable
fun LurkApp(store: AccountStore) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val scripts = remember { Scripts(context) }
    val onMessage: (String) -> Unit = remember {
        { message -> scope.launch { snackbar.showSnackbar(message) } }
    }
    val onExternal: (Uri) -> Unit = remember { { uri -> openExternal(context, uri) } }
    val updater = remember { Updater(context.applicationContext) }
    var updateOpen by remember { mutableStateOf(false) }

    // Look for a new build on launch, and say so once if there is one.
    LaunchedEffect(updater) {
        updater.checkIfDue()
        val release = updater.available ?: return@LaunchedEffect
        val go = snackbar.showSnackbar("Lurk build ${release.build} is available", actionLabel = "Update")
        if (go == SnackbarResult.ActionPerformed) updateOpen = true
    }
    if (updateOpen) UpdateDialog(updater, onClose = { updater.dismiss(); updateOpen = false })

    // Each account gets its own session (browser + engine). Switching accounts tears
    // the old one down and builds a new one on that account's WebView profile.
    val activeId = store.activeId
    val active = store.find(activeId)

    // Keep a PIN account's screens out of the recent-apps preview (and screenshots).
    val secure = active?.locked == true
    DisposableEffect(secure) {
        val window = (context as? Activity)?.window
        if (secure) window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }

    if (store.needsPin(activeId)) {
        val elsewhere = store.elsewhere()
        LockScreen(
            onLeave = elsewhere?.let { id -> { store.setActive(id) } },
            onUnlock = { pin -> store.unlock(activeId, pin) },
            onForget = {
                val collected = active?.kind == ServiceKind.RedditLocal
                store.forget(activeId)
                if (collected) {
                    CollectedPosts.get(context, activeId).clear()
                    LocalFeedSync.update(context.applicationContext)
                }
            },
        )
        return
    }

    key(activeId) {
        val session = remember {
            AccountSession(
                context, store, activeId, scripts, onMessage, onExternal,
                signInFirst = store.consumePendingLogin(activeId),
            )
        }
        DisposableEffect(session) {
            session.start()
            onDispose { session.destroy() }
        }
        CompositionLocalProvider(LocalShowNsfw provides (active?.showNsfw == true)) {
            AccountScreen(store, session, snackbar, updater, onUpdates = { updateOpen = true })
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun AccountScreen(
    store: AccountStore,
    session: AccountSession,
    snackbar: SnackbarHostState,
    updater: Updater? = null,
    onUpdates: () -> Unit = {},
) {
    CompositionLocalProvider(
        LocalNaming provides session.service.naming,
        LocalFollowing provides session::isFollowing,
    ) {
        AccountContent(store, session, snackbar, updater, onUpdates)
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun AccountContent(
    store: AccountStore,
    session: AccountSession,
    snackbar: SnackbarHostState,
    updater: Updater?,
    onUpdates: () -> Unit,
) {
    val browser = session.browser
    val account = session.account ?: return
    val screen = session.current
    var debugOpen by remember { mutableStateOf(false) }
    var subredditsOpen by remember { mutableStateOf(false) }
    var confirmSignOut by remember { mutableStateOf(false) }
    var confirmClearLater by remember { mutableStateOf(false) }
    var settingPin by remember { mutableStateOf(false) }
    var confirmRemovePin by remember { mutableStateOf(false) }
    var addingLemmy by remember { mutableStateOf(false) }
    var addingBluesky by remember { mutableStateOf(false) }
    var rssSetup by remember { mutableStateOf(false) }
    var tokenSetup by remember { mutableStateOf(false) }
    var addingRss by remember { mutableStateOf(false) }
    var collectedOpen by remember { mutableStateOf(false) }
    var collectionLogOpen by remember { mutableStateOf(false) }
    var accountsOpen by remember { mutableStateOf(false) }
    /** The layout sheet: for the feed on screen, or (true) the default for every feed. */
    var layoutFor by remember { mutableStateOf<Boolean?>(null) }
    val service = session.service
    val links = session.links
    val naming = service.naming
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val onMessage: (String) -> Unit = { message -> scope.launch { snackbar.showSnackbar(message) } }

    // Reddit blocking Lurk's browser: Reddit pages open in Chrome tabs instead.
    val inChrome = session.inChrome
    val goHome: () -> Unit = { if (inChrome) session.openInChrome(RedditAccess.Urls.HOME) else session.reset(session.feed(null)) }

    // Back in the app after a while: an RSS feed checks for new posts, and Home mixes in subreddits' while open.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, session) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> session.onResume()
                Lifecycle.Event.ON_PAUSE -> session.onPause()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            session.onPause()
        }
    }
    val goCommunity: (String) -> Unit = { name ->
        if (inChrome) session.openInChrome(RedditAccess.Urls.community(name)) else session.reset(session.feed(name))
    }
    // RSS can't list communities; Reddit's own page can.
    val goDiscover: () -> Unit = { if (session.webInChrome) session.openInChrome(RedditAccess.Urls.COMMUNITIES) else session.reset(session.discover()) }

    val handlers = remember(session) {
        PostHandlers(
            openThread = { post ->
                session.stats.recordThread()
                // Reading a post takes it off the Read later shelf.
                session.readLater.remove(post.name)?.let { taken ->
                    scope.launch {
                        val undo = snackbar.showSnackbar("Taken off Read later", actionLabel = "Undo", duration = androidx.compose.material3.SnackbarDuration.Short)
                        if (undo == SnackbarResult.ActionPerformed) session.readLater.restore(taken)
                    }
                }
                if (session.webInChrome) session.openWeb(post.shareUrl ?: session.links.thread(post.threadRef))
                else session.push(session.thread(post.threadRef, post))
            },
            openLink = { url -> session.openLink(url) },
            openImage = { url, preview ->
                session.viewingPreview = preview?.takeIf { it != url }
                session.viewingImage = url
            },
            openCommunity = { name ->
                if (session.inChrome) session.openInChrome(RedditAccess.Urls.community(name)) else session.push(session.feed(name))
            },
            openUser = { name -> session.openUser(name) },
            openRef = { ref -> if (session.webInChrome) session.openWeb(session.links.thread(ref)) else session.push(session.thread(ref)) },
            openOnWeb = { post -> session.openWeb(session.links.thread(post.threadRef)) },
            share = { post -> sharePost(context, post, session.prefs.tidy(session.links.share(post))) },
            openVideo = { post, startMs -> session.openVideo(post, startMs) },
            inlineVideo = InlineVideo(),
            openArticle = { post -> session.openArticle(post.url, post.title.takeIf { it.isNotBlank() }) },
            openReader = { post -> session.openReader(post.url, post.title.takeIf { it.isNotBlank() }) },
            toggleLater = { post ->
                val added = session.readLater.toggle(post)
                scope.launch {
                    val undo = snackbar.showSnackbar(
                        if (added) "Saved to Read later" else "Taken off Read later",
                        actionLabel = "Undo",
                        duration = androidx.compose.material3.SnackbarDuration.Short,
                    )
                    if (undo == SnackbarResult.ActionPerformed) session.readLater.toggle(post)
                }
            },
            isLater = { name -> name in session.readLater },
        )
    }

    /** The web address of what's on screen, for "View on web" and "Open in browser". */
    val currentUrl: String? = when (screen) {
        is FeedScreen -> screen.webUrl
        is ThreadScreen -> screen.webUrl
        is DiscoverScreen -> screen.webUrl
        is GamesScreen -> screen.webUrl
        is PersonScreen -> screen.webUrl
        is WebScreen -> browser.url
        is ReaderScreen -> screen.article?.url ?: screen.url
        is SettingsScreen, is ReadLaterScreen -> null
    }
    val webBack = screen is WebScreen && browser.canGoBack

    // From a community picked in the bottom bar, Back goes Home before leaving the app.
    val backToHome = session.stack.size == 1 &&
        ((screen is FeedScreen && screen.community != null) || screen is DiscoverScreen || screen is ReadLaterScreen)
    BackHandler(enabled = debugOpen || webBack || session.stack.size > 1 || backToHome) {
        when {
            debugOpen -> debugOpen = false
            webBack -> browser.goBack()
            backToHome -> session.reset(session.feed(null))
            else -> session.pop()
        }
    }

    // The top bar slides away while scrolling down a list and comes back on the way up.
    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()
    /** "c/linux" rather than "c/linux@lemmy.ml", unless a subscription shares the name. */
    fun shortCommunity(name: String) = naming.community(naming.chip(name, account.communities))
    val merged = (screen as? FeedScreen)?.community?.let(account::mergedFor)
    val title = when (screen) {
        is FeedScreen -> merged?.let { naming.community(it.label) } ?: screen.community
            ?.takeIf { c -> service.fixedFeeds.none { it.community == c } }
            ?.let(::shortCommunity)
            ?: screen.label
        is ThreadScreen -> screen.post?.let { post -> post.community?.let(::shortCommunity) } ?: "Comments"
        is DiscoverScreen -> "Discover"
        is GamesScreen -> shortCommunity(screen.community) + " scores"
        is PersonScreen -> screen.person?.displayName ?: screen.name.substringBefore('@')
        is WebScreen -> links.locate(browser.url).label
        is ReaderScreen -> "Reader"
        is SettingsScreen -> screen.page.title
        is ReadLaterScreen -> "Read later"
    }.let { if (inChrome) "Reddit" else it }
    val titleCommunity = when (screen) {
        is FeedScreen -> merged?.label ?: screen.community?.let { c ->
            service.fixedFeeds.firstOrNull { it.community == c }?.label?.lowercase() ?: c
        }
        is ThreadScreen -> screen.post?.community
        is GamesScreen -> screen.community
        is DiscoverScreen, is PersonScreen, is WebScreen, is ReaderScreen, is SettingsScreen, is ReadLaterScreen -> null
    }?.takeIf { !inChrome }

    val selectedFeed: String? = when (screen) {
        is FeedScreen -> if (screen.community == null) HOME_KEY else screen.community.lowercase()
        is ThreadScreen -> screen.post?.community?.lowercase()
        is DiscoverScreen -> DISCOVER_KEY
        is GamesScreen -> screen.community.lowercase()
        is WebScreen -> links.locate(browser.url).let { if (it.isHome) HOME_KEY else it.community }
        is ReadLaterScreen -> LATER_KEY
        is ReaderScreen, is SettingsScreen, is PersonScreen -> null
    }
    // Tapping the title on a post (or a community's web page) opens that community's feed.
    val titleTarget: String? = when (screen) {
        is FeedScreen -> null
        is ThreadScreen -> screen.post?.community
        is DiscoverScreen -> null
        // Tapping the title goes to the community's posts.
        is GamesScreen -> screen.community
        is WebScreen -> links.locate(browser.url).community
        is PersonScreen, is ReaderScreen, is SettingsScreen, is ReadLaterScreen -> null
    }?.takeIf { !inChrome }

    fun toggleSubscription(community: String) {
        val label = naming.community(community)
        if (!session.isSubscribed(community)) {
            session.setSubscribed(community, true) { onMessage("Subscribed to $label") }
            return
        }
        session.setSubscribed(community, false) {
            scope.launch {
                val undo = snackbar.showSnackbar("Unsubscribed from $label", actionLabel = "Undo")
                if (undo == SnackbarResult.ActionPerformed) session.setSubscribed(community, true)
            }
        }
    }

    fun toggleFollow(name: String) {
        val label = naming.user(name)
        if (!session.isFollowing(name)) {
            onMessage(
                if (session.setFollowing(name, true)) "Following $label. Their new posts come up on Home."
                else "You can follow up to ${app.lurk.data.FollowedPosts.MAX_PEOPLE} people.",
            )
            return
        }
        session.setFollowing(name, false)
        scope.launch {
            val undo = snackbar.showSnackbar("Unfollowed $label", actionLabel = "Undo")
            if (undo == SnackbarResult.ActionPerformed) session.setFollowing(name, true)
        }
    }

    fun openSettings(page: SettingsPage = SettingsPage.Main) = session.push(session.settings(page))

    layoutFor?.let { forDefault ->
        val feed = session.current as? FeedScreen
        if (!forDefault && feed == null) {
            layoutFor = null
        } else {
            LayoutSheet(
                current = if (forDefault) session.prefs.defaultLayout else feed!!.layout,
                feedName = if (forDefault) "every feed without its own" else title,
                onPick = { layout ->
                    if (forDefault) {
                        session.prefs.changeDefaultLayout(layout)
                        // Feeds without a layout of their own follow the new default.
                        session.stack.filterIsInstance<FeedScreen>()
                            .filter { account.layouts[layoutKey(it.community)] == null }
                            .forEach { it.useLayout(layout) }
                    } else {
                        feed!!.changeLayout(layout)
                    }
                },
                onDismiss = { layoutFor = null },
            )
        }
    }

    if (accountsOpen) {
        AccountSheet(
            current = account,
            accounts = store.visibleAccounts,
            hidden = { store.needsPin(it.id) },
            multiProfile = store.multiProfile,
            syncing = session.syncing,
            syncProblem = session.syncProblem.takeIf { !inChrome },
            authNote = if (inChrome) "Reddit is blocking Lurk's built-in browser, so Reddit opens in Chrome. Your account is fine." else session.authNote,
            actions = AccountActions(
                signIn = { session.signIn() },
                retrySync = { session.requestSync() },
                switchTo = { store.setActive(it.id) },
                signInTo = { a ->
                    store.requestLogin(a.id) // the new session opens on its sign-in page
                    store.setActive(a.id)
                },
                addReddit = {
                    if (!account.signedIn && !account.expired && account.kind == ServiceKind.Reddit) {
                        session.signIn() // reuse this empty slot
                    } else {
                        val added = store.add(ServiceKind.Reddit)
                        store.requestLogin(added.id)
                        store.setActive(added.id)
                    }
                },
                addRedditRss = { addingRss = true },
                addCollected = {
                    val existing = store.accounts.firstOrNull { it.kind == ServiceKind.RedditLocal }
                    if (existing != null) store.setActive(existing.id) else collectedOpen = true
                },
                editCollected = { collectedOpen = true },
                openCollectionLog = { collectionLogOpen = true },
                addLemmy = { addingLemmy = true },
                addBluesky = { addingBluesky = true },
                setNsfw = { on -> store.update(account.id) { it.copy(showNsfw = on) } },
                setPin = { settingPin = true },
                removePin = { confirmRemovePin = true },
                signOut = { confirmSignOut = true },
                setStandardReddit = { on -> store.changeStandardReddit(on) },
                openSettings = { openSettings() },
                setHideSeen = { on ->
                    store.update(account.id) { it.copy(hideSeen = on) }
                    // Show the change on the feed you're on.
                    (session.current as? FeedScreen)?.refresh(pulled = false)
                },
            ),
            standardReddit = store.standardReddit,
            onDismiss = { accountsOpen = false },
        )
    }

    if (subredditsOpen) {
        SubredditSheet(
            subreddits = account.communities,
            naming = naming,
            fixedFeeds = service.fixedFeeds,
            selected = selectedFeed,
            homeKey = HOME_KEY,
            discoverKey = DISCOVER_KEY,
            signedIn = account.username != null,
            syncing = session.syncing,
            onHome = goHome,
            onSubreddit = goCommunity,
            onDiscover = goDiscover,
            onSignIn = { session.signIn() },
            onDismiss = { subredditsOpen = false },
            people = account.followed,
            onPerson = { name -> session.openUser(name) },
            onFindPeople = if (!service.hasProfiles) null else ({ text ->
                session.reset(session.discover().also { it.findPeople(text) })
            }),
        )
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                scrollBehavior = scrollBehavior,
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    scrolledContainerColor = MaterialTheme.colorScheme.background,
                ),
                navigationIcon = {
                    if (session.stack.size > 1) {
                        IconButton(onClick = { session.pop() }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    }
                },
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = if (titleTarget != null) {
                            Modifier
                                .clip(CircleShape)
                                .clickable(onClickLabel = "Open ${naming.community(titleTarget)}") {
                                    session.push(session.feed(titleTarget))
                                }
                                .padding(end = 6.dp)
                        } else {
                            Modifier
                        },
                    ) {
                        if (titleCommunity != null) {
                            Avatar(naming.label(titleCommunity), 30.dp)
                            Spacer(Modifier.width(10.dp))
                        }
                        Text(
                            title,
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (titleTarget != null) {
                            Icon(
                                LurkIcons.Chevron, null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = 2.dp).size(18.dp),
                            )
                        }
                    }
                },
                actions = {
                    if (!inChrome && screen is FeedScreen && session.canSubscribe(screen.community)) {
                        val community = screen.community!!
                        val subscribed = session.isSubscribed(community)
                        JoinButton(
                            subscribed,
                            description = if (subscribed) "Unsubscribe from ${naming.community(community)}"
                                else "Subscribe to ${naming.community(community)}",
                            onClick = { toggleSubscription(community) },
                        )
                    }
                    if (screen is PersonScreen) screen.person?.let { person ->
                        if (person.name.equals(account.username, ignoreCase = true)) return@let
                        val following = session.isFollowing(person.name)
                        JoinButton(
                            following,
                            description = (if (following) "Unfollow " else "Follow ") + naming.user(person.name),
                            label = "Follow",
                            onClick = { toggleFollow(person.name) },
                        )
                    }
                    if (screen is ReaderScreen) {
                        IconButton(onClick = { session.openReaderOriginal(screen) }) {
                            Icon(LurkIcons.External, contentDescription = "Open the original")
                        }
                        return@TopAppBar
                    }
                    if (screen is SettingsScreen) return@TopAppBar
                    if (!inChrome) when (screen) {
                        is FeedScreen -> screen.sort?.let { sort ->
                            SortMenu(sort.label, service.feedSorts, { it.label }) { screen.changeSort(it) }
                        }
                        is ThreadScreen -> screen.sort?.let { sort ->
                            SortMenu(sort.label, service.commentSorts, { it.label }) { screen.changeSort(it) }
                        }
                        is DiscoverScreen -> screen.sort?.let { sort ->
                            SortMenu(sort.label, service.discoverSorts, { it.label }) { screen.changeSort(it) }
                        }
                        is PersonScreen -> screen.sort?.let { sort ->
                            SortMenu(sort.label, service.personSorts, { it.label }) { screen.changeSort(it) }
                        }
                        else -> Unit
                    }
                    AccountButton(
                        current = account,
                        attention = account.expired || (session.syncProblem != null && !inChrome) || store.visibleAccounts.any { it.expired && !it.locked },
                        onClick = { accountsOpen = true },
                    )
                    OverflowMenu(
                        syncing = session.syncing,
                        onRefresh = {
                            when (screen) {
                                is FeedScreen -> screen.refresh()
                                is ThreadScreen -> screen.load()
                                is DiscoverScreen -> screen.refresh()
                                is GamesScreen -> screen.load(refresh = true)
                                is PersonScreen -> screen.refresh()
                                is WebScreen -> browser.reload()
                                is ReaderScreen -> screen.load()
                                is SettingsScreen, is ReadLaterScreen -> Unit
                            }
                        },
                        onLayout = (screen as? FeedScreen)?.takeIf { !inChrome && !(session.isRss && !account.signedIn) }?.let { f ->
                            { layoutFor = false }
                        },
                        layoutLabel = (screen as? FeedScreen)?.layout?.label,
                        onSettings = { openSettings() },
                        onSync = { session.requestSync() },
                        onInbox = links.inbox?.let { inbox -> { session.openWeb(inbox) } },
                        onViewOnWeb = if (screen is WebScreen || currentUrl == null) null else ({ currentUrl.let(session::openWeb) }),
                        onScores = (screen as? FeedScreen)?.community
                            ?.takeIf { !inChrome && session.canShowGames(it) }
                            ?.let { community -> { session.push(session.games(community)) } },
                        onOpenOutside = { currentUrl?.let { openExternal(context, Uri.parse(session.prefs.tidy(it))) } },
                        onDebug = { debugOpen = true },
                        update = updater?.state,
                        onUpdates = updater?.let { u ->
                            {
                                if (u.available == null) u.startCheck()
                                onUpdates()
                            }
                        },
                    )
                },
            )
        },
        bottomBar = {
            // Reading an article or changing settings gets the whole screen.
            if (screen is ReaderScreen || screen is SettingsScreen) return@Scaffold
            SubredditBar(
                account = account,
                laterCount = session.readLater.items.size,
                onLater = { if (session.isRss && !account.signedIn) session.signIn() else session.reset(ReadLaterScreen()) },
                naming = naming,
                fixedFeeds = service.fixedFeeds,
                selected = selectedFeed,
                syncing = session.syncing,
                onHome = goHome,
                onSubreddit = goCommunity,
                onDiscover = goDiscover,
                onSignIn = { session.signIn() },
                onOpenAll = { subredditsOpen = true },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Box(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding)
                .imePadding(),
        ) {
            if (session.isRss && !account.signedIn && screen is FeedScreen) {
                RssSignInView(onSignIn = { session.signIn() })
            } else if (inChrome) {
                RedditChromeView(
                    subreddits = account.communities,
                    onOpen = session::openInChrome,
                    onRetry = { session.retryLurkBrowser() },
                    onSetUpRss = { addingRss = true },
                )
            } else key(screen) {
                when (screen) {
                    is FeedScreen -> {
                        val scores = screen.community?.takeIf { session.canShowGames(it) }
                        session.activity.version // a feed's first page can show it's gone quiet
                        val quiet = screen.community
                            ?.takeIf { c -> !service.isMixed(c) && !session.isMerged(c) && session.isSubscribed(c) }
                            ?.let { c -> session.activity.of(c) }
                            ?.takeIf { app.lurk.data.CommunityActivity.health(it) == app.lurk.data.Health.Quiet }
                        FeedView(
                            screen, session.actions, handlers,
                            onViewOnWeb = { session.openWeb(screen.webUrl) },
                            budget = screen.budget,
                            onBudgetSettings = { openSettings() },
                            onEditMutes = { openSettings(SettingsPage.Mutes) },
                            header = if (!session.isRss && scores == null && quiet == null) null else ({
                                Column {
                                    if (session.isRss) RssFeedHeader(screen)
                                    if (quiet != null) QuietBanner(quiet.newestPost) { openSettings(SettingsPage.Health) }
                                    if (scores != null) ScoreboardBanner(screen) { session.push(session.games(scores)) }
                                }
                            }),
                        )
                    }
                    is ThreadScreen -> ThreadView(screen, session.actions, handlers, onMessage)
                    is DiscoverScreen -> DiscoverView(
                        screen,
                        signedIn = account.username != null,
                        activeLabel = if (service.kind == ServiceKind.Reddit) "online" else "active this week",
                        onOpen = { name -> session.push(session.feed(name)) },
                        onPerson = { name -> session.openUser(name) },
                        onMessage = onMessage,
                        joinedElsewhere = { name -> session.joinedElsewhere(name)?.label },
                        onMergeAll = if (service.kind != ServiceKind.Lemmy) null else ({ info ->
                            val label = info.name.substringBefore('@')
                            session.merge(label, listOf(info.name) + info.copies.map { it.name })
                            onMessage("Joined ${info.copies.size + 1} copies as ${naming.community(label)}")
                        }),
                    )
                    is GamesScreen -> GamesView(screen, handlers)
                    is PersonScreen -> PersonView(screen, session.actions, handlers, onViewOnWeb = { session.openWeb(screen.webUrl) })
                    is WebScreen -> WebPage(screen, browser)
                    is ReaderScreen -> ReaderView(
                        screen,
                        onLink = { url -> session.openLink(url) },
                        onImage = { url -> session.viewingPreview = null; session.viewingImage = url },
                        onOriginal = { session.openReaderOriginal(screen) },
                    )
                    is ReadLaterScreen -> ReadLaterView(
                        screen, session.readLater, session.actions, handlers,
                        onOpen = { item -> handlers.openThread(item.post) },
                        onRemoved = { item ->
                            session.readLater.remove(item.post.name)
                            scope.launch {
                                val undo = snackbar.showSnackbar("Taken off Read later", actionLabel = "Undo", duration = androidx.compose.material3.SnackbarDuration.Short)
                                if (undo == SnackbarResult.ActionPerformed) session.readLater.restore(item)
                            }
                        },
                        onClear = { confirmClearLater = true },
                    )
                    is SettingsScreen -> SettingsView(
                        screen,
                        SettingsState(
                            account = account,
                            prefs = session.prefs,
                            stats = session.stats,
                            activity = session.activity,
                            health = session.health,
                            multiProfile = store.multiProfile,
                            standardReddit = store.standardReddit,
                            build = remember { buildNumber(context) },
                        ),
                        SettingsActions(
                            open = { page -> openSettings(page) },
                            setNsfw = { on -> store.update(account.id) { it.copy(showNsfw = on) } },
                            setHideSeen = { on -> store.update(account.id) { it.copy(hideSeen = on) } },
                            setPin = { settingPin = true },
                            removePin = { confirmRemovePin = true },
                            setMutes = { rules -> session.setMutes(rules) },
                            pickDefaultLayout = { layoutFor = true },
                            setStandardReddit = { on -> store.changeStandardReddit(on) },
                            checkUpdates = updater?.let { u -> { if (u.available == null) u.startCheck(); onUpdates() } },
                            openDebug = { debugOpen = true },
                            openCommunity = { name -> session.push(session.feed(name)) },
                            switchCommunity = { from, to ->
                                session.setSubscribed(to, true)
                                session.setSubscribed(from, false)
                                onMessage("Switched to ${naming.community(to)}")
                            },
                            merge = { label, members ->
                                session.merge(label, members)
                                onMessage("${naming.community(label)} now reads ${members.size} copies")
                            },
                            unmerge = { key -> session.unmerge(key) },
                        ),
                    )
                }
            }
            EngineHost(
                log = service.log,
                engineView = service.engineView,
                open = debugOpen,
                syncing = session.syncing,
                onSync = { session.requestSync() },
                onTestRss = { rssSetup = true }, // public feeds: no Reddit sign-in needed
                rssTesting = session.rssTesting,
                onTestToken = { tokenSetup = true },
                tokenTesting = session.tokenTesting,
                onClose = { debugOpen = false },
            )
        }
    }

    session.viewingImage?.let { url ->
        ImageViewer(url, session.viewingPreview, onClose = { session.viewingImage = null })
    }

    session.playingFile?.let { stream ->
        VideoPlayer(
            stream,
            onClose = {
                session.playingFile = null
                Sloota.stoppingPoint("video_closed")
            },
            onOpenOnWeb = {
                session.playingFile = null
                stream.mp4Url?.let { openExternal(context, Uri.parse(it)) }
            },
        )
    }

    session.sheetUrl?.let { url ->
        VideoSheet(
            url,
            isolateScript = session.scripts.isolate,
            onClose = {
                session.sheetUrl = null
                Sloota.stoppingPoint("video_closed")
            },
            onOpenOutside = { uri ->
                session.sheetUrl = null
                openExternal(context, uri)
            },
        )
    }

    session.playingVideo?.let { post ->
        val media = post.media as? PostMedia.Video
        val stream = media?.stream
        val embed = media?.embed
        when {
            stream != null -> VideoPlayer(
                stream,
                startMs = session.playingVideoStartMs,
                onClose = {
                    session.playingVideo = null
                    Sloota.stoppingPoint("video_closed")
                },
                onOpenOnWeb = {
                    session.playingVideo = null
                    session.openWeb(links.thread(post.threadRef))
                },
            )
            embed != null -> EmbedPlayer(
                embed,
                siteName = embed.provider ?: post.domain.removePrefix("www."),
                onClose = {
                    session.playingVideo = null
                    Sloota.stoppingPoint("video_closed")
                },
                onOpenSite = {
                    session.playingVideo = null
                    openExternal(context, Uri.parse(post.url))
                },
                onExternalLink = { uri -> openExternal(context, uri) },
            )
        }
    }

    if (collectionLogOpen) CollectionLogDialog(onClose = { collectionLogOpen = false })

    if (collectedOpen) {
        val editing = account.kind == ServiceKind.RedditLocal
        CollectedDialog(
            subreddits = if (editing) account.communities else emptyList(),
            cellularOnWifi = LocalFeedSync.cellularOnWifi(context),
            onSave = { subs, onWifi ->
                collectedOpen = false
                val sorted = subs.sortedBy { it.lowercase() }
                if (editing) {
                    store.update(account.id) { it.copy(communities = sorted) }
                    session.reset(session.feed(null))
                } else {
                    val added = store.add(ServiceKind.RedditLocal) {
                        it.copy(username = COLLECTED_NAME, knownAs = COLLECTED_NAME, communities = sorted)
                    }
                    store.setActive(added.id)
                }
                LocalFeedSync.setCellularOnWifi(context, onWifi)
                LocalFeedSync.update(context.applicationContext)
                LocalFeedSync.collectSoon(context)
            },
            onCancel = { collectedOpen = false },
        )
    }

    if (addingRss) {
        RssLinkDialog(
            knownUser = null,
            suggested = RssProbe.savedFrontPage(context),
            onSave = { link ->
                addingRss = false
                val user = RedditRssService.userOf(link)
                val existing = store.accounts.firstOrNull {
                    it.kind == ServiceKind.RedditRss && (it.username ?: it.knownAs).equals(user, ignoreCase = true)
                }
                if (existing?.id == account.id) {
                    session.onRssLinked(link)
                } else if (existing != null) {
                    store.update(existing.id) { it.copy(username = user, knownAs = user, token = link) }
                    store.setActive(existing.id)
                    onMessage("${existing.label} is already added, switched to it")
                } else if (!account.signedIn && !account.expired && account.kind == ServiceKind.RedditRss) {
                    session.onRssLinked(link) // fill this empty slot
                } else {
                    val added = store.add(ServiceKind.RedditRss) { it.copy(username = user, knownAs = user, token = link) }
                    store.setActive(added.id)
                }
            },
            onCancel = { addingRss = false },
        )
    }

    if (session.signingIn && service.kind == ServiceKind.RedditRss) {
        RssLinkDialog(
            knownUser = account.knownAs,
            suggested = account.token ?: RssProbe.savedFrontPage(context),
            onSave = { link -> session.onRssLinked(link) },
            onCancel = { session.signingIn = false },
        )
    } else if (session.signingIn && service.kind == ServiceKind.Bluesky) {
        BlueskyLoginDialog(
            knownHandle = account.knownAs,
            onSignedIn = { login -> session.onBlueskySignedIn(login) },
            onCancel = { session.signingIn = false },
        )
    } else if (session.signingIn) {
        LemmyLoginDialog(
            instance = account.instance,
            knownUser = account.knownAs,
            onSignedIn = { _, username, token -> session.onSignedIn(username, token) },
            onCancel = { session.signingIn = false },
        )
    }
    if (addingLemmy) {
        LemmyLoginDialog(
            instance = null,
            onSignedIn = { instance, username, token ->
                addingLemmy = false
                val existing = store.accounts.firstOrNull {
                    it.kind == ServiceKind.Lemmy && it.instance == instance &&
                        (it.username ?: it.knownAs).equals(username, ignoreCase = true)
                }
                if (existing?.id == account.id) {
                    session.onSignedIn(username, token) // this account, signed back in
                } else if (existing != null) {
                    store.update(existing.id) { it.copy(username = it.username ?: username, knownAs = username, token = token) }
                    store.setActive(existing.id)
                    onMessage("${existing.label} is already added, switched to it")
                } else {
                    val added = store.add(ServiceKind.Lemmy) {
                        it.copy(username = username, instance = instance, token = token)
                    }
                    store.setActive(added.id)
                }
            },
            onCancel = { addingLemmy = false },
        )
    }

    if (addingBluesky) {
        BlueskyLoginDialog(
            knownHandle = null,
            onSignedIn = { login ->
                addingBluesky = false
                val existing = store.accounts.firstOrNull {
                    it.kind == ServiceKind.Bluesky && (it.username ?: it.knownAs).equals(login.handle, ignoreCase = true)
                }
                if (existing?.id == account.id) {
                    session.onBlueskySignedIn(login) // this account, signed back in
                } else if (existing != null) {
                    store.update(existing.id) {
                        it.copy(
                            username = it.username ?: login.handle, knownAs = login.handle, instance = login.pds,
                            token = login.accessToken, refreshToken = login.refreshToken,
                        )
                    }
                    store.setActive(existing.id)
                    onMessage("${existing.label} is already added, switched to it")
                } else {
                    val added = store.add(ServiceKind.Bluesky) {
                        it.copy(
                            username = login.handle, knownAs = login.handle, instance = login.pds,
                            token = login.accessToken, refreshToken = login.refreshToken,
                        )
                    }
                    store.setActive(added.id)
                }
            },
            onCancel = { addingBluesky = false },
        )
    }

    if (tokenSetup) {
        val own = session.loginCookie
        TokenTestDialog(
            hasOwnCookie = own != null,
            onRun = { pasted ->
                tokenSetup = false
                val cookie = pasted ?: own
                if (cookie != null) session.testToken(cookie, if (pasted != null) "a pasted cookie" else "this account's sign-in")
            },
            onCancel = { tokenSetup = false },
        )
    }

    if (rssSetup) {
        RssTestDialog(
            saved = RssProbe.savedFrontPage(context),
            onRun = { frontPage ->
                rssSetup = false
                RssProbe.saveFrontPage(context, frontPage)
                session.testRss(frontPage)
            },
            onCancel = { rssSetup = false },
        )
    }

    if (settingPin) {
        SetPinDialog(
            username = account.username ?: account.knownAs,
            onSet = { pin ->
                settingPin = false
                store.setPin(account.id, pin)
                onMessage("PIN set. Switching to this account will ask for it.")
            },
            onCancel = { settingPin = false },
        )
    }
    if (confirmRemovePin) {
        AlertDialog(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            onDismissRequest = { confirmRemovePin = false },
            title = { Text("Remove the PIN?") },
            text = { Text("Anyone using this phone will be able to switch to ${account.label ?: "this account"}.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmRemovePin = false
                    store.clearPin(account.id)
                }) { Text("Remove", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmRemovePin = false }) { Text("Cancel") } },
        )
    }

    if (confirmClearLater) {
        AlertDialog(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            onDismissRequest = { confirmClearLater = false },
            title = { Text("Clear Read later?") },
            text = { Text("All ${session.readLater.items.size} posts come off the shelf. They're still on the site.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmClearLater = false
                    session.readLater.clear()
                }) { Text("Clear", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmClearLater = false }) { Text("Cancel") } },
        )
    }

    if (confirmSignOut) {
        AlertDialog(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            onDismissRequest = { confirmSignOut = false },
            title = { Text(if (account.signedIn) "Sign out of ${account.label}?" else "Remove ${account.label ?: "this account"}?") },
            text = { Text("This removes the account from Lurk on this phone. You can add it again any time.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmSignOut = false
                    session.signOut()
                }) { Text(if (account.signedIn) "Sign out" else "Remove", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmSignOut = false }) { Text("Cancel") }
            },
        )
    }
}

private const val HOME_KEY = ":home" // can't clash with a community name
private const val DISCOVER_KEY = ":discover"
private const val LATER_KEY = ":later"

/** The installed build number, for Settings. */
private fun buildNumber(context: Context): String? = runCatching {
    val info = context.packageManager.getPackageInfo(context.packageName, 0)
    (if (android.os.Build.VERSION.SDK_INT >= 28) info.longVersionCode else @Suppress("DEPRECATION") info.versionCode.toLong()).toString()
}.getOrNull()

/**
 * The visible WebView, for a [WebScreen]. Several web screens can be on the stack but
 * share one WebView, so each remembers where it was and reloads that when it's back on top.
 */
@Composable
private fun BoxScope.WebPage(screen: WebScreen, browser: BrowserController) {
    DisposableEffect(screen) {
        if (browser.url != screen.url) browser.openFresh(screen.url)
        onDispose { browser.url?.let { screen.url = it } }
    }
    AndroidView(
        factory = { browser.webView.detached() },
        modifier = Modifier.fillMaxSize(),
    )
    if (browser.progress in 1..99) {
        LinearProgressIndicator(
            progress = { browser.progress / 100f },
            modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter),
        )
    }
}

@Composable
private fun <T> SortMenu(label: String, options: List<T>, name: (T) -> String, onPick: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .padding(horizontal = 2.dp)
                .clip(CircleShape)
                .clickable(onClickLabel = "Sort: $label") { open = true }
                .padding(start = 10.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
        ) {
            Text(
                label,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 96.dp),
            )
            Icon(
                LurkIcons.ChevronDown, null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 2.dp).size(16.dp),
            )
        }
        LurkMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { option ->
                val current = name(option) == label
                DropdownMenuItem(
                    text = { Text(name(option), fontWeight = if (current) FontWeight.SemiBold else null) },
                    trailingIcon = if (current) ({ Icon(LurkIcons.Check, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary) }) else null,
                    onClick = {
                        open = false
                        onPick(option)
                    },
                )
            }
        }
    }
}

/** A dropdown with Lurk's rounded panel look. */
@Composable
private fun LurkMenu(expanded: Boolean, onDismissRequest: () -> Unit, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        shape = RoundedCornerShape(18.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 0.dp,
        shadowElevation = 8.dp,
        modifier = Modifier.widthIn(min = 200.dp),
        content = content,
    )
}

/** Join or leave the community on screen, or follow the person. */
@Composable
private fun JoinButton(subscribed: Boolean, description: String, label: String = "Join", onClick: () -> Unit) {
    Surface(
        shape = CircleShape,
        color = if (subscribed) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.inverseSurface,
        contentColor = if (subscribed) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.inverseOnSurface,
        modifier = Modifier
            .padding(horizontal = 4.dp)
            .height(32.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .semantics { contentDescription = description },
    ) {
        // Joined is just a check, leaving the title room; Join spells itself out.
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = if (subscribed) Modifier.size(32.dp).wrapContentSize() else Modifier.padding(start = 10.dp, end = 12.dp),
        ) {
            Icon(if (subscribed) LurkIcons.Check else LurkIcons.Plus, null, Modifier.size(16.dp))
            if (!subscribed) {
                Text(label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 4.dp))
            }
        }
    }
}

@Composable
private fun OverflowMenu(
    syncing: Boolean,
    onRefresh: () -> Unit,
    onSync: () -> Unit,
    /** Null when the site has no inbox page. */
    onInbox: (() -> Unit)?,
    /** Null when already on the web. */
    onViewOnWeb: (() -> Unit)?,
    /** Opens the community's scoreboard; null where there isn't one. */
    onScores: (() -> Unit)?,
    onOpenOutside: () -> Unit,
    onDebug: () -> Unit,
    /** Opens the layout sheet for the feed on screen; null elsewhere. */
    onLayout: (() -> Unit)? = null,
    layoutLabel: String? = null,
    onSettings: () -> Unit = {},
    update: UpdateState?,
    /** Null where updates aren't offered (previews). */
    onUpdates: (() -> Unit)?,
) {
    var open by remember { mutableStateOf(false) }
    val updateWaiting = update is UpdateState.Available || update is UpdateState.Downloading || update is UpdateState.Installing
    Box {
        IconButton(onClick = { open = true }) {
            Box {
                Icon(Icons.Default.MoreVert, contentDescription = if (updateWaiting) "More, update available" else "More")
                if (updateWaiting) AttentionDot(Modifier.align(Alignment.TopEnd), 9.dp)
            }
        }
        LurkMenu(expanded = open, onDismissRequest = { open = false }) {
            if (onUpdates != null && updateWaiting) {
                DropdownMenuItem(
                    text = {
                        Text(
                            when (update) {
                                is UpdateState.Downloading -> "Downloading update… ${update.progress?.let { "${(it * 100).toInt()}%" } ?: ""}"
                                is UpdateState.Installing -> "Installing update…"
                                is UpdateState.Available -> "Update to build ${update.release.build}"
                                else -> "Update"
                            },
                            color = MaterialTheme.colorScheme.primary,
                        )
                    },
                    leadingIcon = { MenuIcon(LurkIcons.Download, MaterialTheme.colorScheme.primary) },
                    onClick = { open = false; onUpdates() },
                )
                MenuDivider()
            }
            DropdownMenuItem(text = { Text("Refresh") }, leadingIcon = { MenuIcon(LurkIcons.Refresh) }, onClick = { open = false; onRefresh() })
            if (onLayout != null) {
                DropdownMenuItem(
                    text = { Text("Layout") },
                    trailingIcon = layoutLabel?.let { { Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) } },
                    leadingIcon = { MenuIcon(LurkIcons.Layout) },
                    onClick = { open = false; onLayout() },
                )
            }
            if (onScores != null) {
                DropdownMenuItem(text = { Text("Scoreboard") }, leadingIcon = { MenuIcon(LurkIcons.Scores) }, onClick = { open = false; onScores() })
            }
            DropdownMenuItem(
                text = { Text(if (syncing) "Syncing subscriptions…" else "Sync subscriptions") },
                enabled = !syncing,
                leadingIcon = { MenuIcon(LurkIcons.List) },
                onClick = { open = false; onSync() },
            )
            if (onInbox != null) {
                DropdownMenuItem(text = { Text("Inbox") }, leadingIcon = { MenuIcon(LurkIcons.Inbox) }, onClick = { open = false; onInbox() })
            }
            if (onViewOnWeb != null) {
                DropdownMenuItem(text = { Text("View on web") }, leadingIcon = { MenuIcon(LurkIcons.Globe) }, onClick = { open = false; onViewOnWeb() })
            }
            DropdownMenuItem(text = { Text("Open in browser") }, leadingIcon = { MenuIcon(LurkIcons.External) }, onClick = { open = false; onOpenOutside() })
            MenuDivider()
            if (onUpdates != null && !updateWaiting) {
                DropdownMenuItem(text = { Text("Check for updates") }, leadingIcon = { MenuIcon(LurkIcons.Download) }, onClick = { open = false; onUpdates() })
            }
            DropdownMenuItem(text = { Text("Settings") }, leadingIcon = { MenuIcon(LurkIcons.Settings) }, onClick = { open = false; onSettings() })
            DropdownMenuItem(text = { Text("Engine debug") }, leadingIcon = { MenuIcon(LurkIcons.Terminal) }, onClick = { open = false; onDebug() })
        }
    }
}

@Composable
private fun MenuIcon(icon: androidx.compose.ui.graphics.vector.ImageVector, tint: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Icon(icon, null, Modifier.size(20.dp), tint = tint)
}

@Composable
private fun MenuDivider() {
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(vertical = 4.dp))
}

@Composable
private fun SubredditBar(
    account: Account,
    /** Posts on the Read later shelf; its chip shows while there are any. */
    laterCount: Int,
    onLater: () -> Unit,
    naming: Naming,
    fixedFeeds: List<FixedFeed>,
    /** Lowercase community name, [HOME_KEY], or null. */
    selected: String?,
    syncing: Boolean,
    onHome: () -> Unit,
    onSubreddit: (String) -> Unit,
    onDiscover: () -> Unit,
    onSignIn: () -> Unit,
    /** Opens the drawer with every community. */
    onOpenAll: () -> Unit,
) {
    // A swipe up anywhere on the bar opens the drawer.
    var dragged by remember { mutableFloatStateOf(0f) }
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        shadowElevation = 12.dp,
        modifier = Modifier.draggable(
            orientation = Orientation.Vertical,
            state = rememberDraggableState { dragged += it },
            onDragStarted = { dragged = 0f },
            onDragStopped = { velocity -> if (dragged < -24f || velocity < -600f) onOpenAll() },
        ),
    ) {
        Column(Modifier.navigationBarsPadding()) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClickLabel = "All ${naming.communityNoun.plural()}", onClick = onOpenAll)
                    .padding(top = 8.dp, bottom = 4.dp),
            ) {
                Box(
                    Modifier
                        .size(width = 32.dp, height = 4.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.25f)),
                )
            }
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                item(key = "fixed:home") {
                    BarChip("Home", selected == HOME_KEY, onHome, icon = LurkIcons.Home)
                }
                items(fixedFeeds, key = { "fixed:${it.community}" }) { feed ->
                    val icon = LurkIcons.feed(feed.community)
                    BarChip(
                        feed.label, selected == feed.community.lowercase(), { onSubreddit(feed.community) },
                        icon = icon, avatar = feed.label.lowercase().takeIf { icon == null },
                    )
                }
                item(key = "fixed:discover") {
                    BarChip("Discover", selected == DISCOVER_KEY, onDiscover, icon = LurkIcons.Compass)
                }
                if (laterCount > 0 || selected == LATER_KEY) {
                    item(key = "fixed:later") {
                        BarChip("Later", selected == LATER_KEY, onLater, icon = LurkIcons.Clock, count = laterCount)
                    }
                }
                item(key = "divider") {
                    Box(
                        Modifier
                            .padding(horizontal = 4.dp)
                            .size(width = 1.dp, height = 36.dp)
                            .padding(vertical = 8.dp)
                            .background(MaterialTheme.colorScheme.outlineVariant),
                    )
                }
                when {
                    account.expired -> item(key = "hint:signin") {
                        BarChip("Signed out · Sign in again", false, onSignIn, accent = true)
                    }
                    !account.signedIn -> item(key = "hint:signin") {
                        BarChip("Sign in to see your ${naming.communityNoun.plural()}", false, onSignIn, accent = true)
                    }
                    account.communities.isEmpty() && syncing -> item(key = "hint:loading") {
                        BarChip("Loading subscriptions…", false, {})
                    }
                }
                items(account.merged, key = { "merged:" + it.key }) { m ->
                    BarChip(m.label, selected == m.key.lowercase(), { onSubreddit(m.key) }, icon = LurkIcons.Merge)
                }
                // Copies read through a merged community show once, as it.
                val inMerged = account.merged.flatMapTo(HashSet()) { m -> m.members.map { it.lowercase() } }
                items(account.communities.filter { it.lowercase() !in inMerged }, key = { "sub:" + it.lowercase() }) { name ->
                    BarChip(naming.chip(name, account.communities), selected == name.lowercase(), { onSubreddit(name) }, avatar = naming.label(name))
                }
            }
        }
    }
}

/** A pill in the bottom bar. The one on screen is inverted (dark on light, light on dark). */
@Composable
private fun BarChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    accent: Boolean = false,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    /** Shows this name's avatar before the label. */
    avatar: String? = null,
    /** A number after the label, e.g. how many posts wait in Read later. */
    count: Int = 0,
) {
    val container = when {
        selected -> MaterialTheme.colorScheme.inverseSurface
        accent -> MaterialTheme.colorScheme.primaryContainer
        else -> MaterialTheme.colorScheme.surfaceContainer
    }
    val content = when {
        selected -> MaterialTheme.colorScheme.inverseOnSurface
        accent -> MaterialTheme.colorScheme.onPrimaryContainer
        else -> MaterialTheme.colorScheme.onSurface
    }
    val leading = icon != null || avatar != null
    Surface(
        shape = CircleShape,
        color = container,
        contentColor = content,
        modifier = Modifier.height(36.dp).clip(CircleShape).clickable(onClick = onClick),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = if (leading) 8.dp else 14.dp, end = 14.dp),
        ) {
            when {
                icon != null -> Icon(icon, null, Modifier.padding(start = 2.dp).size(18.dp))
                avatar != null -> Avatar(avatar, 22.dp, tint = if (selected) content else null)
            }
            if (leading) Spacer(Modifier.width(8.dp))
            Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1)
            if (count > 0) {
                Surface(
                    shape = CircleShape,
                    color = if (selected) content.copy(alpha = 0.18f) else MaterialTheme.colorScheme.primary,
                    contentColor = if (selected) content else MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.padding(start = 6.dp),
                ) {
                    Text(
                        if (count > 99) "99+" else "$count",
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                    )
                }
            }
        }
    }
}

/**
 * Keeps the engine's WebView attached to the window (WebViews misbehave when fully
 * detached). Normally it's a 1dp invisible speck; Engine debug shows it full size
 * along with its log and last extraction result.
 */
@Composable
private fun BoxScope.EngineHost(
    log: DebugLog,
    /** The service's hidden WebView, if it has one. */
    engineView: WebView?,
    open: Boolean,
    syncing: Boolean,
    onSync: () -> Unit,
    /** Checks Reddit's RSS rate limit from this phone, from any account. */
    onTestRss: (() -> Unit)?,
    rssTesting: Boolean,
    /** Checks whether a Reddit login cookie still gets API access. */
    onTestToken: () -> Unit,
    tokenTesting: Boolean,
    onClose: () -> Unit,
) {
    if (!open) {
        if (engineView != null) {
            AndroidView(
                factory = { engineView.detached() },
                modifier = Modifier.size(1.dp).alpha(0f).align(Alignment.TopStart),
            )
        }
        return
    }
    val clipboard = LocalClipboardManager.current
    val report = buildString {
        log.lines.forEach { appendLine(it) }
        appendLine()
        append(log.lastResult ?: "No response yet.")
    }
    Surface(Modifier.fillMaxSize(), tonalElevation = 2.dp) {
        Column {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            ) {
                Text("Engine debug", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                TextButton(onClick = { clipboard.setText(AnnotatedString(report)) }) { Text("Copy") }
                TextButton(onClick = onClose) { Text("Close") }
            }
            // The tests: a row of their own that scrolls, so it fits a phone.
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
            ) {
                TextButton(onClick = onTestToken, enabled = !tokenTesting) {
                    Text(if (tokenTesting) "Testing…" else "Test sign-in")
                }
                if (onTestRss != null) {
                    TextButton(onClick = onTestRss, enabled = !rssTesting) {
                        Text(if (rssTesting) "Testing…" else "Test RSS")
                    }
                }
                TextButton(onClick = onSync, enabled = !syncing) {
                    Text(if (syncing) "Syncing…" else "Run sync")
                }
            }
            if (engineView != null) {
                AndroidView(
                    factory = { engineView.detached() },
                    modifier = Modifier.fillMaxWidth().weight(1f),
                )
                HorizontalDivider()
            }
            SelectionContainer {
                Text(
                    text = report,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (engineView != null) Modifier.height(220.dp) else Modifier.weight(1f))
                        .verticalScroll(rememberScrollState())
                        .padding(12.dp),
                )
            }
        }
    }
}

/** Shares a post's title and link through the system share sheet. */
private fun sharePost(context: Context, post: Post, link: String) {
    val send = Intent(Intent.ACTION_SEND)
        .setType("text/plain")
        .putExtra(Intent.EXTRA_SUBJECT, post.title)
        .putExtra(Intent.EXTRA_TEXT, link)
    context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

/** Web links open in a Custom Tab; mail/phone/etc. links go to whatever app handles them. */
private fun openExternal(context: Context, uri: Uri) {
    val scheme = uri.scheme?.lowercase()
    try {
        if (scheme == "http" || scheme == "https") {
            CustomTabsIntent.Builder().setShowTitle(true).build().launchUrl(context, uri)
        } else {
            context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, "No app can open this link", Toast.LENGTH_SHORT).show()
    }
}
