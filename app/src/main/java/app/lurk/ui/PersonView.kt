package app.lurk.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.lurk.data.Actions
import app.lurk.data.PersonComment
import app.lurk.data.PersonInfo
import app.lurk.data.PersonScreen
import app.lurk.data.PersonTab
import coil.compose.AsyncImage
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** A person's profile: who they are, then their posts or their comments. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PersonView(screen: PersonScreen, actions: Actions, on: PostHandlers, onViewOnWeb: () -> Unit) {
    val person = screen.person
    val tab = screen.tab
    val error = screen.error
    PullToRefreshBox(isRefreshing = false, onRefresh = { screen.refresh() }, modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            state = screen.listState,
            contentPadding = PaddingValues(top = 6.dp, bottom = 12.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            if (person != null) {
                item(key = "person") { PersonHeader(person, on) }
                item(key = "tabs") {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    ) {
                        PersonTab.entries.forEach { t -> ChoiceChip(t.label, t == tab) { screen.pick(t) } }
                    }
                }
            }
            if (tab == PersonTab.Posts) {
                items(screen.posts, key = { "p:" + it.name }) { post ->
                    // Every post here is theirs; the Follow button already says so.
                    CompositionLocalProvider(LocalFollowing provides { false }) {
                        PostCard(post, showCommunity = true, actions = actions, on = on)
                    }
                }
            } else {
                items(screen.comments, key = { "c:" + it.ref }) { PersonCommentCard(it, on) }
            }
            item(key = "footer") {
                val empty = if (tab == PersonTab.Posts) screen.posts.isEmpty() else screen.comments.isEmpty()
                when {
                    error != null && person == null -> EmptyState(
                        icon = LurkIcons.Alert,
                        title = "Couldn't load this profile",
                        body = error,
                        action = "Try again",
                        onAction = { screen.refresh() },
                        modifier = Modifier.padding(top = 48.dp),
                        secondary = { TextButton(onClick = onViewOnWeb, modifier = Modifier.padding(top = 4.dp)) { Text("View on web") } },
                    )
                    error != null -> Notice(error, "Try again", { screen.loadMore() }, Modifier.fillMaxWidth())
                    screen.ended && empty -> Notice("No ${tab.label.lowercase()} to show.", modifier = Modifier.fillMaxWidth())
                    screen.ended -> Notice("That's everything.", modifier = Modifier.fillMaxWidth())
                    else -> {
                        // In view: the list is near its end.
                        LaunchedEffect(screen, tab, screen.pages, screen.loading) { screen.loadMore() }
                        Column { repeat(if (person == null) 3 else 1) { SkeletonCard() } }
                    }
                }
            }
        }
    }
}

@Composable
private fun PersonHeader(person: PersonInfo, on: PostHandlers) {
    val naming = LocalNaming.current
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Surface(
        shape = PostCardShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 5.dp),
    ) {
        Column {
            person.banner?.let { banner ->
                AsyncImage(
                    model = banner,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxWidth().height(110.dp).clickable { on.openImage(banner, null) },
                )
            }
            Column(Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PersonAvatar(
                        person, 64.dp,
                        person.avatar?.let { url -> Modifier.clip(CircleShape).clickable { on.openImage(url, null) } } ?: Modifier,
                    )
                    Column(Modifier.padding(start = 14.dp).weight(1f)) {
                        Text(
                            person.displayName ?: person.name.substringBefore('@'),
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            naming.user(person.name),
                            style = MaterialTheme.typography.labelLarge,
                            color = muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                PersonTags(person)
                val stats = personStats(person)
                if (stats.isNotEmpty()) {
                    Text(stats, style = MaterialTheme.typography.labelMedium, color = muted, modifier = Modifier.padding(top = 10.dp))
                }
                person.bioHtml?.let { HtmlText(it, on.openLink, Modifier.padding(top = 10.dp), MaterialTheme.typography.bodyMedium) }
            }
        }
    }
}

@Composable
private fun PersonTags(person: PersonInfo) {
    if (!person.isAdmin && !person.isBot && !person.banned) return
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 10.dp)) {
        if (person.isAdmin) Tag("Admin", Color(0xFFE5484D))
        if (person.isBot) Tag("Bot", MaterialTheme.colorScheme.tertiary)
        if (person.banned) Tag("Banned", Color(0xFFE5A50A))
    }
}

