package com.example.ui.theme

import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalView
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val LightColorScheme = lightColorScheme(
    primary = LightPrimary,
    onPrimary = LightOnPrimary,
    primaryContainer = LightPrimaryContainer,
    onPrimaryContainer = LightOnPrimaryContainer,
    inversePrimary = DarkPrimary,
    secondary = LightSecondary,
    onSecondary = LightOnSecondary,
    secondaryContainer = LightSecondaryContainer,
    onSecondaryContainer = LightOnSecondaryContainer,
    tertiary = LightTertiary,
    onTertiary = LightOnTertiary,
    tertiaryContainer = LightTertiaryContainer,
    onTertiaryContainer = LightOnTertiaryContainer,
    error = LightError,
    onError = LightOnError,
    errorContainer = LightErrorContainer,
    onErrorContainer = LightOnErrorContainer,
    background = LightSurface,
    onBackground = LightOnSurface,
    surface = LightSurface,
    onSurface = LightOnSurface,
    surfaceVariant = LightSurfaceContainerHighest,
    onSurfaceVariant = LightOnSurfaceVariant,
    surfaceTint = LightPrimary,
    inverseSurface = LightInverseSurface,
    inverseOnSurface = LightInverseOnSurface,
    outline = LightOutline,
    outlineVariant = LightOutlineVariant,
    scrim = Color.Black,
    surfaceBright = LightSurface,
    surfaceDim = Color(0xFFD6DBD6),
    surfaceContainerLowest = LightSurfaceContainerLowest,
    surfaceContainerLow = LightSurfaceContainerLow,
    surfaceContainer = LightSurfaceContainer,
    surfaceContainerHigh = LightSurfaceContainerHigh,
    surfaceContainerHighest = LightSurfaceContainerHighest
)

private val DarkColorScheme = darkColorScheme(
    primary = DarkPrimary,
    onPrimary = DarkOnPrimary,
    primaryContainer = DarkPrimaryContainer,
    onPrimaryContainer = DarkOnPrimaryContainer,
    inversePrimary = LightPrimary,
    secondary = DarkSecondary,
    onSecondary = DarkOnSecondary,
    secondaryContainer = DarkSecondaryContainer,
    onSecondaryContainer = DarkOnSecondaryContainer,
    tertiary = DarkTertiary,
    onTertiary = DarkOnTertiary,
    tertiaryContainer = DarkTertiaryContainer,
    onTertiaryContainer = DarkOnTertiaryContainer,
    error = DarkError,
    onError = DarkOnError,
    errorContainer = DarkErrorContainer,
    onErrorContainer = DarkOnErrorContainer,
    background = DarkSurface,
    onBackground = DarkOnSurface,
    surface = DarkSurface,
    onSurface = DarkOnSurface,
    surfaceVariant = DarkOutlineVariant,
    onSurfaceVariant = DarkOnSurfaceVariant,
    surfaceTint = DarkPrimary,
    inverseSurface = DarkInverseSurface,
    inverseOnSurface = DarkInverseOnSurface,
    outline = DarkOutline,
    outlineVariant = DarkOutlineVariant,
    scrim = Color.Black,
    surfaceBright = Color(0xFF353B38),
    surfaceDim = DarkSurface,
    surfaceContainerLowest = DarkSurfaceContainerLowest,
    surfaceContainerLow = DarkSurfaceContainerLow,
    surfaceContainer = DarkSurfaceContainer,
    surfaceContainerHigh = DarkSurfaceContainerHigh,
    surfaceContainerHighest = DarkSurfaceContainerHighest
)

/**
 * Formes de la maquette : « Moyen » 16 dp (pastilles, champs), « Grand » 28 dp
 * (cartes, groupes de réglages), « Très grand » 36 dp (panneau de statistiques,
 * dialogues). Les boutons, la barre de navigation et les puces actives sont des
 * pilules pleines, que les composants Material dessinent déjà ainsi.
 */
val MesParcoursShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(36.dp)
)

/** Couleur de l'enregistrement en cours ; voir [RecordingLight]. */
val LocalRecordingColor = staticCompositionLocalOf { RecordingLight }

/** Durée du fondu entre le thème clair et le thème sombre. */
private const val THEME_FADE_MILLIS = 500

@Composable
fun MyApplicationTheme(
    // Dépend du réglage de mode nuit : thème du système ou capteur de luminosité.
    darkTheme: Boolean = rememberIsDarkTheme(),
    content: @Composable () -> Unit,
) {
    // Passage jour/nuit en fondu, demandé par l'auteur : en mode solaire, l'entrée dans
    // un tunnel faisait basculer tout l'écran d'un coup, en roulant. Juste avant la
    // bascule, l'écran est dessiné dans une image ; le nouveau thème s'applique dessous,
    // et l'image s'estompe par-dessus. Tout passe en fondu, carte et filtre des tuiles
    // compris, pour une seule recomposition : animer les 36 couleurs du thème ferait
    // recomposer toute l'application à chaque image, et la carte basculerait quand même
    // d'un coup. Les dialogues et feuilles, fenêtres à part, basculent d'un coup.
    var appliedDark by remember { mutableStateOf(darkTheme) }
    var before by remember { mutableStateOf<ImageBitmap?>(null) }
    val fade = remember { Animatable(0f) }
    val view = LocalView.current
    LaunchedEffect(darkTheme) {
        if (darkTheme == appliedDark) {
            before = null
            return@LaunchedEffect
        }
        try {
            // Dessin logiciel de la vue, comme une capture : rien ne change au rendu
            // ordinaire, seul ce moment coûte quelques dizaines de millisecondes.
            val shot = runCatching {
                if (view.width > 0 && view.height > 0) {
                    Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
                        .also { view.draw(android.graphics.Canvas(it)) }
                        .asImageBitmap()
                } else null
            }.getOrNull()
            before = shot
            fade.snapTo(1f)
            appliedDark = darkTheme
            if (shot != null) fade.animateTo(0f, tween(THEME_FADE_MILLIS))
        } finally {
            before = null
        }
    }

    // Palette fixe, et plus de couleur dynamique (Material You) sur Android 12+ :
    // choix de l'auteur lors de la refonte, pour une allure identique quel que soit
    // le fond d'écran du téléphone. Voir Color.kt.
    val colorScheme = if (appliedDark) DarkColorScheme else LightColorScheme

    // Exposé à tout l'arbre : ce qui n'est pas stylé par Material — le filtre de
    // tuiles de la carte, notamment — doit s'accorder au même état.
    CompositionLocalProvider(
        LocalIsDarkTheme provides appliedDark,
        LocalRecordingColor provides if (appliedDark) RecordingDark else RecordingLight
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            shapes = MesParcoursShapes
        ) {
            // Couleur de texte et d'icône par défaut. MaterialTheme ne la pose pas :
            // seuls Surface et Scaffold le font. Sans elle, un texte sans couleur
            // explicite posé sur un simple `Modifier.background` — la fiche détail,
            // hors du Scaffold, ou les réglages en capture — sortait noir en thème
            // sombre, donc illisible.
            CompositionLocalProvider(
                androidx.compose.material3.LocalContentColor provides colorScheme.onBackground
            ) {
                // L'image d'avant la bascule, par-dessus, le temps du fondu ; lue au
                // dessin seulement.
                Box(
                    modifier = Modifier.drawWithContent {
                        drawContent()
                        before?.let { drawImage(it, alpha = fade.value) }
                    }
                ) {
                    content()
                }
            }
        }
    }
}
