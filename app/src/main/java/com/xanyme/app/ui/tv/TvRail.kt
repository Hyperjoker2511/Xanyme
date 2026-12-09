package com.xanyme.app.ui.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryBooks
import androidx.compose.material.icons.filled.Person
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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

/**
 * The left rail (spec §3.1 + correction C-B10, 1.15.0): an
 * OVERLAY panel on a solid [TvColors.Bg] background — collapsed
 * 74 design units, expanded 224. Since 1.16.0 the expansion
 * rides the motion system: [animateRailProgress] drives the
 * panel's width in the layout phase ([Modifier.tvRailWidth],
 * on [TvMotion]'s critically-damped Settle spring — no wobble,
 * and a focus flick across the rail edge reverses it from its
 * current position) and the labels fade/drift in over the last
 * stretch of the glide ([Modifier.tvRailLabel]). It never
 * changes the content's geometry; the shell draws the 72%
 * black tint over the page behind the panel while expanded.
 *
 * Contents, top to bottom: the AniList avatar block, then the
 * six [TV_RAIL_ITEMS]. Focus totality (C-B10) is wired with
 * explicit focus properties, not left to spatial search:
 * avatar's Down is the Home item; each item's Up/Down is its
 * neighbour; Down from Settings stays on Settings; Up from the
 * avatar stays on the avatar. Right on any rail stop collapses
 * the rail and returns focus to content ([onCollapseToContent]);
 * any rail stop gaining focus expands the rail
 * ([onFocusEntered]).
 *
 * @param labelsVisible kept from the shell's call: the shell
 *   passes its expanded flag. Label visibility itself now
 *   rides the expansion progress (see [Modifier.tvRailLabel]),
 *   so labels are always composed and simply fade — a
 *   collapsing panel's words dissolve in its first stretch
 *   instead of vanishing at a threshold.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun TvRail(
    expanded: Boolean,
    labelsVisible: Boolean,
    currentRoute: String,
    signedIn: Boolean,
    viewerName: String?,
    avatarUrl: String?,
    avatarRequester: FocusRequester,
    itemRequesters: List<FocusRequester>,
    onFocusEntered: () -> Unit,
    onCollapseToContent: () -> Unit,
    onNavigate: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val progress = animateRailProgress(expanded)
    Column(
        modifier = modifier
            .tvRailWidth(
                progress = { progress.value },
                collapsed = du(74f),
                expanded = du(224f)
            )
            .fillMaxHeight()
            .clip(RectangleShape)
            .background(TvColors.Bg)
            .padding(top = du(24f))
    ) {
        RailAvatarBlock(
            signedIn = signedIn,
            viewerName = viewerName,
            avatarUrl = avatarUrl,
            progress = { progress.value },
            requester = avatarRequester,
            downRequester = itemRequesters.first(),
            onFocusEntered = onFocusEntered,
            onCollapseToContent = onCollapseToContent,
            onClick = { onNavigate("settings") }
        )
        Spacer(modifier = Modifier.height(du(10f)))
        TV_RAIL_ITEMS.forEachIndexed { index, item ->
            RailItem(
                item = item,
                selected = currentRoute == item.route,
                progress = { progress.value },
                requester = itemRequesters[index],
                upRequester = if (index == 0) avatarRequester else itemRequesters[index - 1],
                downRequester = if (index == TV_RAIL_ITEMS.lastIndex) {
                    FocusRequester.Cancel
                } else {
                    itemRequesters[index + 1]
                },
                onFocusEntered = onFocusEntered,
                onCollapseToContent = onCollapseToContent,
                onClick = { onNavigate(item.route) }
            )
        }
    }
}

/** Right on a rail stop = collapse + return focus to content
 *  (C-B10). Consumed here so the press never also acts on the
 *  content the focus is returning to. */
private fun Modifier.railRightKey(onCollapseToContent: () -> Unit): Modifier =
    onPreviewKeyEvent { event ->
        if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionRight) {
            onCollapseToContent()
            true
        } else {
            false
        }
    }

