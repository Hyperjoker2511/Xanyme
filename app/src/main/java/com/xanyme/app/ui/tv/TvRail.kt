package com.xanyme.app.ui.tv

import androidx.compose.animation.core.Spring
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
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** One rail destination (spec §2 decision 1 / §3.1): the six
 *  items, in rail order. `library` is the My List route's
 *  existing route name in the tree's NavHost. */
data class TvRailItem(val route: String, val label: String, val icon: ImageVector)

val TV_RAIL_ITEMS: List<TvRailItem> = listOf(
    TvRailItem("home", "Home", Icons.Filled.Home),
    TvRailItem("search", "Search", Icons.Filled.Search),
    TvRailItem("library", "My List", Icons.Filled.LibraryBooks),
    // History (1.17.9, owner's ruling): the full watched
    // record gets its own door on the bar — Continue Watching
    // on Home stays the recent few, it is not a history dump.
    TvRailItem("history", "History", Icons.Filled.History),
    TvRailItem("downloads", "Downloads", Icons.Filled.Download),
    TvRailItem("schedule", "Schedule", Icons.Filled.DateRange),
    TvRailItem("settings", "Settings", Icons.Filled.Settings)
)

/** The six routes the rail shells (spec correction C-B14,
 *  stated once there): every other route is a full screen over
 *  the shell — own Back, no rail, no shell inset. */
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
 * account lives inside Settings, in its Account & sync
 * section). One settings door: the gear.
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
 * unattached requester). Right leaves the bar by ordinary
 * spatial focus movement, as before.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun TvRail(
    currentRoute: String,
    itemRequesters: List<FocusRequester>,
    onNavigate: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val barShape = RoundedCornerShape(du(TvRailSpec.BAR_RADIUS))
    Box(
        modifier = modifier
            .animateContentSize(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow
                )
            )
            .shadow(du(18f), barShape)
            .clip(barShape)
            .background(Color(0xFF121218).copy(alpha = 0.78f))
            .border(1.dp, Color.White.copy(alpha = 0.16f), barShape),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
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
                    requester = itemRequesters[index],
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
                    onClick = { onNavigate(item.route) }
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
    requester: FocusRequester,
    upRequester: FocusRequester?,
    downRequester: FocusRequester?,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val lit = focused || selected
    val pillShape = RoundedCornerShape(percent = 50)
    Row(
        modifier = Modifier
            .height(du(TvRailSpec.TILE))
            .focusRequester(requester)
            .onFocusChanged { state ->
                focused = state.isFocused || state.hasFocus
            }
            .then(
                if (upRequester != null || downRequester != null) {
                    Modifier.focusProperties {
                        if (upRequester != null) up = upRequester
                        if (downRequester != null) down = downRequester
                    }
                } else {
                    Modifier
                }
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onClick() }
            .animateContentSize(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow
                )
            )
            .then(
                if (lit) {
                    Modifier.background(Color.White, pillShape)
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
                tint = if (lit) Color.Black else Color.White.copy(alpha = 0.62f),
                modifier = Modifier.size(du(TvRailSpec.ICON))
            )
        }
        if (focused) {
            Text(
                text = item.label,
                color = Color.Black,
                fontSize = su(TvRailSpec.LABEL_TEXT),
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                modifier = Modifier.padding(end = du(TvRailSpec.PILL_END_PAD))
            )
        }
    }
}
