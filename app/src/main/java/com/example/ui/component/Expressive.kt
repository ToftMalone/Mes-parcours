package com.example.ui.component

import com.example.R
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Offset
import androidx.compose.material3.ripple
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Constraints
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.sin

// Briques d'interface partagées par les écrans de la refonte : formes « cookie » et
// « soleil » de Material 3 Expressive, dialogues, feuilles, interrupteur à coche,
// tuile de parcours, et messages en bas d'écran.
//
// Tout ce qui se répète d'un écran à l'autre dans la maquette vit ici, pour qu'un
// réglage de forme ou de couleur ne se fasse qu'une fois.

// ------------------------------------------------------------------------ Formes

// Contours relevés tels quels dans la maquette (clip-path SVG, coordonnées 0 à 100).
// Material 3 Expressive les fournit dans androidx.graphics.shapes, absente de la
// version de Compose du projet : les recopier point par point est plus sûr que d'en
// approcher la silhouette par une formule.

private val COOKIE_OUTLINE = floatArrayOf(
    98.5f, 50f, 97.8f, 53.1f, 95.9f, 56f, 93.2f, 58.6f, 90.3f, 60.8f, 88f, 62.9f, 86.5f, 65.1f, 86f, 67.7f,
    86.2f, 70.9f, 86.6f, 74.4f, 86.7f, 78.2f, 86f, 81.6f, 84.3f, 84.3f, 81.6f, 86f, 78.2f, 86.7f, 74.4f, 86.6f,
    70.9f, 86.2f, 67.7f, 86f, 65.1f, 86.5f, 62.9f, 88f, 60.8f, 90.3f, 58.6f, 93.2f, 56f, 95.9f, 53.1f, 97.8f,
    50f, 98.5f, 46.9f, 97.8f, 44f, 95.9f, 41.4f, 93.2f, 39.2f, 90.3f, 37.1f, 88f, 34.9f, 86.5f, 32.3f, 86f,
    29.1f, 86.2f, 25.6f, 86.6f, 21.8f, 86.7f, 18.4f, 86f, 15.7f, 84.3f, 14f, 81.6f, 13.3f, 78.2f, 13.4f, 74.4f,
    13.8f, 70.9f, 14f, 67.7f, 13.5f, 65.1f, 12f, 62.9f, 9.7f, 60.8f, 6.8f, 58.6f, 4.1f, 56f, 2.2f, 53.1f,
    1.5f, 50f, 2.2f, 46.9f, 4.1f, 44f, 6.8f, 41.4f, 9.7f, 39.2f, 12f, 37.1f, 13.5f, 34.9f, 14f, 32.3f,
    13.8f, 29.1f, 13.4f, 25.6f, 13.3f, 21.8f, 14f, 18.4f, 15.7f, 15.7f, 18.4f, 14f, 21.8f, 13.3f, 25.6f, 13.4f,
    29.1f, 13.8f, 32.3f, 14f, 34.9f, 13.5f, 37.1f, 12f, 39.2f, 9.7f, 41.4f, 6.8f, 44f, 4.1f, 46.9f, 2.2f,
    50f, 1.5f, 53.1f, 2.2f, 56f, 4.1f, 58.6f, 6.8f, 60.8f, 9.7f, 62.9f, 12f, 65.1f, 13.5f, 67.7f, 14f,
    70.9f, 13.8f, 74.4f, 13.4f, 78.2f, 13.3f, 81.6f, 14f, 84.3f, 15.7f, 86f, 18.4f, 86.7f, 21.8f, 86.6f, 25.6f,
    86.2f, 29.1f, 86f, 32.3f, 86.5f, 34.9f, 88f, 37.1f, 90.3f, 39.2f, 93.2f, 41.4f, 95.9f, 44f, 97.8f, 46.9f
)