/**
 * The avatar block (spec §3.1 + C-B10): a 42 design-unit circle
 * — the AniList avatar image when signed in with one, else the
 * account initial in the circle; signed out, the person glyph.
 * Beside it when expanded: the viewer's name at 14, or
 * "Sign in" when signed out. Focusable; OK opens the Settings
 * route. Focus draws the spec's 2-wide white border.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun RailAvatarBlock(
    signedIn: Boolean,
    viewerName: String?,
    avatarUrl: String?,
    progress: () -> Float,
    requester: FocusRequester,
    downRequester: FocusRequester,
    onFocusEntered: () -> Unit,
    onCollapseToContent: () -> Unit,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(du(58f))
            .focusRequester(requester)
            .onFocusChanged { state ->
                val now = state.isFocused || state.hasFocus
                if (now) onFocusEntered()
                focused = now
            }
            .focusProperties {
                up = FocusRequester.Cancel
                down = downRequester
            }
            .railRightKey(onCollapseToContent)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onClick() }
            .padding(start = du(16f)),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(du(42f))
                .then(
                    if (focused) Modifier.border(du(2f), Color.White, CircleShape)
                    else Modifier
                )
                .clip(CircleShape)
                .background(TvColors.Surface2),
            contentAlignment = Alignment.Center
        ) {
            when {
                signedIn && !avatarUrl.isNullOrBlank() -> AsyncImage(
                    model = avatarUrl,
                    contentDescription = viewerName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(du(42f))
                )
                signedIn -> Text(
                    text = viewerName?.firstOrNull()?.uppercaseChar()?.toString() ?: "?",
                    color = TvColors.Text,
                    fontSize = su(18f),
                    fontWeight = FontWeight.Bold
                )
                else -> Icon(
                    imageVector = Icons.Filled.Person,
                    contentDescription = "Sign in",
                    tint = TvColors.Text,
                    modifier = Modifier.size(du(24f))
                )
            }
        }
        Text(
            text = if (signedIn) viewerName ?: "AniList" else "Sign in",
            color = TvColors.Text,
            fontSize = su(14f),
            fontWeight = if (focused) FontWeight.Bold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .padding(start = du(12f), end = du(12f))
                .tvRailLabel(progress)
        )
    }
}

/**
 * One rail item (spec §3.1): height 58, icon slot 38 with the
 * icon at 21, label 16 (w400, w700 white when focused).
 * Unselected: icon white 54%, text white 70%. The current
 * route's item reads full white. Focused: a 3-wide white left
 * border and the content scaled 1.06.
 */
@Composable
private fun RailItem(
    item: TvRailItem,
    selected: Boolean,
    progress: () -> Float,
    requester: FocusRequester,
    upRequester: FocusRequester,
    downRequester: FocusRequester,
    onFocusEntered: () -> Unit,
    onCollapseToContent: () -> Unit,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(du(58f))
    ) {
        if (focused) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .width(du(3f))
                    .fillMaxHeight()
                    .background(Color.White)
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight()
                .focusRequester(requester)
                .onFocusChanged { state ->
                    val now = state.isFocused || state.hasFocus
                    if (now) onFocusEntered()
                    focused = now
                }
                .focusProperties {
                    up = upRequester
                    down = downRequester
                }
                .railRightKey(onCollapseToContent)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { onClick() }
                .padding(start = du(18f))
                .graphicsLayer {
                    if (focused) {
                        scaleX = 1.06f
                        scaleY = 1.06f
                    }
                },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier.size(du(38f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = item.icon,
                    contentDescription = item.label,
                    tint = when {
                        focused || selected -> Color.White
                        else -> Color.White.copy(alpha = 0.54f)
                    },
                    modifier = Modifier.size(du(21f))
                )
            }
            Text(
                text = item.label,
                color = when {
                    focused || selected -> Color.White
                    else -> Color.White.copy(alpha = 0.70f)
                },
                fontSize = su(16f),
                fontWeight = if (focused) FontWeight.Bold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .padding(start = du(8f), end = du(12f))
                    .tvRailLabel(progress)
            )
        }
    }
}
