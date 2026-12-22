package ng.heynaija.app

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputScope
import ng.heynaija.app.nav.Layer
import ng.heynaija.app.nav.Navigator
import ng.heynaija.app.theme.Floating
import ng.heynaija.app.ui.LayerSheet
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import coil3.ImageLoader
import coil3.compose.setSingletonImageLoaderFactory
import coil3.network.ktor3.KtorNetworkFetcherFactory
import coil3.request.crossfade
import kotlinx.coroutines.launch
import ng.heynaija.app.auth.BirthDateScreen
import ng.heynaija.app.auth.SignInScreen
import ng.heynaija.app.auth.SignUpScreen
import ng.heynaija.app.auth.WelcomeScreen
import ng.heynaija.app.communities.CommunitiesScreen
import ng.heynaija.app.communities.CommunityScreen
import ng.heynaija.app.compose.ComposeScreen
import ng.heynaija.app.compose.ReplySheet
import ng.heynaija.app.feed.HomeScreen
import ng.heynaija.app.games.CompetitionScreen
import ng.heynaija.app.games.CompetitionsScreen
import ng.heynaija.app.games.GamesHomeScreen
import ng.heynaija.app.games.chess.ChessTeamScreen
import ng.heynaija.app.games.LeaderboardScreen
import ng.heynaija.app.games.ScoringScreen
import ng.heynaija.app.games.chess.ChessGameScreen
import ng.heynaija.app.games.trivia.TriviaRoundScreen
import ng.heynaija.app.games.trivia.TriviaScreen
import ng.heynaija.app.games.chess.ChessScreen
import ng.heynaija.app.games.chess.LichessReturn
import ng.heynaija.app.gists.GistBar
import ng.heynaija.app.gists.GistScreen
import ng.heynaija.app.media.ImageViewer
import ng.heynaija.app.media.VideoScreen
import ng.heynaija.app.nav.Entry
import ng.heynaija.app.nav.Motion
import ng.heynaija.app.nav.Route
import ng.heynaija.app.nav.Tab
import ng.heynaija.app.nav.WebLinks
import ng.heynaija.app.notifications.NotificationsScreen
import ng.heynaija.app.platform.Platform
import ng.heynaija.app.platform.PushEvents
import ng.heynaija.app.platform.SystemTheme
import ng.heynaija.app.platform.configurePlatformDecoders
import ng.heynaija.app.profile.EditProfileScreen
import ng.heynaija.app.profile.FollowListsScreen
import ng.heynaija.app.profile.MeScreen
import ng.heynaija.app.profile.ProfileScreen
import ng.heynaija.app.report.ReportConcernScreen
import ng.heynaija.app.report.ReportSchoolScreen
import ng.heynaija.app.report.ReportScreen
import ng.heynaija.app.circles.CirclePeopleScreen
import ng.heynaija.app.circles.CircleScreen
import ng.heynaija.app.circles.CirclesScreen
import ng.heynaija.app.schools.AddSchoolScreen
import ng.heynaija.app.schools.FindYourSetScreen
import ng.heynaija.app.schools.SameSchoolScreen
import ng.heynaija.app.schools.SchoolHistoryScreen
import ng.heynaija.app.schools.SchoolPeopleScreen
import ng.heynaija.app.schools.SchoolScreen
import ng.heynaija.app.schools.SchoolYearsScreen
import ng.heynaija.app.schools.SuggestChangeScreen
import ng.heynaija.app.search.HashtagScreen
import ng.heynaija.app.search.SearchScreen
import ng.heynaija.app.settings.BookmarksScreen
import ng.heynaija.app.settings.DeleteAccountScreen
import ng.heynaija.app.settings.NotificationSettingsScreen
import ng.heynaija.app.settings.SensitiveSettingsScreen
import ng.heynaija.app.settings.SettingsScreen
import ng.heynaija.app.theme.HeyNaija
import ng.heynaija.app.theme.HeyNaijaTheme
import ng.heynaija.app.thread.ThreadScreen
import ng.heynaija.app.ui.CountBadge
import ng.heynaija.app.ui.Icons
import ng.heynaija.app.ui.Loading
import kotlin.math.abs
import kotlin.math.roundToInt

/** The whole app, the same on Android and iOS. */
@Composable
fun App(platform: Platform) = App(remember { AppState(platform).also { it.start() } })