private val SUN_OUTLINE = floatArrayOf(
    98f, 50f, 97f, 53.1f, 94.6f, 55.9f, 92.1f, 58.4f, 90.6f, 60.9f, 90.6f, 63.8f, 91.6f, 67.2f, 92.3f, 70.8f,
    91.6f, 74f, 89.2f, 76.2f, 85.7f, 77.4f, 82.2f, 78.3f, 79.7f, 79.7f, 78.3f, 82.2f, 77.4f, 85.7f, 76.2f, 89.2f,
    74f, 91.6f, 70.8f, 92.3f, 67.2f, 91.6f, 63.8f, 90.6f, 60.9f, 90.6f, 58.4f, 92.1f, 55.9f, 94.6f, 53.1f, 97f,
    50f, 98f, 46.9f, 97f, 44.1f, 94.6f, 41.6f, 92.1f, 39.1f, 90.6f, 36.2f, 90.6f, 32.8f, 91.6f, 29.2f, 92.3f,
    26f, 91.6f, 23.8f, 89.2f, 22.6f, 85.7f, 21.7f, 82.2f, 20.3f, 79.7f, 17.8f, 78.3f, 14.3f, 77.4f, 10.8f, 76.2f,
    8.4f, 74f, 7.7f, 70.8f, 8.4f, 67.2f, 9.4f, 63.8f, 9.4f, 60.9f, 7.9f, 58.4f, 5.4f, 55.9f, 3f, 53.1f,
    2f, 50f, 3f, 46.9f, 5.4f, 44.1f, 7.9f, 41.6f, 9.4f, 39.1f, 9.4f, 36.2f, 8.4f, 32.8f, 7.7f, 29.2f,
    8.4f, 26f, 10.8f, 23.8f, 14.3f, 22.6f, 17.8f, 21.7f, 20.3f, 20.3f, 21.7f, 17.8f, 22.6f, 14.3f, 23.8f, 10.8f,
    26f, 8.4f, 29.2f, 7.7f, 32.8f, 8.4f, 36.2f, 9.4f, 39.1f, 9.4f, 41.6f, 7.9f, 44.1f, 5.4f, 46.9f, 3f,
    50f, 2f, 53.1f, 3f, 55.9f, 5.4f, 58.4f, 7.9f, 60.9f, 9.4f, 63.8f, 9.4f, 67.2f, 8.4f, 70.8f, 7.7f,
    74f, 8.4f, 76.2f, 10.8f, 77.4f, 14.3f, 78.3f, 17.8f, 79.7f, 20.3f, 82.2f, 21.7f, 85.7f, 22.6f, 89.2f, 23.8f,
    91.6f, 26f, 92.3f, 29.2f, 91.6f, 32.8f, 90.6f, 36.2f, 90.6f, 39.1f, 92.1f, 41.6f, 94.6f, 44.1f, 97f, 46.9f
)

/** Polygone dont les sommets sont donnés en pourcentage de la boîte (0 à 100). */
private class OutlineShape(private val points: FloatArray) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val sx = size.width / 100f
        val sy = size.height / 100f
        val path = Path().apply {
            moveTo(points[0] * sx, points[1] * sy)
            var i = 2
            while (i < points.size) {
                lineTo(points[i] * sx, points[i + 1] * sy)
                i += 2
            }
            close()
        }
        return Outline.Generic(path)
    }
}

/** « Cookie » à huit lobes : icônes héros, états vides, chargement. */
val CookieShape: Shape = OutlineShape(COOKIE_OUTLINE)

/** « Soleil » à douze rayons : succès, mise à jour. */
val SunShape: Shape = OutlineShape(SUN_OUTLINE)

/**
 * Icône posée sur une forme pleine : le motif « héros » de la maquette, en tête des
 * dialogues, des feuilles et des états vides.
 */
@Composable
fun ShapeBadge(
    icon: ImageVector,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
    shape: Shape = CookieShape,
    size: Dp = 64.dp,
    iconSize: Dp = 30.dp
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(containerColor)
    ) {
        Icon(icon, contentDescription = null, tint = contentColor, modifier = Modifier.size(iconSize))
    }
}

/**
 * Motif décoratif d'une carte : une grande forme pâle, à moitié sortie par un coin (carte
 * de la version installée dans « Nouveautés », dédicace d'« À propos »). Il tourne
 * lentement sur lui-même et respire, à la demande de l'auteur (« j'aimerais qu'ils
 * soient animés, et ce dans toute l'app ») : tout motif de ce genre passe par ici.
 *
 * Les valeurs animées ne sont lues que dans `graphicsLayer`, au dessin : rien n'est
 * recomposé ni remis en page à chaque image, seule la couche bouge. Elle ne rogne rien
 * (`clip` faux par défaut) : c'est la carte qui rogne, comme avant. La transparence est
 * portée par [color] et non par un `alpha` de couche, qui ferait composer le motif dans
 * un tampon hors écran à chaque image.
 *
 * C'est une horloge d'animation permanente, mais seulement tant que le motif est à
 * l'écran : Compose la suspend quand l'application passe en arrière-plan, et ces pages
 * s'ouvrent peu. Animations coupées dans les réglages d'Android : le motif reste
 * immobile. À l'instant zéro, angle nul et taille exacte : immobile (captures comprises),
 * il est celui de la maquette.
 *
 * Deux motifs d'une même carte prennent des sens et des durées différents ([clockwise],
 * [turnMillis], [breathMillis]), pour ne pas bouger d'un même bloc. [breath] est
 * l'amplitude du souffle : ±7 % pour un motif, moins pour un badge plein, dont le bord
 * se voit en entier. Avec [sway], la forme se balance de ± ce nombre de degrés, sur
 * [turnMillis], au lieu de tourner : un carré arrondi qui tourne semble grossir à chaque
 * quart de tour, ses coins débordant de 8 %. Le souffle ne doit
 * pas tomber sur un multiple du passage d'un lobe (un huitième de tour pour le cookie,
 * un douzième pour le soleil) : le mouvement se répéterait à l'identique, mécanique.
 */
