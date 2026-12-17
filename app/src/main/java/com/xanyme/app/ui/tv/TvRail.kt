package com.xanyme.app.ui.tv

import com.xanyme.app.ui.theme.AccentStore
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import com.xanyme.app.ui.components.FocusGate
import com.xanyme.app.ui.components.focusGate
import com.xanyme.app.ui.components.navGlass
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** One rail destination (spec §2 decision 1 / §3.1): the
 *  items, in rail order. `library` is the My List route's
 *  existing route name in the tree's NavHost. Sources joined
 *  the rail in 1.22.11 (owner ruling: the Anime/Source pill
 *  on Home is removed, Sources is a nav door like every
 *  other section — Home is always one Left + Up away, and
 *  reopening the app can never strand the viewer on a
 *  restored Sources tab). Its route is the existing
 *  management catalogue ("sources"), the same surface the
 *  pill used to swap in. */
data class TvRailItem(val route: String, val label: String, val icon: ImageVector)

val TV_RAIL_ITEMS: List<TvRailItem> = listOf(
    TvRailItem("home", "Home", Icons.Filled.Home),
    TvRailItem("search", "Search", Icons.Filled.Search),
    // Sources up near the top (1.22.12, owner: icon was
    // way at the bottom) — third door, clear of the
    // bottom cluster; Settings stays last.
    TvRailItem("sources", "Sources", Icons.Filled.Source),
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
 *  the shell — own Back, no rail, no shell inset. "sources"
 *  is a tab route since 1.22.11, so it gets the rail, the
 *  shell inset and Back-to-Home like every other door. */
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
 * a white pill carrying its word — "Home", "Search",
 * every item the same — so the viewer can read where
 * they are instead of guessing at icons. The expansion
 * is the item's own focus state and nothing else: the
 * moment focus leaves the rail for the page, no item is
 * focused, every pill settles back and the bar returns
 * to its slim icons-only width on the same calm spring.
 * No lingering expanded bar over content, ever. The
 * CURRENT route's tile at rest is the white circle (the
 * mockup's selected state), as before; a focused tile
 * takes the white treatment too (as the pill).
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
    hazeState: dev.chrisbanes.haze.HazeState? = null
) {
    val barShape = RoundedCornerShape(du(TvRailSpec.BAR_RADIUS))
    // canFocus inputs (see RailItem): read in composition
    // so opening/closing the rail or an overlay recomposes
    // every item's focus candidacy before the next key.
    val railOpen = coordinator.railOpen
    val overlayOpen = coordinator.overlayOpen
    DisposableEffect(coordinator) {
        onDispose { coordinator.noteRailDisposed() }
    }
    // Centre/OK on a door, explicit: same page enters it
    // (Home fresh to hero/top, every other page restore);
    // another page navigates (Home armed fresh so its
    // arrival claim lands hero/top, not the deep row).
    fun handleCentre(item: TvRailItem) {
        if (item.route == currentRoute) {
            coordinator.probeDeduped(
                "rail:reselect:${item.route}", "Rail",
                "Rail: ${item.label} pressed again — entering the page",
                "The viewer pressed the rail item of the page " +
                    "already showing (${item.route}); entering " +
                    if (item.route == "home") {
                        "fresh at the hero/top (OK Home rule)."
                    } else {
                        "at the same place (restore)."
                    }
            )
            coordinator.requestEnter(
                item.route,
                if (item.route == "home") {
                    TvEnterIntent.FRESH_TOP
                } else {
                    TvEnterIntent.RESTORE
                }
            )
            coordinator.tryEnterActivePage()
        } else {
            coordinator.probeDeduped(
                "rail:click:${item.route}", "Rail",
                "Rail: ${item.label} pressed",
                "The viewer pressed the ${item.label} rail item " +
                    "on the $currentRoute page; navigating to " +
                    "${item.route}."
            )
            if (item.route == "home") {
                coordinator.armFreshTop("home")
            }
            coordinator.beginTabNavigation()
            onNavigate(item.route)
        }
    }
    // Right from the rail, explicit KeyDown: restore the
    // showing page's same row/item. The coordinator mints
    // a restore token (registration-race + detached-gate
    // guard) and tries the host same-frame; geometry and
    // the focusProperties link are only backstops now.
    fun handleRight() {
        coordinator.probeDeduped(
            "rail:right:$currentRoute", "Rail",
            "Rail: Right — entering $currentRoute at the same place",
            "Explicit Right KeyDown on the rail; restore " +
                "entry token minted and the active host tried."
        )
        coordinator.enterActivePageFromRail()
    }
    Box(
        modifier = modifier
            .animateContentSize(
                // Reduce animations (system or Appearance
                // toggle, via TvMotion.reduced): cut to the
                // new width, no spring (review P1).
                animationSpec = if (TvMotion.reduced) {
                    snap()
                } else {
                    spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    )
                }
            )
            .shadow(du(18f), barShape)
            // Frosted/liquid glass (1.18.1, owner ruling
            // 2026-12-13): replaces the old 78%-solid dark
            // fill the owner could not see any frost in.
            // High TVs get real backdrop blur, the 2 GB box
            // light frosted translucency — visibly lighter,
            // brighter border, top highlight. The focused/
            // selected pill stays solid white + black text
            // over the glass.
            .navGlass(glassTier, hazeState, barShape),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .onPreviewKeyEvent { event ->
                    // The viewer's own rail input (1.17.10):
                    // driving the bar (Up/Down/Left) stands the
                    // current token's pending entry claim down
                    // — the claim never fights the viewer for
                    // focus. Observed only, never consumed.
                    // 1.22.15: Right and Centre/Enter do NOT
                    // cancel — they ARE entering the page (Right
                    // is wired to the host; Centre re-selects
                    // or navigates, minting its own token), and
                    // cancelling on Right killed the very claim
                    // that would have restored a deep row after
                    // the host enter stayed for its scroll
                    // (row 129: Right returned to the row above).
                    if (event.type == KeyEventType.KeyDown) {
                        when (event.key) {
                            Key.DirectionUp, Key.DirectionDown,
                            Key.DirectionLeft ->
                                coordinator.markUserRailInput()
                            else -> Unit
                        }
                    }
                    false
                }
                .padding(
                    horizontal = du(TvRailSpec.BAR_PAD_H),
                    vertical = du(TvRailSpec.BAR_PAD_V)
                ),
            horizontalAlignment = Alignment.Start
        ) {
            // The rail items, in order, Settings last.
            TV_RAIL_ITEMS.forEachIndexed { index, item ->
                RailItem(
                    item = item,
                    selected = currentRoute == item.route,
                    gate = coordinator.railGateAt(index),
                    // 1.17.7: only the end stops are wired
                    // (Cancel); neighbours are reached by
                    // geometric search — see this file's KDoc.
                    upRequester = if (index == 0) {
                        FocusRequester.Cancel
                    } else {
                        null
                    },
                    downRequester = if (index == TV_RAIL_ITEMS.lastIndex) {
                        FocusRequester.Cancel
                    } else {
                        null
                    },
                    // 1.17.10: Right is wired to the active
                    // page's focus host — never geometry
                    // (see this file's KDoc).
                    rightRequester = { coordinator.activePageHostGateOrDefault() },
                    onBounds = { bounds -> coordinator.noteRailItemFocused(bounds) },
                    // Place memory (1.22.15): the coordinator
                    // tracks rail focus so a delivered claim
                    // never steals back off the bar and a row
                    // restore only claims while the viewer is
                    // still waiting on the same rail item.
                    onFocusChanged = { focused ->
                        coordinator.noteRailFocusChanged(focused)
                    },
                    railOpen = railOpen,
                    overlayOpen = overlayOpen,
                    onCentreKey = { handleCentre(item) },
                    onRightKey = { handleRight() },
                    // Touch/mouse click takes the same road
                    // as explicit Centre.
                    onClick = { handleCentre(item) }
                )
                if (index < TV_RAIL_ITEMS.lastIndex) {
                    Spacer(modifier = Modifier.height(du(TvRailSpec.TILE_GAP)))
                }
            }
        }
    }
}

