package com.example.ui.component

import androidx.annotation.StringRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Handyman
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.RadioButtonChecked
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Handyman
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import kotlin.math.roundToInt
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.LocalRecordingColor
import kotlinx.coroutines.launch

/*
 * Dock flottant, d'après le cahier des charges fourni par l'auteur (tailles, formes,
 * ressorts et durées repris tels quels). Remplace la pilule de la refonte
 * (`MainNavigationBar`).
 *
 * Adaptations à l'application, le reste étant à l'identique :
 * - **Pas de bouton rond de tête : « Carte » est un onglet comme les autres** (appelé
 *   « Enregistrer » jusqu'après la 2.6, renommé à la demande de l'auteur), qui
 *   s'élargit et affiche son libellé quand on y est, à la demande de l'auteur. Le
 *   modèle y mettait une grille, puis une croix pour « fermer la section » :
 *   l'application n'a pas de sections. Une première version en faisait le bouton de la
 *   carte, mais il ne se marquait pas comme les autres onglets. Quatre onglets plus ce
 *   bouton feraient 360 dp, plus que la largeur de bien des téléphones ; sans lui, 306 dp.
 * - Icônes de Material Icons (contour inactif, pleine active), déjà utilisées partout,
 *   plutôt que la police Material Symbols : le cahier des charges le prévoit.
 * - Couleurs du thème ; ombre teintée selon `LocalIsDarkTheme`, jamais
 *   `isSystemInDarkTheme()` (invariant 9).
 * - **Toujours affiché**, à la demande de l'auteur : outils, pages de réglages et fiche
 *   d'un parcours s'arrêtent au-dessus de lui ([aboveDock]).
 * - Pastilles conservées : mise à jour ignorée sur Paramètres, enregistrement en cours
 *   sur « Carte ».
 */

private val Emphasized = CubicBezierEasing(0.2f, 0f, 0f, 1f)
private val EmphasizedAccelerate = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)

/** Place à réserver sous le contenu qui défile quand le dock est affiché (sans la barre système). */
val DockReservedHeight: Dp = 128.dp

/** Hauteur du dock, du cahier des charges. */
val DockHeight: Dp = 64.dp

/** Le dock est posé à 28 dp au-dessus de la barre système, comme le veut le cahier des charges. */
val DockBottomMargin: Dp = 28.dp

/**
 * Largeur du dock : l'onglet actif à 128 dp, les trois autres à 48 dp, 6 dp entre eux,
 * 8 dp de bord. Elle ne change pas d'un onglet à l'autre.
 */
val DockWidth: Dp = 306.dp

/**
 * Largeur libre à droite du dock, centré dans une zone large de [width] : en paysage, un
 * bouton qui y tient se pose à côté du dock plutôt qu'au-dessus, à la demande de
 * l'auteur. Sur un téléphone en portrait, il ne reste rien (411 dp de large : 52 dp).
 */
fun spaceBesideDock(width: Dp): Dp = ((width - DockWidth) / 2).coerceAtLeast(0.dp)

/**
 * Pour un écran sans marge propre (outil ouvert, page de réglages, fiche d'un
 * parcours) : il s'arrête au-dessus du dock, qui ne disparaît jamais. 64 dp de dock
 * posés 28 dp au-dessus de la barre système. La barre système est consommée ici :
 * un `navigationBarsPadding` plus bas dans l'écran ne la compte pas une seconde fois.
 */
fun Modifier.aboveDock(): Modifier = navigationBarsPadding().padding(bottom = 92.dp)

private data class DockDestination(
    val route: String,
    @StringRes val labelRes: Int,
    val icon: ImageVector,
    val selectedIcon: ImageVector,
    val testTag: String
)

private val TABS = listOf(
    DockDestination("carte", R.string.nav_map, Icons.Outlined.RadioButtonChecked, Icons.Rounded.RadioButtonChecked, "tab_button_map"),
    DockDestination("historique", R.string.nav_history, Icons.Outlined.History, Icons.Rounded.History, "tab_button_history"),
    DockDestination("outils", R.string.nav_tools, Icons.Outlined.Handyman, Icons.Rounded.Handyman, "tab_button_tools"),
    DockDestination("parametres", R.string.nav_settings, Icons.Outlined.Settings, Icons.Rounded.Settings, "tab_button_settings")
)

