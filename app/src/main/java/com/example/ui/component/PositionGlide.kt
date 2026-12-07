package com.example.ui.component

import kotlin.math.abs
import kotlin.math.cos

/**
 * Le point de position glisse d'une position GPS à la suivante, et la carte qui le suit
 * avec lui, au lieu d'avancer par à-coups.
 *
 * Rapporté par le père de l'auteur après la 2.6 : « en se déplaçant, la carte avance de
 * façon saccadée, Waze c'est fluide ». Les positions n'arrivent qu'une fois par seconde.
 * Chacune relançait un `animateTo` d'osmdroid d'une seconde, qui part arrêté, accélère et
 * freine (`AccelerateDecelerateInterpolator`, celui d'un `ValueAnimator` par défaut) : la
 * carte avançait par bonds d'une seconde, presque immobile à chaque nouvelle position. Le
 * point bleu, lui, sautait d'un coup à la position reçue, puis la carte le rattrapait.
 *
 * Ici, la position affichée va **en ligne droite et à vitesse constante** de là où elle
 * est vers la dernière position reçue, en un peu plus que l'intervalle mesuré entre deux
 * positions ([GLIDE_STRETCH]). À allure régulière, chaque glissement prend donc le relais
 * du précédent à la même vitesse, sans jamais s'arrêter : le point bleu reste immobile à
 * l'écran et la carte défile dessous. Le prix est un léger retard (un peu plus d'une
 * position) sur la position reçue ; il ne se voit pas, la carte et le point bougeant
 * ensemble. Le point ne va jamais plus loin que la dernière position reçue : rien n'est
 * deviné, il ne dépasse pas un arrêt.
 *
 * Le cap suit la même règle, par l'arc le plus court : la carte tourne d'un mouvement
 * continu au lieu de pivoter d'un bloc à chaque position.
 *
 * Classe pure, sans Android : les temps sont ceux des images de Compose, en nanosecondes.
 */
internal class PositionGlide {

    /** Latitude affichée, NaN tant qu'aucune position n'est connue. */
    var latitude = Double.NaN
        private set

    /** Longitude affichée, NaN tant qu'aucune position n'est connue. */
    var longitude = Double.NaN
        private set

    /** Cap affiché, en degrés (0 = nord, sens horaire), null tant qu'aucun cap n'est connu. */
    var bearing: Float? = null
        private set

    val hasPosition: Boolean get() = !latitude.isNaN()

    private var fromLat = 0.0
    private var fromLon = 0.0
    private var toLat = 0.0
    private var toLon = 0.0
    private var moveStart = 0L
    private var moveDuration = 0L

    private var fromBearing = 0f
    private var bearingDelta = 0f
    private var turnStart = 0L
    private var turnDuration = 0L

    private var lastFixAt = 0L
    private var hasFix = false

    /** Intervalle entre deux positions, moyenné : il règle la durée d'un glissement. */
    var intervalNanos = DEFAULT_INTERVAL_NANOS
        private set

    /** Nouvelle position reçue à l'instant [now] : le point s'y rend. */
    fun moveTo(lat: Double, lon: Double, now: Long) {
        if (hasFix) {
            val dt = now - lastFixAt
            if (dt in MIN_INTERVAL_NANOS..MAX_INTERVAL_NANOS) {
                intervalNanos = (intervalNanos * (1 - INTERVAL_SMOOTHING) + dt * INTERVAL_SMOOTHING).toLong()
                    .coerceIn(MIN_GLIDE_INTERVAL_NANOS, MAX_GLIDE_INTERVAL_NANOS)
            }
        }
        hasFix = true
        lastFixAt = now

        if (!hasPosition) {
            snapTo(lat, lon)
            return
        }
        advance(now)
        val meters = metersBetween(latitude, longitude, lat, lon)
        // Une position très éloignée de celle affichée (retour du signal après un tunnel,
        // reprise d'un enregistrement) : la traverser en glissant ferait défiler la carte
        // à toute allure sur des kilomètres jamais parcourus à cette vitesse. Et une position
        // déjà atteinte (téléphone posé) ne mérite pas une seconde d'images redessinées.
        if (meters > MAX_GLIDE_METERS || meters < MIN_GLIDE_METERS) {
            snapTo(lat, lon)
            return
        }
        fromLat = latitude
        fromLon = longitude
        toLat = lat
        toLon = lon
        moveStart = now
        moveDuration = (intervalNanos * GLIDE_STRETCH).toLong()
    }

