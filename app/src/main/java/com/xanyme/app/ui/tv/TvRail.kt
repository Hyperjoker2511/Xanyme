package com.xanyme.app.ui.tv

import com.xanyme.app.ui.theme.AccentStore
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryBooks
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Source
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalFocusManager
import com.xanyme.app.ui.components.focusGate
import com.xanyme.app.ui.components.navGlass
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** One rail destination (spec §2 decision 1 / §3.1): the
 *  items, in rail order. `library` is the My List route's
 *  existing route name in the tree's NavHost. Sources joined
 *  the rail in 1.22.11 (owner ruling: the Anime/Source pill
 *  on Home is removed, Sources is a nav door like every
 *  other section — Home is always one Left + Up away, and
 *  reopening the app can never strand the viewer on a
 *  restored Sources tab). 1.22.24 (owner design): the
 *  door opens INSTALLED sources only ("installed", same
 *  as phone); browse/install is behind the big Manage
 *  Sources option there; "sources" (Manage) is a
 *  full-screen page, Back returns to installed. */
data class TvRailItem(val route: String, val label: String, val icon: ImageVector)

val TV_RAIL_ITEMS: List<TvRailItem> = listOf(
    TvRailItem("home", "Home", Icons.Filled.Home),
    TvRailItem("search", "Search", Icons.Filled.Search),
    // Sources up near the top (1.22.12, owner: icon was
    // way at the bottom) — third door, clear of the
    // bottom cluster; Settings stays last.
    TvRailItem("installed", "Sources", Icons.Filled.Source),
    TvRailItem("library", "My List", Icons.Filled.LibraryBooks),
    // History (1.17.9, owner's ruling): the full watched
    // record gets its own door on the bar — Continue Watching
    // on Home stays the recent few, it is not a history dump.
    TvRailItem("history", "History", Icons.Filled.History),
    TvRailItem("downloads", "Downloads", Icons.Filled.Download),
    TvRailItem("schedule", "Schedule", Icons.Filled.DateRange),
    TvRailItem("settings", "Settings", Icons.Filled.Settings)
)

/** The routes the rail shells (spec correction C-B14,
 *  stated once there): every other route is a full screen over
 *  the shell — own Back, no rail, no shell inset. "installed"
 *  (Sources door) is a tab route: rail, shell inset and
 *  Back-to-Home like every door; "sources" is full-screen. */
val TV_TAB_ROUTES: Set<String> = TV_RAIL_ITEMS.map { it.route }.toSet()

/** The bar's geometry (1.17.2 — the approved hero-fix
 *  mockup, measured at 1920×1080: a 104px-wide glass
 *  column at left 120px, radius 52px, 26px vertical
 *  padding, 30px gaps, 34px icons, the selected icon in
 *  a 64px white circle; in design units: width du(52),
 *  radius du(26), gaps du(15), icons du(17), tiles
 *  du(32)). [FLOAT_MARGIN] is the air between the safe
 *  frame's left line and the bar (mockup: frame 96px,
 *  bar 120px → du(12)).
 *
 *  1.17.4: the slim bar's width is no longer a fixed
 *  number on the bar — it falls out of the tiles plus
 *  [BAR_PAD_H] on both sides (10 + 32 + 10 = 52, the
 *  same du(52)), so the bar can grow to fit an expanded
 *  pill and settle back to exactly the same slim width. */
internal object TvRailSpec {
    const val WIDTH = 52f
    const val TILE = 32f
    const val TILE_RADIUS = 9f
    const val ICON = 17f
    const val TILE_GAP = 15f
    const val BAR_RADIUS = 26f
    const val BAR_PAD_V = 13f
    const val BAR_PAD_H = 10f
    const val FLOAT_MARGIN = 12f
    // The focused item's word (1.17.4): text size and the
    // air after it inside the pill.
    const val LABEL_TEXT = 13f
    const val PILL_END_PAD = 14f
}

