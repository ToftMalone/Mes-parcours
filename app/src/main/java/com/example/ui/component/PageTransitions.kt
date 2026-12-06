package com.example.ui.component

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.Stable
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.animation.core.Transition
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.example.util.DebugLog
import kotlinx.coroutines.CancellationException

// Transitions entre pages : retour prédictif, et carte de l'historique qui s'ouvre en
// fiche. Demandés par l'auteur (« que ça fasse vraiment quali »).

// ------------------------------------------------------------- Retour prédictif

/**
 * Transition d'une pile de pages, et geste de retour (retour prédictif, Android 14 et
 * plus), demandé par l'auteur. Deux manières de suivre le doigt, choisies au début de
 * chaque geste par [seekWithGesture] :
 *
 * - **la transition elle-même suit le doigt** (pages qui glissent : outils, réglages,
 *   fiche ouverte autrement que depuis sa carte) : lâchée, elle va à son terme depuis là
 *   où elle en était ; abandonnée, elle revient ;
 * - **la page rétrécit sous le doigt** ([PredictiveTransition.gesture], à appliquer avec
 *   [predictiveBackScale]), la page d'en dessous visible derrière ; lâchée, la transition
 *   se joue normalement depuis là ; abandonnée, la page reprend sa taille. C'est le cas
 *   de la fiche ouverte depuis sa carte : rembobiner une transition partagée (Compose
 *   1.7) faisait sauter la fiche vers sa carte deux ou trois images avant de revenir,
 *   mesuré image par image.
 *
 * Avant Android 14, aucun avancement n'arrive : le retour joue la transition d'un coup,
 * comme avant. Remplace le couple `BackHandler` + `AnimatedContent(targetState = …)` : on
 * passe la transition rendue à `Transition.AnimatedContent`, avec la même
 * `transitionSpec`. [onBack] fait ce que faisait le `BackHandler` ; le changement de
 * [target] qui s'ensuit finit la transition.
 *
 * **Plus aucun `BackHandler` ne doit être actif sous une page ainsi gérée** : le dernier
 * enregistré l'emporte, et il priverait le geste de son avancement.
 */
@Composable
fun <S> rememberPredictiveTransition(
    target: S,
    backEnabled: Boolean,
    backTo: S,
    onBack: () -> Unit,
    label: String,
    seekWithGesture: () -> Boolean = { true }
): PredictiveTransition<S> {
    val state = remember { SeekableTransitionState(target) }
    val gesture = remember { Animatable(0f) }
    var inGesture by remember { mutableStateOf(false) }
    var seeking by remember { mutableStateOf(true) }
    var progress by remember { mutableFloatStateOf(0f) }
    val currentOnBack by rememberUpdatedState(onBack)
    val currentSeek by rememberUpdatedState(seekWithGesture)
    PredictiveBackHandler(enabled = backEnabled) { events ->
        progress = 0f
        seeking = currentSeek()
        // Le journal notait la touche retour (MainActivity.onKeyUp) ; avec le retour
        // prédictif, Android 13 et plus ne la transmet plus : le geste est noté ici.
        DebugLog.i("Toucher", "Retour ($label) : geste commencé")
        try {
            events.collect { event ->
                progress = event.progress
                inGesture = true
            }
            DebugLog.i("Toucher", "Retour ($label) : validé à ${(progress * 100).toInt()} %")
            inGesture = false
            currentOnBack()
        } catch (abandoned: CancellationException) {
            // Geste abandonné : la page revient en place (effet ci-dessous).
            DebugLog.i("Toucher", "Retour ($label) : abandonné à ${(progress * 100).toInt()} %")
            inGesture = false
        }
    }
    LaunchedEffect(target, inGesture, progress) {
        when {
            inGesture && seeking -> state.seekTo(progress, backTo)
            inGesture -> {
                // La page d'en dessous est composée (transition posée à son début) pour
                // se voir derrière celle qui rétrécit.
                if (state.targetState != backTo) state.seekTo(0f, backTo)
                gesture.snapTo(progress)
            }
            state.currentState != target -> {
                // Une page qu'on ouvre n'hérite pas du rétrécissement d'un geste précédent
                // (fiche rouverte pendant que la précédente rentrait dans sa carte).
                if (target != backTo) gesture.snapTo(0f)
                state.animateTo(target)
                gesture.snapTo(0f)
            }
            state.targetState != target -> {
                if (seeking) {
                    // La transition revient à son début depuis là où le doigt l'a laissée,
                    // puis se pose. `animateTo(target)` la jouerait jusqu'au bout avant de
                    // repartir dans l'autre sens. Même méthode que la navigation de Compose.
                    val from = state.fraction
                    val duration = (from * CANCEL_MILLIS).coerceAtLeast(1f)
                    val start = withFrameNanos { it }
                    while (true) {
                        val elapsed = (withFrameNanos { it } - start) / 1_000_000f
                        val t = (elapsed / duration).coerceAtMost(1f)
                        state.seekTo(from * (1f - FastOutSlowInEasing.transform(t)))
                        if (t >= 1f) break
                    }
                }
                state.snapTo(target)
                gesture.animateTo(0f, tween(CANCEL_MILLIS.toInt()))
            }
            gesture.value > 0f -> gesture.animateTo(0f, tween(CANCEL_MILLIS.toInt()))
        }
    }
    val transition = rememberTransition(state, label = label)
    return remember(transition) { PredictiveTransition(transition, gesture) }
}

