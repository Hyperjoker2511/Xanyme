package com.xanyme.app.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.xanyme.app.data.Media
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import com.xanyme.app.ui.theme.SurfaceFill

/**
 * Section title: 26sp semibold on TV (20sp on phone), used by
 * every row/shelf heading app-wide so a screen is learned once.
 * PLAIN WHITE since 1.1.9 (Crunchyroll accent discipline, adopted
 * whole): violet is reserved for exactly four jobs — focus, the
 * primary action, progress, the active tab — and a section title
 * is none of them. (DESIGN-V1's violet titles are superseded,
 * the same ruling that whitened the Details titles in 1.1.8, now
 * applied app-wide.)
 */
@Composable
fun SectionTitle(text: String, isTv: Boolean, modifier: Modifier = Modifier) {
    Text(
        text = text,
        color = androidx.compose.ui.graphics.Color.White,
        fontSize = if (isTv) 26.sp else 20.sp,
        fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
        modifier = modifier
    )
}

/**
 * Long-press / Menu-key poster actions (1.1.1): big focusable Play /
 * library / Details buttons in a dialog. Only the actions a screen
 * actually has callbacks for are shown. The first action takes focus
 * on TV so the D-pad lands somewhere useful.
 */
@Composable
fun PosterActionsDialog(
    title: String,
    isTv: Boolean,
    onDismiss: () -> Unit,
    onPlay: (() -> Unit)? = null,
    playLabel: String = "Play",
    libraryLabel: String? = null,
    onToggleLibrary: (() -> Unit)? = null,
    onDetails: (() -> Unit)? = null,
    detailsLabel: String = "Details",
    // Remove from Continue Watching (1.3.0): shown only when the
    // long-pressed poster came from the Continue Watching row.
    // Clears the show's saved progress; the library is untouched
    // and playing the show again re-enters it. No confirm step.
    onRemoveFromContinueWatching: (() -> Unit)? = null
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = com.xanyme.app.ui.theme.SurfaceDark,
        title = {
            Text(
                title,
                color = androidx.compose.ui.graphics.Color.White,
                fontSize = if (isTv) 26.sp else 20.sp,
                fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            // Exactly one action — the PRIMARY one — takes initial
            // focus on TV. Play is primary when it exists. With no
            // Play, an "Open" Details action is primary (Library's
            // dialog: Open must win over Remove from Library — the
            // 1.1.0 pass landed initial focus on Remove, a destructive
            // action); the library toggle is primary only when it is
            // the sole substantive action beside a plain Details.
            val playFocus = onPlay != null
            val openFocus = onPlay == null && onDetails != null && detailsLabel == "Open"
            val detailsFocus = openFocus ||
                (onPlay == null && onToggleLibrary == null && onDetails != null)
            val libraryFocus = onPlay == null && !detailsFocus && onToggleLibrary != null
            Column(verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp)) {
                if (onPlay != null) {
                    Button(
                        onClick = { onDismiss(); onPlay() },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary),
                        shape = RoundedCornerShape(28.dp),
                        modifier = (if (isTv && playFocus) Modifier.tvInitialFocus() else Modifier)
                            .fillMaxWidth().height(56.dp)
                            .tvFocus(isTv, RoundedCornerShape(28.dp), focusedScale = 1.03f)
                    ) { Text("▶  $playLabel", fontSize = 18.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold) }
                }
                if (onToggleLibrary != null && libraryLabel != null) {
                    Button(
                        onClick = { onDismiss(); onToggleLibrary() },
                        shape = RoundedCornerShape(28.dp),
                        modifier = (if (isTv && libraryFocus) Modifier.tvInitialFocus() else Modifier)
                            .fillMaxWidth().height(56.dp)
                            .tvFocus(isTv, RoundedCornerShape(28.dp), focusedScale = 1.03f)
                    ) { Text(libraryLabel, fontSize = 18.sp) }
                }
                if (onDetails != null) {
                    Button(
                        onClick = { onDismiss(); onDetails() },
                        shape = RoundedCornerShape(28.dp),
                        modifier = (if (isTv && detailsFocus) Modifier.tvInitialFocus() else Modifier)
                            .fillMaxWidth().height(56.dp)
                            .tvFocus(isTv, RoundedCornerShape(28.dp), focusedScale = 1.03f)
                    ) { Text(detailsLabel, fontSize = 18.sp) }
                }
                if (onRemoveFromContinueWatching != null) {
                    Button(
                        onClick = { onDismiss(); onRemoveFromContinueWatching() },
                        shape = RoundedCornerShape(28.dp),
                        modifier = Modifier
                            .fillMaxWidth().height(56.dp)
                            .tvFocus(isTv, RoundedCornerShape(28.dp), focusedScale = 1.03f)
                    ) { Text("Remove from Continue Watching", fontSize = 18.sp) }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = MaterialTheme.colorScheme.primary, fontSize = 16.sp) }
        }
    )
}

/**
 * The TV focus treatment, after AnymeX's focus recipe: when a
 * D-pad-focused element gains focus it grows slightly and gains a
 * solid accent ring, so the viewer can always see where they are.
 * On touch devices this is a no-op. Pair with a clickable/focusable
 * element — the focus state is read from the focusable child.
 */
