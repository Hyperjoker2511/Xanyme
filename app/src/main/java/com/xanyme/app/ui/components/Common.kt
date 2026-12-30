package com.xanyme.app.ui.components

import com.xanyme.app.ui.theme.motionIncoming
import com.xanyme.app.ui.theme.AppearanceStore
import com.xanyme.app.ui.theme.XMotion
import com.xanyme.app.ui.theme.motionShimmer
import com.xanyme.app.ui.theme.motionStagger
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.Coil
import coil.compose.AsyncImagePainter
import coil.compose.rememberAsyncImagePainter
import coil.memory.MemoryCache
import coil.request.ImageRequest
import coil.size.Precision
import com.xanyme.app.data.DetailsPartialSeedCache
import com.xanyme.app.data.Media
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import com.xanyme.app.ui.theme.SurfaceFill

/**
 * Synopsis text, cleaned for display (Round 1): AniList and
 * source descriptions arrive as a mix of HTML and Markdown, and
 * stripping tags alone left the raw Markdown on screen ("**bold**",
 * "[text](url)", "~~strike~~", AniList's "~!spoiler!~"). This is
 * the ONE cleaner every synopsis surface reads: markup is removed,
 * the words stay, whitespace collapses to single spaces. Pure, so
 * it is safe to call inside remember{} at any call site.
 */
fun cleanSynopsisText(
    raw: String?,
    preserveParagraphs: Boolean = false
): String {
    if (raw.isNullOrBlank()) return ""
    var text = raw
    // HTML line breaks / paragraph ends become spaces
    // before tags are stripped — or real paragraph breaks
    // when the surface renders paragraphs (Details
    // synopsis; episode rows keep the single-line form).
    text = text.replace(
        Regex("(?i)<br\\s*/?>"),
        if (preserveParagraphs) "\n" else " "
    )
    text = text.replace(
        Regex("(?i)</(p|div|li)\\s*>"),
        if (preserveParagraphs) "\n\n" else " "
    )
    text = text.replace(Regex("<[^>]*>"), "")
    // Common entities the tag strip leaves behind.
    text = text
        .replace("&nbsp;", " ")
        .replace("&amp;", "&")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&apos;", "'")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
    // Markdown images keep their alt text; links keep their label.
    text = text.replace(Regex("!\\[([^\\]]*)\\]\\([^)]*\\)"), "$1")
    text = text.replace(Regex("\\[([^\\]]+)\\]\\([^)]*\\)"), "$1")
    // AniList spoiler markers.
    text = text.replace("~!", "").replace("!~", "")
    // Emphasis / strike / code markers, strongest first so the
    // single-marker passes cannot half-eat a double marker.
    text = text.replace(Regex("\\*\\*([^*]+)\\*\\*"), "$1")
    text = text.replace(Regex("__([^_]+)__"), "$1")
    text = text.replace(Regex("~~([^~]+)~~"), "$1")
    text = text.replace(Regex("```[a-zA-Z]*"), " ")
    text = text.replace(Regex("`([^`]+)`"), "$1")
    text = text.replace(Regex("\\*([^*\\n]+)\\*"), "$1")
    // Single-underscore italics only at word boundaries, so a
    // snake_case name in the text is never mangled.
    text = text.replace(Regex("(?<!\\w)_([^_\\n]+)_(?!\\w)"), "$1")
    // Line-leading structure: headings, quotes, list bullets, rules.
    text = text.replace(Regex("(?m)^\\s{0,3}#{1,6}\\s+"), "")
    text = text.replace(Regex("(?m)^\\s*>\\s?"), "")
    text = text.replace(Regex("(?m)^\\s*[-*+]\\s+"), "")
    text = text.replace(Regex("(?m)^\\s*(-{3,}|\\*{3,}|_{3,})\\s*$"), " ")
    return if (preserveParagraphs) {
        text.replace(Regex("[ \\t\\x0B\\f]+"), " ")
            .replace(Regex(" *\n *"), "\n")
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()
    } else {
        text.replace(Regex("\\s+"), " ").trim()
    }
}

/**
 * Section title: 26sp semibold on TV (20sp on phone), used by
 * every row/shelf heading app-wide so a screen is familiar at a glance.
 * PLAIN WHITE since 1.1.9 (Crunchyroll accent discipline, adopted
 * whole): violet is reserved for exactly four jobs — focus, the
 * primary action, progress, the active tab — and a section title
 * is none of them. (DESIGN-V1's violet titles are superseded,
 * the same ruling that whitened the Details titles in 1.1.8, now
 * applied app-wide.)
 */
@Composable
fun SectionTitle(text: String, isTv: Boolean, modifier: Modifier = Modifier) {
    if (isTv) {
        Text(
            text = text,
            // 1.22.8 audit: TV titles sit on TvColors.Bg —
            // white vanished in Light theme.
            color = com.xanyme.app.ui.tv.TvColors.Text,
            fontSize = 26.sp,
            fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
            modifier = modifier.motionIncoming(
                "tv-section-$text", isTv = true, riseDp = 10.dp
            )
        )
    } else {
        // Phone redesign (1.21.0): accent-bar section title.
        MobileSectionTitle(text, modifier)
    }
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
    onRemoveFromContinueWatching: (() -> Unit)? = null,
    // Remembered stream (Aperture adapt): indicator +
    // easy clear, shown only when a stream is remembered
    // for this show. Visible here and in Details doors.
    rememberedLabel: String? = null,
    onForgetRemembered: (() -> Unit)? = null
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = com.xanyme.app.ui.theme.SurfaceDark,
        title = {
            Text(
                title,
                // SurfaceDark is theme-aware (white in Light):
                // the title follows it, never fixed white.
                color = com.xanyme.app.ui.theme.TextPrimary,
                fontSize = if (isTv) 26.sp else 20.sp,
                fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            com.xanyme.app.ui.theme.MotionDialogWindow()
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
                        shape = RoundedCornerShape(12.dp),
                        modifier = (if (isTv && playFocus) Modifier.tvInitialFocus() else Modifier)
                            .fillMaxWidth().height(56.dp)
                            .tvFocus(isTv, RoundedCornerShape(12.dp), focusedScale = 1.03f, ringColor = MaterialTheme.colorScheme.onPrimary)
                    ) { Text("▶  $playLabel", fontSize = 18.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold) }
                }
                if (onToggleLibrary != null && libraryLabel != null) {
                    Button(
                        onClick = { onDismiss(); onToggleLibrary() },
                        shape = RoundedCornerShape(12.dp),
                        modifier = (if (isTv && libraryFocus) Modifier.tvInitialFocus() else Modifier)
                            .fillMaxWidth().height(56.dp)
                            .tvFocus(isTv, RoundedCornerShape(12.dp), focusedScale = 1.03f, ringColor = MaterialTheme.colorScheme.onPrimary)
                    ) { Text(libraryLabel, fontSize = 18.sp) }
                }
                if (onDetails != null) {
                    Button(
                        onClick = { onDismiss(); onDetails() },
                        shape = RoundedCornerShape(12.dp),
                        modifier = (if (isTv && detailsFocus) Modifier.tvInitialFocus() else Modifier)
                            .fillMaxWidth().height(56.dp)
                            .tvFocus(isTv, RoundedCornerShape(12.dp), focusedScale = 1.03f, ringColor = MaterialTheme.colorScheme.onPrimary)
                    ) { Text(detailsLabel, fontSize = 18.sp) }
                }
                if (rememberedLabel != null && onForgetRemembered != null) {
                    Button(
                        onClick = { onDismiss(); onForgetRemembered() },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth().height(56.dp)
                            .tvFocus(isTv, RoundedCornerShape(12.dp), focusedScale = 1.03f, ringColor = MaterialTheme.colorScheme.onPrimary)
                    ) { Text(rememberedLabel, fontSize = 16.sp, maxLines = 1) }
                }
                if (onRemoveFromContinueWatching != null) {
                    Button(
                        onClick = { onDismiss(); onRemoveFromContinueWatching() },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth().height(56.dp)
                            .tvFocus(isTv, RoundedCornerShape(12.dp), focusedScale = 1.03f, ringColor = MaterialTheme.colorScheme.onPrimary)
                    ) { Text("Remove from Continue Watching", fontSize = 18.sp) }
                }
            }
        },
        confirmButton = {
            TextButton(shape = RoundedCornerShape(12.dp), onClick = onDismiss) { Text("Cancel", color = MaterialTheme.colorScheme.primary, fontSize = 16.sp) }
        }
    )
}

