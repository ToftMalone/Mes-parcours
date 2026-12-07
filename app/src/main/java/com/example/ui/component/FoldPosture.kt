package com.example.ui.component

import androidx.compose.runtime.compositionLocalOf

/**
 * Posture d'un pliant, publiée par `MainActivity` d'après Jetpack WindowManager.
 *
 * [Tabletop] : à moitié plié, charnière à l'horizontale — un Galaxy Flip posé sur une
 * table ou sur un support, un Galaxy Fold tenu à l'horizontale et plié (le « mode Flex »
 * de Samsung). L'onglet Carte met alors la carte sur la moitié haute, les chiffres et les
 * boutons sur la moitié basse, à la demande de l'auteur. Positions en pixels de la
 * fenêtre, celle-là même où se dessine Compose (affichage bord à bord).
 */
sealed interface FoldPosture {
    /** Téléphone ordinaire, pliant à plat ou fermé : rien ne change. */
    data object Flat : FoldPosture

    /** Haut et bas de la charnière, en pixels depuis le haut de la fenêtre. */
    data class Tabletop(val hingeTopPx: Int, val hingeBottomPx: Int) : FoldPosture
}

val LocalFoldPosture = compositionLocalOf<FoldPosture> { FoldPosture.Flat }