/**
 * Le dock : les quatre onglets, dont l'actif s'élargit et affiche son libellé. Chaque changement d'onglet l'écrase un instant puis le relâche.
 */
@Composable
fun FloatingDock(
    currentTab: String,
    onTabSelected: (String) -> Unit,
    showUpdateBadge: Boolean,
    modifier: Modifier = Modifier,
    isRecording: Boolean = false
) {
    val container = MaterialTheme.colorScheme.primaryContainer
    val onContainer = MaterialTheme.colorScheme.onPrimaryContainer
    val shadow = if (LocalIsDarkTheme.current) Color(0x99000000) else Color(0x47461423)

    val squash = remember { Animatable(0f) }
    LaunchedEffect(currentTab) {
        squash.snapTo(1f)
        launch { squash.animateTo(0f, spring(0.5f, 500f)) }
    }

    Row(
        modifier
            .graphicsLayer {
                scaleX = 1f + 0.06f * squash.value
                scaleY = 1f - 0.1f * squash.value
            }
            .shadow(14.dp, RoundedCornerShape(32.dp), ambientColor = shadow, spotColor = shadow)
            .clip(RoundedCornerShape(32.dp))
            .background(container)
            .height(DockHeight)
            .padding(8.dp)
            .testTag("bottom_nav_bar"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        TABS.forEach { tab ->
            val selected = currentTab == tab.route
            DockTab(
                destination = tab,
                active = selected,
                container = container,
                onContainer = onContainer,
                badge = when {
                    // Une fois sur l'onglet, la carte en tête des paramètres prend le relais.
                    showUpdateBadge && tab.route == "parametres" && !selected -> MaterialTheme.colorScheme.error
                    // Enregistrement en cours vu depuis un autre onglet.
                    isRecording && tab.route == "carte" && !selected -> LocalRecordingColor.current
                    else -> null
                },
                onClick = { onTabSelected(tab.route) }
            )
        }
    }
}

@Composable
private fun StatusDot(color: Color, ring: Color, modifier: Modifier = Modifier, pulse: Boolean = false) {
    Box(modifier.offset(x = 5.dp, y = (-3).dp).size(12.dp), contentAlignment = Alignment.Center) {
        if (pulse) {
            // Un halo s'élargit et s'efface autour du point, comme un signal : un
            // enregistrement tourne pendant qu'on regarde ailleurs. L'horloge
            // d'animation ne tourne que dans ce cas (voir « Audit batterie de la 1.2 »).
            val transition = androidx.compose.animation.core.rememberInfiniteTransition(label = "rec_pulse")
            val t by transition.animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = androidx.compose.animation.core.infiniteRepeatable(tween(1400)),
                label = "rec_pulse_t"
            )
            Box(
                Modifier
                    .size(12.dp)
                    .graphicsLayer {
                        scaleX = 1f + 1.2f * t
                        scaleY = 1f + 1.2f * t
                        alpha = 0.55f * (1f - t)
                    }
                    .clip(CircleShape)
                    .background(color)
            )
        }
        Box(
            Modifier
                .size(12.dp)
                .clip(CircleShape)
                .background(ring)
                .padding(2.dp)
                .clip(CircleShape)
                .background(color)
        )
    }
}