@Composable
fun Modifier.tvFocus(
    isTv: Boolean,
    shape: Shape = RoundedCornerShape(12.dp),
    focusedScale: Float = 1.06f,
): Modifier {
    if (!isTv) return this
    var focused by remember { mutableStateOf(false) }
    return this
        .onFocusChanged { state -> focused = state.isFocused || state.hasFocus }
        .graphicsLayer {
            scaleX = if (focused) focusedScale else 1f
            scaleY = if (focused) focusedScale else 1f
        }
        .then(
            if (focused) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, shape) else Modifier
        )
}

/**
 * The TV row focus treatment (1.1.6): for full-width list rows,
 * where focus lands on a control INSIDE the row (an Install pill,
 * a Switch), a border around just that control left the owner
 * unable to tell which row he was on ("hard to see what I'm
 * selecting", 1.1.5 box proof). This tracks focus-WITHIN the row:
 * while anything inside holds D-pad focus, the row itself gets the
 * accent ring AND an accent-tinted fill lift, visible at TV
 * distance. Apply it where the row's own border/background are
 * composed (before the row's clip/background in the chain); it
 * contributes the ring + tint only while focused. On touch devices
 * it is a no-op.
 */
@Composable
fun Modifier.tvRowFocus(
    isTv: Boolean,
    shape: Shape = RoundedCornerShape(12.dp),
): Modifier {
    if (!isTv) return this
    var focused by remember { mutableStateOf(false) }
    // The ring colour is read HERE, where composition is legal,
    // and threaded into the plain factory below (1.6.0 accent
    // sweep, last site): the ring now follows the live accent
    // (colorScheme.primary) like every other focus ring.
    val ringColor = MaterialTheme.colorScheme.primary
    return this
        .onFocusChanged { state -> focused = state.hasFocus || state.isFocused }
        .tvRowFocusRing(focused, shape, ringColor)
}

/**
 * The focused look itself — accent ring + tint — split out from
 * [tvRowFocus] so the render harness can compose it directly:
 * focus DELIVERY is dead under Robolectric (semantics RequestFocus
 * leaves zero nodes focused, measured in the 1.1.5 and 1.1.6 proof
 * runs), so the harness applies this exact production branch with
 * the state the focus handler would have written, and says so.
 * The handler mechanism itself (onFocusChanged hasFocus) is the
 * same one tvFocus/PosterCard already ride on the box.
 */
fun Modifier.tvRowFocusRing(
    focused: Boolean,
    shape: Shape,
    ringColor: androidx.compose.ui.graphics.Color
): Modifier =
    then(
        if (focused) {
            Modifier
                .border(3.dp, ringColor, shape)
                .background(ringColor.copy(alpha = 0.14f), shape)
        } else {
            Modifier
        }
    )

/**
 * The pack focus ring (1.14.0, spec §2.1/§3.1/§4.1): the
 * Crunchyroll pack's focus treatment — a white ring of
 * [ring] drawn [ringOffset] OUTSIDE the element, plus an
 * optional [focusedScale] (the pack's 1.06). Drawn, never
 * laid out: the ring is painted outside the element's
 * bounds with drawWithCache, so focus never shifts layout
 * and the rail's gap check (§4.1) holds — the focused
 * card's ring + growth stay inside the gap. The caller
 * tracks [focused] via onFocusChanged on the focusable
 * node and passes it in; this only draws. Where the pack
 * animates the scale (the poster card's 140 ms), the
 * caller animates it and passes focusedScale = 1f so this
 * helper contributes the ring alone.
 */
fun Modifier.tvPackFocusRing(
    focused: Boolean,
    ring: Dp,
    ringOffset: Dp,
    shape: Shape,
    focusedScale: Float = 1.06f
): Modifier = this
    .graphicsLayer {
        scaleX = if (focused) focusedScale else 1f
        scaleY = if (focused) focusedScale else 1f
    }
    .drawWithCache {
        val off = ringOffset.toPx()
        val stroke = ring.toPx()
        val outline = shape.createOutline(
            Size(size.width + off * 2, size.height + off * 2),
            layoutDirection, this
        )
        // No drawOutline in Compose 1.7.6's DrawScope (nor
        // on Canvas) — the outline becomes a Path once, and
        // the ring is the stroked Path. Same pixels, same
        // shape-following geometry, for any Shape.
        val path = Path().apply {
            when (outline) {
                is Outline.Rectangle -> addRect(outline.rect)
                is Outline.Rounded -> addRoundRect(outline.roundRect)
                is Outline.Generic -> addPath(outline.path)
            }
        }
        onDrawBehind {
            if (focused) {
                translate(-off, -off) {
                    drawPath(path, color = Color.White, style = Stroke(stroke))
                }
            }
        }
    }

/**
 * The TV ambient backdrop: the focused title's artwork washes the
 * whole screen behind the rows. The image is requested tiny
 * (96x54) and stretched full-screen, which reads as a soft blur on
 * every Android version — a real blur filter needs API 31 and the
 * TV box runs Android 11 — and costs the box's small GPU almost
 * nothing. A scrim keeps the rows readable on top.
 */
