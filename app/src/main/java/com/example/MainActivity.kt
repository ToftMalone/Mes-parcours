package com.example

import android.os.Bundle
import android.preference.PreferenceManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import com.example.ui.component.FoldPosture
import com.example.ui.component.LocalFoldPosture
import com.example.ui.component.logTouches
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import com.example.ui.screen.MainScreen
import com.example.util.DebugLog
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.TrackViewModel
import com.example.util.FormatUtils

class MainActivity : ComponentActivity() {

    private val trackViewModel: TrackViewModel by viewModels {
        TrackViewModel.Factory(applicationContext)
    }

    override fun onStart() {
        super.onStart()
        trackViewModel.updateAppForegroundStatus(true)
    }

    override fun onStop() {
        super.onStop()
        trackViewModel.updateAppForegroundStatus(false)
    }

    override fun onKeyUp(keyCode: Int, event: android.view.KeyEvent): Boolean {
        DebugLog.i("Toucher", "Touche ${android.view.KeyEvent.keyCodeToString(keyCode)}")
        return super.onKeyUp(keyCode, event)
    }

    /** Fil où Android livre la durée de chaque image affichée (voir [watchSlowFrames]). */
    private var frameThread: android.os.HandlerThread? = null

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        DebugLog.i("Cycle", "MainActivity rappelée : action ${intent.action}, données ${intent.data}")
    }

    override fun onDestroy() {
        frameThread?.quitSafely()
        frameThread = null
        super.onDestroy()
    }

    /**
     * Note chaque image qui a mis plus d'un quart de seconde à s'afficher, avec où
     * passait le temps (mise en page, dessin, envoi à l'écran). Le journal savait combien
     * durait la reconstruction des calques de la carte ; pas qu'une image avait gelé, ni
     * à quel moment. Un « ça rame » se lit ainsi entre les gestes notés juste avant.
     */
    private fun watchSlowFrames() {
        val handlerThread = android.os.HandlerThread("Images").also { it.start() }
        frameThread = handlerThread
        window.addOnFrameMetricsAvailableListener({ _, metrics, dropped ->
            fun ms(id: Int) = metrics.getMetric(id) / 1_000_000
            val total = ms(android.view.FrameMetrics.TOTAL_DURATION)
            if (total >= 250) {
                DebugLog.w(
                    "Images",
                    "Image lente : $total ms (entrées ${ms(android.view.FrameMetrics.INPUT_HANDLING_DURATION)}, " +
                        "animations ${ms(android.view.FrameMetrics.ANIMATION_DURATION)}, " +
                        "mise en page ${ms(android.view.FrameMetrics.LAYOUT_MEASURE_DURATION)}, " +
                        "dessin ${ms(android.view.FrameMetrics.DRAW_DURATION)}, " +
                        "envoi ${ms(android.view.FrameMetrics.SYNC_DURATION) + ms(android.view.FrameMetrics.COMMAND_ISSUE_DURATION) + ms(android.view.FrameMetrics.SWAP_BUFFERS_DURATION)} ms" +
                        (if (dropped > 0) ", $dropped images perdues" else "") + ")"
                )
            }
        }, android.os.Handler(handlerThread.looper))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // OsmConfig.init est déjà appelé par TrackApplication.onCreate, qui s'exécute
        // avant toute activité : le refaire ici ne servait à rien.
        super.onCreate(savedInstanceState)
        DebugLog.i("Cycle", "MainActivity lancée : action ${intent?.action}, données ${intent?.data}")
        runCatching { watchSlowFrames() }.onFailure { DebugLog.w("Images", "Mesure des images impossible", it) }

        val prefs = PreferenceManager.getDefaultSharedPreferences(applicationContext)
        FormatUtils.isMetric = prefs.getBoolean("pref_is_metric", true)

        // Écran de démarrage animé (Android 12 et plus, voir values-v31/themes.xml) :
        // l'icône finit son animation, puis l'écran s'efface sur l'application.
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
            runCatching { splashScreen.setOnExitAnimationListener { leaveSplashScreen(it, window.decorView) } }
                .onFailure { DebugLog.w("Démarrage", "Sortie de l'écran de démarrage non réglée", it) }
        }

        enableEdgeToEdge()
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent {
            // Posture d'un pliant (Galaxy Flip ou Fold à moitié plié) : mode Flex de l'onglet Carte.
            val posture by remember { foldPostures() }.collectAsState(initial = FoldPosture.Flat)
            CompositionLocalProvider(LocalFoldPosture provides posture) {
                MyApplicationTheme {
                    MainScreen(
                        viewModel = trackViewModel,
                        // Chaque toucher, et ce qu'il a touché, va au journal de débogage.
                        modifier = Modifier.fillMaxSize().logTouches("écran principal")
                    )
                }
            }
        }
    }

    /**
     * Posture du pliant, d'après Jetpack WindowManager : « sur table » quand la charnière,
     * horizontale, est à moitié pliée, à plat sinon. Jamais d'erreur : un téléphone
     * ordinaire, ou un système sans les extensions de fenêtre, reste à plat.
     */
    private fun foldPostures(): Flow<FoldPosture> =
        runCatching { WindowInfoTracker.getOrCreate(this).windowLayoutInfo(this) }
            .onFailure { DebugLog.w("Pliant", "Posture illisible", it) }
            .getOrNull()
            ?.map { info ->
                info.displayFeatures.filterIsInstance<FoldingFeature>()
                    .firstOrNull {
                        it.state == FoldingFeature.State.HALF_OPENED &&
                            it.orientation == FoldingFeature.Orientation.HORIZONTAL
                    }
                    ?.let { FoldPosture.Tabletop(it.bounds.top, it.bounds.bottom) }
                    ?: FoldPosture.Flat
            }
            ?.distinctUntilChanged()
            ?.onEach { posture ->
                DebugLog.i(
                    "Pliant",
                    when (posture) {
                        is FoldPosture.Tabletop -> "Posé à moitié plié : charnière de ${posture.hingeTopPx} à ${posture.hingeBottomPx} px"
                        FoldPosture.Flat -> "À plat"
                    }
                )
            }
            ?.catch { DebugLog.w("Pliant", "Posture interrompue", it); emit(FoldPosture.Flat) }
            ?: flowOf(FoldPosture.Flat)
}

