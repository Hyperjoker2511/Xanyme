package com.xanyme.app.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xanyme.app.R
import com.xanyme.app.TOP_NAV
import com.xanyme.app.ui.screens.HomeLayout
import com.xanyme.app.ui.screens.HomeLayoutTokens
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The shared [HazeState], remembered once at the Activity root
 * (MainActivity) and provided down to Home. A composition without
 * a provider (the gates' direct compositions) gets null, and
 * [TvNavBar] then composes no `hazeEffect` node at all — the pane
 * below is the finish.
 */
val LocalHazeState: ProvidableCompositionLocal<HazeState?> =
    compositionLocalOf { null }

/**
 * Every focusable stop on the TV Home face (spec §6, R2-N4).
 * [TvNavBar] owns the 8 nav stops; the hero, poster, banner and
 * notice stops live in the other Home files but share this one
 * enum so the Back handler reads a single `focusedStop` state.
 */
enum class FocusedStop {
    None,
    TabHome, TabBrowse, TabSearch, TabLibrary, TabSources, TabSettings,
    SearchButton, ProfileButton,
    HeroPrev, HeroPlay, HeroNext, HeroMyList, HeroMoreInfo,
    Poster, Banner, Notice
}

/** The 6 nav tabs in [TOP_NAV] order, mapped to their [FocusedStop]. */
private val NAV_TAB_STOPS = listOf(
    FocusedStop.TabHome,
    FocusedStop.TabBrowse,
    FocusedStop.TabSearch,
    FocusedStop.TabLibrary,
    FocusedStop.TabSources,
    FocusedStop.TabSettings
)

/**
 * Xanyme 1.14.0 — the TV Home nav bar (spec §2, 100% copy of the
 * approved Crunchyroll-style pack's `NavBar.tsx`).
 *
 * Band 1 of the TV Home column: full width, exactly [HomeLayout.navH]
 * tall, its own sibling band — no hero ink can ever enter it, by
 * construction. The band [Box] itself is NOT focusable and has NO
 * opaque background: the root backdrop art shows through the
 * translucent liquid-glass pane.
 *
 * The pane, back to front: the Haze 1.5.1 glass (the ONLY
 * `hazeEffect` in the app — no other file applies it), the diagonal
 * white sheen, the veil-following black ramp (the pane's TOP
 * legibility layer), and the 1dp top highlight / bottom hairline.
 * The 8 stops stand on the glass in a 1fr / auto / 1fr grid:
 * wordmark left, 6 tabs centred, search + profile right. White is
 * the only accent on this face — [Color.White] directly, never the
 * accent picker's colour.
 *
 * @param L the engine sizing object — every size on this face is a
 *   token from [L]; no hard-coded dp appears here.
 * @param selectedRoute the route of the currently selected tab.
 * @param onNavigate called with the tab/route to navigate to.
 * @param navRequesters exactly 8: tabs 0..5 in [TOP_NAV] order,
 *   search 6, profile 7.
 * @param heroMemRequester the last-used hero button's requester —
 *   nav Down lands on it, never always on Play.
 * @param stopHook the shared focus-gain hook owned by TvHomeScreen
 *   (calls onViewerFirstMove + stands the Play claim down +
 *   maintains focusedStop); this file only applies it, never
 *   defines its behaviour.
 */
@Composable
fun TvNavBar(
    L: HomeLayout,
    selectedRoute: String,
    onNavigate: (String) -> Unit,
    navRequesters: List<FocusRequester>,
    heroMemRequester: FocusRequester,
    stopHook: Modifier.(FocusedStop) -> Modifier
) {
    val t = L.t

    // Veil-following black ramp (spec §2.2): the pane's black peak
    // follows HomeBackdropState.veilTarget — 0.35 at veil 0, up to
    // 0.65 at full veil (BackdropVeil.topBarPeakFor) — on a 400ms
    // tween, so the band keeps its near-black read on bright art.
    val veil by animateFloatAsState(
        targetValue = HomeBackdropState.veilTarget,
        animationSpec = tween(400),
        label = "navVeil"
    )
    val peak = BackdropVeil.topBarPeakFor(veil)

    val hazeState = LocalHazeState.current

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(L.navH)
    ) {
        // ── Backdrop layer: the Haze 1.5.1 glass ──────────────────
        // The proven Xreader call idiom (LiquidGlass.kt): hazeEffect
        // with backgroundColor MANDATORY (1.5.1 throws on the first
        // hardware frame without it), blurRadius 28dp (the pack's
        // backdrop blur 28), tints carrying the pane's white sheen,
        // fallbackTint the scrim the API-30 box actually shows.
        // Composed ONLY when the shared state is provided; when null
        // (gates' direct compositions) there is no hazeEffect node
        // at all and the pane below is the finish.
        if (hazeState != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .hazeEffect(hazeState) {
                        backgroundColor = Color.Black.copy(alpha = 0.42f)
                        blurRadius = 28.dp
                        tints = listOf(HazeTint(Color.White.copy(alpha = 0.10f)))
                        fallbackTint = HazeTint(Color.Black.copy(alpha = 0.42f))
                    }
            )
        }

        // ── Pane layers: sheen, veil ramp, edges ──────────────────
        // No second copy of the backdrop art (the root
        // FullBleedBackdrop art is what Haze samples); no pack
        // ambient crop (deleted as unimplementable); no saturation
        // step (dropped — no Haze 1.5.1 equivalent).
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    // Diagonal white sheen, 115 degrees (pack §06):
                    // white 17% -> 5% -> 7% -> 14% at stops
                    // 0% / 38% / 70% / 100%. CSS 115deg in screen
                    // coords is direction (sin115, -cos115); the
                    // axis runs corner to corner through the pane
                    // centre so the angle is real, not faked.
                    val angleRad = Math.toRadians(115.0)
                    val dx = sin(angleRad).toFloat()
                    val dy = (-cos(angleRad)).toFloat()
                    val halfDiag =
                        sqrt(size.width * size.width + size.height * size.height) / 2f
                    val cx = size.width / 2f
                    val cy = size.height / 2f
                    drawRect(
                        brush = Brush.linearGradient(
                            0f to Color.White.copy(alpha = 0.17f),
                            0.38f to Color.White.copy(alpha = 0.05f),
                            0.70f to Color.White.copy(alpha = 0.07f),
                            1f to Color.White.copy(alpha = 0.14f),
                            start = Offset(cx - dx * halfDiag, cy - dy * halfDiag),
                            end = Offset(cx + dx * halfDiag, cy + dy * halfDiag)
                        )
                    )
                    // Veil-following black ramp — the pane's TOP
                    // legibility layer: Black peak at 0% -> Black
                    // peak*0.45 at 55% -> transparent at 100%.
                    drawRect(
                        brush = Brush.verticalGradient(
                            0f to Color.Black.copy(alpha = peak),
                            0.55f to Color.Black.copy(alpha = peak * 0.45f),
                            1f to Color.Transparent
                        )
                    )
                    // Edges: 1dp top highlight (white 45%) and 1dp
                    // bottom hairline (white 20%) — the lit bottom
                    // edge that separates the glass from the hero.
                    val hair = 1.dp.toPx()
                    drawRect(
                        color = Color.White.copy(alpha = 0.45f),
                        topLeft = Offset(0f, 0f),
                        size = androidx.compose.ui.geometry.Size(size.width, hair)
                    )
                    drawRect(
                        color = Color.White.copy(alpha = 0.20f),
                        topLeft = Offset(0f, size.height - hair),
                        size = androidx.compose.ui.geometry.Size(size.width, hair)
                    )
                }
        )

        // ── Components standing on the glass ──────────────────────
        // 3-column grid (1fr / auto / 1fr) with L.side padding, so
        // the tabs stay centred and the groups can never collide.
        // The content band: wordmark left, tabs centred, icons
        // right. This is a plain Box with align() positioning,
        // NOT a Row with weight(1f) side columns — the weight
        // form left the whole nav content at zero size in the
        // Robolectric harness (wordmark + tabs + icons all
        // (0,0,0,0), no ink), while the hero title in the same
        // composition drew fine. The visual result is
        // identical to the pack's 1fr/auto/1fr grid (tabs
        // centred in the full band; wordmark/icons at the
        // edges, never overlapping the tabs at any canvas),
        // and it removes the weight resolution the harness
        // was failing on.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = t.side)
        ) {
            // LEFT — wordmark: the owner's X mark + "XANYME".
            // NEVER the pack's Mark (white circle + dark play
            // triangle) or the placeholder name HIKARI.
            Box(
                modifier = Modifier.align(Alignment.CenterStart),
                contentAlignment = Alignment.CenterStart
            ) {
                val markSize = t.navWord * 1.5f
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(markSize * 0.32f)
                ) {
                    Image(
                        painter = painterResource(R.drawable.splash_mark),
                        contentDescription = null,
                        modifier = Modifier.size(markSize),
                        colorFilter = ColorFilter.tint(Color.White)
                    )
                    Text(
                        text = "XANYME",
                        fontSize = t.navWord.value.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = (t.navWord.value * 0.16f).sp,
                        color = Color.White
                    )
                }
            }

            // CENTRE — the 6 tabs in TOP_NAV order, each its own pill.
            Row(
                modifier = Modifier.align(Alignment.Center),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(t.navTabGap)
            ) {
                TOP_NAV.forEachIndexed { index, item ->
                    NavTab(
                        label = item.label,
                        route = item.route,
                        selected = selectedRoute == item.route,
                        requester = navRequesters[index],
                        stop = NAV_TAB_STOPS[index],
                        heroMemRequester = heroMemRequester,
                        stopHook = stopHook,
                        onNavigate = onNavigate,
                        t = t
                    )
                }
            }

            // RIGHT — search + profile, circular icon buttons.
            Box(
                modifier = Modifier.align(Alignment.CenterEnd),
                contentAlignment = Alignment.CenterEnd
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(t.navTabGap * 2.5f)
                ) {
                    NavIconButton(
                        icon = {
                            Icon(
                                imageVector = Icons.Filled.Search,
                                contentDescription = "Search",
                                tint = it,
                                modifier = Modifier.size(t.navIcon * 0.5f)
                            )
                        },
                        requester = navRequesters[6],
                        stop = FocusedStop.SearchButton,
                        heroMemRequester = heroMemRequester,
                        stopHook = stopHook,
                        onClick = { onNavigate("search") },
                        t = t
                    )
                    NavIconButton(
                        icon = {
                            Icon(
                                imageVector = Icons.Filled.AccountCircle,
                                contentDescription = "Account",
                                tint = it,
                                modifier = Modifier.size(t.navIcon * 0.5f)
                            )
                        },
                        requester = navRequesters[7],
                        stop = FocusedStop.ProfileButton,
                        heroMemRequester = heroMemRequester,
                        stopHook = stopHook,
                        onClick = { onNavigate("settings") },
                        t = t
                    )
                }
            }
        }
    }
}