@Composable
fun AnimatedMotif(
    shape: Shape,
    color: Color,
    modifier: Modifier = Modifier,
    clockwise: Boolean = true,
    turnMillis: Int = 24_000,
    breathMillis: Int = 6_700,
    breath: Float = 0.07f,
    sway: Float? = null
) {
    val transition = androidx.compose.animation.core.rememberInfiniteTransition(label = "motif")
    val turn = transition.animateFloat(
        initialValue = 0f,
        targetValue = if (clockwise) 360f else -360f,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(
            tween(turnMillis, easing = androidx.compose.animation.core.LinearEasing)
        ),
        label = "motif_tour"
    )
    // Phase du souffle, de 0 à 1 ; la taille en suit le sinus, donc part de la taille
    // exacte et ralentit d'elle-même aux extrêmes, sans à-coup au bouclage.
    val phase = transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(
            tween(breathMillis, easing = androidx.compose.animation.core.LinearEasing)
        ),
        label = "motif_souffle"
    )
    Box(
        modifier = modifier
            .graphicsLayer {
                rotationZ = if (sway == null) turn.value else sway * sin(2f * PI.toFloat() * turn.value / 360f)
                val scale = 1f + breath * sin(2f * PI.toFloat() * phase.value)
                scaleX = scale
                scaleY = scale
            }
            .background(color, shape)
    )
}


/**
 * [AnimatedMotif] posé dans une boîte sans compter dans sa taille : la boîte garde celle
 * de son contenu, même plus petit que le motif (la carte « Distance » d'une fiche est
 * moins haute que son soleil). Placé comme par `align` puis `offset` : [alignment] le
 * pose contre un coin, [offset] l'en fait sortir. Au centre et sans décalage, c'est un
 * halo derrière ce qui suit dans la boîte (états vides, attente des outils).
 *
 * Ce qui dépasse n'est rogné que si la boîte rogne : une carte (`clip`) coupe son motif
 * à ses coins arrondis, un halo déborde librement.
 */
@Composable
fun BoxScope.BackgroundMotif(
    shape: Shape,
    color: Color,
    size: Dp,
    alignment: Alignment = Alignment.Center,
    offset: DpOffset = DpOffset.Zero,
    clockwise: Boolean = true,
    turnMillis: Int = 24_000,
    breathMillis: Int = 6_700
) {
    Box(
        modifier = Modifier
            .matchParentSize()
            // Mesuré sans borne, le motif garde sa taille, et la boîte celle du parent.
            .wrapContentSize(alignment, unbounded = true)
    ) {
        AnimatedMotif(
            shape = shape,
            color = color,
            modifier = Modifier.offset(offset.x, offset.y).size(size),
            clockwise = clockwise,
            turnMillis = turnMillis,
            breathMillis = breathMillis
        )
    }
}

/** D'où vient un parcours, en un mot : « Fusionné », « Importé » ou « Enregistré ». */
@Composable
fun trackKindLabel(track: com.example.data.model.Track): String = stringResource(
    when {
        track.isMerged -> R.string.track_kind_merged
        track.isImported -> R.string.track_kind_imported
        else -> R.string.track_kind_recorded
    }
)

/**
 * Tuile colorée d'un parcours : l'icône d'itinéraire, en blanc sur la couleur du
 * tracé. Elle remplace la pastille ronde de l'ancien historique.
 */
@Composable
fun TrackTile(
    color: Color,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    corner: Dp = 14.dp,
    iconSize: Dp = 22.dp
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(corner))
            .background(color)
    ) {
        Icon(Icons.Rounded.Route, contentDescription = null, tint = Color.White, modifier = Modifier.size(iconSize))
    }
}

// ---------------------------------------------------------------- Interrupteur

/** Interrupteur de la maquette : une coche dans la poignée quand il est activé. */
@Composable
fun MpSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        enabled = enabled,
        modifier = modifier,
        thumbContent = if (checked) {
            {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    modifier = Modifier.size(SwitchDefaults.IconSize)
                )
            }
        } else null,
        colors = SwitchDefaults.colors(checkedIconColor = MaterialTheme.colorScheme.primary)
    )
}

