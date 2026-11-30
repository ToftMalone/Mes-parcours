package com.example

import android.os.Bundle
import android.preference.PreferenceManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import com.example.ui.component.logTouches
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

        enableEdgeToEdge()
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent {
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