/**
 * Entry-motion freeze (Patch B): for a short window after
 * a TV route change, focus-grow scales and rail pill
 * colours SNAP instead of springing. The incoming page's
 * first item growing 1.0 -> 1.05 while the page swaps
 * read as the whole page zooming (owner: Sources to any
 * page ghosting/zoom); settled focus motion is unchanged.
 */
object TvEntryMotionFreeze {
    @Volatile
    private var routeChangedAtMs: Long = 0L

    fun noteRouteChanged() {
        routeChangedAtMs = android.os.SystemClock.uptimeMillis()
    }

    fun frozen(): Boolean =
        routeChangedAtMs != 0L &&
            android.os.SystemClock.uptimeMillis() -
                routeChangedAtMs <
                // 1.22.72: freeze spans the whole tab
                // curtain/veil, not the old page fade.
                // Plan + claim landing window: focus
                // claims start AFTER settle, so freeze
                // must outlast settle or the first item
                // springs 1.0 -> 1.05 as a zoom pop.
                com.xanyme.app.ui.theme.MotionPolicy
                    .planDurationMs(
                        com.xanyme.app.ui.theme.XMotion
                            .tabKind(isTv = true)
                    ) + 260
}

/**
 * Card glow ring (Patch E): a coloured ring drawn ON TOP
 * of the card's own content, inset by half its width so
 * the whole stroke lies inside the card bounds — it can
 * never be clipped by the row/grid viewport, and it
 * paints over the art edge instead of hiding under the
 * card's background (a plain border earlier in the chain
 * was covered by the clip/background that follows it).
 */
fun Modifier.cardGlowRing(
    shape: Shape,
    color: androidx.compose.ui.graphics.Color,
    width: Dp = 2.5.dp
): Modifier = drawWithCache {
    // Patch B cheap ring: the outline Path is built once
    // per size/shape, not allocated on every draw frame
    // of every glowing card.
    val stroke = width.toPx()
    val inset = stroke / 2f
    val outline = shape.createOutline(
        Size(size.width - stroke, size.height - stroke),
        layoutDirection,
        this
    )
    val path = Path().apply {
        when (outline) {
            is Outline.Rectangle -> addRect(outline.rect)
            is Outline.Rounded -> addRoundRect(outline.roundRect)
            is Outline.Generic -> addPath(outline.path)
        }
    }
    onDrawWithContent {
        drawContent()
        translate(inset, inset) {
            drawPath(path, color = color, style = Stroke(stroke))
        }
    }
}

/**
 * Card glow (1.22.21, ring Patch E): the one shadow every
 * list-card variant shares — History/Downloads rows
 * included, which had none. MUST sit OUTSIDE the card's
 * clip/background in the chain: clip-first clipped the
 * shadow to the card bounds and the glow never showed
 * (the Home/Details poster bug). [active] is the card's
 * own gate (TV poster cards pass focused, so only the
 * focused card glows/rings; phone cards pass true).
 * Glow off + ring off = this, as shipped.
 */
@Composable
fun Modifier.cardGlowShadow(
    shape: Shape,
    color: androidx.compose.ui.graphics.Color =
        com.xanyme.app.ui.theme.AccentStore.current.color,
    active: Boolean = true,
    elevation: Dp = 18.dp,
    alpha: Float = 0.70f,
    // Caller-forced glow (Patch F): a surface that owns
    // its own glow promise may force the shadow; the
    // ring still follows its own row.
    forceGlow: Boolean = false
): Modifier {
    var result: Modifier = this
    if (active && !com.xanyme.app.ui.theme.DeviceTier.weak && (AppearanceStore.cardGlow || forceGlow)) {
        result = result.shadow(
            // Patch B cheap glow: a capped elevation keeps
            // the coloured halo while every phone poster
            // stops paying an 18-20dp shadow blur.
            elevation = elevation.coerceAtMost(10.dp),
            shape = shape,
            clip = false,
            ambientColor = color.copy(alpha = alpha),
            spotColor = color.copy(alpha = alpha)
        )
    }
    if (active && AppearanceStore.cardGlowRing) {
        result = result.cardGlowRing(shape, color)
    }
    return result
}

/**
 * Title-on-poster overlay (Patch F1 card style): title
 * (and meta, when known) over a bottom gradient inside
 * the art, replacing the block below the card. Text
 * size is the caller's below-card size — compact/on-
 * poster never shrinks type (owner rule). The caller
 * places it inside the art Box; it carries no focus.
 */
@Composable
fun CardTitleOverlay(
    title: String,
    meta: String?,
    titleFontSize: androidx.compose.ui.unit.TextUnit,
    metaFontSize: androidx.compose.ui.unit.TextUnit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(
                androidx.compose.ui.graphics.Brush.verticalGradient(
                    colors = listOf(
                        Color.Transparent,
                        Color.Black.copy(alpha = 0.82f)
                    )
                )
            )
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        Text(
            text = title,
            color = Color.White,
            fontSize = titleFontSize,
            fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
            maxLines = 2,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
        )
        if (!meta.isNullOrEmpty()) {
            Text(
                text = meta,
                color = Color.White.copy(alpha = 0.82f),
                fontSize = metaFontSize,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp)
            )
        }
    }
}

/**
 * The TV focus treatment, after AnymeX's focus recipe: when a
 * D-pad-focused element gains focus it grows slightly and gains a
 * solid accent ring, so the viewer can always see where they are.
 * On touch devices this is a no-op. Pair with a clickable/focusable
 * element — the focus state is read from the focusable child.
 *
 * Scale AND ring animate (critically damped spring in,
 * quick settle out — no overshoot, row 330; restated
 * here because components must not depend on the tv
 * package). Both used to snap in one frame, which
 * read as no animation anywhere this modifier is used
 * (Details, player chrome, dialogs).
 */