/**
 * One rail item (1.17.4): a du(32) tile that is a white
 * CIRCLE with a black icon when it is the current route
 * or focused, an icon in white 62% otherwise — and, while
 * FOCUSED, a white PILL: the circle grows rightward into
 * the item's word (black, semibold, one line) on the calm
 * spring, and settles back to the circle the moment focus
 * moves off it. The icon's slot is a fixed du(32) box at
 * the pill's start, so the icon never moves sideways as
 * the pill grows — the word opens beside it.
 */
@Composable
private fun RailItem(
    item: TvRailItem,
    selected: Boolean,
    gate: FocusGate,
    upRequester: FocusRequester?,
    downRequester: FocusRequester?,
    rightRequester: () -> FocusRequester,
    onBounds: (androidx.compose.ui.geometry.Rect) -> Unit,
    onFocusChanged: (Boolean) -> Unit = {},
    railOpen: Boolean = false,
    overlayOpen: Boolean = false,
    onCentreKey: () -> Unit = {},
    onRightKey: () -> Unit = {},
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val lit = focused || selected
    val pillShape = RoundedCornerShape(percent = 50)
    // Fill + icon tint fade on the focus clock with the
    // pill's size spring — they used to snap white/black
    // in one frame while the width was still growing.
    val pillFill by animateColorAsState(
        targetValue = if (lit) AccentStore.current.color else Color.Transparent,
        animationSpec = if (focused) {
            TvMotion.enter(TvMotion.Duration.Focus)
        } else {
            TvMotion.exit(120)
        },
        label = "railPillFill"
    )
    val iconTint by animateColorAsState(
        targetValue = if (lit) {
            AccentStore.onColor
        } else {
            com.xanyme.app.ui.theme.TextPrimary.copy(alpha = 0.62f)
        },
        animationSpec = if (focused) {
            TvMotion.enter(TvMotion.Duration.Focus)
        } else {
            TvMotion.exit(120)
        },
        label = "railIconTint"
    )
    Row(
        modifier = Modifier
            .height(du(TvRailSpec.TILE))
            .focusGate(gate)
            .onFocusChanged { state ->
                val now = state.isFocused || state.hasFocus
                if (now != focused) onFocusChanged(now)
                focused = now
            }
            .onGloballyPositioned { coords ->
                // The Rank-1 witness (1.17.10): while this
                // item holds focus, its bounds are the
                // coordinator's record — a claim timeout's
                // Diagnostics line reads them back.
                if (focused) onBounds(coords.boundsInWindow())
            }
            .focusProperties {
                // canFocus only open/focused (adapted, not
                // blind): while the page holds focus the
                // rail is closed and only the CURRENT door
                // stays a focus candidate — it is the wired
                // Left-exit target, so Left can never trap,
                // while geometric Up/Down/Right search from
                // inside the page can no longer land on a
                // random rail item ("suddenly goes to nav").
                // The moment any item is focused the rail is
                // open and every item is focusable for the
                // Up/Down walk; it stays open through the
                // whole walk (focus loss of one item never
                // closes it — fast Up/Down outran the
                // close/reopen recomposition and stuck) and
                // closes when the page gains focus, a claim
                // delivers, or an overlay opens. Under an
                // overlay, none are focusable.
                canFocus = !overlayOpen &&
                    (selected || focused || railOpen)
                if (upRequester != null) up = upRequester
                if (downRequester != null) down = downRequester
                right = rightRequester()
            }
            .onPreviewKeyEvent { event ->
                // Explicit Centre/Right KeyDown (owner:
                // Home could not be entered from nav — the
                // wired Right link Cancelled when every
                // Home gate was detached, and Centre relied
                // on clickable's key handling). Consumed
                // both halves so clickable never double-
                // fires; Up/Down/Left keep their roads.
                when (event.key) {
                    Key.DirectionRight -> {
                        if (event.type == KeyEventType.KeyDown &&
                            event.nativeKeyEvent.repeatCount == 0
                        ) {
                            onRightKey()
                        }
                        true
                    }
                    Key.DirectionCenter, Key.Enter,
                    Key.NumPadEnter -> {
                        if (event.type == KeyEventType.KeyDown &&
                            event.nativeKeyEvent.repeatCount == 0
                        ) {
                            onCentreKey()
                        }
                        true
                    }
                    else -> false
                }
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onClick() }
            .animateContentSize(
                // Reduce animations (system or Appearance
                // toggle, via TvMotion.reduced): cut to the
                // new width, no spring (review P1).
                animationSpec = if (TvMotion.reduced) {
                    snap()
                } else {
                    spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    )
                }
            )
            .background(pillFill, pillShape)
            // Focus ring (1.22.12): white frame ring on the
            // focused pill only, so focus reads apart from
            // the selected route's accent fill at rest.
            .then(
                if (focused) {
                    Modifier.border(2.dp, TvColors.FocusRing, pillShape)
                } else {
                    Modifier
                }
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier.size(du(TvRailSpec.TILE)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = item.icon,
                contentDescription = item.label,
                tint = iconTint,
                modifier = Modifier.size(du(TvRailSpec.ICON))
            )
        }
        if (focused) {
            Text(
                text = item.label,
                color = AccentStore.onColor,
                fontSize = su(TvRailSpec.LABEL_TEXT),
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                modifier = Modifier.padding(end = du(TvRailSpec.PILL_END_PAD))
            )
        }
    }
}