/**
 * The app over a state that is already running. Android keeps one for the whole
 * process (androidApp's AppHolder): its screen is made again when the phone is
 * turned or the theme changes, and the app, and the Gist playing in it, must not
 * start again with it.
 */
@Composable
fun App(app: AppState) {
    setSingletonImageLoaderFactory { context ->
        ImageLoader.Builder(context)
            .components {
                add(KtorNetworkFetcherFactory())
                configurePlatformDecoders()
            }
            .crossfade(true)
            .build()
    }
    // The member's choice in Settings; System follows the phone, and changes with it.
    val choice by app.theme.choice.collectAsStateWithLifecycle()
    val dark = choice.isDark(systemDark = isSystemInDarkTheme())
    SystemTheme(choice, dark)
    HeyNaijaTheme(dark) {
        CompositionLocalProvider(LocalApp provides app) { Root(app) }
    }
}

@Composable
private fun Root(app: AppState) {
    val account by app.account.collectAsStateWithLifecycle()
    // Coming back to the app: the unread count may have moved. A Gist is followed only while the app is on screen.
    LifecycleResumeEffect(Unit) {
        app.scope.launch { app.refreshMe() }
        app.scope.launch { app.gifs.refreshKeys() }
        app.pushMayHaveChanged()
        app.gists.setForeground(true)
        onPauseOrDispose { app.gists.setForeground(false) }
    }
    val me = (account as? Account.SignedIn)?.me
    val stage = when {
        account is Account.Unknown -> Stage.Loading
        // Nothing else until a member who joined before the age question answers it (ADR 0020).
        me != null && me.birthDateNeeded -> Stage.BirthDate
        me != null && !me.onboarded -> Stage.Welcome
        else -> Stage.App
    }
    // Joining fades from the sheet to the welcome steps, and they fade into the app. The
    // app shows at once when it starts.
    AnimatedContent(
        stage,
        Modifier.fillMaxSize().background(HeyNaija.colors.bg),
        transitionSpec = {
            if (initialState == Stage.Loading) {
                EnterTransition.None togetherWith ExitTransition.None
            } else {
                fadeIn(tween(250)) togetherWith fadeOut(tween(250))
            }
        },
        label = "stage",
    ) { shown ->
        Box(Modifier.fillMaxSize()) {
            when (shown) {
                Stage.Loading -> Loading()
                Stage.BirthDate -> BirthDateScreen()
                Stage.Welcome -> WelcomeScreen()
                Stage.App -> Shell(app)
            }
        }
    }
}