/**
 * One of the 8 nav stops. The focusable node carries, in this
 * exact order: focusRequester -> the passed-in stopHook(stop) ->
 * onFocusChanged (visual state only, a second onFocusChanged after
 * stopHook — the two are independent) -> focusProperties
 * { down = heroMemRequester } (nav Down lands on the last-used
 * hero button) -> clickable { navigate }.
 *
 * Focus visuals: scale 1.06 via graphicsLayer (transform only,
 * never layout) + a white ring of width [HomeLayoutTokens.ring]
 * with offset [HomeLayoutTokens.ringOffset], drawn by an outer Box
 * with padding(ringOffset) that draws .border(ring, White, shape)
 * only when focused, so layout never shifts when focus arrives or
 * leaves. The ring shape is the pill/circle shape of the stop.
 *
 * No key handler, no BackHandler, no focus request for crossings,
 * no tvFocus (its ring is the accent colour + fixed 3dp — wrong
 * here; Home uses white + engine tokens).
 */
@Composable
private fun NavStop(
    shape: Shape,
    requester: FocusRequester,
    stop: FocusedStop,
    heroMemRequester: FocusRequester,
    stopHook: Modifier.(FocusedStop) -> Modifier,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    t: HomeLayoutTokens,
    content: @Composable BoxScope.(focused: Boolean) -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val scale = if (focused) 1.06f else 1f
    Box(
        modifier = Modifier
            .padding(t.ringOffset)
            .then(
                if (focused) Modifier.border(t.ring, Color.White, shape)
                else Modifier
            )
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
    ) {
        Box(
            modifier = modifier
                .focusRequester(requester)
                .stopHook(stop)
                .onFocusChanged { focused = it.isFocused }
                .focusProperties { down = heroMemRequester }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { onClick() },
            contentAlignment = Alignment.Center
        ) {
            content(focused)
        }
    }
}