/** Ce que rend [rememberPredictiveTransition] : la transition, et le geste qui ne la pilote pas. */
@Stable
class PredictiveTransition<S> internal constructor(
    val transition: Transition<S>,
    private val gestureState: Animatable<Float, *>
) {
    /**
     * Avancement (0 à 1) d'un geste de retour qui ne pilote pas la transition : la page
     * doit rétrécir d'autant ([predictiveBackScale]). À lire au dessin.
     */
    val gesture: Float get() = gestureState.value
}

/**
 * Page qui rétrécit sous le doigt pendant un geste de retour, coins arrondis (Material 3,
 * « predictive back ») : 90 % de sa taille au bout du geste. Rien n'est remis en page.
 */
fun Modifier.predictiveBackScale(progress: () -> Float): Modifier = graphicsLayer {
    val p = progress()
    if (p > 0f) {
        val scale = 1f - 0.1f * p
        scaleX = scale
        scaleY = scale
        shape = RoundedCornerShape((32 * p).dp)
        clip = true
    }
}

/** Durée du retour en place d'une page dont le geste de retour est abandonné à fond. */
private const val CANCEL_MILLIS = 300f

// ------------------------------------------------- Carte qui s'ouvre en fiche

/**
 * Ce qu'il faut à une carte de l'historique et à sa fiche pour se transformer l'une en
 * l'autre, fourni par `MainScreen` : la mise en scène partagée, la portée de la
 * transition entre les onglets et la fiche, et le parcours concerné. Rien de tout cela
 * hors de `MainScreen` (captures, tests) : cartes et fiches s'y affichent comme avant.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
val LocalSharedTransitionScope = compositionLocalOf<SharedTransitionScope?> { null }
val LocalDetailVisibilityScope = compositionLocalOf<AnimatedVisibilityScope?> { null }

/**
 * Parcours dont la carte s'ouvre en fiche, ou se referme dessus : celui qu'on a ouvert
 * depuis sa carte, tant que l'historique est l'onglet dessous et que le parcours existe.
 * Null sinon — la fiche glisse alors comme avant (ouverte depuis un outil, la fin d'un
 * enregistrement, un import, ou refermée vers un autre onglet).
 */
val LocalContainerTrack = compositionLocalOf<Long?> { null }

/**
 * L'historique joue-t-il l'entrée en cascade de ses cartes ? Pas au retour d'une fiche :
 * revenir doit retrouver la liste telle qu'on l'a laissée, et la carte qui accueille la
 * fiche doit déjà être en place.
 */
val LocalHistoryEntrance = compositionLocalOf { true }

/** Durée de la transformation d'une carte en fiche (et retour). */
private const val CONTAINER_MILLIS = 380

/**
 * Transformation de conteneur entre la carte d'un parcours ([isCard]) et sa fiche : la
 * carte s'agrandit jusqu'à devenir la fiche, puis s'y referme au retour.
 *
 * L'une et l'autre sont mises à l'échelle de la boîte qui grandit, en largeur, collées en
 * haut (`ScaleToBounds`), jamais remises en page à chaque image : la fiche porte une carte
 * osmdroid, coûteuse à remesurer ; et une carte de l'historique étirée à la taille de
 * l'écran voilait toute la fiche de son fond, son texte flottant au milieu. La carte
 * passe au-dessus de la fiche et s'efface seule, la fiche restant opaque : un fondu
 * croisé laisserait voir la liste à travers, à mi-course.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.trackContainer(trackId: Long, isCard: Boolean): Modifier {
    val shared = LocalSharedTransitionScope.current ?: return this
    val scope = LocalDetailVisibilityScope.current ?: return this
    if (LocalContainerTrack.current != trackId) return this
    return with(shared) {
        this@trackContainer.sharedBounds(
            sharedContentState = rememberSharedContentState(key = "parcours-$trackId"),
            animatedVisibilityScope = scope,
            enter = if (isCard) fadeIn(tween(200, delayMillis = CONTAINER_MILLIS - 200)) else EnterTransition.None,
            exit = if (isCard) fadeOut(tween(150)) else ExitTransition.None,
            boundsTransform = BoundsTransform { _, _ -> tween(CONTAINER_MILLIS, easing = FastOutSlowInEasing) },
            resizeMode = SharedTransitionScope.ResizeMode.ScaleToBounds(ContentScale.FillWidth, Alignment.TopCenter),
            zIndexInOverlay = if (isCard) 1f else 0f,
            clipInOverlayDuringTransition = OverlayClip(RoundedCornerShape(28.dp))
        )
    }
}