@Composable
fun TvBackdrop(url: String?) {
    val context = LocalContext.current
    Box(modifier = Modifier.fillMaxSize()) {
        androidx.compose.animation.Crossfade(
            targetState = url,
            animationSpec = androidx.compose.animation.core.tween(durationMillis = 400),
            label = "tvBackdrop"
        ) { target ->
            if (target != null) {
                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(target)
                        .size(96, 54)
                        .crossfade(false)
                        .build(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Box(modifier = Modifier.fillMaxSize())
            }
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    androidx.compose.ui.graphics.Brush.verticalGradient(
                        colors = listOf(
                            androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.40f),
                            MaterialTheme.colorScheme.background.copy(alpha = 0.88f)
                        )
                    )
                )
        )
    }
}

/**
 * The visible poster-actions door (1.5.0) — one definition,
 * used by PosterCard and by the screens that keep their own
 * poster card (Search's SourceHitCard, SourceBrowse's
 * SourcePosterCard): a small focusable "More actions" button
 * for a poster's top-end corner, composed while its card
 * holds focus. It exists because the long-press behind
 * poster actions is undeliverable on the Jio remote (see
 * PosterCard's note); the button opens the same dialog the
 * long-press opened.
 */
@Composable
fun PosterActionsButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    IconButton(
        onClick = onClick,
        modifier = modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.62f))
            .tvFocus(true, CircleShape, focusedScale = 1.12f)
    ) {
        Icon(
            Icons.Filled.MoreVert,
            contentDescription = "More actions",
            tint = androidx.compose.ui.graphics.Color.White,
            modifier = Modifier.size(22.dp)
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PosterCard(
    media: Media,
    width: Dp,
    height: Dp,
    onClick: () -> Unit,
    progress: Float? = null,
    badge: String? = null,
    subtitle: String? = null,
    isTv: Boolean = false,
    onFocused: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    backed: Boolean = false,
    // 1.9.0 (STAGE-DOWN-DIAGNOSIS §5.4 / Part A4): ONE scroll
    // driver per landing. The explicit bring-into-view coroutine
    // below races the focus system's own bring-into-view on every
    // focus gain; Home's rows opt OUT of it (the focus system is
    // their only scroll driver). Every other screen keeps the
    // shipped behaviour — the parameter defaults to ON and only
    // Home passes false.
    bringIntoViewOnFocus: Boolean = true,
    // 1.9.0 (Part A1): an externally held FocusRequester for this
    // card, so a caller can move focus to it DIRECTLY (Home's
    // first card of the first row). Null everywhere else.
    focusRequester: FocusRequester? = null
) {
    var focused by remember { mutableStateOf(false) }
    val cardShape = RoundedCornerShape(14.dp)
    // Bring-into-view: when D-pad focus lands on this card, ask the
    // nearest scrollable ancestor to bring the WHOLE card into view
    // (one item at a time — no half-screen scroll leaps).
    val bringIntoViewRequester = remember { BringIntoViewRequester() }
    val cardScope = androidx.compose.runtime.rememberCoroutineScope()
    Column(
        modifier = modifier
            .then(
                if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier
            )
            .width(width)
            .then(
                // Backed (1.2.0, hygiene item 3 — Browse's portrait
                // cards): the title and meta sit on a solid card
                // block under the art instead of floating on
                // whatever is behind the grid. The block is
                // SurfaceVariantDark, NOT SurfaceDark (investigation
                // #4, 2026-12-02): #101014 over the #050507 page is
                // an 11/255 step — on the real panel the "solid"
                // block was invisible, so titles still read as
                // floating text. #1B1B22 is a 22/255 step, the same
                // surface the app's chips sit on: visibly a card.
                if (backed) {
                    Modifier
                        .clip(cardShape)
                        .background(com.xanyme.app.ui.theme.SurfaceVariantDark)
                        .padding(bottom = 12.dp)
                } else {
                    Modifier
                }
            )
            .bringIntoViewRequester(bringIntoViewRequester)
            .onFocusChanged { state ->
                val nowFocused = state.isFocused || state.hasFocus
                if (nowFocused && !focused) {
                    onFocused?.invoke()
                    if (isTv && bringIntoViewOnFocus) {
                        cardScope.launch { runCatching { bringIntoViewRequester.bringIntoView() } }
                    }
                }
                focused = nowFocused
            }
            .then(
                if (onLongClick != null) {
                    Modifier
                        .onPreviewKeyEvent { event ->
                            // Remote Menu key, or a long-press of the
                            // centre/OK button, opens poster actions.
                            val isMenu = event.key == Key.Menu && event.type == KeyEventType.KeyDown
                            val isLongCenter = event.type == KeyEventType.KeyUp &&
                                (event.key == Key.DirectionCenter || event.key == Key.Enter || event.key == Key.NumPadEnter) &&
                                event.nativeKeyEvent.isLongPress
                            if (isMenu || isLongCenter) {
                                onLongClick()
                                true
                            } else {
                                false
                            }
                        }
                        .combinedClickable(onClick = onClick, onLongClick = onLongClick)
                } else {
                    Modifier.clickable { onClick() }
                }
            )
    ) {
        Box(
            modifier = Modifier
                .width(width)
                .height(height)
                .graphicsLayer {
                    if (isTv && focused) {
                        scaleX = 1.06f
                        scaleY = 1.06f
                    }
                }
                .then(
                    if (isTv && focused) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, cardShape) else Modifier
                )
                .clip(cardShape)
                .background(SurfaceFill)
        ) {
            val density = LocalDensity.current
            val imageModel: Any = if (isTv) {
                // Sized, no-crossfade requests keep the TV box's small
                // GPU from stuttering while rows scroll.
                ImageRequest.Builder(LocalContext.current)
                    .data(media.coverUrl().orEmpty())
                    .size(with(density) { width.roundToPx() }, with(density) { height.roundToPx() })
                    .crossfade(false)
                    .build()
            } else {
                media.coverUrl().orEmpty()
            }
            AsyncImage(
                model = imageModel,
                contentDescription = media.titleText(),
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxWidth().height(height)
            )
            if (badge != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(MaterialTheme.colorScheme.primary)
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(badge, fontSize = 11.sp, color = MaterialTheme.colorScheme.onPrimary, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                }
            }
            // Visible actions door (1.5.0): the poster actions
            // behind onLongClick were reachable on the TV remote
            // ONLY by a long-press the Jio remote cannot deliver
            // (the key-preview detector waits for a KeyUp
            // long-press flag the remote never sends; the
            // combinedClickable long-click is a pointer gesture —
            // the same double death the 1.4.0 Sources tab door
            // died of, convicted in the uninstall investigation).
            // While the card holds focus, a real focusable "More
            // actions" button sits at the art's top-end corner —
            // the tab rows' cure (a visible button in the focus
            // chain) translated to a poster. It opens the SAME
            // actions dialog the long-press opened, so every
            // action behind it — Play, library, Details, and on
            // Continue Watching cards the Remove — keeps its
            // shipped shape; on CW cards the dialog's Remove
            // still executes with no further confirm, as shipped
            // in 1.3.0. Menu key and long-press stay as courtesy
            // triggers where a remote supports them; nothing
            // depends on them. Phone needs no door: touch
            // long-press is a pointer gesture and works there.
            if (isTv && onLongClick != null && focused) {
                PosterActionsButton(
                    onClick = { onLongClick() },
                    modifier = Modifier.align(Alignment.TopEnd).padding(8.dp)
                )
            }
            if (progress != null) {
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(4.dp),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                )
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = media.titleText(),
            color = MaterialTheme.colorScheme.onBackground,
            fontSize = if (isTv) 19.sp else 14.sp,
            fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = if (backed) 10.dp else 0.dp)
        )
        val sub = subtitle ?: run {
            val score = media.scoreText()?.let { "★ $it" }
            val eps = media.episodes?.let { "$it Ep" }
            listOfNotNull(score, eps).joinToString("  •  ")
        }
        if (sub.isNotEmpty()) {
            Text(
                text = sub,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = if (isTv) 16.sp else 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp).padding(horizontal = if (backed) 10.dp else 0.dp)
            )
        }
    }
}