// ---------------------------------------------------------------------- Appui

/**
 * Profondeur de l'enfoncement à l'appui, selon la taille de ce qu'on touche : un petit
 * bouton rond s'enfonce franchement, une carte pleine largeur à peine (5 % de 360 dp,
 * c'est déjà 18 dp), une ligne de liste encore moins.
 */
enum class PressDepth(val scale: Float) { Icon(0.88f), Button(0.94f), Card(0.97f), Row(0.985f) }

/**
 * Enfoncement à l'appui (Material 3 Expressive), demandé par l'auteur : l'élément
 * rétrécit tant qu'on appuie, puis revient avec un petit rebond. À poser **en tête** de
 * la chaîne, avant `clip` et `background` : une couche placée après eux ne rétrécirait
 * que le contenu, pas le fond. Le même [interactionSource] va au `clickable` (ou au
 * `Surface`, au `Button`), sans quoi rien ne bouge.
 *
 * Un appui bref va quand même au bout de l'enfoncement avant de revenir : un simple
 * toucher, relâché avant que le ressort n'ait bougé, ne se verrait pas. Mise à
 * l'échelle par une couche (`placeWithLayer`), qui ne rogne rien : les ombres restent
 * entières, et rien n'est remis en page.
 */
fun Modifier.pressScale(interactionSource: InteractionSource, depth: PressDepth = PressDepth.Button): Modifier =
    this then PressScaleElement(interactionSource, depth.scale)

private data class PressScaleElement(
    val source: InteractionSource,
    val pressed: Float
) : ModifierNodeElement<PressScaleNode>() {
    override fun create() = PressScaleNode(source, pressed)
    override fun update(node: PressScaleNode) = node.update(source, pressed)
    override fun InspectorInfo.inspectableProperties() {
        name = "pressScale"
    }
}

private class PressScaleNode(
    private var source: InteractionSource,
    private var pressed: Float
) : Modifier.Node(), LayoutModifierNode {
    private val scale = Animatable(1f)
    private var collecting: Job? = null
    private var pressing: Job? = null
    private var releasing: Job? = null

    override fun onAttach() = collect()

    fun update(newSource: InteractionSource, newPressed: Float) {
        pressed = newPressed
        if (newSource != source) {
            source = newSource
            if (isAttached) collect()
        }
    }

    private fun collect() {
        collecting?.cancel()
        collecting = coroutineScope.launch {
            source.interactions.collect { interaction ->
                when (interaction) {
                    is PressInteraction.Press -> {
                        releasing?.cancel()
                        pressing = launch { scale.animateTo(pressed, PRESS_SPRING) }
                    }
                    is PressInteraction.Release, is PressInteraction.Cancel -> {
                        val going = pressing
                        releasing = launch {
                            going?.join()
                            scale.animateTo(1f, RELEASE_SPRING)
                        }
                    }
                }
            }
        }
    }

    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val placeable = measurable.measure(constraints)
        return layout(placeable.width, placeable.height) {
            placeable.placeWithLayer(0, 0) {
                val s = scale.value
                scaleX = s
                scaleY = s
            }
        }
    }
}

/**
 * `clickable` qui signale ses appuis à [press], pour [pressScale] posé en tête de la même
 * chaîne. Même ondulation que le `clickable` ordinaire : celle de Material 3, que
 * `MaterialTheme` fournit aussi par défaut.
 */
fun Modifier.pressClickable(press: MutableInteractionSource, enabled: Boolean = true, onClick: () -> Unit): Modifier =
    clickable(interactionSource = press, indication = ripple(), enabled = enabled, onClick = onClick)

/** Descente franche, sans rebond ; remontée avec un léger dépassement. */
private val PRESS_SPRING = spring<Float>(dampingRatio = 1f, stiffness = 1400f)
private val RELEASE_SPRING = spring<Float>(dampingRatio = 0.45f, stiffness = 500f)

// -------------------------------------------------------- Chiffres qui défilent

/** Durée du tour d'un rouleau, et écart entre deux rouleaux voisins. */
private const val ROLL_MILLIS = 800
private const val ROLL_STAGGER_MILLIS = 70