private val joinedFormat = DateTimeFormatter.ofPattern("MMM yyyy")

private fun personStats(person: PersonInfo, joined: Boolean = true): String = buildList {
    person.posts?.let { add("${compact(it)} ${if (it == 1) "post" else "posts"}") }
    person.comments?.let { add("${compact(it)} ${if (it == 1) "comment" else "comments"}") }
    if (joined && person.createdUtc > 0) {
        add("Joined " + Instant.ofEpochSecond(person.createdUtc).atZone(ZoneId.systemDefault()).format(joinedFormat))
    }
}.joinToString(" · ")

/** Their picture over the lettered circle, which shows until it loads or if it can't. */
@Composable
private fun PersonAvatar(person: PersonInfo, size: Dp, modifier: Modifier = Modifier) {
    Box(modifier.size(size)) {
        Avatar(person.name, size)
        person.avatar?.let { url ->
            AsyncImage(
                model = url,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().clip(CircleShape),
            )
        }
    }
}

/** One of their comments, under the post it's on; tapping it opens it there. */
@Composable
private fun PersonCommentCard(comment: PersonComment, on: PostHandlers) {
    val naming = LocalNaming.current
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Surface(
        shape = PostCardShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 5.dp)
            .clip(PostCardShape)
            .clickable { on.openRef(comment.ref) },
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Text(comment.postTitle, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                comment.community?.let { community ->
                    Text(
                        naming.community(community),
                        style = MaterialTheme.typography.labelMedium,
                        color = muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false).clickable { on.openCommunity(community) },
                    )
                    Text(" · ", style = MaterialTheme.typography.labelMedium, color = muted)
                }
                Text(ago(comment.createdUtc), style = MaterialTheme.typography.labelMedium, color = muted, maxLines = 1)
                Text(" · ", style = MaterialTheme.typography.labelMedium, color = muted)
                Icon(LurkIcons.Upvote, null, tint = muted, modifier = Modifier.size(14.dp))
                Text(compact(comment.score), style = MaterialTheme.typography.labelMedium, color = muted, modifier = Modifier.padding(start = 3.dp))
            }
            CommentBody(
                comment.bodyHtml,
                comment.images,
                onLink = on.openLink,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

/** A person in search results. */
@Composable
internal fun PersonRow(person: PersonInfo, onOpen: () -> Unit) {
    val naming = LocalNaming.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClickLabel = "Open ${naming.user(person.name)}", onClick = onOpen)
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        PersonAvatar(person, 44.dp)
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    person.displayName ?: person.name.substringBefore('@'),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (person.isBot) Box(Modifier.padding(start = 6.dp)) { Tag("Bot", MaterialTheme.colorScheme.tertiary) }
            }
            Text(
                naming.user(person.name),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val stats = personStats(person, joined = false)
            if (stats.isNotEmpty()) {
                Text(stats, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            }
            if (person.bio.isNotBlank()) {
                Text(
                    person.bio,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** One of a few choices, filled in when picked. */
@Composable
internal fun ChoiceChip(label: String, on: Boolean, onClick: () -> Unit) {
    Surface(
        shape = CircleShape,
        color = if (on) MaterialTheme.colorScheme.inverseSurface else MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = if (on) MaterialTheme.colorScheme.inverseOnSurface else MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.height(34.dp).clip(CircleShape).clickable(onClick = onClick),
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 14.dp)) {
            Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
    }
}
