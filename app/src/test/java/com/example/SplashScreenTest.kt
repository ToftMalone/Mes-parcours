package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.AnimatedVectorDrawable
import android.os.Looper
import android.view.Gravity
import android.view.SurfaceView
import android.view.View
import android.widget.FrameLayout
import android.window.SplashScreenView
import androidx.activity.ComponentActivity
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowChoreographer
import java.time.Duration
import java.time.Instant
import kotlin.math.abs
import kotlin.math.hypot

/**
 * L'écran de démarrage animé (Android 12 et plus), demandé par l'auteur « en gardant
 * l'icône actuelle » : l'icône animée part de la carte vide et finit sur l'icône telle
 * quelle, et sa sortie efface l'icône au rythme de l'écran. Les deux défauts que ces tests
 * verrouillent ont été trouvés image par image avant d'être corrigés.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = RobolectricDeviceQualifiers.Pixel8, sdk = [34])
class SplashScreenTest {


    /**
     * Au lancement, Android pose d'un coup la valeur de départ de chaque animation, délai
     * compris : l'onde partait d'un cercle à 0,9 d'opacité, visible dès la première image,
     * 600 ms avant son tour. Et la dernière image doit être l'icône de l'application, à
     * l'identique.
     */
    @Test
    fun icone_animee_part_de_la_carte_vide_et_finit_sur_l_icone() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val background = context.getDrawable(R.drawable.ic_launcher_background)!!.apply { setBounds(0, 0, SIZE, SIZE) }
        val foreground = context.getDrawable(R.drawable.ic_launcher_foreground)!!.apply { setBounds(0, 0, SIZE, SIZE) }
        val animated = (context.getDrawable(R.drawable.splash_icone_animee) as AnimatedVectorDrawable)
            .apply { setBounds(0, 0, SIZE, SIZE) }

        val emptyMap = render { background.draw(it) }
        val launcherIcon = render { background.draw(it); foreground.draw(it) }

        stepFrames()
        animated.start()
        // Le premier dessin (logiciel) lance l'animation, valeurs de départ posées.
        assertSameInsideMask("première image", emptyMap, render { animated.draw(it) })
        idle(450)
        val middle = render { animated.draw(it) }
        assertTrue("à 450 ms, le tracé se dessine", differingInsideMask(emptyMap, middle) > 1_000)
        assertTrue("à 450 ms, l'icône n'est pas finie", differingInsideMask(launcherIcon, middle) > 1_000)
        idle(800)
        assertSameInsideMask("dernière image", launcherIcon, render { animated.draw(it) })
    }

    /**
     * La sortie attend la fin de l'animation de l'icône, puis l'écran s'efface pendant que
     * l'icône grossit. Une icône animée transmise par le système est une SurfaceView, à
     * laquelle `SplashScreenView.setAlpha` transmet l'opacité en la multipliant à chaque
     * appel : sans correction, elle disparaissait bien avant le fond ; avec `animate()`, qui
     * contourne `setAlpha`, elle restait opaque jusqu'au bout.
     */
    @Test
    fun sortie_attend_l_icone_puis_l_efface_au_rythme_de_l_ecran() {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        // Constructeur caché du SDK public : par réflexion, comme les champs ci-dessous.
        val splash = SplashScreenView::class.java.getConstructor(Context::class.java).newInstance(activity)
        val icon = SurfaceView(activity)
        splash.addView(icon, FrameLayout.LayoutParams(400, 400, Gravity.CENTER))
        // Sans image de marque, comme ici : la vue existe (onLayout la lit), masquée.
        val branding = View(activity).apply { visibility = View.GONE }
        splash.addView(branding, FrameLayout.LayoutParams(0, 0, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL))
        // Comme une icône animée transmise par le système (SplashScreenView.Builder).
        setField(splash, "mIconView", icon)
        setField(splash, "mSurfaceView", icon)
        setField(splash, "mBrandingImageView", branding)
        setField(splash, "mIconAnimationStart", Instant.ofEpochMilli(System.currentTimeMillis() - 400))
        setField(splash, "mIconAnimationDuration", Duration.ofMillis(1_000))
        activity.setContentView(splash)

        stepFrames()
        leaveSplashScreen(splash, activity.window.decorView)

        // L'animation de l'icône a encore 600 ms à courir : rien ne bouge avant.
        idle(560)
        assertEquals(1f, splash.alpha)
        assertEquals(1f, icon.alpha)

        var frames = 0
        var sawMiddle = false
        while (splash.visibility != View.GONE && frames < 100) {
            idle(FRAME_MS)
            frames++
            assertEquals("opacité de l'icône, image $frames", splash.alpha, icon.alpha, 1e-4f)
            if (splash.alpha in 0.2f..0.8f) {
                sawMiddle = true
                assertTrue("l'icône grossit pendant l'effacement", icon.scaleX > 1f)
            }
        }
        assertTrue("un effacement progressif, pas un retrait d'un coup", sawMiddle && frames >= 10)
        assertEquals("écran retiré", View.GONE, splash.visibility)
        assertEquals(1f + SPLASH_ICON_GROWTH, icon.scaleX, 1e-3f)
    }

    /**
     * Images une à une, au fil de l'horloge des tests ([idle]). Sans cela, Robolectric
     * avance l'horloge d'image en image tout seul : une animation entière se jouait pendant
     * le premier pas.
     */
    private fun stepFrames() {
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(FRAME_MS))
    }

    /**
     * Avance l'horloge image par image : `idleFor` porte d'abord l'horloge au bout du pas,
     * puis ne joue qu'une image, datée de la fin. Un seul pas de 450 ms ne donnait qu'une
     * image, la première : l'animation n'avait pas bougé.
     */
    private fun idle(millis: Long) {
        var left = millis
        while (left > 0) {
            val step = minOf(FRAME_MS, left)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(step))
            left -= step
        }
    }

    private fun render(draw: (Canvas) -> Unit): Bitmap =
        Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888).also { draw(Canvas(it)) }

    /**
     * Pixels qui diffèrent dans le cercle que montre le système (160 dp d'une icône de
     * 240 dp), bord exclu : l'anticrénelage du masque n'y est pas le même.
     */
    private fun differingInsideMask(a: Bitmap, b: Bitmap): Int {
        val center = SIZE / 2f
        val radius = SIZE / 3f - 3f
        var count = 0
        for (y in 0 until SIZE) for (x in 0 until SIZE) {
            if (hypot(x + 0.5f - center, y + 0.5f - center) > radius) continue
            val p = a.getPixel(x, y)
            val q = b.getPixel(x, y)
            if (abs(Color.alpha(p) - Color.alpha(q)) > TOLERANCE || abs(Color.red(p) - Color.red(q)) > TOLERANCE ||
                abs(Color.green(p) - Color.green(q)) > TOLERANCE || abs(Color.blue(p) - Color.blue(q)) > TOLERANCE
            ) count++
        }
        return count
    }

    private fun assertSameInsideMask(label: String, expected: Bitmap, actual: Bitmap) =
        assertEquals("$label : pixels qui diffèrent", 0, differingInsideMask(expected, actual))

    private fun setField(target: Any, name: String, value: Any?) {
        SplashScreenView::class.java.getDeclaredField(name).apply { isAccessible = true }.set(target, value)
    }

    private companion object {
        /** 240 dp sur un Pixel 8 (2,625). */
        const val SIZE = 630
        const val FRAME_MS = 16L
        /** Écart toléré par canal, sur 255. */
        const val TOLERANCE = 4
    }
}