/**
 * Texte dont les chiffres défilent comme un compteur à rouleaux à leur première
 * apparition, demandé par l'auteur pour la fiche d'un parcours : chaque chiffre part de
 * 0, fait un tour complet et s'arrête sur sa valeur, de gauche à droite ; virgule et
 * unité restent fixes. Ensuite, le texte change sans défiler (parcours en cours
 * d'enregistrement, renommage).
 *
 * Les rouleaux sont **dessinés par-dessus le texte réel**, dont seuls les chiffres sont
 * transparents pendant le défilement : la mise en page ne change pas, et l'aspect final
 * est exactement celui d'un `Text` ordinaire. Chaque rouleau est posé sur la boîte de
 * son chiffre, que le style rend tabulaire (`tnum`), et rogné à la hauteur de la ligne.
 * Les valeurs animées ne sont lues qu'au dessin.
 */
@Composable
fun RollingNumberText(
    text: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    delayMillis: Int = 0,
    maxLines: Int = 1,
    overflow: TextOverflow = TextOverflow.Clip
) {
    val digits = remember(text) { text.indices.filter { text[it].isDigit() } }
    // La durée totale se fixe sur le texte de la première composition.
    val total = remember { ROLL_MILLIS + ROLL_STAGGER_MILLIS * (digits.size - 1).coerceAtLeast(0) }
    val progress = remember { Animatable(0f) }
    var done by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(delayMillis.toLong())
        progress.animateTo(1f, tween(total, easing = androidx.compose.animation.core.LinearEasing))
        done = true
    }
    val measurer = rememberTextMeasurer()
    val digitLayouts = remember(style, color) { (0..9).map { measurer.measure(it.toString(), style.copy(color = color)) } }
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val shown = if (done) AnnotatedString(text) else buildAnnotatedString {
        append(text)
        digits.forEach { addStyle(SpanStyle(color = Color.Transparent), it, it + 1) }
    }
    Text(
        shown,
        style = style,
        color = color,
        maxLines = maxLines,
        overflow = overflow,
        onTextLayout = { layout = it },
        modifier = modifier.drawWithContent {
            drawContent()
            if (done) return@drawWithContent
            val l = layout ?: return@drawWithContent
            val elapsed = progress.value * total
            digits.forEachIndexed { i, offset ->
                if (offset >= l.layoutInput.text.length) return@forEachIndexed
                val box = l.getBoundingBox(offset)
                val digit = text[offset] - '0'
                val p = ((elapsed - i * ROLL_STAGGER_MILLIS) / ROLL_MILLIS).coerceIn(0f, 1f)
                // Un tour complet (10 crans) plus la valeur : même un 0 défile.
                val position = androidx.compose.animation.core.FastOutSlowInEasing.transform(p) * (10 + digit)
                val below = position.toInt()
                val frac = position - below
                clipRect(box.left - box.width, box.top, box.right + box.width, box.bottom) {
                    drawRollDigit(digitLayouts[below % 10], box, -frac * box.height)
                    if (frac > 0f) drawRollDigit(digitLayouts[(below + 1) % 10], box, (1f - frac) * box.height)
                }
            }
        }
    )
}

private fun DrawScope.drawRollDigit(digit: TextLayoutResult, box: Rect, dy: Float) {
    drawText(digit, topLeft = Offset(box.left + (box.width - digit.size.width) / 2f, box.top + dy))
}

// -------------------------------------------------------------------- Boutons

/** Bouton plein en pilule, 48 dp : l'action principale d'un dialogue ou d'une feuille. */
@Composable
fun MpFilledButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    containerColor: Color = MaterialTheme.colorScheme.primary,
    contentColor: Color = MaterialTheme.colorScheme.onPrimary,
    height: Dp = 48.dp
) {
    val press = remember { MutableInteractionSource() }
    Button(
        onClick = onClick,
        enabled = enabled,
        colors = ButtonDefaults.buttonColors(containerColor = containerColor, contentColor = contentColor),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 22.dp),
        interactionSource = press,
        modifier = modifier.pressScale(press).height(height)
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp))
            Spacer(modifier = Modifier.width(8.dp))
        }
        Text(text, style = MaterialTheme.typography.labelLarge.copy(fontSize = 15.sp))
    }
}

/** Bouton texte de la maquette : l'action secondaire, en couleur primaire. */
@Composable
fun MpTextButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val press = remember { MutableInteractionSource() }
    TextButton(onClick = onClick, interactionSource = press, modifier = modifier.pressScale(press).height(48.dp)) {
        Text(
            text,
            style = MaterialTheme.typography.labelLarge.copy(fontSize = 15.sp),
            color = MaterialTheme.colorScheme.primary
        )
    }
}

// ------------------------------------------------------------------- Dialogues

/**
 * Dialogue de la maquette : icône « héros » centrée, titre en Bricolage, texte, et
 * deux boutons alignés à droite. Coins de 32 dp sur `surfaceContainerHigh`.
 *
 * Un `AlertDialog` de Material, habillé : il garde tout ce qu'un dialogue doit faire
 * (retour arrière, voile, accessibilité) sans rien réécrire.
 */
