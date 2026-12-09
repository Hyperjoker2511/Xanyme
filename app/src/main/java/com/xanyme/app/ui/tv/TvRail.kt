package com.xanyme.app.ui.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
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

/** The rail's geometry (1.17.0, Home design v2 — LOCKED):
 *  a fixed slim strip du(59) wide under a horizontal gradient
 *  scrim; tiles du(32) at radius du(9). */
internal object TvRailSpec {
    const val WIDTH = 59f
    const val TILE = 32f
    const val TILE_RADIUS = 9f
    const val ICON = 17f
    const val TOP_PAD = 23f
    const val TILE_GAP = 11f
}

/**
 * The left rail (1.17.0 — Home design v2, LOCKED): a FIXED
 * slim icons-only strip. Width du(59), a horizontal gradient
 * scrim over the page (near-black 72% at the edge → 28% at
 * 78% → transparent), NO expansion, NO labels, NO name text,
 * NO logo box, NO tint box behind it.
 *
 * Contents, top to bottom: the viewer avatar door (the
 * AniList avatar image when signed in with one, else the
 * person glyph — a focusable door to Settings/Account, as
 * before), then [TV_RAIL_ITEMS] in order with Settings
 * pinned to the bottom (a weight spacer before it).
 *
 * Tiles are du(32) at radius du(9). The CURRENT route's tile
 * is white-filled with a black icon; a FOCUSED tile takes
 * the same white treatment; every other icon is white ~85%.
 * Focus totality is wired with explicit focus properties,
 * not left to spatial search: the avatar's Down is the Home
 * item; each item's Up/Down is its neighbour; Down from
 * Settings stays on Settings; Up from the avatar stays on
 * the avatar. Right leaves the rail by ordinary spatial
 * focus movement — there is no collapse any more.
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
    Box(
        modifier = modifier
            .width(du(TvRailSpec.WIDTH))
            .fillMaxHeight()
            .background(
                Brush.horizontalGradient(
                    colorStops = arrayOf(
                        0f to Color(0xFF08080B).copy(alpha = 0.72f),
                        0.78f to Color(0xFF08080B).copy(alpha = 0.28f),
                        1f to Color.Transparent
                    )
                )
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .padding(top = du(TvRailSpec.TOP_PAD)),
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
            Spacer(modifier = Modifier.height(du(20f)))
            // The rail items above Settings, in order.
            val mainItems = TV_RAIL_ITEMS.dropLast(1)
            mainItems.forEachIndexed { index, item ->
                RailItem(
                    item = item,
                    selected = currentRoute == item.route,
                    requester = itemRequesters[index],
                    upRequester = if (index == 0) {
                        avatarRequester
                    } else {
                        itemRequesters[index - 1]
                    },
                    downRequester = itemRequesters[index + 1],
                    onClick = { onNavigate(item.route) }
                )
                Spacer(modifier = Modifier.height(du(TvRailSpec.TILE_GAP)))
            }
            Spacer(modifier = Modifier.weight(1f))
            // Settings sits at the bottom (design v2).
            val settingsIndex = TV_RAIL_ITEMS.lastIndex
            val settings = TV_RAIL_ITEMS[settingsIndex]
            RailItem(
                item = settings,
                selected = currentRoute == settings.route,
                requester = itemRequesters[settingsIndex],
                upRequester = itemRequesters[settingsIndex - 1],
                downRequester = FocusRequester.Cancel,
                onClick = { onNavigate(settings.route) }
            )
            Spacer(modifier = Modifier.height(du(TvRailSpec.TILE_GAP)))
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
    val shape = RoundedCornerShape(du(TvRailSpec.TILE_RADIUS))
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
                tint = if (focused) Color.Black else Color.White.copy(alpha = 0.85f),
                modifier = Modifier.size(du(19f))
            )
        }
    }
}

/**
 * One rail item (design v2): a du(32) tile at radius du(9),
 * icon du(17). The current route's tile and a focused tile
 * are white-filled with a black icon; otherwise the icon is
 * white ~85% on transparency. No label, ever.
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
                        RoundedCornerShape(du(TvRailSpec.TILE_RADIUS))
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
            tint = if (lit) Color.Black else Color.White.copy(alpha = 0.85f),
            modifier = Modifier.size(du(TvRailSpec.ICON))
        )
    }
}