/** What the whole window shows: the app, or a step every member takes first. */
private enum class Stage { Loading, BirthDate, Welcome, App }

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun Shell(app: AppState) {
    val navigator = app.navigator
    // The screen under any layers: pictures, videos and the sign-in sheet open over it.
    val page = navigator.page
    val snackbar = remember { SnackbarHostState() }
    val account by app.account.collectAsStateWithLifecycle()
    val inGist by app.gists.current.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { app.messages.collect { snackbar.showSnackbar(it) } }
    // A layer goes back by itself, following the gesture (Layers).
    BackHandler(enabled = navigator.canPop && navigator.layers.isEmpty()) { navigator.pop() }
    app.replying?.let { Floating { ReplySheet(app, it) } }
    // A tapped notification, whether it started the app or found it open.
    val opened by PushEvents.opened.collectAsStateWithLifecycle()
    LaunchedEffect(opened, account) {
        val link = opened ?: return@LaunchedEffect
        if (account is Account.SignedIn) {
            app.openLink(link, fromNotification = true)
            PushEvents.handled(link)
        }
    }
    // A link to the site that opened the app, once the app knows who is signed in:
    // signed out too, since posts and profiles show to anyone, as on the web (AppState.openLink).
    val webLink by WebLinks.opened.collectAsStateWithLifecycle()
    LaunchedEffect(webLink, account) {
        val link = webLink ?: return@LaunchedEffect
        if (account is Account.Unknown) return@LaunchedEffect
        app.openLink(link)
        WebLinks.handled(link)
    }
    // Lichess's answer after connecting an account, from the browser or iOS's sheet.
    val lichess by LichessReturn.received.collectAsStateWithLifecycle()
    LaunchedEffect(lichess, account) {
        val link = lichess ?: return@LaunchedEffect
        if (account is Account.SignedIn) {
            LichessReturn.handled(link)
            app.finishLichessLink(link)
        }
    }

    val holder = rememberSaveableStateHolder()
    Box(Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = HeyNaija.colors.bg,
            // Each screen keeps clear of the system bars itself; full-screen ones go edge to edge.
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = { SnackbarHost(snackbar) },
            // No count while the list is on screen, which marks them read, as on the web.
            bottomBar = {
                if (!page.route.fullScreen) Column {
                    // The Gist the member is in, on every screen but its own. It stands clear of the curve the
                    // selected tab raises above the tab bar.
                    inGist?.takeIf { page.route != Route.Gist(it.id) }?.let { room ->
                        GistBar(room, Modifier.padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = TabRise + 6.dp))
                    }
                    TabBar(app, if (page.route == Route.Notifications) 0 else (account as? Account.SignedIn)?.me?.unreadNotifications ?: 0)
                }
            },
        ) { padding ->
            AnimatedContent(
                targetState = page,
                // Consumed, so a screen's imePadding rests its form on the keyboard and not on the tab bar's height above it.
                modifier = Modifier.fillMaxSize().padding(bottom = padding.calculateBottomPadding())
                    .consumeWindowInsets(PaddingValues(bottom = padding.calculateBottomPadding())),
                transitionSpec = {
                    // Deeper slides in from the right, back slides out to it, and switching tabs fades.
                    when (navigator.motion) {
                        Motion.Tab -> fadeIn(tween(150)) togetherWith fadeOut(tween(150))
                        Motion.Push -> (slideInHorizontally(tween(260)) { it } + fadeIn(tween(200))) togetherWith
                            (slideOutHorizontally(tween(260)) { -it / 4 } + fadeOut(tween(200)))
                        Motion.Pop -> (slideInHorizontally(tween(260)) { -it / 4 } + fadeIn(tween(200))) togetherWith
                            (slideOutHorizontally(tween(260)) { it } + fadeOut(tween(200)))
                    }
                },
                contentKey = { it.id },
            ) { entry ->
                holder.SaveableStateProvider(entry.id) {
                    CompositionLocalProvider(LocalViewModelStoreOwner provides entry) { Screen(entry) }
                }
            }
        }
        Layers(navigator, holder)
    }
}

/** Which layer an entry is drawn in: the sign-in and join forms share one sheet; the rest have their own. */
private fun layerKey(entry: Entry): Any = if (entry.route.signingIn) "sign-in sheet" else entry.id

/**
 * The layers over the page ([Navigator.layers]), over the tab bar too. Each comes
 * in from where it was opened; one that has closed is still drawn while it goes
 * back there, and lets go when it is gone. Layers open when the app's screens are
 * made again (Android, when the phone turns) show at once.
 */
@Composable
private fun Layers(navigator: Navigator, holder: SaveableStateHolder) {
    val live = navigator.layers.associateBy(::layerKey)
    // Drawn lowest first: the open ones, and those still on their way out.
    val order = remember { mutableListOf<Any>() }
    val entries = remember { mutableMapOf<Any, Entry>() }
    val already = remember { live.keys.toMutableSet() }
    var gone by remember { mutableIntStateOf(0) }
    gone // Read, so a layer that has gone is no longer drawn.
    for ((key, entry) in live) {
        entries[key] = entry
        if (key !in order) order.add(key)
    }
    for (key in order.toList()) {
        val entry = entries[key] ?: continue
        val visible = key in live
        key(key) {
            val layer = Layer(visible, instant = key in already) {
                order.remove(key)
                entries.remove(key)
                already.remove(key)
                gone++
            }
            // One that is leaving takes no touches: it has closed already.
            Box(Modifier.fillMaxSize().then(if (visible) Modifier else Modifier.pointerInput(Unit) { swallowTouches() })) {
                LayerScreen(entry, layer, holder)
            }
        }
    }
}

/** Takes every touch before anything under it sees one. */
private suspend fun PointerInputScope.swallowTouches() {
    awaitPointerEventScope {
        while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
    }
}

