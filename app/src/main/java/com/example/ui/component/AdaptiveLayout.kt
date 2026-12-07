package com.example.ui.component

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Largeur de lecture des pages sur grand écran (tablette, Galaxy Fold ouvert à
 * l'horizontale, téléphone couché). Au-delà, tout s'étirait sur la largeur de l'écran :
 * l'œil d'un parcours de l'historique à 1 200 dp de son nom sur une tablette tenue à
 * l'horizontale. Un téléphone en portrait et le Fold ouvert à la verticale (690 dp) n'en
 * sont pas touchés.
 */
val ReadableWidth: Dp = 720.dp

/** Largeur au-delà de laquelle le bandeau des statistiques de l'onglet Carte s'arrête. */
val StatsPanelMaxWidth: Dp = 600.dp

/** Marge qui centre une colonne de [ReadableWidth] dans [width] ; nulle sur téléphone. */
fun readableInset(width: Dp): Dp = ((width - ReadableWidth) / 2).coerceAtLeast(0.dp)

/**
 * Centre ce qui suit dans une colonne de [ReadableWidth] au plus. Après un
 * `verticalScroll`, la page défile toujours sur toute la largeur de l'écran, et seul son
 * contenu se resserre.
 */
fun Modifier.readableWidth(maxWidth: Dp = ReadableWidth): Modifier =
    fillMaxWidth().wrapContentWidth(Alignment.CenterHorizontally).widthIn(max = maxWidth)
