package com.example.data.model

/**
 * Emprise d'une tranche d'identifiants d'une trace : ses latitudes et longitudes extrêmes.
 * Sert à savoir où le tracé peut passer dans la zone visible sans relire ses points.
 */
data class BucketBounds(
    val bucket: Long,
    val minLat: Double,
    val maxLat: Double,
    val minLon: Double,
    val maxLon: Double
)
