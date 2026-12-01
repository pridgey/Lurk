# Lurk

A personal Reddit and Lemmy client for Android. Reddit runs on the Reddit website instead of the API; Lemmy uses each instance's open API.

- **Native screens, fed by a hidden browser.** Feeds, posts and comment threads are native Compose screens. Their data comes from a hidden "engine" WebView that asks Reddit for the JSON version of each page (the same URL with `.json` on the end) using your own signed-in cookies. Votes and saves go through the engine the same way the old Reddit site sends them.
- **Old Reddit first, www when it has to.** The engine starts on old.reddit.com. Old Reddit now sends some accounts to its login page (`/login?reason=lor2`) even when they're signed in; when that happens the app retries on www.reddit.com and uses it from then on, for data and web pages alike.
- **Your subreddits, automatically.** The engine reads your username (`/api/me.json`) and subscriptions (`/subreddits/mine/subscriber.json`) and fills the subreddit bar along the bottom. It resyncs on launch, after you sign in, and whenever the app notices you signed in or out.
- **Multiple accounts.** Each account lives in its own WebView profile (separate cookies), so you can switch between them from the account menu without signing out. Tap your avatar for the account sheet: the current account and how its sign-in is doing, its settings (NSFW, PIN), the other accounts, and adding one.
- **Reddit in Chrome.** Reddit currently blocks Lurk's built-in browser ("You've been blocked by network security") while letting Chrome through, and an app can't read what a Chrome tab shows. When the block page comes back, Lurk remembers it, stops sending Reddit requests, and Reddit accounts show a launcher instead: Home, Popular, All, Discover and cached subreddits (and the bottom bar) open in a Chrome tab, signed in with Chrome's Reddit sign-in. **Try Lurk's browser again** re-checks. The native Reddit screens need Reddit API access to come back.
- **Expired sign-ins.** When a site ends a sign-in, the account keeps its name, settings and cached subscriptions, shows **Signed out** with the reason, and gets a **Sign in again** button (avatar dot, top-bar subtitle and bottom-bar chip point to it too). An account is only marked signed out when the site clearly says nobody is signed in; if the check fails (offline, rate limited, Reddit's "blocked by network security" page), nothing changes and the sheet says why, with **Try again**.
- **Lemmy too.** **Account menu → Add Lemmy account** signs in to any Lemmy instance with username and password (and a two-factor code if you use one). A Lemmy account works like a Reddit one: Home is your subscriptions, **Local** and **All** sit where Popular and All do, and your communities fill the bottom bar. Data comes straight from the instance's API (v3, which Lemmy 0.19 serves and 1.0 still accepts), not through a hidden browser. Links to posts and communities on other instances open natively; the instance looks them up. Spoiler blocks show as labeled quotes for now.
- **Lemmy profiles.** Tap an author on a post or comment for their profile: bio, posts and comments, sorted by New or Top. To find someone, search in **Discover** and pick **People**, or type a name in the bottom bar's drawer. A whole address (`@name@instance`) or profile link finds that one person. Someone your instance doesn't know, or has nothing from, is read from their home instance.
- **Following people (Lemmy).** **Follow** on a profile gives that person's posts some priority on Home: on Active, Hot and Scaled, their posts from the last three days that you haven't seen are slotted in near the top (one every few posts, up to three per person); on New they go in by time; other sorts are left alone. Lemmy can't follow people, so the list (up to 50) stays on the phone, per account, and nobody is told. It's at the end of the bottom bar's drawer.
- **Subscribing.** On a subreddit or community feed, the **+** in the title bar subscribes (it turns into a ✓; tap again to unsubscribe, with Undo). The bottom bar updates right away. On a post, tap the title bar to go to its community.
- **Discover.** The **Discover** chip in the bottom bar (or tile in the drawer) deals a shuffled deck of busy subreddits or communities you don't follow yet. Each card shows its banner, size, blurb and its top posts this week. Swipe right (or **+**) to join, left (or **✕**) to skip, tap a card to look inside; **↶** takes back the last swipe. Cards you've swiped don't come back until **Start over**. NSFW communities only appear if the account shows NSFW without tapping. The sort menu picks where cards come from: Popular or Newest on Reddit (`/subreddits/popular`, `/subreddits/new`); Active (this month), This week, Biggest or Newest on Lemmy. Communities under 10 members are left out.
- **Scoreboard.** Sports communities get a scoreboard: a **Scoreboard** card over the feed when it has game threads in it (and **⋮ → Scoreboard** on any subreddit or community). It sorts the last week's game and post-game threads into games, a day at a time: both teams with their records, the final score and winner from the post-game thread's title, and buttons for each thread. It works from titles alone ("Game Thread: A vs B", "[Post Game Thread] The A defeat the B, 103-87", "Post Match Thread: A 2-1 B"), so r/nba, r/soccer and similar communities on Lemmy all work. Reddit finds the threads with one search (`title:"game thread" OR title:"match thread"`); Lemmy reads the community's newest posts. The parsing lives in `data/GameThreads.kt`, tested in `GameThreadsTest.kt`.
- **Videos.** Reddit-hosted videos, and GIF/Imgur clips Reddit has converted, play in a full-screen player (Media3) with sound; GIF-style clips loop silently. Videos from other sites (YouTube, Vimeo, Twitch clips, ...) play full screen in that site's own embedded player; anything without an embed opens in a bottom sheet that shows just the page's video (or the whole page, if no video is found). Links to video pages on YouTube, Vimeo, Twitch and the like open in the same sheet; links straight to video files (.mp4, Imgur .gifv) play in the native player.
- **Web fallback.** Sign-in, the inbox, Reddit and Bluesky user pages and anything else without a native screen open in a visible WebView showing old Reddit with a mobile skin (`assets/skin/skin.css`). **⋮ → View on web** shows any screen there too, which is also how you reply for now. Links to other sites open in a Custom Tab.

## Build and install

1. Open this folder in Android Studio (Ladybug or newer) and let Gradle sync. If Studio offers to upgrade the Android Gradle Plugin or dependencies, accepting is fine.
2. Plug in your phone with USB debugging on and press **Run**.
   Or build an APK with **Build → Build App Bundle(s) / APK(s) → Build APK(s)** and sideload it.

Requires Android 8.0+. Multiple accounts need Android System WebView 120 or newer (anything updated through the Play Store in the last couple of years). On older WebViews the app works with a single account and says so in the account menu.

## Signing in

Use your Reddit username and password. Reddit may refuse to show anything until you sign in. "Continue with Google/Apple" opens outside the app and won't sign the app in, because those providers block sign-in inside embedded web views. If your account only has Google sign-in, set a Reddit password first at reddit.com/settings (from a normal browser).

Lemmy: use the form in the app. Lurk sends your password only to your instance and keeps the login token it returns. Accounts that sign in with email-only or SSO can't use the form yet.

## When something breaks

Reddit changes its pages from time to time. Open **⋮ → Engine debug** to see the hidden engine's log and the start of the last response. **Copy** puts all of it on the clipboard. Each sync logs which cookies the account has (names only) and whether Reddit's login cookie is there.

- **Feeds or threads show an error:** Engine debug lists each request the engine made, its HTTP status, and the start of the last response. Reddit's JSON format rarely changes; the parsing lives in `data/RedditParse.kt` and is covered by `app/src/test/.../ParseTest.kt`. Lemmy's is in `data/LemmyParse.kt` (`LemmyParseTest.kt`); Lemmy accounts log each API request the same way.
- **Signed out, or blocked?** The account sheet says which. "Sign-in cookie is gone" means it expired; "no longer accepts this sign-in" means Reddit revoked it (password change, signing out everywhere); "Couldn't check the sign-in" with a blocked or rate-limit message means Reddit is turning the app's requests away, not your account. "Suspended" comes straight from Reddit.
- **Signed in but the app says you aren't:** check the sync lines in Engine debug. "Login cookie: missing" means the sign-in didn't stick; "present" with "Signed in as: nobody" means Reddit isn't accepting it on either old Reddit or www.
- **Pages look wrong:** adjust `assets/skin/skin.css`. It's plain CSS against old Reddit's markup; testing changes in a desktop browser with the Stylus extension first is fastest.

## Layout

| Path | What it does |
| --- | --- |
| `assets/skin/skin.css` | The mobile skin for old Reddit |
| `assets/skin/inject.js` | Injects the skin before each page paints |
| `assets/engine/isolate.js` | Finds a page's main video and shows only that (video sheet) |
| `assets/engine/whoami.js` | Reports who's signed in on each old Reddit page you view |
| `web/RedditEngine.kt` | The hidden WebView engine: makes signed-in requests and passes back the responses |
| `web/BrowserController.kt` | The visible fallback WebView, link routing, page-user detection |
| `web/SiteLinks.kt` | What each site's URL rules provide: native screen, keep, rewrite, or open externally |
| `web/RedditLinks.kt`, `web/LemmyLinks.kt` | Each site's URL rules; `web/Links.kt` has the shared ones (images, videos) |
| `data/Service.kt` | What every site provides to the screens (feeds, threads, votes, saves, subscriptions). Add a site by implementing it |
| `data/RedditService.kt`, `data/RedditParse.kt` | Reddit via the engine, with the old-to-www fallback; its JSON parsing |
| `data/LemmyService.kt`, `data/LemmyParse.kt` | Lemmy via the instance's API, sign-in included; its JSON parsing and comment trees |
| `data/Markdown.kt` | Lemmy's Markdown to the HTML the text views show |
| `data/Models.kt` | Posts and comments, shared by every site |
| `data/Screens.kt` | The back stack's screens and their loading state; vote/save state |
| `web/WebProfiles.kt` | Per-account WebView profiles (multi-account) |
| `data/AccountStore.kt` | Saved accounts and cached subscription lists |
| `data/AccountSession.kt` | One active account: its site's service, browser and syncing |
| `ui/LurkApp.kt` | The app scaffold: top bar, menus, community bar, screen switching |
| `ui/LemmyLogin.kt` | The Lemmy sign-in form |
| `ui/Screens.kt`, `ui/PostViews.kt` | Feed, thread, comments and image viewer |
| `data/Profiles.kt`, `ui/PersonView.kt` | Lemmy profiles and their screen |
| `data/GameThreads.kt`, `ui/GamesView.kt` | The scoreboard: game threads sorted into games from their titles, and its screen |
| `ui/VideoPlayer.kt`, `ui/EmbedPlayer.kt`, `ui/VideoSheet.kt` | Native player, embedded players, and the video-page sheet |
| `ui/Theme.kt`, `ui/LurkIcons.kt` | Lurk's colors, type and shapes; its line icons |

To look at the screens without a phone, run `./gradlew testDebugUnitTest --tests '*ScreenshotTest'`. It renders the feed (Reddit and Lemmy), a thread and the loading state with sample data, in light and dark, to `app/build/screenshots/`.

## Being a good citizen

The engine only requests what you're looking at (a page of 25 posts as you scroll, one thread when you open it), waits at least 0.8 s between requests, and uses your own signed-in session. Keep it that way: Reddit's terms restrict automated access, and heavy background scraping is the quickest way to get an account flagged.

## Updating from inside the app

Lurk checks the repo's **latest** release on launch (at most every 6 hours) and from **⋮ → Check for updates**. If the release's `Lurk-<n>.apk` is newer than the installed build, a snackbar and a dot on **⋮** offer it; the update dialog shows recent changes, downloads the APK (checked against the size and SHA-256 GitHub reports) and hands it to Android's installer. The first time, Android asks you to allow Lurk to install apps.

- The check uses GitHub's API without signing in, so the repo has to be public.
- Each CI build's `versionCode` is its run number (`GITHUB_RUN_NUMBER`); local builds are build 1 and don't check automatically.
- Android only installs an update signed with the same key as the installed app. A debug or locally built install has to be uninstalled once before the release APK can update it.

## Getting the APK from GitHub

Every push to `main` builds the app with GitHub Actions (`.github/workflows/build-apk.yml`).
The newest APK is attached to the **latest** release: open the repo's **Releases** page and download `Lurk-<n>.apk`.
Each run's APK is also kept as an artifact on its **Actions** run page. You can trigger a build manually from **Actions → Build APK → Run workflow**.

### Signing

CI signs the APK with a permanent release key stored in the repo's Actions secrets
(`LURK_KEYSTORE_BASE64`, `LURK_KEYSTORE_PASSWORD`, `LURK_KEY_ALIAS`, `LURK_KEY_PASSWORD`), so each new build installs as an update over the last.
Keep an offline backup of the keystore: if it's lost, future builds can't update the installed app.
Local builds without these variables fall back to the debug key.