/**
 * Title-block allowance under a poster card's art, worst case
 * (TWO title lines at the TV text sizes, which never shrink):
 * Browse's PosterCard block = 10dp spacer + 2×24dp title + 2dp +
 * 20dp meta line + 12dp backed bottom padding = 92. The source
 * card carries no meta line: 10 + 48 + 12 = 70. The compact grid
 * sizing budgets the block at its worst case so a poster's title
 * is never the part of the card that falls off the screen.
 */
internal const val POSTER_BLOCK_WITH_META_DP = 92
internal const val POSTER_BLOCK_TITLE_ONLY_DP = 70

/** Width-based starting column count for the compact TV grids. */
internal fun compactBaseColumns(widthDp: Int): Int = when {
    widthDp >= 1600 -> 8
    widthDp >= 1100 -> 7
    widthDp >= 800 -> 6
    else -> 4
}

/**
 * Compact, height-aware grid sizing (owner: "Compact",
 * 2026-12-02). The 1.2.1 grids sized cards from WIDTH only —
 * 4 across × 198dp at the box's 960dp — which made one Browse
 * row 364–387dp tall (297 art + 67–90 title block) against a
 * ~340dp grid viewport under the TopBar and header: the first
 * row's titles sat exactly on the screen's bottom cut line, and
 * because the card was TALLER than the viewport, no scroll
 * position at the top rest could show art + title together
 * (bringIntoView had nothing satisfiable to bring in).
 *
 * The rule: start from the width-based column count, then ADD
 * columns until the FULL card (2:3 art + its title block) fits
 * the grid's MEASURED viewport height with a peek of the next
 * row showing. Compactness comes from card size and column
 * count — the 19sp/16sp type sizes are untouched. If the peek
 * is unaffordable at any sane density (a tall header above the
 * grid, e.g. SourceBrowse's ~220dp), the hard requirement
 * stands alone: the full row fits, titles whole. A card never
 * goes below [minCardWidthDp] wide to chase either fit.
 *
 * Pure arithmetic on stated inputs: the contract tests pin the
 * box's canonical numbers directly, and both grids measure
 * their real viewport with BoxWithConstraints, so production
 * (Scaffold chrome included) and the harness run the same rule
 * on the same kind of input.
 *
 * Returns (columns, cardWidthDp); art height is cardWidth × 1.5.
 */