@Composable
fun MpDialog(
    onDismissRequest: () -> Unit,
    title: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
    body: String? = null,
    icon: (@Composable () -> Unit)? = null,
    dismissLabel: String? = null,
    onDismiss: () -> Unit = onDismissRequest,
    confirmContainerColor: Color = MaterialTheme.colorScheme.primary,
    confirmContentColor: Color = MaterialTheme.colorScheme.onPrimary,
    confirmTestTag: String? = null,
    confirmEnabled: Boolean = true,
    content: (@Composable ColumnScope.() -> Unit)? = null
) {
    androidx.compose.runtime.DisposableEffect(title) {
        com.example.util.DebugLog.i("Écran", "Dialogue ouvert : « $title »")
        onDispose { com.example.util.DebugLog.i("Écran", "Dialogue fermé : « $title »") }
    }
    AlertDialog(
        onDismissRequest = {
            com.example.util.DebugLog.i("Écran", "Dialogue « $title » refermé sans choix (retour ou voile)")
            onDismissRequest()
        },
        shape = RoundedCornerShape(32.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        // Un dialogue est une fenêtre à part : ses touchers ne passent pas par l'écran.
        modifier = modifier.logTouches("dialogue « $title »"),
        icon = icon,
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge.copy(lineHeight = 28.sp),
                textAlign = if (icon != null) TextAlign.Center else TextAlign.Start,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.fillMaxWidth()
            )
        },
        text = if (body != null || content != null) {
            {
                Column {
                    if (body != null) {
                        Text(
                            text = body,
                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 21.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    content?.invoke(this)
                }
            }
        } else null,
        confirmButton = {
            MpFilledButton(
                text = confirmLabel,
                onClick = onConfirm,
                enabled = confirmEnabled,
                containerColor = confirmContainerColor,
                contentColor = confirmContentColor,
                modifier = if (confirmTestTag != null) Modifier.testTag(confirmTestTag) else Modifier
            )
        },
        dismissButton = dismissLabel?.let { label -> { MpTextButton(label, onDismiss) } }
    )
}

// -------------------------------------------------------------------- Feuilles

/**
 * Feuille montante de la maquette : coins de 32 dp en haut, `surfaceContainerLow`,
 * poignée de 32 × 4 dp. Le contenu est déjà dans ses marges.
 *
 * **Le contenu défile** quand il dépasse la fenêtre : en écran partagé ou en paysage
 * (environ 410 dp de haut), le bas d'« Apparence du tracé » était coupé, épaisseur et
 * « Appliquer » hors d'atteinte. Une feuille qui fait déjà défiler sa propre liste en
 * gardant un bouton en bas passe [scrollable] à faux : deux défilements imbriqués sans
 * borne de hauteur font planter Compose. Une liste bornée (`heightIn(max = …)`) peut, elle,
 * rester dans une feuille qui défile.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MpSheet(
    onDismissRequest: () -> Unit,
    scrollable: Boolean = true,
    content: @Composable ColumnScope.() -> Unit
) {
    androidx.compose.runtime.DisposableEffect(Unit) {
        com.example.util.DebugLog.i("Écran", "Feuille ouverte")
        onDispose { com.example.util.DebugLog.i("Écran", "Feuille fermée") }
    }
    ModalBottomSheet(
        onDismissRequest = {
            com.example.util.DebugLog.i("Écran", "Feuille refermée (glissée, retour ou voile)")
            onDismissRequest()
        },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 12.dp, bottom = 18.dp)
                    .size(width = 32.dp, height = 4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(MaterialTheme.colorScheme.outline)
            )
        }
    ) {
        Column(
            modifier = Modifier
                // Fenêtre à part, comme les dialogues : ses touchers ont leur propre relevé.
                .logTouches("feuille")
                .fillMaxWidth()
                .then(if (scrollable) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                .padding(start = 20.dp, end = 20.dp, bottom = 32.dp)
                .navigationBarsPadding(),
            content = content
        )
    }
}

/** Titre de feuille (« Couleur du tracé ») et sa ligne d'explication. */
@Composable
fun SheetHeader(title: String, subtitle: String? = null) {
    Text(title, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
    if (subtitle != null) {
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            subtitle,
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

// -------------------------------------------------------------------- Messages

/** Un message bref en bas d'écran, avec une action facultative. */
data class AppMessage(
    val text: String,
    val icon: ImageVector,
    val isError: Boolean = false,
    val actionLabel: String? = null,
    val onAction: (() -> Unit)? = null,
    // Deux messages identiques à la suite doivent tout de même se remontrer.
    val id: Long = System.nanoTime()
)

/**
 * Messages brefs de la maquette, à la place des `Toast` d'Android : ils prennent les
 * couleurs de l'application, portent une icône, et peuvent offrir une action
 * (« Réessayer »). Un seul à la fois ; le suivant remplace le précédent.
 */
@Stable
class AppMessenger {
    var current by mutableStateOf<AppMessage?>(null)
        private set

    fun show(
        text: String,
        icon: ImageVector,
        isError: Boolean = false,
        actionLabel: String? = null,
        onAction: (() -> Unit)? = null
    ) {
        // Ce que l'utilisateur a lu à l'écran : sans cela, le journal disait qu'une action
        // avait échoué ou réussi, jamais ce qui lui avait été annoncé.
        if (isError) com.example.util.DebugLog.w("Message", "Erreur affichée : $text")
        else com.example.util.DebugLog.i("Message", "Message affiché : $text")
        current = AppMessage(text, icon, isError, actionLabel, onAction)
    }

    fun dismiss(message: AppMessage) {
        if (current?.id == message.id) current = null
    }
}

val LocalAppMessenger = staticCompositionLocalOf { AppMessenger() }

/**
 * Affiche le message courant de [messenger], [bottomPadding] au-dessus du bas de
 * l'écran (la barre de navigation, qu'il ne doit pas recouvrir).
 *
 * **Il glisse, il ne se fond pas.** Le bandeau porte une ombre, et une opacité
 * intermédiaire la trancherait net (voir « L'ombre tranchée » dans CLAUDE.md) ; il
 * entre donc par translation depuis sous le bord de l'écran, où il n'est pas visible,
 * et en ressort de même.
 */
@Composable
fun AppMessageHost(
    messenger: AppMessenger,
    bottomPadding: Dp,
    modifier: Modifier = Modifier
) {
    val message = messenger.current
    // Le message affiché survit à sa disparition le temps de l'animation de sortie.
    var shown by remember { mutableStateOf<AppMessage?>(null) }
    val slide = remember { Animatable(1f) }

    LaunchedEffect(message?.id) {
        if (message != null) {
            if (shown != null && shown?.id != message.id) {
                slide.animateTo(1f, tween(150))
            }
            shown = message
            slide.animateTo(0f, spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow))
            delay(if (message.actionLabel != null) 5_000 else 3_200)
            messenger.dismiss(message)
        } else if (shown != null) {
            slide.animateTo(1f, tween(200))
            shown = null
        }
    }

    val current = shown ?: return
    val container = if (current.isError) MaterialTheme.colorScheme.errorContainer
    else MaterialTheme.colorScheme.inverseSurface
    val content = if (current.isError) MaterialTheme.colorScheme.onErrorContainer
    else MaterialTheme.colorScheme.inverseOnSurface
    val action = if (current.isError) MaterialTheme.colorScheme.error
    else MaterialTheme.colorScheme.inversePrimary

    Box(
        contentAlignment = Alignment.BottomCenter,
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(start = 16.dp, end = 16.dp, bottom = bottomPadding)
            .graphicsLayer {
                // Assez bas pour sortir entièrement de l'écran, ombre comprise.
                translationY = slide.value * (size.height + bottomPadding.toPx() + 48.dp.toPx())
            }
    ) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = container,
            contentColor = content,
            shadowElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("app_message")
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .heightIn(min = 52.dp)
                    .padding(start = 18.dp, end = 8.dp, top = 10.dp, bottom = 10.dp)
            ) {
                Icon(current.icon, contentDescription = null, modifier = Modifier.size(22.dp))
                Text(
                    current.text,
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 19.sp),
                    modifier = Modifier.weight(1f)
                )
                if (current.actionLabel != null && current.onAction != null) {
                    TextButton(onClick = {
                        current.onAction.invoke()
                        messenger.dismiss(current)
                    }) {
                        Text(current.actionLabel, style = MaterialTheme.typography.labelLarge, color = action)
                    }
                }
            }
        }
    }
}