/**
 * The FLOATING NAV BAR (1.17.2 — owner direction:
 * "floating nav bar just like Xreader", built to the
 * approved hero-fix mockup). A rounded GLASS COLUMN that
 * floats over the page inside the safe frame (TvShell
 * centres it vertically and floats it [TvRailSpec
 * .FLOAT_MARGIN] in from the frame's left line): dark
 * glass fill + a 1dp white-16% border + a soft shadow,
 * so the bar reads as ONE object with air around it.
 * Content passing BEHIND the bar is correct — it has a
 * backing; what 1.17.1 got wrong (bare icons printed
 * directly over poster art under a fading gradient) is
 * gone with the strip.
 *
 * Contents: [TV_RAIL_ITEMS] in order, Settings last —
 * and nothing else. 1.17.4 (owner ruling): the avatar
 * tile that used to sit on top is GONE. It navigated to
 * the same "settings" route as the Settings item below
 * it — two doors to one place — and the tree has no
 * separate profile/account route for it to own (the
 * account lives inside Settings, in its Accounts & sync
 * cards). One settings door: the gear.
 *
 * 1.17.4 (owner ruling): the FOCUSED item EXPANDS into
 * a pill carrying its word — "Home", "Search",
 * every item the same — so the viewer can read where
 * they are instead of guessing at icons. The expansion
 * is the item's own focus state and nothing else: the
 * moment focus leaves the rail for the page, no item is
 * focused, every pill settles back and the bar returns
 * to its slim icons-only width on the same calm spring.
 * No lingering expanded bar over content, ever.
 * Selected is the CURRENT route only and rests on the
 * accent fill; a focused door that is not current is a
 * translucent wash with the focus ring and its label,
 * so where-you-are and what-is-chosen never blur.
 *
 * Focus movement (1.17.7): the item-to-item Up/Down
 * focusProperties links this bar used to carry are
 * DELETED. They handed neighbour FocusRequesters to the
 * framework, which evaluates them inside its own focus
 * search — and a requester whose item has left composition
 * throws IllegalStateException there, outside every guard
 * (the 10 Dec crash class). The items sit in one vertical
 * Column, so ordinary geometric search walks them in
 * order on its own; only the two END stops remain wired:
 * Up from Home and Down from Settings stay put
 * (FocusRequester.Cancel — a framework constant, never an
 * unattached requester).
 *
 * 1.17.10 (the nav-trap round): Right no longer leaves the
 * bar by ordinary spatial movement. Geometric Right was
 * the trap's second failure: the focused item, expanded
 * into its labelled pill, could stand wider than the page
 * control to its right, and the framework's beam search
 * then found NO legal candidate — focus stayed on the
 * rail with every press. Right is now WIRED to the active
 * page's focus host (the coordinator's attach-aware
 * answer), the items carry counted [FocusGate]s owned by
 * the coordinator, and any D-pad press on the bar marks
 * the current entry token user-cancelled, so a page's
 * pending entry claim stands down instead of fighting the
 * viewer. Pressing the item of the page already showing
 * ENTERS the page (the coordinator mints a fresh token and
 * the page's claim re-runs) — before this round that press
 * was a genuine no-op (same-route navigate +
 * launchSingleTop), the trap's third failure.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun TvRail(
    currentRoute: String,
    coordinator: TvShellFocusCoordinator,
    onNavigate: (String) -> Unit,
    modifier: Modifier = Modifier,
    glassTier: com.xanyme.app.ui.components.NavGlassTier =
        com.xanyme.app.ui.components.NavGlassTier.Frosted,
    hazeState: dev.chrisbanes.haze.HazeState? = null,
    // True while a tab curtain/veil is travelling to
    // [currentRoute] (the SELECTED door): rail keys
    // decide against the destination, never the page
    // being left (TV audit P0-1).
    transitioning: Boolean = false
) {
    val barShape = RoundedCornerShape(du(TvRailSpec.BAR_RADIUS))
    // Row 307: freeze the rail's Liquid blur briefly on a
    // route change (flat frosted fill, same shape/tint) so
    // a Liquid TV does not re-blur the whole backdrop while
    // the new page composes cold. Frosted boxes pay nothing
    // either way; focus/geometry are untouched.
    var glassFrozen by remember { mutableStateOf(false) }
    val seenRoute = remember { arrayOf<String?>(null) }
    androidx.compose.runtime.LaunchedEffect(currentRoute) {
        if (seenRoute[0] == null) {
            seenRoute[0] = currentRoute
            return@LaunchedEffect
        }
        if (seenRoute[0] == currentRoute) return@LaunchedEffect
        seenRoute[0] = currentRoute
        glassFrozen = true
        try {
            kotlinx.coroutines.delay(com.xanyme.app.ui.theme.MotionPolicy.planDurationMs(com.xanyme.app.ui.theme.XMotion.tabKind(isTv = true)).toLong() + 80L)
        } finally {
            glassFrozen = false
        }
    }
    // No canFocus gating (1.22.21 root-cause round): the
    // doors are always focusable, every rail key is
    // explicit (TvNavLogic), and the page host's exit
    // intercepts boundary directions — so no remembered
    // open/overlay flag can stick and trap the viewer
    // off the rail, and content focus never jumps here.
    // Every rail key, explicit and decided by the pure
    // state machine (TvNavLogic): Up/Down focus the
    // neighbouring door by name, Left stays, Right
    // enters the showing page at the same place,
    // Centre enters the showing page (Home fresh to
    // hero/top, others restore) or navigates to the
    // focused door (Home armed fresh). No geometric
    // search ever leaves the rail.
    // A door claim still retrying (below): the next
    // rail key cancels it, so a refused-then-late
    // landing can never yank focus back to a door the
    // viewer has already driven past.
    val doorClaimScope = rememberCoroutineScope()
    val doorClaimJob = remember { arrayOfNulls<Job>(1) }
    val focusManager = LocalFocusManager.current
    fun handleKey(index: Int, key: TvRailKey) {
        // Arrival law: any rail-driving key after
        // settle cancels a still-waiting arrival claim
        // at once (the preview handler already marks
        // D-pad presses; this covers every road into
        // handleKey). Right/Centre are explicit entry
        // and mint/preempt their own claim instead.
        if (!transitioning &&
            (key == TvRailKey.UP ||
                key == TvRailKey.DOWN ||
                key == TvRailKey.LEFT)
        ) {
            coordinator.markUserRailInput()
        }
        if (key == TvRailKey.CENTRE) TvRailPressGuard.arm()
        doorClaimJob[0]?.cancel()
        doorClaimJob[0] = null
        val item = TV_RAIL_ITEMS[index]
        if (transitioning) {
            when (key) {
                TvRailKey.UP, TvRailKey.DOWN,
                TvRailKey.LEFT ->
                    // Keep driving the rail: arrival
                    // claim must not steal at settle.
                    coordinator.suppressNextArrival(
                        currentRoute
                    )
                TvRailKey.RIGHT -> {
                    // Enter destination at settle via
                    // arrival claim; never the page
                    // being left mid-curtain.
                    coordinator.clearSuppressArrival(
                        currentRoute
                    )
                    return
                }
                TvRailKey.CENTRE -> {
                    if (item.route == currentRoute) {
                        coordinator.clearSuppressArrival(
                            currentRoute
                        )
                        return
                    }
                }
            }
        }
        when (val action = tvRailAction(
            routes = TV_RAIL_ITEMS.map { it.route },
            currentRoute = currentRoute,
            focusedIndex = index,
            key = key
        )) {
            is TvRailAction.FocusRail -> {
                // Honour the Boolean: a refused request
                // (attached but unlandable this frame)
                // used to read as success and the press
                // was simply lost — nav stuck on the
                // same door. Retry as a claim until the
                // landing is OBSERVED, bounded, and
                // cancelled by the next rail key above.
                val gate = coordinator.railGateAt(action.index)
                if (!gate.tryRequestFocus()) {
                    doorClaimJob[0] = doorClaimScope.launch {
                        gate.claim(600L)
                    }
                }
            }
            TvRailAction.Stay -> Unit
            is TvRailAction.EnterPage -> {
                coordinator.probeDeduped(
                    "rail:enter:${action.route}:${action.intent}",
                    "Rail",
                    "Rail: entering ${action.route} " +
                        "(${action.intent})",
                    "Explicit ${key.name} on the ${item.label} " +
                        "door while $currentRoute shows; " +
                        "entry token minted for the actual " +
                        "current route and its host tried " +
                        "same-frame (no stale door)."
                )
                coordinator.armExplicitBypass(action.route)
                val entered = if (key == TvRailKey.RIGHT) {
                    coordinator.enterActivePageFromRail(
                        action.route
                    )
                } else {
                    coordinator.requestEnter(
                        action.route, action.intent
                    )
                    val ok = coordinator.tryEnterActivePage(action.route)
                    if (!ok) {
                        coordinator.clearLastFocused(action.route)
                        coordinator.tryEnterActivePage(action.route)
                    } else {
                        true
                    }
                }
                if (!entered) {
                    val hostGate = coordinator.activeHostGateFor(action.route)
                    if (hostGate != null) {
                        doorClaimJob[0] = doorClaimScope.launch {
                            val landed = hostGate.claim(450L)
                            if (!landed && coordinator.railFocused) {
                                coordinator.clearLastFocused(action.route)
                                coordinator.armExplicitBypass(action.route)
                                if (!hostGate.tryRequestFocus()) {
                                    runCatching {
                                        focusManager.moveFocus(FocusDirection.Right)
                                    }
                                }
                            }
                        }
                    } else {
                        runCatching {
                            focusManager.moveFocus(FocusDirection.Right)
                        }
                    }
                }
            }
            is TvRailAction.Navigate -> {
                coordinator.probeDeduped(
                    "rail:click:${action.route}", "Rail",
                    "Rail: ${item.label} pressed",
                    "The viewer pressed the ${item.label} " +
                        "rail item on the $currentRoute page; " +
                        "navigating to ${action.route}."
                )
                if (action.armFreshTop) {
                    coordinator.armFreshTop(action.route)
                }
                onNavigate(action.route)
            }
        }
    }
    Box(
        modifier = modifier
            // Row 343 (owner ghosting): NO width spring
            // on the bar or the pill. The nested pair
            // (bar + pill animateContentSize) expanded
            // over the page through many intermediate
            // frames — content ghosting through the
            // glass, label sliding, double edges. The
            // pill label still shows on focus; the bar
            // takes its new width in one clean frame.
            .shadow(du(10f), barShape) // row 343: softer halo, less ghost edge over content
            // Frosted/liquid glass (1.18.1, owner ruling
            // 2026-12-13): replaces the old 78%-solid dark
            // fill the owner could not see any frost in.
            // High TVs get real backdrop blur, the 2 GB box
            // light frosted translucency — visibly lighter,
            // brighter border, top highlight. The selected
            // (current-route) pill rests on the accent over
            // the glass; focus adds ring + label (below).
            .navGlass(glassTier, hazeState, barShape, frozen = glassFrozen),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier.padding(
                horizontal = du(TvRailSpec.BAR_PAD_H),
                vertical = du(TvRailSpec.BAR_PAD_V)
            ),
            verticalArrangement =
                Arrangement.spacedBy(du(TvRailSpec.TILE_GAP)),
            horizontalAlignment = Alignment.Start
        ) {
            // Per-item doors (restored after the splice
            // that fused this Column into one door's Row):
            // every door carries its own counted gate
            // (railGateAt(index) — the coordinator's
            // per-route gate, so Left-from-page and
            // Up/Down land on the named door), reports
            // focus gain/loss and its window bounds to
            // the coordinator, and decides every key
            // explicitly through handleKey(index, ...).
            // Selected = the CURRENT route only, accent
            // fill at rest; focused (another door) is a
            // translucent wash + focus ring + its label,
            // so selection and focus never read as the
            // same picture. Focused+selected keeps the
            // accent and gains the ring and label.
            TV_RAIL_ITEMS.forEachIndexed { index, item ->
                val selected = item.route == currentRoute ||
                    (item.route == "installed" &&
                        (currentRoute == "sources" ||
                            currentRoute == "repositories"))
                var focused by remember(item.route) {
                    mutableStateOf(false)
                }
                var doorBounds by remember(item.route) {
                    mutableStateOf<Rect?>(null)
                }
                val pillShape =
                    RoundedCornerShape(du(TvRailSpec.TILE_RADIUS))
                val isSettingsDoor = item.route == "settings"
                val dividerGapDp = du(TvRailSpec.TILE_GAP / 2f)
                val dividerColor = TvColors.Text.copy(alpha = 0.24f)
                val tileSizeDp = du(TvRailSpec.TILE)
                val pillFill by animateColorAsState(
                    targetValue = when {
                        selected -> AccentStore.current.color
                        focused ->
                            TvColors.Text.copy(alpha = 0.28f)
                        isSettingsDoor ->
                            TvColors.Text.copy(alpha = 0.12f)
                        else -> Color.Transparent
                    },
                    animationSpec = if (
                        com.xanyme.app.ui.components
                            .TvEntryMotionFreeze.frozen()
                    ) {
                        // Patch B: pill colour snaps during
                        // the route swap — a spring-faded
                        // pill over the incoming page read
                        // as ghosting (Sources -> any).
                        snap()
                    } else {
                        // Patch D: colour token — spring in
                        // On, 80 ms fade Reduced, snap Off.
                        com.xanyme.app.ui.theme.XMotion
                            .colorSpring()
                    },
                    label = "railPillFill"
                )
                val iconTint = when {
                    selected -> AccentStore.onColor
                    focused -> TvColors.Text
                    isSettingsDoor -> TvColors.Text.copy(alpha = 0.90f)
                    else -> TvColors.Secondary
                }
                Row(
                    modifier = Modifier
                        // Selected is the CURRENT ROUTE's
                        // truth, stated on the door itself:
                        // the label names this door, and
                        // only the showing route's door
                        // reads selected / "current page" —
                        // focus landing on another door can
                        // never make its label read as the
                        // page showing (the History/Search
                        // mismatch class).
                        .semantics(mergeDescendants = true) {
                            contentDescription = if (selected) {
                                "${item.label}, current page"
                            } else {
                                item.label
                            }
                            this.selected = selected
                        }
                        .focusGate(coordinator.railGateAt(index))
                        .onFocusChanged { state ->
                            val nowFocused =
                                state.isFocused || state.hasFocus
                            if (nowFocused != focused) {
                                focused = nowFocused
                                coordinator.noteRailFocusChanged(
                                    nowFocused
                                )
                                if (nowFocused) {
                                    doorBounds?.let { bounds ->
                                        coordinator
                                            .noteRailItemFocused(bounds)
                                    }
                                }
                            }
                        }
                        .onGloballyPositioned { coords ->
                            val bounds = coords.boundsInWindow()
                            doorBounds = bounds
                            if (focused) {
                                coordinator.noteRailItemFocused(bounds)
                            }
                        }
                        .onPreviewKeyEvent { event ->
                            // Explicit D-pad/Centre KeyDown,
                            // decided by TvNavLogic in
                            // handleKey. Consumed both halves
                            // so clickable and the framework
                            // search never double-fire or
                            // geometrically jump. Up/Down/Left
                            // ONLY mark the entry token
                            // user-cancelled (the viewer is
                            // driving the rail; a pending
                            // claim stands down).
                            // Right/Centre enter and never
                            // cancel their own claim.
                            val railKey = when (event.key) {
                                Key.DirectionUp -> TvRailKey.UP
                                Key.DirectionDown -> TvRailKey.DOWN
                                Key.DirectionLeft -> TvRailKey.LEFT
                                Key.DirectionRight -> TvRailKey.RIGHT
                                Key.DirectionCenter, Key.Enter,
                                Key.NumPadEnter -> TvRailKey.CENTRE
                                else -> null
                            }
                            if (railKey == null) {
                                false
                            } else {
                                // Held Up/Down walks door by
                                // door on key repeat (fast
                                // rail); Right/Centre fire
                                // once per press.
                                if (event.type ==
                                        KeyEventType.KeyDown &&
                                    (railKey == TvRailKey.UP ||
                                        railKey == TvRailKey.DOWN ||
                                        railKey == TvRailKey.LEFT ||
                                        event.nativeKeyEvent
                                            .repeatCount == 0)
                                ) {
                                    if (railKey == TvRailKey.UP ||
                                        railKey == TvRailKey.DOWN ||
                                        railKey == TvRailKey.LEFT
                                    ) {
                                        coordinator
                                            .markUserRailInput()
                                    }
                                    handleKey(index, railKey)
                                }
                                true
                            }
                        }
                        .clickable(
                            interactionSource = remember {
                                MutableInteractionSource()
                            },
                            indication = null
                        ) { handleKey(index, TvRailKey.CENTRE) }
                        // Row 343 (owner: nav double
                        // outline): NO border on the
                        // focused pill — it sat inside the
                        // bar's own glass border as a
                        // second outline. Focus reads from
                        // the stronger wash (or accent
                        // fill when selected) + its label
                        // showing; one outline, the bar's.
                        .background(pillFill, pillShape)
                        .then(
                            if (isSettingsDoor) {
                                Modifier.drawBehind {
                                    val y = -dividerGapDp.toPx()
                                    val pad = 4.dp.toPx()
                                    val w = tileSizeDp.toPx()
                                    drawLine(
                                        color = dividerColor,
                                        start = androidx.compose.ui.geometry.Offset(pad, y),
                                        end = androidx.compose.ui.geometry.Offset(w - pad, y),
                                        strokeWidth = 1.dp.toPx()
                                    )
                                }
                            } else {
                                Modifier
                            }
                        ),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier =
                            Modifier.size(du(TvRailSpec.TILE)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = item.icon,
                            contentDescription = item.label,
                            tint = iconTint,
                            modifier =
                                Modifier.size(du(TvRailSpec.ICON))
                        )
                    }
                    if (focused) {
                        Text(
                            text = item.label,
                            color = if (selected) {
                                AccentStore.onColor
                            } else {
                                TvColors.Text
                            },
                            fontSize = su(TvRailSpec.LABEL_TEXT),
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            modifier = Modifier.padding(
                                end = du(TvRailSpec.PILL_END_PAD)
                            )
                        )
                    }
                }
            }
        }
    }
}