internal fun compactGridSizing(
    availableWidthDp: Int,
    gridViewportHeightDp: Int,
    titleBlockDp: Int,
    sidePadDp: Int,
    baseColumns: Int,
    spacingDp: Int = 24,
    topPaddingDp: Int = 16,
    peekDp: Int = 20,
    minCardWidthDp: Int = 100,
    maxColumns: Int = 12
): Pair<Int, Int> {
    fun cardW(cols: Int) =
        (availableWidthDp - sidePadDp * 2 - (cols - 1) * spacingDp) / cols
    fun rowH(cols: Int) = (cardW(cols) * 1.5f).toInt() + titleBlockDp
    fun rowFits(cols: Int) =
        topPaddingDp + rowH(cols) <= gridViewportHeightDp
    fun peekFits(cols: Int) =
        topPaddingDp + rowH(cols) + spacingDp + peekDp <= gridViewportHeightDp
    // An unbounded height (a harness composing without a sized
    // parent) means there is no vertical budget to honour:
    // fall back to the width-only answer.
    if (gridViewportHeightDp >= 10_000) return baseColumns to cardW(baseColumns)
    var cols = baseColumns
    // Preferred: full row AND the next row peeking.
    while (cols < maxColumns && !peekFits(cols) && cardW(cols + 1) >= minCardWidthDp) cols++
    if (!peekFits(cols)) {
        // Hard floor: the full row fits, titles whole, even when
        // no peek is affordable above the minimum card width.
        cols = baseColumns
        while (cols < maxColumns && !rowFits(cols) && cardW(cols + 1) >= minCardWidthDp) cols++
    }
    return cols to cardW(cols)
}

@Composable
fun ErrorView(message: String, onRetry: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = message,
            color = MaterialTheme.colorScheme.onBackground,
            fontSize = 16.sp,
            fontWeight = androidx.compose.ui.text.font.FontWeight.Medium
        )
        Spacer(modifier = Modifier.height(16.dp))
        Button(onClick = onRetry) { Text("Retry") }
    }
}

@Composable
fun LoadingRow(cardWidth: Dp, cardHeight: Dp, count: Int = 6) {
    androidx.compose.foundation.lazy.LazyRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(16.dp)
    ) {
        items(count) {
            Box(
                modifier = Modifier
                    .size(cardWidth, cardHeight)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            )
        }
    }
}

/**
 * TV focus memory (plan Step 3): when the viewer opens a show and
 * comes back, focus returns to the poster they came from instead of
 * resetting to the top of the screen. The id is set by the caller
 * right before navigating to Details.
 */
object TvFocusMemory {
    @Volatile var lastDetailsId: Int? = null

    /**
     * Generic focus memory for lists whose items are not AniList ids
     * (source-browse posters, search source hits, sources rows): the
     * caller stores a stable key right before navigating away, and
     * the matching item reclaims focus on return via
     * [tvRestoreFocusKey]. Cleared when the item reclaims it.
     */
    @Volatile var lastFocusKey: String? = null
}

/**
 * 1.17.5 — THE FOCUS FIX. The owner's box convicted the old
 * claims in 1.17.4's own Diagnostics: "Last crash: 9 Dec
 * 2026, 22:13 — IllegalStateException: FocusRequester is
 * not initialized", beside the hero claim's failure note
 * ("The Play button's focus requester was still not
 * attached after 90 frames"). [FocusRequester.requestFocus]
 * THROWS when the requester is not attached to a composed
 * node, and a claim that races composition against a frame
 * counter loses that race on a slow box. Every focus claim
 * in the app now goes through this gate instead: the TARGET
 * records its own attachment (placed in the layout, cleared
 * on dispose) and a claim may only invoke requestFocus once
 * the target has actually attached — event-driven, never a
 * frame race. A claim whose target never attaches expires
 * silently; the belt-and-braces runCatching inside
 * [claimWhenAttached] means no IllegalStateException can
 * escape any focus path even if a node detaches mid-claim.
 */
class FocusAttachGate {
    var attached by mutableStateOf(false)
}

/** Records [gate] as attached while this node is placed. */
@Composable
fun Modifier.trackFocusAttach(gate: FocusAttachGate): Modifier {
    DisposableEffect(gate) {
        onDispose { gate.attached = false }
    }
    return this.onGloballyPositioned { gate.attached = true }
}

/**
 * The one legal way to claim focus (1.17.5): wait until
 * [gate] reports the target attached, then request. Returns
 * true when the request was issued without throwing; false
 * when the target never attached within [timeoutMs] — the
 * caller decides whether that deserves a Diagnostics note.
 * Never throws.
 */
suspend fun FocusRequester.claimWhenAttached(
    gate: FocusAttachGate,
    timeoutMs: Long = 10_000L
): Boolean =
    withTimeoutOrNull(timeoutMs) {
        snapshotFlow { gate.attached }.first { it }
        runCatching { requestFocus() }.isSuccess
    } ?: false