@Composable
private fun LayerScreen(entry: Entry, layer: Layer, holder: SaveableStateHolder) {
    val app = LocalApp.current
    when (val route = entry.route) {
        is Route.Images -> Kept(entry, holder) { ImageViewer(route.images, route.start, route.origins, layer) }
        is Route.Video -> Kept(entry, holder) { VideoScreen(route.url, route.startMs, route.origin, route.lend, layer) }
        // Sign in and Join HeyNaija change places inside the sheet, which stays.
        else -> LayerSheet(layer, onClose = { app.navigator.pop() }) {
            AnimatedContent(
                entry,
                transitionSpec = { fadeIn(tween(ng.heynaija.app.theme.Motion.STEP_MS, delayMillis = 60)) togetherWith fadeOut(tween(90)) },
                contentKey = { it.id },
                label = "sign-in sheet",
            ) { shown ->
                Kept(shown, holder) {
                    when (val form = shown.route) {
                        is Route.SignUp -> SignUpScreen(form.invite)
                        else -> SignInScreen()
                    }
                }
            }
        }
    }
}

/** A screen with what it keeps (its saved state, its view models) under its entry. */
@Composable
private fun Kept(entry: Entry, holder: SaveableStateHolder, content: @Composable () -> Unit) {
    holder.SaveableStateProvider(entry.id) {
        CompositionLocalProvider(LocalViewModelStoreOwner provides entry, content = content)
    }
}

@Composable
private fun Screen(entry: Entry) {
    when (val route = entry.route) {
        Route.Home -> HomeScreen()
        Route.Search -> SearchScreen()
        Route.Communities -> CommunitiesScreen()
        Route.Notifications -> NotificationsScreen()
        Route.Me -> MeScreen()
        is Route.Thread -> ThreadScreen(route.id, route.post, route.gist)
        is Route.Profile -> ProfileScreen(route.handle)
        is Route.Follows -> FollowListsScreen(route.handle, route.list, route.name)
        is Route.Community -> CommunityScreen(route.slug)
        is Route.Hashtag -> HashtagScreen(route.tag)
        Route.Bookmarks -> BookmarksScreen()
        Route.Settings -> SettingsScreen()
        Route.EditProfile -> EditProfileScreen()
        Route.NotificationSettings -> NotificationSettingsScreen()
        Route.SensitiveSettings -> SensitiveSettingsScreen()
        Route.DeleteAccount -> DeleteAccountScreen()
        is Route.Gist -> GistScreen(route.id)
        Route.Games -> GamesHomeScreen()
        is Route.GamesLeaderboard -> LeaderboardScreen(route.board)
        Route.GamesScoring -> ScoringScreen()
        is Route.Chess -> ChessScreen(route.opponent, route.tab)
        Route.Competitions -> CompetitionsScreen()
        is Route.Competition -> CompetitionScreen(route.id)
        is Route.ChessTeam -> ChessTeamScreen(route.slug)
        is Route.ChessGame -> ChessGameScreen(route.id)
        is Route.Trivia -> TriviaScreen(route.tab)
        is Route.TriviaRound -> TriviaRoundScreen(route.id)
        Route.Schools -> FindYourSetScreen()
        is Route.AddSchool -> AddSchoolScreen(route)
        is Route.School -> SchoolScreen(route)
        is Route.SchoolYears -> SchoolYearsScreen(route)
        is Route.SchoolPeople -> SchoolPeopleScreen(route)
        is Route.SchoolHistory -> SchoolHistoryScreen(route)
        is Route.SuggestSchoolChange -> SuggestChangeScreen(route)
        is Route.SameSchool -> SameSchoolScreen(route)
        Route.Circles -> CirclesScreen()
        is Route.Circle -> CircleScreen(route.id)
        is Route.CirclePeople -> CirclePeopleScreen(route.id)
        is Route.Compose -> ComposeScreen(route)
        is Route.Report -> ReportScreen(route.target, route.what)
        Route.ReportConcern -> ReportConcernScreen()
        is Route.ReportSchool -> ReportSchoolScreen(route)
        // Layers: drawn over the page by Layers, never as the page.
        is Route.Images, is Route.Video, Route.SignIn, is Route.SignUp -> Unit
    }
}

/**
 * The tabs: icons on a low bar, and the selected one raised into a bubble that
 * rides on a curve in the bar's top edge, with its name under it. The curve slides
 * from tab to tab. The bubble stands above the bar's own height, so the bar takes
 * no more room from the screen than its icons need.
 */