// ------------------------------------------------------------------ Apparitions

/**
 * Transition d'une page qu'on empile (outil ouvert, page de réglages) : elle entre par
 * la droite et repart par la droite, la page d'en dessous recule d'un cinquième.
 * Celle de la fiche d'un parcours (`MainScreen`), sans fondu pour la même raison :
 * deux pages opaques qui glissent l'une sur l'autre ne laissent rien voir entre elles.
 * Chaque page doit donc avoir un fond opaque.
 */
fun pushTransition(forward: Boolean): androidx.compose.animation.ContentTransform =
    if (forward) {
        androidx.compose.animation.slideInHorizontally(tween(220)) { it } togetherWith
            androidx.compose.animation.slideOutHorizontally(tween(220)) { -it / 5 }
    } else {
        // La page qu'on referme reste au-dessus de celle qu'elle découvre : c'est elle qui
        // s'en va, et le geste de retour la fait suivre au doigt (retour prédictif).
        (androidx.compose.animation.slideInHorizontally(tween(220)) { -it / 5 } togetherWith
            androidx.compose.animation.slideOutHorizontally(tween(220)) { it }).apply { targetContentZIndex = -1f }
    }

/**
 * Fait monter [content] depuis le bas de l'écran quand [visible] devient vrai, et l'y
 * fait redescendre ensuite ; retiré de la composition une fois caché.
 *
 * **Une translation seule, sans fondu ni rognage** : c'est ce qui permet d'animer un
 * élément qui porte une ombre (bouton flottant, barre d'actions). `AnimatedVisibility`
 * rogne son contenu et un fondu le compose dans un tampon à sa taille : l'un comme
 * l'autre tranchent l'ombre (voir « L'ombre tranchée » dans CLAUDE.md). Même mécanique
 * que le dock (`FloatingDockHost`).
 *
 * [fromTop] : pour un élément posé en haut de l'écran, qui descend du haut et y remonte
 * (la barre de la sélection de l'historique dans une fenêtre basse).
 */
