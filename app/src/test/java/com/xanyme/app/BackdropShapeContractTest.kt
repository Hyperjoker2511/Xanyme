package com.xanyme.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.xanyme.app.data.CoverImage
import com.xanyme.app.data.Media
import com.xanyme.app.data.MediaTitle
import com.xanyme.app.ui.screens.BackdropArtwork
import com.xanyme.app.ui.screens.blurredDarkenedBitmap
import com.xanyme.app.ui.theme.XanymeTheme
import java.io.ByteArrayOutputStream
import kotlin.math.abs
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import coil.Coil
import coil.ImageLoader
import coil.decode.DataSource
import coil.intercept.Interceptor

/**
 * GATE for the backdrop shape rule (owner, 1.7.0): the backdrop
 * treatment follows the SHAPE of the art a show actually has.
 *  - Wide banner art: sharp full-bleed crop-fill, exactly as
 *    shipped since 1.1.4 — the art reaches every corner at its
 *    own colours.
 *  - Portrait-only art (cover, no banner): NEVER crop-filled —
 *    crop-filling a 2:3 poster to 16:9 blew a face up across
 *    the whole TV. The same cover, blurred and darkened at
 *    bitmap level (API 26-safe downscale/upscale — the box is
 *    API 30, RenderEffect is API 31+), fills the backdrop; the
 *    sharp cover sits over it at natural aspect (Fit), centred,
 *    at 85% of the backdrop height.
 *
 * The gate composes the extracted artwork core
 * ([BackdropArtwork]) WITHOUT the veil/scrims FullBleedBackdrop
 * layers over it, so the sampled pixels are the artwork's own.
 * Fixtures are real encoded images through the harness's proven
 * interceptor delivery (HeroTopBandContractTest's precedent):
 *  - banner: solid rgb(30,160,60) landscape.
 *  - cover: 460x690 in three vertical bands — red | green |
 *    blue — so the sharp layer's position and the fill's
 *    provenance are both readable from single pixels: the sharp
 *    cover's centre column is pure green (160); its top-left
 *    corner colour is red (200,30,30). The blurred fill is the
 *    same cover crop-filled BEHIND it, so the screen's left
 *    corners read the red band blurred+darkened (≈ (110,17,17)
 *    — the sharp red's 200 halved by the darken pass) and the
 *    right corners the blue band likewise; a crop-filled SHARP
 *    layer (the convicted treatment) would put the undarkened
 *    200-red / 200-blue at those corners instead.
 *
 * CI WIRING: hero-proof.yml enumerates its test classes
 * explicitly — this class must be added to its --tests line or
 * it never runs (the 1.2.1 lesson).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [30], qualifiers = "w960dp-h540dp-xhdpi")
class BackdropShapeContractTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun jpeg(width: Int, height: Int, bands: List<Int>, vertical: Boolean): ByteArray {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = android.graphics.Paint()
        bands.forEachIndexed { i, c ->
            paint.color = c
            if (vertical) {
                val left = i * width / bands.size
                val right = if (i == bands.lastIndex) width else (i + 1) * width / bands.size
                canvas.drawRect(left.toFloat(), 0f, right.toFloat(), height.toFloat(), paint)
            } else {
                val top = i * height / bands.size
                val bottom = if (i == bands.lastIndex) height else (i + 1) * height / bands.size
                canvas.drawRect(0f, top.toFloat(), width.toFloat(), bottom.toFloat(), paint)
            }
        }
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, 92, out)
        return out.toByteArray()
    }

    private val bannerJpeg by lazy {
        jpeg(1920, 450, listOf(AndroidColor.rgb(30, 160, 60)), vertical = false)
    }
    private val coverJpeg by lazy {
        jpeg(
            460, 690,
            listOf(
                AndroidColor.rgb(200, 30, 30),
                AndroidColor.rgb(30, 160, 30),
                AndroidColor.rgb(30, 30, 200)
            ),
            vertical = true
        )
    }

    private inner class RealBytesInterceptor : Interceptor {
        override suspend fun intercept(chain: Interceptor.Chain): coil.request.ImageResult {
            val data = chain.request.data.toString()
            val bytes = when {
                data.contains("banner") -> bannerJpeg
                data.contains("cover") -> coverJpeg
                else -> return chain.proceed(chain.request)
            }
            val bmp = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            return coil.request.SuccessResult(
                drawable = android.graphics.drawable.BitmapDrawable(chain.request.context.resources, bmp),
                request = chain.request,
                dataSource = DataSource.MEMORY
            )
        }
    }

    @Before
    fun realCoil() {
        Coil.setImageLoader(
            ImageLoader.Builder(RuntimeEnvironment.getApplication())
                .components { add(RealBytesInterceptor()) }
                .build()
        )
    }

    private val bannerMedia = Media(
        id = 1,
        title = MediaTitle(english = "Banner Show"),
        coverImage = CoverImage(large = "real://cover1", extraLarge = "real://cover1"),
        bannerImage = "real://banner"
    )
    private val portraitMedia = Media(
        id = 2,
        title = MediaTitle(english = "Portrait Show"),
        coverImage = CoverImage(large = "real://cover2", extraLarge = "real://cover2"),
        bannerImage = null
    )

    private fun settle() {
        composeRule.waitForIdle()
        repeat(3) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            composeRule.waitForIdle()
        }
    }

    private fun drawFrame(): Bitmap {
        settle()
        val root = composeRule.activity.window.decorView
        if (root.width == 0 || root.height == 0) {
            val w = View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
            val h = View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY)
            root.measure(w, h)
            root.layout(0, 0, root.measuredWidth, root.measuredHeight)
        }
        val bmp = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bmp))
        return bmp
    }

    /** Capture until [ready] reads true of the frame (the blurred
     *  fill lands asynchronously), or the attempt budget runs out. */
    private fun captureUntil(ready: (Bitmap) -> Boolean): Bitmap {
        var bmp = drawFrame()
        var attempt = 0
        while (!ready(bmp) && attempt < 15) {
            attempt++
            Thread.sleep(200)
            bmp = drawFrame()
        }
        println("BACKDROPSHAPE capture settled after $attempt extra attempts")
        return bmp
    }

    private fun px(bmp: Bitmap, x: Int, y: Int): Triple<Int, Int, Int> {
        val c = bmp.getPixel(x, y)
        return Triple(AndroidColor.red(c), AndroidColor.green(c), AndroidColor.blue(c))
    }

    @Test
    fun blurBitmap_darkensAndAverages() {
        // The bitmap-level blur itself (API 26-safe route): a
        // red|green|blue striped source blurs toward the average
        // and darkens by the 45% black pass. A 48x48 source with
        // 16px stripes downscales to 3x3 — every output pixel is
        // a mix, none is a pure stripe colour, and every channel
        // is below its source peak (darkened).
        val src = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(src)
        val paint = android.graphics.Paint()
        listOf(
            AndroidColor.rgb(200, 30, 30),
            AndroidColor.rgb(30, 160, 30),
            AndroidColor.rgb(30, 30, 200)
        ).forEachIndexed { i, c ->
            paint.color = c
            canvas.drawRect((i * 16).toFloat(), 0f, ((i + 1) * 16).toFloat(), 48f, paint)
        }
        val out = blurredDarkenedBitmap(src)
        assertTrue("blurred bitmap keeps the source size", out.width == 48 && out.height == 48)
        val (r, g, b) = px(out, 24, 24)
        println("BACKDROPSHAPE blur centre rgb=($r,$g,$b)")
        // The 48px source downscales to 3x3 — one cell per
        // stripe — so the centre cell is the green stripe,
        // darkened by the 45% black pass: (30,160,30) x 0.55
        // ≈ (16,88,16). Bilinear bleed from the neighbouring
        // cells may lift r/b somewhat; the pin is: green
        // dominant and DARKENED (no channel at a pure stripe
        // value, green well below the source's 160).
        assertTrue(
            "blurred centre must be the darkened green cell — rgb=($r,$g,$b), want green in 55..115 dominant, r/b <= 60",
            g in 55..115 && r <= 60 && b <= 60 && g > r + 20
        )
        // And a pixel ON a stripe boundary is a genuine mix —
        // neither pure stripe survives the downscale/upscale.
        val (mr, mg, mb) = px(out, 16, 24)
        println("BACKDROPSHAPE blur boundary rgb=($mr,$mg,$mb)")
        assertTrue(
            "blurred boundary pixel must mix its stripes, darkened — rgb=($mr,$mg,$mb), want red in 30..110 and green in 30..110",
            mr in 30..110 && mg in 30..110
        )
    }

    @Test
    fun banner_sharpCropFill_cornersAreTheArt() {
        composeRule.setContent { XanymeTheme(darkTheme = true) { BackdropArtwork(media = bannerMedia) } }
        val bmp = captureUntil { px(it, 960, 540).second > 100 }
        val w = bmp.width; val h = bmp.height
        // Every corner is the sharp banner's own colour
        // (30,160,60) within JPEG/scaling tolerance — crop-fill
        // reaches the corners with the art itself, unblurred and
        // undarkened.
        for ((x, y) in listOf(8 to 8, (w - 8) to 8, 8 to (h - 8), (w - 8) to (h - 8))) {
            val (r, g, b) = px(bmp, x, y)
            println("BACKDROPSHAPE banner corner ($x,$y) rgb=($r,$g,$b)")
            assertTrue(
                "banner corner ($x,$y) must be the sharp art (30,160,60)±25 — rgb=($r,$g,$b)",
                abs(r - 30) <= 25 && abs(g - 160) <= 25 && abs(b - 60) <= 25
            )
        }
    }

    @Test
    fun portrait_sharpKeepsAspect_cornersAreBlurredFill() {
        composeRule.setContent { XanymeTheme(darkTheme = true) { BackdropArtwork(media = portraitMedia) } }
        // Ready when the centre reads the sharp cover's green and
        // the corner reads the darkened fill (green well below
        // the sharp 160 — the fill lands asynchronously).
        val bmp = captureUntil {
            px(it, 960, 540).second > 130 && px(it, 960, 40).second in 40..125
        }
        val w = bmp.width; val h = bmp.height
        // SHARP LAYER, CENTRED AT NATURAL ASPECT: the centre is
        // the cover's pure middle band (30,160,30)±25.
        val centre = px(bmp, w / 2, h / 2)
        println("BACKDROPSHAPE portrait centre rgb=$centre")
        assertTrue(
            "portrait centre must be the SHARP cover (30,160,30)±25 — rgb=$centre",
            abs(centre.first - 30) <= 25 && abs(centre.second - 160) <= 25 && abs(centre.third - 30) <= 25
        )
        // NO CROP-FILL: at 85% of 1080px height the sharp cover
        // is 918px tall and (2:3) 612px wide, centred — so at
        // x=100 (far left of its 654px left edge) the pixel is
        // the FILL, not sharp art: its green is the darkened
        // ≈88, at least 35 below the sharp 160.
        val left = px(bmp, 100, h / 2)
        println("BACKDROPSHAPE portrait left-of-cover rgb=$left")
        assertTrue(
            "sharp cover must NOT span the full width — pixel (100,${h / 2}) is fill: green ${left.second} must be <= 125 (sharp is 160)",
            left.second <= 125
        )
        // HEIGHT ≈85%: above the sharp cover's top edge
        // (y = (1080−918)/2 = 81) the pixel is fill (darkened);
        // just inside it (y=120) the pixel is sharp.
        val above = px(bmp, w / 2, 40)
        val inside = px(bmp, w / 2, 120)
        println("BACKDROPSHAPE portrait above rgb=$above inside rgb=$inside")
        assertTrue(
            "above the sharp cover (y=40) must be fill — green ${above.second} <= 125",
            above.second <= 125
        )
        assertTrue(
            "inside the sharp cover (y=120) must be sharp — green ${inside.second} >= 130",
            inside.second >= 130
        )
        // CORNERS COME FROM THE BLURRED FILL: left corners read
        // the cover's red band blurred + darkened (red ≈ 110 —
        // the sharp 200 halved by the 45% black pass), right
        // corners the blue band likewise. A crop-filled SHARP
        // layer would read the undarkened ≈200 at both.
        for ((x, y) in listOf(8 to 8, 8 to (h - 8))) {
            val (r, g, b) = px(bmp, x, y)
            println("BACKDROPSHAPE portrait left corner ($x,$y) rgb=($r,$g,$b)")
            assertTrue(
                "portrait left corner ($x,$y) must be the blurred-darkened fill — rgb=($r,$g,$b), want red in 60..150 dominant (sharp would be ≈200)",
                r in 60..150 && r > g + 30 && r > b + 30
            )
        }
        for ((x, y) in listOf((w - 8) to 8, (w - 8) to (h - 8))) {
            val (r, g, b) = px(bmp, x, y)
            println("BACKDROPSHAPE portrait right corner ($x,$y) rgb=($r,$g,$b)")
            assertTrue(
                "portrait right corner ($x,$y) must be the blurred-darkened fill — rgb=($r,$g,$b), want blue in 60..150 dominant (sharp would be ≈200)",
                b in 60..150 && b > r + 30 && b > g + 30
            )
        }
    }
}