@Composable
private fun DockTab(
    destination: DockDestination,
    active: Boolean,
    container: Color,
    onContainer: Color,
    badge: Color?,
    onClick: () -> Unit
) {
    val accent = MaterialTheme.colorScheme.primary
    val onAccent = MaterialTheme.colorScheme.onPrimary
    val width by animateDpAsState(if (active) TAB_OPEN else TAB_CLOSED, spring(dampingRatio = 0.8f, stiffness = 380f), label = "tabW")
    val bg by animateColorAsState(if (active) accent else Color.Transparent, tween(250, easing = Emphasized), label = "tabBg")
    val fg by animateColorAsState(if (active) onAccent else onContainer, tween(250, easing = Emphasized), label = "tabFg")
    val labelAlpha by animateFloatAsState(if (active) 1f else 0f, tween(200, easing = Emphasized), label = "tabLabel")
    val label = stringResource(destination.labelRes)
    // L'icône suit la largeur de l'onglet, sans à-coup. Avant, le libellé entrait et
    // sortait de la rangée d'un coup : l'onglet qu'on quitte gardait son icône plaquée à
    // gauche pendant qu'il rétrécissait, puis la recentrait en une image (14 dp) à la
    // disparition du libellé ; celui qu'on ouvre la jetait à gauche à la première image.
    // Le libellé reste donc là, invisible et hors de la sémantique une fois l'onglet
    // quitté, et l'ensemble icône + libellé est centré sur une largeur qui s'ouvre avec
    // l'onglet. Au repos, la disposition est celle de l'ancienne rangée centrée.
    Layout(
        content = {
            Box {
                Icon(
                    imageVector = if (active) destination.selectedIcon else destination.icon,
                    // Réduit à son icône, l'onglet se nomme par elle (TalkBack) ; actif, le libellé suffit.
                    contentDescription = if (active) null else label,
                    tint = fg,
                    modifier = Modifier.size(24.dp)
                )
                if (badge != null) {
                    StatusDot(
                        badge, container,
                        Modifier.align(Alignment.TopEnd)
                            .then(if (destination.route == "parametres") Modifier.testTag("settings_update_badge") else Modifier),
                        pulse = destination.route == "carte"
                    )
                }
            }
            Text(
                label,
                Modifier
                    .then(if (active) Modifier else Modifier.clearAndSetSemantics {})
                    .graphicsLayer { alpha = labelAlpha },
                style = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight(600)),
                color = fg,
                maxLines = 1,
                softWrap = false
            )
        },
        modifier = Modifier
            .width(width)
            .height(48.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(bg)
            .selectable(selected = active, onClick = onClick, role = Role.Tab)
            .testTag(destination.testTag)
    ) { measurables, constraints ->
        val icon = measurables[0].measure(Constraints())
        // À sa largeur naturelle : ce qui dépasse de l'onglet est rogné par sa forme.
        val text = measurables[1].measure(Constraints())
        val w = constraints.maxWidth
        val h = constraints.maxHeight
        val gap = 6.dp.roundToPx()
        val closed = TAB_CLOSED.toPx()
        val open = ((w - closed) / (TAB_OPEN.toPx() - closed)).coerceIn(0f, 1f)
        val x = ((w - (icon.width + open * (gap + text.width))) / 2f).roundToInt()
        layout(w, h) {
            icon.place(x, ((h - icon.height) / 2f).roundToInt())
            text.place(x + icon.width + gap, ((h - text.height) / 2f).roundToInt())
        }
    }
}

/** Largeur d'un onglet réduit à son icône, puis ouvert avec son libellé (cahier des charges). */
private val TAB_CLOSED = 48.dp
private val TAB_OPEN = 128.dp

/**
 * Pose le dock en bas, 28 dp au-dessus de la barre système, et le fait monter ou
 * descendre selon [visible]. Retiré de la composition une fois entièrement caché.
 */
@Composable
fun FloatingDockHost(visible: Boolean, modifier: Modifier = Modifier, dock: @Composable (Modifier) -> Unit) {
    val hidden = with(LocalDensity.current) { 180.dp.toPx() }
    val offset = remember { Animatable(if (visible) 0f else hidden) }
    LaunchedEffect(visible) {
        if (visible) offset.animateTo(0f, spring(0.6f, 500f))
        else offset.animateTo(hidden, tween(350, easing = EmphasizedAccelerate))
    }
    if (!visible && offset.value >= hidden) return
    dock(
        modifier
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(bottom = DockBottomMargin)
            .graphicsLayer { translationY = offset.value }
    )
}