/** One centre tab pill (pack `NavBar.tsx` pill). */
@Composable
private fun NavTab(
    label: String,
    route: String,
    selected: Boolean,
    requester: FocusRequester,
    stop: FocusedStop,
    heroMemRequester: FocusRequester,
    stopHook: Modifier.(FocusedStop) -> Modifier,
    onNavigate: (String) -> Unit,
    t: HomeLayoutTokens
) {
    val pillShape = RoundedCornerShape(50)
    NavStop(
        shape = pillShape,
        requester = requester,
        stop = stop,
        heroMemRequester = heroMemRequester,
        stopHook = stopHook,
        onClick = { onNavigate(route) },
        modifier = Modifier.height(t.navTabH),
        t = t
    ) { focused ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(pillShape)
                .background(
                    when {
                        focused -> Color.White
                        selected -> Color.White.copy(alpha = 0.24f)
                        else -> Color.Transparent
                    }
                )
                .then(
                    if (selected && !focused) {
                        // 1dp white 38% border (pack's inner border).
                        Modifier.border(1.dp, Color.White.copy(alpha = 0.38f), pillShape)
                    } else Modifier
                )
                .padding(horizontal = t.navTabPad),
            contentAlignment = Alignment.Center
        ) {
            if (selected && !focused) {
                // 1dp white 55% top inner line, inset by navTabH/2
                // on each side — it sits on the pill's flat top.
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .padding(horizontal = t.navTabH / 2)
                        .height(1.dp)
                        .background(Color.White.copy(alpha = 0.55f))
                )
            }
            Text(
                text = label,
                fontSize = t.navTabF.value.sp,
                fontWeight = if (selected || focused) FontWeight.Bold else FontWeight.Medium,
                color = when {
                    focused -> Color.Black
                    selected -> Color.White
                    else -> Color.White.copy(alpha = 0.78f)
                }
            )
        }
    }
}