@Composable
private fun TabBar(app: AppState, unread: Int) {
    val colors = HeyNaija.colors
    val navigator = app.navigator
    val selected = Tab.entries.indexOf(navigator.tab)
    val at by animateFloatAsState(selected.toFloat(), spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow))
    Box(
        Modifier
            .fillMaxWidth()
            .drawBehind {
                val slot = size.width / Tab.entries.size
                val centre = slot * (at + 0.5f)
                val rise = TabRise.toPx()
                val half = TabCurveWidth.toPx() / 2
                val edge = Path().apply {
                    moveTo(0f, 0f)
                    lineTo(centre - half, 0f)
                    cubicTo(centre - half * 0.45f, 0f, centre - half * 0.55f, -rise, centre, -rise)
                    cubicTo(centre + half * 0.55f, -rise, centre + half * 0.45f, 0f, centre + half, 0f)
                    lineTo(size.width, 0f)
                }
                val bar = Path().apply {
                    addPath(edge)
                    lineTo(size.width, size.height)
                    lineTo(0f, size.height)
                    close()
                }
                drawPath(bar, colors.surface)
                drawPath(edge, colors.line, style = Stroke(1.dp.toPx()))
            },
    ) {
        Row(Modifier.fillMaxWidth().navigationBarsPadding().height(TabBarHeight)) {
            Tab.entries.forEachIndexed { i, tab ->
                val (icon, label) = when (tab) {
                    Tab.Home -> Icons.Home to "Home"
                    Tab.Search -> Icons.Search to "Search"
                    Tab.Communities -> Icons.People to "Communities"
                    Tab.Notifications -> Icons.Bell to "Notifications"
                    Tab.Me -> Icons.User to "Profile"
                }
                TabItem(icon, label, selected = i == selected, badge = if (tab == Tab.Notifications) unread else 0) { navigator.select(tab) }
            }
        }
        // The curve and the selected tab's bubble rise above the bar's own height, over the screen. A
        // touch there belongs to the bar, not to whatever the screen has under it: it lands here, and a
        // tap on the bubble works as a tap on its tab.
        Box(
            Modifier
                .layout { measurable, constraints ->
                    val width = TabCurveWidth.roundToPx()
                    val height = TabRise.roundToPx()
                    val area = measurable.measure(Constraints.fixed(width, height))
                    layout(width, height) {
                        val centre = constraints.maxWidth / Tab.entries.size.toFloat() * (at + 0.5f)
                        area.place((centre - width / 2f).roundToInt(), -height)
                    }
                }
                .pointerInput(navigator) {
                    detectTapGestures { tap ->
                        if (abs(tap.x - size.width / 2f) <= TabBubble.toPx() / 2 + 8.dp.toPx()) navigator.select(navigator.tab)
                    }
                },
        )
    }
}

private val TabBarHeight = 56.dp
/**
 * How far the curve under the selected tab rises above the bar, over the bottom of
 * the screen. Anything pinned to a screen's foot stands at least this high (GistBar,
 * a Gist's controls), or the selected tab covers part of it.
 */
internal val TabRise = 27.dp
private val TabCurveWidth = 120.dp
private val TabBubble = 48.dp
/** How far the selected tab's bubble rises: it stops short of the curve's top, leaving a margin above it. */
private val TabLift = 24.dp

@Composable
private fun RowScope.TabItem(icon: ImageVector, label: String, selected: Boolean, badge: Int, onClick: () -> Unit) {
    val colors = HeyNaija.colors
    val lift by animateDpAsState(if (selected) -TabLift else 0.dp, spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMediumLow))
    val bubble by animateFloatAsState(if (selected) 1f else 0f, spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMediumLow))
    val tint by animateColorAsState(if (selected) colors.accentStrong else colors.muted)
    Box(
        Modifier
            .weight(1f)
            .fillMaxHeight()
            .selectable(selected = selected, onClick = onClick, role = Role.Tab, indication = null, interactionSource = null)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.offset(y = lift).size(TabBubble), contentAlignment = Alignment.Center) {
            Box(
                Modifier
                    .matchParentSize()
                    .graphicsLayer { scaleX = bubble; scaleY = bubble; alpha = bubble.coerceIn(0f, 1f) }
                    .clip(CircleShape)
                    .background(colors.accentSoft)
                    .border(1.dp, colors.accent.copy(alpha = 0.18f), CircleShape),
            )
            Box {
                Icon(icon, null, Modifier.size(24.dp), tint = tint)
                if (badge > 0) CountBadge(badge, Modifier.align(Alignment.TopEnd).offset(x = 8.dp, y = (-4).dp))
            }
        }
        if (selected) {
            Text(
                label,
                Modifier.align(Alignment.BottomCenter).padding(bottom = 6.dp).wrapContentWidth(unbounded = true),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = colors.accentStrong,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