    /** Pose la position sans glisser. */
    fun snapTo(lat: Double, lon: Double) {
        latitude = lat
        longitude = lon
        fromLat = lat
        fromLon = lon
        toLat = lat
        toLon = lon
        moveDuration = 0L
    }

    /** Nouveau cap visé à l'instant [now], en degrés : la carte s'y tourne. */
    fun turnTo(target: Float, now: Long) {
        val current = bearing
        if (current == null) {
            bearing = normalize(target)
            turnDuration = 0L
            return
        }
        advance(now)
        val shown = bearing ?: current
        val delta = ((target - shown + 540f) % 360f + 360f) % 360f - 180f
        if (abs(delta) < 0.01f) return
        fromBearing = shown
        bearingDelta = delta
        turnStart = now
        turnDuration = (intervalNanos * GLIDE_STRETCH).toLong()
    }

    /** Oublie le cap (carte orientée au nord). */
    fun clearBearing() {
        bearing = null
        turnDuration = 0L
    }

    /**
     * Avance position et cap jusqu'à l'instant [now]. Renvoie vrai tant qu'un glissement
     * est en cours, donc tant qu'il faut encore dessiner des images.
     */
    fun advance(now: Long): Boolean {
        var moving = false
        if (moveDuration > 0L) {
            val u = ((now - moveStart).toDouble() / moveDuration).coerceIn(0.0, 1.0)
            latitude = fromLat + (toLat - fromLat) * u
            longitude = fromLon + (toLon - fromLon) * u
            if (u >= 1.0) moveDuration = 0L else moving = true
        }
        if (turnDuration > 0L) {
            val u = ((now - turnStart).toDouble() / turnDuration).coerceIn(0.0, 1.0).toFloat()
            bearing = normalize(fromBearing + bearingDelta * u)
            if (u >= 1f) turnDuration = 0L else moving = true
        }
        return moving
    }

    private fun normalize(degrees: Float): Float = (degrees % 360f + 360f) % 360f

    companion object {
        /**
         * Un glissement dure 1,25 fois l'intervalle mesuré entre deux positions. Plus court,
         * le point arriverait avant la position suivante et s'arrêterait un instant à chaque
         * fois ; un peu plus long, la position suivante le reprend en marche, et un léger
         * retard du fournisseur de position (quelques dixièmes de seconde) ne l'arrête pas.
         */
        const val GLIDE_STRETCH = 1.25

        const val DEFAULT_INTERVAL_NANOS = 1_000_000_000L

        /** Bornes de l'intervalle moyen retenu : une seconde en pratique. */
        const val MIN_GLIDE_INTERVAL_NANOS = 400_000_000L
        const val MAX_GLIDE_INTERVAL_NANOS = 2_000_000_000L

        /** Écarts pris en compte dans la moyenne : au-delà, une coupure, pas une cadence. */
        private const val MIN_INTERVAL_NANOS = 100_000_000L
        private const val MAX_INTERVAL_NANOS = 3_000_000_000L

        /** Part du dernier intervalle dans la moyenne. */
        private const val INTERVAL_SMOOTHING = 0.3

        /** Au-delà, la position est posée sans glisser. */
        const val MAX_GLIDE_METERS = 300.0

        /** En deçà (un centimètre), la position est déjà atteinte : rien à animer. */
        const val MIN_GLIDE_METERS = 0.01

        /** Distance approchée (équirectangulaire), largement assez juste sous le kilomètre. */
        fun metersBetween(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
            val metersPerDegree = 111_320.0
            val dy = (lat2 - lat1) * metersPerDegree
            val dx = (lon2 - lon1) * metersPerDegree * cos(Math.toRadians((lat1 + lat2) / 2))
            return kotlin.math.sqrt(dx * dx + dy * dy)
        }
    }
}