@Composable
fun Modifier.tvFocus(
    isTv: Boolean,
    shape: Shape = RoundedCornerShape(16.dp),
    focusedScale: Float = 1.05f,
    // Accent-on-accent (appearance review P1): primary/
    // accent-filled buttons pass their on-accent ink, so
    // the ring contrasts with the fill. Null = the picked
    // accent ring, as shipped for every other caller.
    ringColor: androidx.compose.ui.graphics.Color? = null,
): Modifier {
    if (!isTv) return this
    var focused by remember { mutableStateOf(false) }
    val reduced = !XMotion.isOn // incl. system animator off
    // Patch F5 focus style + F1 animations Off: Border
    // only never grows; Scale up grows more and drops
    // the ring (callers that asked for no grow keep the
    // ring, so focus is never invisible); Off never
    // scales at all. Border + glow is the shipped
    // ring + 1.05 grow, plus the glow shadow below.
    val focusStyle = AppearanceStore.tvFocusStyle
    val scale = animateFloatAsState(
        targetValue = if (focused) {
            when {
                // Patch D: Reduced/Off never scale.
                reduced -> 1f
                focusStyle ==
                    AppearanceStore.TV_FOCUS_BORDER_ONLY -> 1f
                focusedScale <= 1f -> 1f
                focusStyle ==
                    AppearanceStore.TV_FOCUS_SCALE_UP -> 1.10f
                else -> 1.05f
            }
        } else {
            1f
        },
        animationSpec = when {
            reduced || TvEntryMotionFreeze.frozen() ->
                androidx.compose.animation.core.snap()
            // Row 330 (owner TV verdict 1.22.51): backing
            // out of Manage/Repositories still showed
            // zoom/ghosting. TV page transitions are None
            // and roots are opaque, so the remaining zoom
            // is this focus grow catching a dropped frame
            // while the heavy returning list composes.
            // Critically damped (1.0): grow settles at
            // 1.05 and can never overshoot past it.
            focused -> XMotion.springFocus()
            else -> XMotion.springFocusOut()
        },
        label = "tvFocusScale"
    )
    // Row 343 (owner ghosting/double outline): the
    // ring SNAPS. A spring-faded ring left the previous
    // item's outline still visible while the new item's
    // ring faded in — two outlines at once, worse at
    // dropped TV frame rates. Scale keeps its spring;
    // the outline is one clean line, instantly.
    val ringAlpha = animateFloatAsState(
        targetValue = if (focused) 1f else 0f,
        animationSpec = androidx.compose.animation.core.snap(),
        label = "tvFocusRing"
    )
    // Accent focus: the ring is the picked accent (the
    // Settings row's promise). Default accent is white, so
    // the shipped white ring is unchanged until a colour is
    // picked; Light darkens pale accents via AccentStore,
    // so the ring stays visible there too. Accent-filled
    // controls pass their on-accent ink as [ringColor] —
    // an accent ring on an accent fill is no focus cue at
    // all (appearance review P1).
    val ring = ringColor ?: MaterialTheme.colorScheme.onSurface
    val showRing = focusStyle !=
        AppearanceStore.TV_FOCUS_SCALE_UP || focusedScale <= 1f
    return this
        .onFocusChanged { state -> focused = state.isFocused || state.hasFocus }
        .then(
            // Border + glow (Patch F5): with Card glow
            // on, the focused element glows in the
            // accent outside its clip. Glow off keeps
            // today's Clean look pixel-identical.
            if (focused && AppearanceStore.cardGlow &&
                focusStyle ==
                AppearanceStore.TV_FOCUS_BORDER_GLOW
            ) {
                Modifier.shadow(
                    elevation = 18.dp,
                    shape = shape,
                    clip = false,
                    ambientColor = MaterialTheme.colorScheme.primary
                        .copy(alpha = 0.70f),
                    spotColor = MaterialTheme.colorScheme.primary
                        .copy(alpha = 0.70f)
                )
            } else {
                Modifier
            }
        )
        .graphicsLayer {
            scaleX = scale.value
            scaleY = scale.value
        }
        .then(
            if (showRing && ringAlpha.value > 0.01f) {
                Modifier.border(
                    3.dp, ring.copy(alpha = ringAlpha.value), shape
                )
            } else {
                Modifier
            }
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
    shape: Shape = RoundedCornerShape(16.dp),
): Modifier {
    if (!isTv) return this
    var focused by remember { mutableStateOf(false) }
    // The colours are read HERE, where composition is legal,
    // and threaded into the plain factory below. 1.22.11
    // fresh review: the ring is the on-surface colour (white
    // on the dark TV frame) so focus can never read as
    // selection on an accent-filled row; the tint lift keeps
    // the live accent.
    val ringColor = MaterialTheme.colorScheme.onSurface
    val tintColor = MaterialTheme.colorScheme.primary
    // Row 343: ring + tint snap with focus (see
    // tvFocus) — no lingering ghost outline on the
    // row focus just left.
    val ringAlpha = animateFloatAsState(
        targetValue = if (focused) 1f else 0f,
        animationSpec = androidx.compose.animation.core.snap(),
        label = "tvRowFocusRingAlpha"
    )
    return this
        .onFocusChanged { state -> focused = state.hasFocus || state.isFocused }
        .tvRowFocusRing(focused, shape, ringColor, ringAlpha.value, tintColor)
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
    ringColor: androidx.compose.ui.graphics.Color,
    // Animated by tvRowFocus; the harness's direct call
    // keeps the settled value for its focused state.
    ringAlpha: Float = if (focused) 1f else 0f,
    // The tint lift's colour; defaults to the ring colour
    // for direct harness calls.
    tintColor: androidx.compose.ui.graphics.Color = ringColor
): Modifier =
    then(
        if (ringAlpha > 0.01f) {
            Modifier
                .border(3.dp, ringColor.copy(alpha = ringAlpha), shape)
                .background(tintColor.copy(alpha = 0.14f * ringAlpha), shape)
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
    focusedScale: Float = 1.05f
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
                    drawPath(path, color = com.xanyme.app.ui.tv.TvColors.FocusRing, style = Stroke(stroke))
                }
            }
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

/**
 * The canonical small poster decode a hero/CW placeholder can
 * point at (1.22.15, rows 123/124): Home rows decode covers
 * into the 320x480 bucket (see [posterDecodeBucket]), so a
 * hero asking Coil for that memory-cache entry as its
 * placeholder paints the row's already-paid decode instantly
 * instead of a blank box while its own larger decode runs.
 * A miss is harmless — the title placeholder below shows.
 */
fun posterPlaceholderCacheKey(url: String?): String? =
    url?.takeIf { it.isNotBlank() }?.let { raw ->
        // Right-sized candidate (reviewer P2): rows decode
        // the MEDIUM AniList variant into 240x360, so the
        // old raw-large "@320x480" key pointed at an entry
        // no small row ever wrote and the placeholder
        // silently missed. The canonical small decode is
        // the 240 bucket, keyed on its right-sized URL —
        // exactly the key prefetch/PosterCard write there.
        val sized = com.xanyme.app.data
            .rightSizeAniListCoverUrl(raw, 240) ?: raw
        "$sized@240x360"
    }

/**
 * The placeholder key that ACTUALLY hits: try every bucket
 * decode a row may have cached for this cover (240 medium,
 * 320 / 460 large — [posterDecodeBucket]), on the
 * right-sized URL variant each bucket requests, and return
 * the first present in Coil's memory cache. Null when none
 * is cached (the title placeholder shows, as before).
 * [excludeKey] is the request's own final key — a slot
 * never placeholders itself.
 */
fun resolvePosterPlaceholderKey(
    context: android.content.Context,
    url: String?,
    excludeKey: String? = null
): String? {
    val raw = url?.takeIf { it.isNotBlank() } ?: return null
    // Normalise to the large variant first so a medium
    // candidate (already right-sized by the caller) still
    // derives every bucket's URL correctly.
    val large = raw.replace("/cover/medium/", "/cover/large/")
    val cache = runCatching {
        Coil.imageLoader(context).memoryCache
    }.getOrNull() ?: return null
    for ((w, h) in listOf(240 to 360, 320 to 480, 460 to 690)) {
        val sized = com.xanyme.app.data
            .rightSizeAniListCoverUrl(large, w) ?: large
        val key = "$sized@${w}x$h"
        if (key != excludeKey &&
            runCatching { cache.get(MemoryCache.Key(key)) != null }
                .getOrDefault(false)
        ) {
            return key
        }
    }
    return null
}

/**
 * Poster decode buckets (1.22.15): the decode request is
 * capped at the AniList cover's real ceiling (~460x650,
 * stated as 460x690 for the 2:3 slot) and bucketed, so the
 * same cover in the same bucket shares ONE memory-cache
 * decode across rows instead of one entry per exact slot px,
 * and no request ever asks Coil to upscale-decode past the
 * source (the 1.22.13 EXACT full-slot requests did exactly
 * that on the hero — ~6 MB bitmaps against a 24 MB cache).
 */
internal fun posterDecodeBucket(slotWidthPx: Int): Pair<Int, Int> =
    if (com.xanyme.app.ui.theme.DeviceTier.weak) {
        // Weak decode cap: smaller bitmaps, GPU scales.
        when {
            slotWidthPx <= 240 -> 200 to 300
            slotWidthPx <= 320 -> 260 to 390
            else -> 340 to 510
        }
    } else when {
        slotWidthPx <= 240 -> 240 to 360
        slotWidthPx <= 320 -> 320 to 480
        else -> 460 to 690
    }

/**
 * Warm the poster cache for a row's first screenful-plus
 * (poster-speed fix): a LazyRow only composes visible cards,
 * so every D-pad Right / phone swipe used to start its
 * poster's download from zero and the card sat on its
 * placeholder. Rows call this once per item list; Coil
 * enqueues at most [limit] covers at the SAME right-sized
 * URL + decode bucket + memory key [ArtImageWithFallback]
 * will request, so the card paints from cache the moment it
 * composes. A failed prefetch is just the old cold load.
 * Globally capped + deduped by cache key (see the gate
 * below); the returned disposables cancel the warm-up
 * when the row leaves composition.
 */
fun prefetchPosterArt(
    context: android.content.Context,
    urls: List<String?>,
    decodeWidthPx: Int,
    decodeHeightPx: Int,
    limit: Int = 6,
    // Patch B priority: the first [skip] posters are the
    // visible screenful — they request themselves at full
    // priority; prefetch warms only what follows, so it
    // can never starve the posters already on screen.
    skip: Int = 0,
    // Hero next-art preload (1.23.0 fix-all): ONE art
    // only, allowed even on weak devices — a black hero
    // under glass chips/buttons on every change costs
    // more than one capped decode. Row prefetch keeps
    // the weak cap exactly as before.
    allowWeak: Boolean = false
): List<coil.request.Disposable> {
    if (!allowWeak &&
        com.xanyme.app.ui.theme.DeviceTier.weak
    ) {
        // Weak prefetch cap: visible posters only, no
        // speculative decode competing for RAM/bandwidth.
        return emptyList()
    }
    val loader = Coil.imageLoader(context)
    val disposables = mutableListOf<coil.request.Disposable>()
    val candidates = urls.asSequence().drop(skip)
        .filterNotNull().filter { it.isNotBlank() }
        .map { raw ->
            com.xanyme.app.data.rightSizeAniListCoverUrl(
                raw, decodeWidthPx
            ) ?: raw
        }
        .distinct().take(limit)
    for (url in candidates) {
        val key = "$url@${decodeWidthPx}x$decodeHeightPx"
        // Global cap + dedupe (reviewer P2): every row
        // used to enqueue its own 12, so a screen of rows
        // queued unbounded duplicate decodes of the same
        // covers. One in-flight request per cache key
        // process-wide, a bounded total in flight, and a
        // bounded done-set so tab returns do not re-warm
        // what the memory cache already holds.
        // Re-warm (reviewer P2): "done" used to suppress
        // prefetch for the process lifetime, but the memory
        // cache evicts under pressure — returning to a row
        // then painted cold despite the gate claiming it
        // warm. Done only counts while the entry is still
        // actually in the memory cache.
        val stillCached = runCatching {
            loader.memoryCache?.get(MemoryCache.Key(key)) != null
        }.getOrDefault(false)
        val admitted = synchronized(PosterPrefetchGate) {
            when {
                key in PosterPrefetchGate.inFlight -> false
                key in PosterPrefetchGate.done && stillCached -> false
                PosterPrefetchGate.inFlight.size >=
                    PosterPrefetchGate.MAX_IN_FLIGHT -> false
                else -> {
                    PosterPrefetchGate.inFlight += key
                    true
                }
            }
        }
        if (!admitted) continue
        fun settle(success: Boolean) {
            synchronized(PosterPrefetchGate) {
                PosterPrefetchGate.inFlight -= key
                if (success) {
                    PosterPrefetchGate.done += key
                    while (PosterPrefetchGate.done.size >
                        PosterPrefetchGate.MAX_DONE
                    ) {
                        PosterPrefetchGate.done.remove(
                            PosterPrefetchGate.done.first()
                        )
                    }
                }
            }
        }
        val inner = loader.enqueue(
            ImageRequest.Builder(context)
                .data(url)
                .size(decodeWidthPx, decodeHeightPx)
                .precision(Precision.INEXACT)
                .memoryCacheKey(key)
                .crossfade(false)
                .listener(object : ImageRequest.Listener {
                    override fun onSuccess(
                        request: ImageRequest,
                        result: coil.request.SuccessResult
                    ) = settle(true)

                    override fun onError(
                        request: ImageRequest,
                        result: coil.request.ErrorResult
                    ) = settle(false)

                    override fun onCancel(
                        request: ImageRequest
                    ) = settle(false)
                })
                .build()
        )
        // Dispose cancels the request AND frees its gate
        // slot at once (the row left composition; its
        // warm-up no longer earns bandwidth).
        disposables += object : coil.request.Disposable {
            override val job:
                kotlinx.coroutines.Deferred<coil.request.ImageResult>
                get() = inner.job

            override val isDisposed: Boolean
                get() = inner.isDisposed

            override fun dispose() {
                settle(false)
                inner.dispose()
            }
        }
    }
    return disposables
}

/** Process-wide poster-prefetch gate: see [prefetchPosterArt]. */
private object PosterPrefetchGate {
    // Patch B cap: 24 in flight saturated the shared
    // OkHttp per-host pipe ahead of visible posters.
    const val MAX_IN_FLIGHT = 8
    const val MAX_DONE = 256
    val inFlight = mutableSetOf<String>()
    val done = LinkedHashSet<String>()
}

/**
 * Art that can never be silently blank (1.22.15, row 123):
 * tries [urls] in order (cover -> banner, or banner ->
 * cover for landscape slots), and under every attempt — and
 * after the last one fails — paints [placeholderBackground]
 * with the show's [title], so a loading or failed request
 * reads as a named placeholder, never an empty box with a
 * score badge floating on it (the owner's 1.22.14 photo).
 *
 * Decode discipline: INEXACT at the caller's capped
 * [decodeWidthPx]x[decodeHeightPx] — Coil returns at most
 * the source's own pixels (no upscale decode balloon), the
 * GPU scales to the slot, and the size stays in the
 * memory-cache key so a small decode can never serve a big
 * slot as its FINAL image (the 1.22.13 blur). A smaller
 * already-cached decode may still serve as the PLACEHOLDER
 * via [placeholderCacheKey] — visible instantly, replaced
 * by the real decode, never the resting picture.
 *
 * [imageModifier] receives the loaded fact for reveal
 * treatments (TV's tvImageReveal); it must be a composable
 * lambda because those treatments animate.
 */
@Composable
fun ArtImageWithFallback(
    urls: List<String?>,
    title: String,
    decodeWidthPx: Int,
    decodeHeightPx: Int,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    alignment: Alignment = Alignment.TopCenter,
    placeholderBackground: Color,
    placeholderText: Color,
    placeholderCacheKey: String? = null,
    placeholderFontSize: androidx.compose.ui.unit.TextUnit = 13.sp,
    imageModifier: @Composable (Boolean) -> Modifier = { Modifier }
) {
    val candidates = remember(urls, decodeWidthPx) {
        urls.filterNotNull().filter { it.isNotBlank() }
            // Right-size AniList covers to the decode bucket:
            // small slots download the medium variant, not the
            // full large file (see rightSizeAniListCoverUrl).
            .map {
                com.xanyme.app.data.rightSizeAniListCoverUrl(
                    it, decodeWidthPx
                ) ?: it
            }
            .distinct()
    }
    var attempt by remember(candidates) { mutableStateOf(0) }
    val url = candidates.getOrNull(attempt)
    val context = LocalContext.current
    val request = remember(url, decodeWidthPx, decodeHeightPx, placeholderCacheKey) {
        url?.let { u ->
            val key = "$u@${decodeWidthPx}x$decodeHeightPx"
            ImageRequest.Builder(context)
                .data(u)
                .size(decodeWidthPx, decodeHeightPx)
                .precision(Precision.INEXACT)
                .memoryCacheKey(key)
                .apply {
                    // Prefer a bucket decode that is really
                    // cached (right-sized variant per bucket)
                    // over the caller's canonical hint.
                    val ph = resolvePosterPlaceholderKey(
                        context, u, key
                    ) ?: placeholderCacheKey
                    if (ph != null && ph != key) {
                        placeholderMemoryCacheKey(ph)
                    }
                }
                .crossfade(false)
                .build()
        }
    }
    val attemptAtRequest = attempt
    val painter = rememberAsyncImagePainter(
        model = request,
        onState = { state ->
            // Cover failed -> banner; banner failed -> the
            // title placeholder stays. Guarded to the attempt
            // this painter was built for, so a late error from
            // a superseded request can never skip a candidate.
            if (state is AsyncImagePainter.State.Error &&
                attempt == attemptAtRequest &&
                attemptAtRequest < candidates.lastIndex
            ) {
                attempt = attemptAtRequest + 1
            }
        }
    )
    // Seeded from the memory cache (the 1.17.8 lesson): a
    // cached poster is visible from the first frame and its
    // reveal does not replay on every lazy recycle; the
    // painter's own Success state covers fresh arrivals.
    val cachedSeed = remember(request) {
        val key = request?.memoryCacheKey
        key != null && runCatching {
            Coil.imageLoader(context).memoryCache
                ?.get(key) != null
        }.getOrDefault(false)
    }
    val loaded = cachedSeed ||
        painter.state is AsyncImagePainter.State.Success
    Box(
        modifier = modifier.background(placeholderBackground),
        contentAlignment = Alignment.Center
    ) {
        if (!loaded && title.isNotBlank()) {
            Text(
                text = title,
                color = placeholderText,
                fontSize = placeholderFontSize,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
            )
        }
        if (url != null) {
            Image(
                painter = painter,
                contentDescription = title.ifBlank { null },
                contentScale = contentScale,
                alignment = alignment,
                modifier = Modifier.fillMaxSize().then(imageModifier(loaded))
            )
        }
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
    // Any-phone adaptive: Browse/SourceBrowse pass true on a
    // compact phone so the title/meta block under the art
    // shrinks with the card. Default false = shipped block
    // (Home/Details/Library unchanged at every size).
    compactPhone: Boolean = false,
    // 1.9.0 (Part A1): an externally held FocusRequester for this
    // card, so a caller can move focus to it DIRECTLY (Home's
    // first card of the first row). Null everywhere else.
    focusRequester: FocusRequester? = null,
    // Patch D first-screenful stagger: index within the
    // grid/row + a stable key; -1 = no entrance motion.
    staggerIndex: Int = -1,
    staggerKey: String? = null
) {
    var focused by remember { mutableStateOf(false) }
    val cardShape = RoundedCornerShape(
        AppearanceStore.cardRoundnessDp.dp
    )
    // Patch F1 card style + F5 TV focus style, read in
    // composition so a Settings pick flips cards live.
    val cardStyle = AppearanceStore.cardStyle
    val onPoster = cardStyle ==
        AppearanceStore.CARD_STYLE_ON_POSTER
    val compactCard = cardStyle ==
        AppearanceStore.CARD_STYLE_COMPACT
    val tvFocusStyle = AppearanceStore.tvFocusStyle
    // Meta line, hoisted: the on-poster overlay and the
    // below-card block read the same words.
    val sub = subtitle ?: run {
        val score = if (AppearanceStore.cardScore) {
            media.scoreText()?.let { "★ $it" }
        } else {
            null
        }
        val eps = if (AppearanceStore.cardEpisodes) {
            media.episodes?.let { "$it Ep" }
        } else {
            null
        }
        listOfNotNull(score, eps).joinToString("  •  ")
    }
    // Spring focus grow (1.20.0 redesign): the TV card eases
    // to its focused size instead of snapping — same end
    // state, same focus chain, ColorOS-style motion.
    // Patch F5: Border only does not grow, Scale up grows
    // more; Patch F1 animations Off never scales.
    val focusScale by animateFloatAsState(
        targetValue = if (isTv && focused) {
            when {
                !XMotion.isOn -> 1f
                tvFocusStyle ==
                    AppearanceStore.TV_FOCUS_BORDER_ONLY -> 1f
                tvFocusStyle ==
                    AppearanceStore.TV_FOCUS_SCALE_UP -> 1.10f
                else -> 1.05f
            }
        } else {
            1f
        },
        animationSpec = if (TvEntryMotionFreeze.frozen()) {
            androidx.compose.animation.core.snap()
        } else {
            XMotion.springFocus() // row 330: critically damped, no overshoot
        },
        label = "posterFocusScale"
    )
    // Patch D phone press scale (TV centre press never
    // scales the card; Reduced/Off rest at 1).
    val pressInteraction = remember {
        androidx.compose.foundation.interaction
            .MutableInteractionSource()
    }
    val pressed by pressInteraction
        .collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (!isTv && pressed && XMotion.isOn) {
            0.97f
        } else {
            1f
        },
        animationSpec = XMotion.springPress(),
        label = "posterPressScale"
    )
    // Bring-into-view: when D-pad focus lands on this card, ask the
    // nearest scrollable ancestor to bring the WHOLE card into view
    // (one item at a time — no half-screen scroll leaps).
    val bringIntoViewRequester = remember { BringIntoViewRequester() }
    val cardScope = androidx.compose.runtime.rememberCoroutineScope()
    Column(
        modifier = modifier
            .then(
                if (staggerIndex >= 0) {
                    Modifier.motionStagger(
                        staggerIndex,
                        staggerKey ?: "poster:${media.id}",
                        isTv
                    )
                } else {
                    Modifier
                }
            )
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
                    // Patch E: the backed block's glow shadow
                    // (and ring) sits OUTSIDE the clip, around
                    // the whole block — it used to live on the
                    // art Box inside this clip, so the clip
                    // shaved it to the card bounds and backed
                    // cards never glowed. TV: focused only.
                    Modifier
                        .cardGlowShadow(
                            cardShape,
                            color = com.xanyme.app.ui.theme
                                .heroAccentColor(media.coverImage?.color),
                            active = !isTv || focused,
                            elevation = 20.dp,
                            alpha = 0.75f,
                        )
                        .clip(cardShape)
                        .background(com.xanyme.app.ui.theme.SurfaceVariantDark)
                        // On-poster title needs no block
                        // under the art (Patch F1).
                        .padding(bottom = if (onPoster) 0.dp else 12.dp)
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
                        .combinedClickable(
                            interactionSource = pressInteraction,
                            indication = androidx.compose.foundation
                                .LocalIndication.current,
                            onClick = {
                                // Instant shell: stash the
                                // tapped Media before the
                                // ID-only navigation, so
                                // Details paints frame 0.
                                DetailsPartialSeedCache.put(media)
                                onClick()
                            },
                            onLongClick = onLongClick
                        )
                } else {
                    Modifier.clickable(
                        interactionSource = pressInteraction,
                        indication = androidx.compose.foundation
                            .LocalIndication.current
                    ) {
                        DetailsPartialSeedCache.put(media)
                        onClick()
                    }
                }
            )
    ) {
        Box(
            modifier = Modifier
                .width(width)
                .height(height)
                .graphicsLayer {
                    scaleX = focusScale * pressScale
                    scaleY = focusScale * pressScale
                }
                .then(
                    // The coloured ring (Patch E) replaces the
                    // plain focus border — two rings at once
                    // read as a double outline. Backed cards
                    // ring the whole block above, not the art.
                    if (isTv && focused &&
                        !AppearanceStore.cardGlowRing &&
                        tvFocusStyle !=
                        AppearanceStore.TV_FOCUS_SCALE_UP
                    ) {
                        Modifier.border(
                            3.dp,
                            MaterialTheme.colorScheme.primary,
                            cardShape
                        )
                    } else {
                        Modifier
                    }
                )
                // Card glow (1.22.11) + ring (Patch E):
                // accent/poster-colour shadow — every card
                // on phone, the focused card on TV. Backed
                // cards carry theirs on the block above.
                // Both off = no shadow/ring, as shipped.
                .then(
                    if (backed) {
                        Modifier
                    } else {
                        Modifier.cardGlowShadow(
                            cardShape,
                            color = com.xanyme.app.ui.theme
                                .heroAccentColor(media.coverImage?.color),
                            active = !isTv || focused,
                            elevation = 20.dp,
                            alpha = 0.75f,
                        )
                    }
                )
                .clip(cardShape)
                // Opaque card block (ghosting fix): the old
                // translucent SurfaceFill let the page/art
                // beneath print through while rows scrolled.
                .background(com.xanyme.app.ui.theme.SurfaceVariantDark)
        ) {
            val density = LocalDensity.current
            // 1.22.15 (row 123): cover -> banner -> title
            // placeholder, never blank; INEXACT decode in a
            // capped bucket (see ArtImageWithFallback /
            // posterDecodeBucket). The size stays in the
            // memory-cache key, so the 1.22.13 blur (a small
            // decode serving a bigger slot as its final
            // image) cannot return, but no card asks Coil to
            // upscale-decode past the ~460x650 source either.
            // A landscape slot (wider than tall) keeps its
            // own capped size instead of the portrait bucket.
            val artWpx = with(density) { width.roundToPx() }
            val artHpx = with(density) { height.roundToPx() }
            val (decodeW, decodeH) = if (artWpx > artHpx) {
                artWpx.coerceAtMost(960) to artHpx.coerceAtMost(540)
            } else {
                posterDecodeBucket(artWpx)
            }
            ArtImageWithFallback(
                urls = listOf(media.coverUrl(), media.bannerImage),
                title = media.titleText(),
                decodeWidthPx = decodeW,
                decodeHeightPx = decodeH,
                modifier = Modifier.fillMaxWidth().height(height),
                // Placeholder carries the poster's own average
                // colour (dimmed) so a loading card already
                // reads as THIS show, not a grey box.
                placeholderBackground =
                    com.xanyme.app.ui.theme
                        .dynamicPosterColor(media.coverImage?.color)
                        ?.copy(alpha = 0.35f)
                        ?: MaterialTheme.colorScheme.surfaceVariant,
                placeholderText =
                    MaterialTheme.colorScheme.onSurfaceVariant,
                // A decode another row already cached paints
                // instantly as placeholder; the bucket decode
                // replaces it (never the resting picture).
                placeholderCacheKey =
                    posterPlaceholderCacheKey(media.coverUrl())
            )
            // Single corner badge discipline (Aperture
            // adopt): exactly one pill — caller's badge
            // first, then Airing/Movie/N eps, then score.
            // Rating also rides the meta line under the
            // title; badges never stack.
            val cornerBadge = badge
                ?: media.cornerBadgeLabel()
                ?: if (!isTv && AppearanceStore.cardScore) {
                    media.scoreText()?.let { "★ $it" }
                } else {
                    null
                }
            if (cornerBadge != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                        .clip(RoundedCornerShape(percent = 50))
                        .background(
                            if (badge != null) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                Color.Black.copy(alpha = 0.55f)
                            }
                        )
                        .border(
                            1.dp,
                            Color.White.copy(alpha = 0.18f),
                            RoundedCornerShape(percent = 50)
                        )
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(
                        cornerBadge, fontSize = 11.sp,
                        color = if (badge != null) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            Color.White
                        },
                        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                        maxLines = 1
                    )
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
            // Title on poster (Patch F1): same words and
            // sizes as the below-card block, over the art.
            if (onPoster && AppearanceStore.cardTitle) {
                CardTitleOverlay(
                    title = media.titleText(),
                    meta = sub.ifEmpty { null },
                    titleFontSize = when {
                        isTv -> 19.sp
                        compactPhone -> 12.sp
                        else -> 13.sp
                    },
                    metaFontSize = when {
                        isTv -> 16.sp
                        compactPhone -> 11.sp
                        else -> 11.5.sp
                    },
                    modifier = Modifier.align(Alignment.BottomStart)
                )
            }
        }
        if (!onPoster && AppearanceStore.cardTitle) {
        Spacer(modifier = Modifier.height(
            when {
                // Compact rows (Patch F1): tighter gap,
                // same text size.
                compactCard -> 4.dp
                compactPhone && !isTv -> 6.dp
                else -> 10.dp
            }
        ))
        Text(
            text = media.titleText(),
            color = MaterialTheme.colorScheme.onBackground,
            fontSize = when {
                isTv -> 19.sp
                compactPhone -> 12.sp
                else -> 13.sp
            },
            fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
            maxLines = if (compactCard) 1 else 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = if (backed) 10.dp else 0.dp)
                .height(when {
                    compactCard && isTv -> 24.dp
                    compactCard && compactPhone -> 15.dp
                    compactCard -> 17.dp
                    isTv -> 48.dp
                    compactPhone -> 30.dp
                    else -> 34.dp
                })
        )
        }
        // Reserve the meta line only when it has words: with
        // score+episodes both hidden the empty reserve was
        // dead space under every card (1.22.7).
        Box(
            modifier = Modifier.height(
                when {
                    onPoster || sub.isEmpty() -> 0.dp
                    isTv -> 22.dp
                    compactPhone -> 14.dp
                    else -> 16.dp
                }
            )
        ) {
        if (!onPoster && sub.isNotEmpty()) {
            Text(
                text = sub,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = when {
                    isTv -> 16.sp
                    compactPhone -> 11.sp
                    else -> 11.5.sp
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp).padding(horizontal = if (backed) 10.dp else 0.dp)
            )
        }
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
internal fun compactBaseColumns(widthDp: Int): Int {
    val autoCols = when {
        widthDp >= 1600 -> 8
        widthDp >= 1100 -> 7
        widthDp >= 800 -> 6
        else -> 4
    }
    return when (com.xanyme.app.ui.theme.AppearanceStore.gridDensity) {
        com.xanyme.app.ui.theme.AppearanceStore.GRID_COMPACT ->
            (autoCols + 1).coerceAtMost(9)
        com.xanyme.app.ui.theme.AppearanceStore.GRID_LARGE ->
            (autoCols - 1).coerceAtLeast(3)
        com.xanyme.app.ui.theme.AppearanceStore.GRID_NORMAL ->
            autoCols
        else -> autoCols
    }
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
fun ErrorView(message: String, retryGate: FocusGate? = null, onRetry: () -> Unit) {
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
        Button(shape = RoundedCornerShape(12.dp), 
            onClick = onRetry,
            modifier = if (retryGate != null) Modifier.focusGate(retryGate) else Modifier
        ) { Text("Retry") }
    }
}

@Composable
fun LoadingRow(cardWidth: Dp, cardHeight: Dp, count: Int = 6) {
    androidx.compose.foundation.lazy.LazyRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(16.dp)
    ) {
        items(count) { index ->
            Box(
                modifier = Modifier
                    .size(cardWidth, cardHeight)
                    .clip(RoundedCornerShape(AppearanceStore.cardRoundnessDp.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    // Patch D skeleton shimmer: On only,
                    // static in Reduced/Off.
                    .motionShimmer(
                        delayMs = index * 90
                    )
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
    /**
     * The last Details id opened from ANY door: the
     * same-place return for Library / Search / Browse
     * (their poster reclaims focus on return). Home
     * never reads this — its pending return is the
     * separate [homeReturnId], so a non-Home open can
     * neither arm nor clear Home's return, and a Home
     * resolution can never spend another door's.
     */
    @Volatile var lastDetailsId: Int? = null

    /**
     * Home's own pending Details return, armed only by
     * a Home-origin open (see tvHomeReturnIdForOrigin).
     * Read and cleared by Home alone.
     */
    @Volatile var homeReturnId: Int? = null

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
 * 1.17.10 — THE COUNTED GATE. One holder for everything a
 * focus target needs: its [FocusRequester], a REF-COUNTED
 * record of its node's attachment, and the only two legal
 * ways focus is ever requested in this app ([claim] from a
 * coroutine, [tryRequestFocus] synchronously).
 *
 * The history it closes: [FocusRequester.requestFocus]
 * THROWS when the requester is not attached to a composed
 * node ("FocusRequester is not initialized" — the crash
 * the owner's box recorded on 9 Dec 2026, 22:13). The
 * 1.17.5 fix gated every claim on a Boolean attachment
 * flag (placed by onGloballyPositioned, cleared by a
 * DisposableEffect); the 1.17.7 fix added a second Boolean
 * holder for focusProperties links, because a link hands
 * its requester to the FRAMEWORK, which evaluates it inside
 * its own focus search — outside every guard the app owns —
 * and an unattached requester throws there too.
 *
 * The nav-trap sift (SIFT-GEMINI-NAVTRAP-2026-12-10)
 * convicted the Boolean itself: when two placements of one
 * target overlap — a NavHost transition's dual tree, a
 * lazy item's reuse — the dying placement's detach flips
 * the flag false for the LIVE node, and claims wait out
 * their timeouts against a button sitting on screen. This
 * gate therefore counts attachments from a modifier NODE's
 * onAttach/onDetach (the pair that truly brackets a node's
 * life): the count reaches zero only when the last
 * placement detaches, and [requesterOrDefault] gives links
 * the counted-signal answer — the real requester while
 * attached, else [FocusRequester.Cancel]: a detached
 * target means STAY, never geometric search.
 *
 * ORDERING LAW: the tracking node ([trackFocusGate] /
 * [focusGate]) sits AFTER the focusRequester in the
 * modifier chain. Nodes attach in chain order and detach
 * in reverse, so the count rises only after the
 * FocusRequesterNode has attached and falls before it
 * detaches — a positive count is proof the requester is
 * initialized, and [tryRequestFocus]'s runCatching is the
 * belt over those braces. No code outside this class calls
 * requestFocus() at all.
 */
class FocusGate {
    val requester: FocusRequester = FocusRequester()

    private val attachCount = MutableStateFlow(0)

    // Placement generation (1.22.5 doubt-review): bumped on
    // every NEW attachment. A gate can move between subtrees
    // (the Home Anime/Source pill lives in the hero on one
    // tab and over the Sources surface on the other); a claim
    // issued against the OLD placement must not count as
    // delivered when that placement is about to detach.
    private val attachGenerationFlow = MutableStateFlow(0)
    val attachGeneration: Int get() = attachGenerationFlow.value

    // Whether this gate's node currently holds focus
    // (1.22.9): written by the node's own onFocusChanged
    // through [noteFocusChanged]. The claim-once path
    // below stops the moment this reports true instead of
    // re-requesting on a timer.
    private val focusedFlow = MutableStateFlow(false)
    val isFocused: Boolean get() = focusedFlow.value

    // 1.22.10: scroll-then-claim restore for lazy rows. When
    // this gate's row has scrolled out of composition, the
    // page host invokes this (scroll the list back to the
    // row) instead of treating the detached gate as a trap.
    var restoreAction: (() -> Unit)? = null

    // 1.22.15: whether [restoreAction]'s scope is still
    // alive. A gate remembered by the host/coordinator can
    // outlive its page (tab switch disposes the page; its
    // coroutine scope and list state die with it), and a
    // restore invoked then scrolls nothing — the host used
    // to wait out its whole restore-pending window on that
    // dead gate before falling back, which read as the page
    // forgetting the viewer's place. Every restoreAction
    // site wires this beside the action (Home rows, the
    // Settings hub chain, the Sources catalogue rows — the
    // page's DisposableEffect boolean holder), so null now
    // means NO liveness proof and the restore is treated
    // as dead: an unwired gate can never seed the host's
    // place memory and hold the rail in restore-pending.
    var restoreLive: (() -> Boolean)? = null

    /** True when a restore exists AND its scope is proven alive. */
    val hasLiveRestore: Boolean
        get() = restoreAction != null &&
            restoreLive?.invoke() == true

    fun noteFocusChanged(focused: Boolean) {
        focusedFlow.value = focused
    }

    /** True while at least one placement of the target node is attached. */
    val isAttached: Boolean get() = attachCount.value > 0

    /** What a focusProperties link may point at right now:
     *  the real requester, or Cancel (stay) when detached. */
    @OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
    fun requesterOrDefault(): FocusRequester =
        if (isAttached) requester else FocusRequester.Cancel

    internal fun nodeAttached() {
        attachCount.value += 1
        attachGenerationFlow.value += 1
    }

    internal fun nodeDetached() {
        attachCount.value = (attachCount.value - 1).coerceAtLeast(0)
        // A detached node cannot hold focus (1.22.9 fresh
        // review): without this, focusedFlow stayed true
        // after the focused placement died, isFocused lied,
        // and claimNewPlacement early-returned "already
        // focused" against a node that was gone. Only the
        // LAST placement detaching clears it — an overlap
        // survivor may genuinely hold the focus.
        if (attachCount.value == 0) focusedFlow.value = false
    }

    /** Wait until the target attaches; false on timeout. */
    suspend fun awaitAttached(timeoutMs: Long = 10_000L): Boolean =
        withTimeoutOrNull(timeoutMs) {
            attachCount.first { it > 0 }
            true
        } ?: false

    /**
     * The one synchronous focus request: false (never a
     * throw) while unattached; otherwise the framework's
     * OWN answer is the return value. requestFocus()
     * returns whether focus was granted — that Boolean
     * used to be discarded (runCatching.isSuccess), so a
     * REFUSED request on an attached-but-unlandable node
     * (canFocus off, a Cancel link, a clipped/disabled
     * stop) read as success everywhere: claims settled
     * "delivered" with focus nowhere, and the nav ladder
     * never fell through to its next rung. A throw is
     * still swallowed into false.
     */
    fun tryRequestFocus(): Boolean {
        if (!isAttached) return false
        runCatching { requester.requestFocus() }
        return focusedFlow.value
    }

    /**
     * The one legal claim (the 1.17.5 discipline, on the
     * counted gate): wait for the target's own attachment,
     * then request UNTIL THE LANDING IS OBSERVED — the
     * gate's own focused flag, never the request's say-so.
     * A refused request (tryRequestFocus false) or an
     * issued one that never lands gets the same bounded
     * recovery claimNewPlacement carries: at most
     * [MAX_CLAIM_ATTEMPTS] requests, each observed for
     * 150 ms, all inside [timeoutMs]. Returns true only
     * when focus was observed on this gate; false when
     * the target never attached, or attached but never
     * took focus — the caller decides whether that
     * deserves a Diagnostics note or a fallthrough.
     *
     * [guard] is the caller's still-allowed check (entry
     * token / rail generation / arrival window): it is
     * re-checked after every attach wait and before EVERY
     * request, so a claim that waited out an attach (or a
     * refused attempt's observe window) can never land a
     * late steal after the viewer moved on. A failed guard
     * stands the claim down at once, returning the gate's
     * current focused state — no request is issued.
     */
    suspend fun claim(
        timeoutMs: Long = 10_000L,
        guard: () -> Boolean = { true }
    ): Boolean {
        if (focusedFlow.value) return true
        val deadlineNanos =
            System.nanoTime() + timeoutMs * 1_000_000L
        fun remainingMs(): Long =
            ((deadlineNanos - System.nanoTime()) / 1_000_000L)
                .coerceAtLeast(0L)
        if (!isAttached) {
            if (!awaitAttached(remainingMs())) return false
            if (focusedFlow.value) return true
            if (!guard()) return focusedFlow.value
        }
        repeat(MAX_CLAIM_ATTEMPTS) { attempt ->
            if (focusedFlow.value) return true
            if (remainingMs() <= 0L) return focusedFlow.value
            if (!isAttached) {
                // Detached between attempts (placement
                // swap): wait for the next placement,
                // bounded by what is left of the claim.
                if (!awaitAttached(remainingMs())) {
                    return focusedFlow.value
                }
            }
            // Guard last, immediately before the request:
            // the attach wait above (and the previous
            // attempt's observe/delay) may have outlived
            // the caller's permission to claim at all.
            if (!guard()) return focusedFlow.value
            // Issue, then OBSERVE — regardless of the
            // Boolean: a false can still land async (the
            // search redirecting into a child), and a true
            // is only believed once this gate reports it.
            tryRequestFocus()
            val landed = withTimeoutOrNull(
                minOf(150L, remainingMs())
            ) {
                focusedFlow.first { it }
                true
            } ?: false
            if (landed || focusedFlow.value) return true
            if (attempt < MAX_CLAIM_ATTEMPTS - 1) {
                delay(minOf(60L, remainingMs()))
            }
        }
        return focusedFlow.value
    }

    /**
     * Claim this gate (1.22.9, replacing the 1.22.5
     * 15x40 ms re-request loop): the Home pill is now one
     * persistent node, so its segments are already
     * attached when a switch is pressed and a single
     * request lands same-frame. The old loop kept
     * re-requesting for ~600 ms after every switch and
     * yanked any Down/Left/Right pressed in that window
     * back to the pill — the owner's "hard to navigate".
     *
     * Rules: already focused = done, nothing issued. Not
     * attached yet = wait for a placement newer than
     * [afterGeneration] (bounded), then request. After
     * issuing, wait to OBSERVE the landing ([focusedFlow]).
     * A REFUSED request — tryRequestFocus false, or issued
     * but focus never landed — gets a BOUNDED recovery
     * (1.22.9 fresh review: one refusal used to strand
     * the switch on the unselected segment): at most
     * [MAX_CLAIM_ATTEMPTS] requests, each observed
     * for 150 ms, then this claim stands down for good.
     * That is not the old 15x loop: a fresh viewer key
     * cancels the caller's job and stops the recovery in
     * the same press, so Down/Back escape stays immediate
     * and the retries can only land while the viewer is
     * still asking for the switch. The caller must run
     * this in a scope that SURVIVES the subtree swap (the
     * second switch-back race).
     */
    suspend fun claimNewPlacement(
        afterGeneration: Int,
        timeoutMs: Long = 2_000L
    ): Boolean {
        if (focusedFlow.value) return true
        if (!isAttached) {
            val arrived = withTimeoutOrNull(timeoutMs) {
                attachGenerationFlow.first { it > afterGeneration }
                true
            } ?: false
            if (!arrived) return false
            if (focusedFlow.value) return true
        }
        repeat(MAX_CLAIM_ATTEMPTS) { attempt ->
            if (focusedFlow.value) return true
            if (!isAttached) {
                // Detached between attempts (placement swap):
                // wait briefly for the next placement.
                val arrived = withTimeoutOrNull(200L) {
                    attachGenerationFlow.first { it > afterGeneration }
                    true
                } ?: false
                if (!arrived) return focusedFlow.value
            }
            // Observe regardless of the Boolean (see
            // claim): false can land async, true is only
            // believed once this gate reports focus.
            tryRequestFocus()
            val landed = withTimeoutOrNull(150L) {
                focusedFlow.first { it }
                true
            } ?: false
            if (landed || focusedFlow.value) return true
            if (attempt < MAX_CLAIM_ATTEMPTS - 1) delay(60L)
        }
        return focusedFlow.value
    }

    private companion object {
        /** Bounded refused-claim recovery: 3 requests max. */
        const val MAX_CLAIM_ATTEMPTS = 3
    }
}

private class FocusGateNode(var gate: FocusGate) : Modifier.Node() {
    override fun onAttach() {
        gate.nodeAttached()
    }

    override fun onDetach() {
        gate.nodeDetached()
    }
}

private class FocusGateElement(
    private val gate: FocusGate
) : ModifierNodeElement<FocusGateNode>() {
    override fun create(): FocusGateNode = FocusGateNode(gate)

    override fun update(node: FocusGateNode) {
        if (node.gate !== gate) {
            if (node.isAttached) node.gate.nodeDetached()
            node.gate = gate
            if (node.isAttached) gate.nodeAttached()
        }
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "focusGate"
    }

    override fun equals(other: Any?): Boolean =
        other is FocusGateElement && other.gate === gate

    override fun hashCode(): Int = System.identityHashCode(gate)
}

/**
 * Track [gate]'s attachment on this node. Append AFTER the
 * chain's focusRequester(gate.requester) — see the ordering
 * law on [FocusGate].
 */
fun Modifier.trackFocusGate(gate: FocusGate): Modifier =
    // 1.22.11 fresh review: the gate's isFocused was NEVER
    // written — noteFocusChanged had no caller anywhere, so
    // every claim-observation (panel auto-close focus return,
    // Sources scroll-restore, Skip guarantee) waited out its
    // full retry budget believing focus never landed, and
    // the verified claim could yank the viewer back seconds
    // after they had moved on. Observe it here, on the one
    // modifier every gate target carries: hasFocus covers
    // the clickable/focusable child below this node.
    this.onFocusChanged { state ->
        gate.noteFocusChanged(state.isFocused || state.hasFocus)
    }.then(FocusGateElement(gate))

/**
 * Attach [gate] to this node: its requester plus the
 * attachment tracker, in the ordering law's order. The one
 * modifier a focus target (or a focusProperties link
 * target) carries.
 */
fun Modifier.focusGate(gate: FocusGate): Modifier =
    this.focusRequester(gate.requester).trackFocusGate(gate)

/**
 * Attach to a focusable element identified by [key]; if that key is
 * the one remembered in [TvFocusMemory] (the viewer is returning to
 * the list they left), it takes focus once and clears the memory.
 * This is the focus-restorer for lists that rebuild on return.
 */
@Composable
fun Modifier.tvRestoreFocusKey(key: String): Modifier {
    val gate = remember { FocusGate() }
    LaunchedEffect(key) {
        if (TvFocusMemory.lastFocusKey == key) {
            TvFocusMemory.lastFocusKey = null
            // Bounded return claim (reviewer P1, no
            // steal): the 10 s default let a poster that
            // only composed long after the return (viewer
            // scrolled back to it themselves) yank focus
            // from wherever they had driven to.
            gate.claim(1_500L)
        }
    }
    return this.focusGate(gate)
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
    val gate = remember { FocusGate() }
    LaunchedEffect(condition) {
        if (condition) gate.claim()
    }
    return this.focusGate(gate)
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
    val gate = remember { FocusGate() }
    var delivered by remember { mutableStateOf(false) }
    LaunchedEffect(condition, delivered) {
        if (condition && !delivered) {
            // Attach-gated attempts instead of the 90-frame
            // blind retry (1.17.5, on the counted gate since
            // 1.17.10) — each attempt first waits for the
            // node's own attach signal, then the loop
            // re-checks the node's own focus report.
            var attempts = 0
            while (!delivered && attempts < 5) {
                gate.claim(timeoutMs = 5_000L)
                if (!delivered) {
                    attempts++
                    withFrameNanos { }
                }
            }
        }
    }
    return this
        .focusGate(gate)
        .onFocusChanged { if (it.isFocused || it.hasFocus) delivered = true }
}

/**
 * Attach to a focusable element that should take focus the first
 * time its screen composes (plan Step 3: no dead first D-pad press).
 */
@Composable
fun Modifier.tvInitialFocus(): Modifier {
    val gate = remember { FocusGate() }
    LaunchedEffect(Unit) { gate.claim() }
    return this.focusGate(gate)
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
 * counted [FocusGate] for their primary stop;
 * [rememberNeighbourFocusClaim] watches the key order and
 * issues the claim through the gate when the focused key
 * vanishes.
 */
class NeighbourFocus {
    val gates = mutableMapOf<String, FocusGate>()
    var focusedKey: String? by mutableStateOf(null)

    fun gateFor(key: String): FocusGate =
        gates.getOrPut(key) { FocusGate() }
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
                neighbour.gateFor(target).claim()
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
    val gate = remember { FocusGate() }
    LaunchedEffect(id) {
        if (TvFocusMemory.lastDetailsId == id) {
            TvFocusMemory.lastDetailsId = null
            // Bounded return claim (see tvRestoreFocusKey).
            gate.claim(1_500L)
        }
    }
    return this.focusGate(gate)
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
    // Live tick: save() bumps it, storedDp()/margin() read
    // it, so a calibration confirmed in Settings recomposes
    // the shell frame and every margin consumer at once
    // (the frame used to stay stale until a window change).
    private var tick by mutableStateOf(0)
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
    fun storedDp(context: android.content.Context): Int {
        tick // subscribe composition readers to save()
        return DESIGN_MIN_DP + extraDp(context)
    }

    /** Persist a confirmed TOTAL margin (the calibration
     *  overlay works in totals); only the part above the
     *  floor is stored, as the extra. */
    fun save(context: android.content.Context, dp: Int) {
        val extra = (dp - DESIGN_MIN_DP).coerceIn(0, MAX_EXTRA_DP)
        prefs(context).edit().putInt(EXTRA_KEY, extra).apply()
        tick++
    }

    /** One calibration step (1.22.8): +/- [deltaDp], clamped
     *  to the floor..MAX band — decrease is as legal as
     *  increase, so an over-corrected frame can come back. */
    fun steppedDp(candidateDp: Int, deltaDp: Int): Int =
        (candidateDp + deltaDp).coerceIn(MIN_DP, MAX_DP)

    /** The reset target: the design floor, no extra. */
    fun resetDp(): Int = DESIGN_MIN_DP

    fun margin(context: android.content.Context, isTv: Boolean): Dp =
        if (isTv) storedDp(context).dp else 20.dp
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
    val ad = rememberPhoneAdaptive()
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = modifier
            .height(if (isTv) 52.dp else ad.dp(40f))
            .clip(shape)
            .background(
                if (selected) MaterialTheme.colorScheme.primary
                else com.xanyme.app.ui.theme.SurfaceVariantDark
            )
            .tvFocus(isTv, shape)
            .clickable { onClick() }
            .padding(horizontal = if (isTv) 22.dp else ad.dp(16f)),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            color = if (selected) MaterialTheme.colorScheme.onPrimary else com.xanyme.app.ui.theme.TextPrimary,
            fontSize = if (isTv) 16.sp else ad.sp(14f),
            fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold
        )
    }
}
