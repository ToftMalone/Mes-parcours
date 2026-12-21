package com.example.data.model

/**
 * Effectif et emprise géographique des points d'une trace.
 *
 * Sert à calibrer l'affichage par fenêtre de vue sans jamais charger la trace
 * entière. Les champs sont nullables car les agrégats SQL valent NULL pour une
 * trace sans aucun point.
 */
data class TrackPointMeta(
    val minId: Long?,
    val pointCount: Int,
    val minLat: Double?,
    val maxLat: Double?,
    val minLon: Double?,
    val maxLon: Double?,
    /**
     * Dernier point de la trace : la silhouette n'en garde qu'un sur quelques centaines, et
     * la fin du tracé s'arrêtait jusque-là au dernier point retenu.
     */
    val maxId: Long? = null
)