@Composable
fun SlideUpPresence(
    visible: Boolean,
    modifier: Modifier = Modifier,
    fromTop: Boolean = false,
    content: @Composable () -> Unit
) {
    val distance = with(androidx.compose.ui.platform.LocalDensity.current) { 280.dp.toPx() }
    val hidden = if (fromTop) -distance else distance
    val offset = remember(fromTop) { androidx.compose.animation.core.Animatable(if (visible) 0f else hidden) }
    androidx.compose.runtime.LaunchedEffect(visible, fromTop) {
        if (visible) offset.animateTo(0f, androidx.compose.animation.core.spring(dampingRatio = 0.75f, stiffness = 420f))
        else offset.animateTo(hidden, tween(220))
    }
    if (!visible && offset.value == hidden) return
    Box(modifier.graphicsLayer { translationY = offset.value }) { content() }
}

// ------------------------------------------------------------------ Progression

/**
 * Progression en vague de la maquette (Material 3 Expressive) : la part accomplie
 * ondule, le reste est un trait plat, séparé d'un vide. La vague avance d'elle-même,
 * ce qui montre que le travail continue même quand le pourcentage stagne.
 */
@Composable
fun WaveProgress(
    progress: Float,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = MaterialTheme.colorScheme.secondaryContainer
) {
    val transition = androidx.compose.animation.core.rememberInfiniteTransition(label = "wave")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(
            tween(900, easing = androidx.compose.animation.core.LinearEasing)
        ),
        label = "wave_phase"
    )
    androidx.compose.foundation.Canvas(modifier = modifier.fillMaxWidth().height(14.dp)) {
        val p = progress.coerceIn(0f, 1f)
        val mid = size.height / 2
        val stroke = 4.dp.toPx()
        val gap = 6.dp.toPx()
        val waveEnd = size.width * p
        if (waveEnd > 0f) {
            val amplitude = size.height / 3.5f
            val wavelength = 20.dp.toPx()
            val shift = phase * wavelength
            val path = Path()
            var x = 0f
            path.moveTo(0f, mid + amplitude * kotlin.math.sin((x + shift) / wavelength * 2 * Math.PI).toFloat())
            while (x < waveEnd) {
                x = (x + 2f).coerceAtMost(waveEnd)
                path.lineTo(x, mid + amplitude * kotlin.math.sin((x + shift) / wavelength * 2 * Math.PI).toFloat())
            }
            drawPath(
                path, color,
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = stroke, cap = androidx.compose.ui.graphics.StrokeCap.Round)
            )
        }
        val trackStart = if (waveEnd > 0f) waveEnd + gap else 0f
        if (trackStart < size.width - stroke) {
            drawLine(
                trackColor,
                androidx.compose.ui.geometry.Offset(trackStart, mid),
                androidx.compose.ui.geometry.Offset(size.width - stroke, mid),
                strokeWidth = stroke,
                cap = androidx.compose.ui.graphics.StrokeCap.Round
            )
            // Point d'arrivée, comme l'indicateur linéaire de Material 3.
            drawCircle(color, radius = stroke / 2, center = androidx.compose.ui.geometry.Offset(size.width - stroke / 2, mid))
        }
    }
}