/**
 * 1.17.7 — THE LINK TARGET. 1.17.5 gated every requestFocus()
 * CALL the app makes, and the owner's box still crashed
 * (10 Dec 2026, 09:09, browsing Home) with the same
 * IllegalStateException: FocusRequester is not initialized.
 * The calls were never the only road to that throw: a
 * `Modifier.focusProperties { up = …; down = … }` link hands
 * a FocusRequester to the FRAMEWORK, which evaluates it
 * inside its own focus search (FocusTraversal's
 * customFocusSearch → findFocusTargetNode) — outside every
 * runCatching the app owns. When the linked node has left
 * composition (a hero scrolled off, a row recycled), the
 * requester the framework is holding is unattached and the
 * evaluation itself throws.
 *
 * A link may therefore only ever point at a target that is
 * attached RIGHT NOW. This holder pairs the requester with
 * a live attachment flag written by a modifier node's
 * onAttach/onDetach — the pair that truly brackets a node's
 * life in the layout tree. (onGloballyPositioned cannot do
 * this job: it reports placement, never departure, which is
 * why the claim gate above is not reused here — a claim can
 * wait for a signal; a link is evaluated synchronously,
 * mid-search, and needs the answer already true or false.)
 * [linkRequester] is the only thing a focusProperties block
 * may read: the real requester while attached, else
 * [FocusRequester.Default] — ordinary geometric search,
 * which cannot throw.
 */
class FocusLinkTarget {
    val requester: FocusRequester = FocusRequester()

    var attached: Boolean by mutableStateOf(false)
        internal set

    /** What a focusProperties link may point at right now. */
    fun linkRequester(): FocusRequester =
        if (attached) requester else FocusRequester.Default
}

private class FocusLinkTargetNode(var target: FocusLinkTarget) : Modifier.Node() {
    override fun onAttach() {
        target.attached = true
    }

    override fun onDetach() {
        target.attached = false
    }
}

private class FocusLinkTargetElement(
    private val target: FocusLinkTarget
) : ModifierNodeElement<FocusLinkTargetNode>() {
    override fun create(): FocusLinkTargetNode = FocusLinkTargetNode(target)

    override fun update(node: FocusLinkTargetNode) {
        if (node.target !== target) {
            if (node.isAttached) node.target.attached = false
            node.target = target
            if (node.isAttached) target.attached = true
        }
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "focusLinkTarget"
    }

    override fun equals(other: Any?): Boolean =
        other is FocusLinkTargetElement && other.target === target

    override fun hashCode(): Int = System.identityHashCode(target)
}

/**
 * Attach [target]'s requester to this node and track the
 * node's live attachment on the target (see [FocusLinkTarget]).
 * Replaces a bare `Modifier.focusRequester(requester)` on
 * every node another node's focusProperties link points at.
 */
fun Modifier.focusLinkTarget(target: FocusLinkTarget): Modifier =
    this.then(FocusLinkTargetElement(target)).focusRequester(target.requester)

/**
 * Attach to a focusable element identified by [key]; if that key is
 * the one remembered in [TvFocusMemory] (the viewer is returning to
 * the list they left), it takes focus once and clears the memory.
 * This is the focus-restorer for lists that rebuild on return.
 */
@Composable
fun Modifier.tvRestoreFocusKey(key: String): Modifier {
    val requester = remember { FocusRequester() }
    val gate = remember { FocusAttachGate() }
    LaunchedEffect(key) {
        if (TvFocusMemory.lastFocusKey == key) {
            TvFocusMemory.lastFocusKey = null
            requester.claimWhenAttached(gate)
        }
    }
    return this.focusRequester(requester).trackFocusAttach(gate)
}

/**
 * Initial focus only when [condition] holds — used so a screen's
 * primary action claims first focus on a fresh visit, but never
 * steals it back when focus is being restored to a list item.
 */
@Composable
fun Modifier.tvInitialFocusIf(condition: Boolean): Modifier {
    // Hooks run unconditionally (the condition is read inside the
    // effect) so a condition that flips as state changes — e.g. the
    // first start-here row changing after an install — can never
    // break composition.
    val requester = remember { FocusRequester() }
    val gate = remember { FocusAttachGate() }
    LaunchedEffect(condition) {
        if (condition) requester.claimWhenAttached(gate)
    }
    return this.focusRequester(requester).trackFocusAttach(gate)
}

/**
 * Claim focus and KEEP CLAIMING until it lands (1.17.1,
 * Defect 5): [tvInitialFocusIf] fires one request and hopes —
 * on the owner's box the player error screens' single-shot
 * claims didn't land (the focused chrome control had just
 * disposed, the request raced the frame), leaving Retry /
 * "Try another source" composed, visible and DEAD to the
 * remote. This variant retries per frame — the same
 * claim-until-delivered loop the Home hero's Play claim
 * uses — until the node itself reports focus, bounded at
 * 90 frames so a never-attachable node can't spin forever.
 * For surfaces where a dead button is a dead end (error
 * views), never for ordinary first-focus claims.
 */