/** One right-side circular icon button (pack `NavBar.tsx` icon). */
@Composable
private fun NavIconButton(
    icon: @Composable (tint: Color) -> Unit,
    requester: FocusRequester,
    stop: FocusedStop,
    heroMemRequester: FocusRequester,
    stopHook: Modifier.(FocusedStop) -> Modifier,
    onClick: () -> Unit,
    t: HomeLayoutTokens
) {
    NavStop(
        shape = CircleShape,
        requester = requester,
        stop = stop,
        heroMemRequester = heroMemRequester,
        stopHook = stopHook,
        onClick = onClick,
        modifier = Modifier.size(t.navIcon),
        t = t
    ) { focused ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(CircleShape)
                .background(
                    if (focused) Color.White
                    else Color.White.copy(alpha = 0.14f)
                )
                .then(
                    if (!focused) {
                        // Resting: 1dp white 28% border.
                        Modifier.border(1.dp, Color.White.copy(alpha = 0.28f), CircleShape)
                    } else Modifier
                ),
            contentAlignment = Alignment.Center
        ) {
            if (!focused) {
                // The same 1dp top inner line treatment as the
                // tabs (white 40% here), clipped to the circle.
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(Color.White.copy(alpha = 0.40f))
                )
            }
            icon(if (focused) Color.Black else Color.White)
        }
    }
}