/**
 * Sortie de l'écran de démarrage (Android 12 et plus), demandée par l'auteur : l'icône
 * animée va au bout de son animation — l'application est souvent prête avant, et le
 * système la coupait net —, puis l'icône grossit un peu pendant que l'écran s'efface.
 * Dès qu'on écoute sa sortie, le système ne retire plus l'écran de lui-même :
 * `remove()` est garanti, même en cas d'erreur, et l'attente est plafonnée.
 * `iconAnimationStart` vient d'`Instant.now()` côté système : même horloge que
 * `System.currentTimeMillis()`. [host] porte l'attente (une vue attachée à la fenêtre).
 * `SplashScreenTest` verrouille.
 */
@androidx.annotation.RequiresApi(android.os.Build.VERSION_CODES.S)
internal fun leaveSplashScreen(splash: android.window.SplashScreenView, host: android.view.View) {
    val start = splash.iconAnimationStart
    val duration = splash.iconAnimationDuration
    val remaining = if (start != null && duration != null) {
        (start.toEpochMilli() + duration.toMillis() - System.currentTimeMillis()).coerceIn(0L, SPLASH_MAX_WAIT_MS)
    } else 0L
    DebugLog.i("Démarrage", "Écran de démarrage : sortie dans $remaining ms")
    val icon = splash.iconView
    val exit = android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
        this.duration = SPLASH_EXIT_MS
        interpolator = android.view.animation.AccelerateDecelerateInterpolator()
        addUpdateListener { anim ->
            val f = anim.animatedValue as Float
            runCatching {
                // Par View.setAlpha, jamais par animate(), qui la contourne : c'est là que
                // SplashScreenView transmet l'opacité à l'icône animée, une SurfaceView (une
                // surface ne suit pas d'elle-même l'opacité de ses parents)…
                splash.alpha = 1f - f
                // … mais en la multipliant à chaque appel (opacité de l'icône × la nouvelle,
                // lu dans le code d'Android 14) : l'icône s'effacerait bien avant le fond. On
                // lui redonne la bonne. Une icône ordinaire, elle, suit l'opacité de l'écran
                // sans qu'on y touche.
                if (icon is android.view.SurfaceView) icon.alpha = 1f - f
                icon?.scaleX = 1f + SPLASH_ICON_GROWTH * f
                icon?.scaleY = 1f + SPLASH_ICON_GROWTH * f
            }.onFailure {
                DebugLog.w("Démarrage", "Sortie animée de l'écran de démarrage interrompue", it)
                anim.cancel()
            }
        }
        // Appelé aussi après une annulation.
        addListener(object : android.animation.AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: android.animation.Animator) {
                splash.remove()
            }
        })
    }
    host.postDelayed({
        runCatching { exit.start() }.onFailure {
            DebugLog.w("Démarrage", "Sortie animée de l'écran de démarrage impossible", it)
            splash.remove()
        }
    }, remaining)
}

/** Attente maximale de la fin de l'animation de l'icône (1 000 ms, plus de la marge). */
private const val SPLASH_MAX_WAIT_MS = 1_200L

/** Durée de l'effacement de l'écran de démarrage. */
internal const val SPLASH_EXIT_MS = 280L

/** L'icône grossit de 15 % pendant que l'écran s'efface. */
internal const val SPLASH_ICON_GROWTH = 0.15f
