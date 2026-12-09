package com.xanyme.app.ui.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryBooks
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage

/** One rail destination (spec §2 decision 1 / §3.1): the six
 *  items, in rail order. `library` is the My List route's
 *  existing route name in the tree's NavHost. */
data class TvRailItem(val route: String, val label: String, val icon: ImageVector)

val TV_RAIL_ITEMS: List<TvRailItem> = listOf(
    TvRailItem("home", "Home", Icons.Filled.Home),
    TvRailItem("search", "Search", Icons.Filled.Search),
    TvRailItem("library", "My List", Icons.Filled.LibraryBooks),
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
 *  bar 120px → du(12)). */
internal object TvRailSpec {
    const val WIDTH = 52f
    const val TILE = 32f
    const val TILE_RADIUS = 9f
    const val ICON = 17f
    const val TILE_GAP = 15f
    const val BAR_RADIUS = 26f
    const val BAR_PAD_V = 13f
    const val FLOAT_MARGIN = 12f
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
 * Contents, top to bottom: the viewer avatar door (the
 * AniList avatar image when signed in with one, else the
 * person glyph — a focusable door to Settings/Account, as
 * before), then [TV_RAIL_ITEMS] in order, Settings last
 * in the column (the floating column is compact — no
 * weight spacer, no bottom pinning). Icons only, no
 * labels, no logo box, as locked since design v2.
 *
 * Tiles are du(32). The CURRENT route's tile is a WHITE
 * CIRCLE with a black icon (the mockup's selected state);
 * a FOCUSED tile takes the same white circle; every other
 * icon is white 62% (the mockup's unselected colour).
 * Focus totality is wired with explicit focus properties,
 * not left to spatial search: the avatar's Down is the Home
 * item; each item's Up/Down is its neighbour; Down from
 * Settings stays on Settings; Up from the avatar stays on
 * the avatar. Right leaves the bar by ordinary spatial
 * focus movement.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun TvRail(
    currentRoute: String,
    signedIn: Boolean,
    viewerName: String?,
    avatarUrl: String?,
    avatarRequester: FocusRequester,
    itemRequesters: List<FocusRequester>,
    onNavigate: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val barShape = RoundedCornerShape(du(TvRailSpec.BAR_RADIUS))
    Box(
        modifier = modifier
            .width(du(TvRailSpec.WIDTH))
            .shadow(du(18f), barShape)
            .clip(barShape)
            .background(Color(0xFF121218).copy(alpha = 0.78f))
            .border(1.dp, Color.White.copy(alpha = 0.16f), barShape),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .padding(vertical = du(TvRailSpec.BAR_PAD_V)),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            RailAvatarTile(
                signedIn = signedIn,
                viewerName = viewerName,
                avatarUrl = avatarUrl,
                requester = avatarRequester,
                downRequester = itemRequesters.first(),
                onClick = { onNavigate("settings") }
            )
            Spacer(modifier = Modifier.height(du(TvRailSpec.TILE_GAP)))
            // The rail items, in order, Settings last.
            TV_RAIL_ITEMS.forEachIndexed { index, item ->
                RailItem(
                    item = item,
                    selected = currentRoute == item.route,
                    requester = itemRequesters[index],
                    upRequester = if (index == 0) {
                        avatarRequester
                    } else {
                        itemRequesters[index - 1]
                    },
                    downRequester = if (index == TV_RAIL_ITEMS.lastIndex) {
                        FocusRequester.Cancel
                    } else {
                        itemRequesters[index + 1]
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
 * The avatar door (design v2): a du(32) tile at radius du(9)
 * — the AniList avatar image when signed in with one, else
 * the person glyph. Focusable; OK opens the Settings route
 * (Settings/Account, as before). Focus draws the white
 * treatment: a white-filled tile for the glyph form, a white
 * ring around the photo form.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun RailAvatarTile(
    signedIn: Boolean,
    viewerName: String?,
    avatarUrl: String?,
    requester: FocusRequester,
    downRequester: FocusRequester,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    // 1.17.2: the avatar slot is a CIRCLE (the floating
    // bar's selected/focused language) — photo clipped to
    // the circle, focus ringed or filled in white.
    val shape = RoundedCornerShape(percent = 50)
    val hasPhoto = signedIn && !avatarUrl.isNullOrBlank()
    Box(
        modifier = Modifier
            .size(du(TvRailSpec.TILE))
            .focusRequester(requester)
            .onFocusChanged { state ->
                focused = state.isFocused || state.hasFocus
            }
            .focusProperties {
                up = FocusRequester.Cancel
                down = downRequester
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onClick() }
            .then(
                when {
                    hasPhoto && focused ->
                        Modifier.border(du(2f), Color.White, shape)
                    !hasPhoto && focused ->
                        Modifier.background(Color.White, shape)
                    else -> Modifier
                }
            )
            .clip(shape),
        contentAlignment = Alignment.Center
    ) {
        when {
            hasPhoto -> AsyncImage(
                model = avatarUrl,
                contentDescription = viewerName,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(du(TvRailSpec.TILE))
            )
            else -> Icon(
                imageVector = Icons.Filled.Person,
                contentDescription = "Sign in",
                tint = if (focused) Color.Black else Color.White.copy(alpha = 0.62f),
                modifier = Modifier.size(du(19f))
            )
        }
    }
}

/**
 * One rail item: a du(32) tile, icon du(17). The current
 * route's tile and a focused tile are a WHITE CIRCLE with
 * a black icon (the hero-fix mockup's selected state);
 * otherwise the icon is white 62% on the bar's glass.
 * No label, ever.
 */
@Composable
private fun RailItem(
    item: TvRailItem,
    selected: Boolean,
    requester: FocusRequester,
    upRequester: FocusRequester,
    downRequester: FocusRequester,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val lit = focused || selected
    Box(
        modifier = Modifier
            .size(du(TvRailSpec.TILE))
            .focusRequester(requester)
            .onFocusChanged { state ->
                focused = state.isFocused || state.hasFocus
            }
            .focusProperties {
                up = upRequester
                down = downRequester
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onClick() }
            .then(
                if (lit) {
                    Modifier.background(
                        Color.White,
                        RoundedCornerShape(percent = 50)
                    )
                } else {
                    Modifier
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = item.icon,
            contentDescription = item.label,
            tint = if (lit) Color.Black else Color.White.copy(alpha = 0.62f),
            modifier = Modifier.size(du(TvRailSpec.ICON))
        )
    }
}