@Composable
fun Modifier.tvClaimFocusUntilDelivered(condition: Boolean): Modifier {
    val requester = remember { FocusRequester() }
    val gate = remember { FocusAttachGate() }
    var delivered by remember { mutableStateOf(false) }
    LaunchedEffect(condition, delivered) {
        if (condition && !delivered) {
            // 1.17.5: attach-gated attempts instead of the
            // 90-frame blind retry — each attempt first waits
            // for the node's own attach signal, then the loop
            // re-checks the node's own focus report.
            var attempts = 0
            while (!delivered && attempts < 5) {
                requester.claimWhenAttached(gate, timeoutMs = 5_000L)
                if (!delivered) {
                    attempts++
                    withFrameNanos { }
                }
            }
        }
    }
    return this
        .focusRequester(requester)
        .trackFocusAttach(gate)
        .onFocusChanged { if (it.isFocused || it.hasFocus) delivered = true }
}

/**
 * Attach to a focusable element that should take focus the first
 * time its screen composes (plan Step 3: no dead first D-pad press).
 */
@Composable
fun Modifier.tvInitialFocus(): Modifier {
    val requester = remember { FocusRequester() }
    val gate = remember { FocusAttachGate() }
    LaunchedEffect(Unit) { requester.claimWhenAttached(gate) }
    return this.focusRequester(requester).trackFocusAttach(gate)
}

/**
 * Neighbour focus for lists whose rows can be REMOVED while
 * one of them (or a dialog it opened) holds focus (1.17.9).
 * The owner's box case: uninstall a source and focus dumped
 * to the nav rail — the focused row left composition, the
 * confirmation dialog that held focus closed with it, and
 * nothing in the page ever claimed focus again, so the
 * framework's default landing (the shell's rail) won.
 *
 * The rule: when the row that last held focus disappears
 * from the list, focus lands on the nearest surviving row —
 * the one that slid into its place, or the previous row if
 * it was last. Rows report their focus by key (an
 * onFocusChanged with hasFocus on the row's wrapper is
 * enough — the tree's standing idiom) and register a
 * requester + attach gate for their primary stop;
 * [rememberNeighbourFocusClaim] watches the key order and
 * issues the claim through the one legal road
 * ([claimWhenAttached]) when the focused key vanishes.
 */
class NeighbourFocus {
    val requesters = mutableMapOf<String, FocusRequester>()
    val gates = mutableMapOf<String, FocusAttachGate>()
    var focusedKey: String? by mutableStateOf(null)

    fun requesterFor(key: String): FocusRequester =
        requesters.getOrPut(key) { FocusRequester() }

    fun gateFor(key: String): FocusAttachGate =
        gates.getOrPut(key) { FocusAttachGate() }
}

/**
 * The claim half of [NeighbourFocus]: remembers the previous
 * key order; when the focused key is gone from [keysInOrder],
 * claims the surviving neighbour (same index, clamped to the
 * new last row) and adopts it as the focused key.
 */
@Composable
fun rememberNeighbourFocusClaim(neighbour: NeighbourFocus, keysInOrder: List<String>) {
    var prevKeys by remember { mutableStateOf<List<String>>(emptyList()) }
    val orderStamp = remember(keysInOrder) { keysInOrder.joinToString(" ") }
    LaunchedEffect(orderStamp) {
        val focused = neighbour.focusedKey
        if (focused != null && focused !in keysInOrder && prevKeys.isNotEmpty()) {
            val idx = prevKeys.indexOf(focused)
            val target = when {
                keysInOrder.isEmpty() -> null
                idx < 0 -> keysInOrder.first()
                idx <= keysInOrder.lastIndex -> keysInOrder[idx]
                else -> keysInOrder.last()
            }
            if (target != null) {
                neighbour.requesterFor(target)
                    .claimWhenAttached(neighbour.gateFor(target))
                neighbour.focusedKey = target
            }
        }
        prevKeys = keysInOrder
    }
}

/**
 * Attach to a focusable element representing [id]; if that id is the
 * one remembered in [TvFocusMemory] (the viewer is returning from
 * its Details), it takes focus once and clears the memory.
 */
@Composable
fun Modifier.tvRestoreFocus(id: Int): Modifier {
    val requester = remember { FocusRequester() }
    val gate = remember { FocusAttachGate() }
    LaunchedEffect(id) {
        if (TvFocusMemory.lastDetailsId == id) {
            TvFocusMemory.lastDetailsId = null
            requester.claimWhenAttached(gate)
        }
    }
    return this.focusRequester(requester).trackFocusAttach(gate)
}

/**
 * Screen-edge safe margin (1.2.0, hygiene R3). The Settings
 * "Screen edges" check lets the viewer confirm how much of the
 * screen their TV actually shows; the confirmed margin is then
 * adopted automatically by every screen's side padding on TV
 * (the app-wide replacement for the old fixed 48dp), so key UI —
 * subtitles, error cards, source strips, settings rows — never
 * sits under a cropped edge. Phone keeps its 16dp.
 */
object SafeMargins {
    private const val PREFS = "xanyme_ui"
    private const val KEY = "safe_margin_dp"
    private const val EXTRA_KEY = "safe_margin_extra_dp"

    /** The design minimum (1.17.2): the approved frame's
     *  horizontal inset (the hero-fix mockup's 96px at the
     *  1920-wide reference). The effective TV margin NEVER
     *  goes below this, whatever is stored — 1.17.1's frame
     *  trusted the raw stored value, whose clamp floor was
     *  24dp, so a box that had ever saved a small calibration
     *  ran its "safe" frame at half the design minimum and
     *  the crop ate the difference (the owner's photos). */
    const val DESIGN_MIN_DP = 48

    /** The no-calibration total: the floor itself. */
    const val DEFAULT_TV_DP = DESIGN_MIN_DP

    /** The minimum EFFECTIVE total — the floor again, kept
     *  under the name the settings band has always used. */
    const val MIN_DP = DESIGN_MIN_DP
    const val MAX_DP = 96

    /** How far the Screen-edges calibration may ADD on top
     *  of the floor (1.17.2): the calibration is an extra,
     *  never a replacement — the most a viewer can confirm
     *  is floor + this, which is the old MAX_DP. */
    const val MAX_EXTRA_DP = MAX_DP - DESIGN_MIN_DP

    private fun prefs(context: android.content.Context) =
        context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE)

    /**
     * The stored calibration EXTRA (0..[MAX_EXTRA_DP]).
     * A box that ran 1.17.1 or earlier holds a TOTAL under
     * [KEY] instead: the first read migrates it — the part
     * above the floor becomes the extra, anything at or
     * below the floor becomes 0 — and persists the extra
     * under [EXTRA_KEY], so the migration runs once.
     */
    fun extraDp(context: android.content.Context): Int {
        val p = prefs(context)
        if (p.contains(EXTRA_KEY)) {
            return p.getInt(EXTRA_KEY, 0).coerceIn(0, MAX_EXTRA_DP)
        }
        val extra = if (p.contains(KEY)) {
            (p.getInt(KEY, DEFAULT_TV_DP) - DESIGN_MIN_DP).coerceIn(0, MAX_EXTRA_DP)
        } else {
            0
        }
        p.edit().putInt(EXTRA_KEY, extra).apply()
        return extra
    }

    /** The EFFECTIVE TV margin: the design floor plus the
     *  stored calibration extra. Never below [DESIGN_MIN_DP],
     *  whatever an earlier version or a raw write stored. */
    fun storedDp(context: android.content.Context): Int =
        DESIGN_MIN_DP + extraDp(context)

    /** Persist a confirmed TOTAL margin (the calibration
     *  overlay works in totals); only the part above the
     *  floor is stored, as the extra. */
    fun save(context: android.content.Context, dp: Int) {
        val extra = (dp - DESIGN_MIN_DP).coerceIn(0, MAX_EXTRA_DP)
        prefs(context).edit().putInt(EXTRA_KEY, extra).apply()
    }

    fun margin(context: android.content.Context, isTv: Boolean): Dp =
        if (isTv) storedDp(context).dp else 16.dp
}

/**
 * The Home hero backdrop's shared state (1.2.0, hygiene item 9).
 * The backdrop layer is composed at the APP ROOT (MainActivity),
 * sized by the screen itself and sitting behind the top nav and
 * every content row; HomeScreen publishes the hero it settled on
 * here. Before 1.2.0 the backdrop lived inside HomeScreen's
 * content box, bounded by the Scaffold's content padding, so the
 * art stopped at the content area and the lower-left read flat
 * black through the compounded scrims.
 */
object HomeBackdropState {
    var media: Media? by mutableStateOf(null)

    /**
     * The adaptive veil the current hero's art calls for
     * (bright-art wash fix, post-1.3.0): written by
     * FullBleedBackdrop's measurement of the hero bitmap, read
     * by MainActivity to hand the TopBar its scrim peak. 0 for
     * dark art — the proven 1.2.1 screen — and whenever the art
     * could not be measured.
     */
    var veilTarget: Float by mutableStateOf(0f)
}

/**
 * TV-first chip (1.2.0, hygiene items 3 and 4). The Material
 * FilterChip is a 32dp pointer-sized target whose focus state is
 * nearly invisible from the couch; the genre/sort/tab rows the
 * viewer steers with the D-pad use this pill instead: 52dp tall
 * on TV, 16sp type, the violet focus ring, and the accent fill
 * when selected (the active tab is one of violet's four jobs).
 */
@Composable
fun TvChip(
    label: String,
    selected: Boolean,
    isTv: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(26.dp)
    Box(
        modifier = modifier
            .height(if (isTv) 52.dp else 40.dp)
            .clip(shape)
            .background(
                if (selected) MaterialTheme.colorScheme.primary
                else com.xanyme.app.ui.theme.SurfaceVariantDark
            )
            .tvFocus(isTv, shape)
            .clickable { onClick() }
            .padding(horizontal = if (isTv) 22.dp else 16.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            color = if (selected) MaterialTheme.colorScheme.onPrimary else androidx.compose.ui.graphics.Color.White,
            fontSize = if (isTv) 16.sp else 14.sp,
            fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold
        )
    }
}
