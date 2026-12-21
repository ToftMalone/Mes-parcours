package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.data.model.Track
import com.example.data.model.TrackPlacemark
import com.example.data.model.TrackPoint
import com.example.data.model.TrackPointMeta
import kotlinx.coroutines.flow.Flow

@Dao
interface TrackDao {
    // La ligne réservée d'un import en cours n'est pas encore un parcours : la montrer
    // permettrait de l'ouvrir, de la fusionner ou de la supprimer pendant que l'import
    // y écrit encore.
    @Query("SELECT * FROM tracks WHERE startTime != ${Track.IMPORT_PLACEHOLDER_START_TIME} AND deletedAt IS NULL ORDER BY startTime DESC")
    fun getAllTracks(): Flow<List<Track>>

    @Query("SELECT * FROM tracks WHERE isSelectedForMap = 1 AND deletedAt IS NULL")
    fun getSelectedImportedTracksFlow(): Flow<List<Track>>

    @Query("SELECT * FROM tracks WHERE id = :trackId LIMIT 1")
    fun getTrackByIdFlow(trackId: Long): Flow<Track?>

    @Query("SELECT * FROM tracks WHERE id = :trackId LIMIT 1")
    suspend fun getTrackById(trackId: Long): Track?

    @Query("SELECT * FROM tracks WHERE isRecording = 1 ORDER BY id DESC LIMIT 1")
    suspend fun getActiveRecordingTrack(): Track?

    /**
     * Écrit dans `displayColor` la couleur que chaque parcours affichait du temps des
     * couleurs par catégorie, pour que le passage aux couleurs par parcours ne change
     * rien à l'écran.
     *
     * Reproduit exactement l'ancienne résolution : couleur du fichier si le réglage
     * « garder les couleurs d'origine » était actif et que le fichier en portait une,
     * sinon la couleur de la catégorie.
     *
     * En SQL plutôt qu'en Kotlin : une seule requête, aucun parcours chargé en mémoire.
     * `WHERE displayColor IS NULL` la rend rejouable sans écraser un choix déjà fait.
     */
    @Query(
        """
        UPDATE tracks SET displayColor = CASE
            WHEN isMerged = 1 THEN
                CASE WHEN :fromFile = 1 AND sourceColor IS NOT NULL THEN sourceColor ELSE :merged END
            WHEN isImported = 1 THEN
                CASE WHEN :fromFile = 1 AND sourceColor IS NOT NULL THEN sourceColor ELSE :imported END
            ELSE :recorded
        END
        WHERE displayColor IS NULL
        """
    )
    suspend fun backfillDisplayColors(
        recorded: Int,
        imported: Int,
        merged: Int,
        fromFile: Int
    )

    @Query("SELECT * FROM track_points WHERE trackId = :trackId ORDER BY id ASC")
    suspend fun getPointsForTrack(trackId: Long): List<TrackPoint>

    // ------------------------------------------------------------------
    // Affichage par fenêtre de vue : on ne charge jamais l'intégralité d'une
    // trace dense en mémoire, seulement une silhouette globale + le détail
    // de la zone visible. Les points restent tous en base.
    // ------------------------------------------------------------------

    /** Effectif et emprise géographique d'une trace, calculés une fois puis mis en cache. */
    @Query(
        "SELECT MIN(id) AS minId, MAX(id) AS maxId, COUNT(*) AS pointCount, " +
                "MIN(latitude) AS minLat, MAX(latitude) AS maxLat, " +
                "MIN(longitude) AS minLon, MAX(longitude) AS maxLon " +
                "FROM track_points WHERE trackId = :trackId"
    )
    suspend fun getTrackPointMeta(trackId: Long): TrackPointMeta?

    /** Nombre de points dans la zone visible. Sert à calibrer le pas d'échantillonnage. */
    @Query(
        "SELECT COUNT(*) FROM track_points " +
                "WHERE trackId = :trackId " +
                "AND latitude BETWEEN :minLat AND :maxLat " +
                "AND longitude BETWEEN :minLon AND :maxLon"
    )
    suspend fun countPointsInBounds(
        trackId: Long,
        minLat: Double,
        maxLat: Double,
        minLon: Double,
        maxLon: Double
    ): Int

    /**
     * Silhouette de la trace entière : un point tous les [stride], plus toutes les
     * ruptures de segment pour ne pas raccorder deux tronçons distincts.
     * Calculée une fois par trace puis gardée en cache.
     */
    @Query(
        "SELECT * FROM track_points " +
                "WHERE trackId = :trackId " +
                "AND (isDiscontinuous = 1 OR ((id - :minId) % :stride) = 0) " +
                "ORDER BY id ASC"
    )
    suspend fun getSkeletonPoints(trackId: Long, minId: Long, stride: Long): List<TrackPoint>

    /**
     * Détail de la zone visible. Avec [stride] = 1 (zoom suffisant), renvoie
     * absolument tous les points de la trace présents à l'écran.
     */
    @Query(
        "SELECT * FROM track_points " +
                "WHERE trackId = :trackId " +
                "AND latitude BETWEEN :minLat AND :maxLat " +
                "AND longitude BETWEEN :minLon AND :maxLon " +
                "AND ((id - :minId) % :stride) = 0 " +
                "ORDER BY id ASC"
    )
    suspend fun getDetailPointsInBounds(
        trackId: Long,
        minId: Long,
        stride: Long,
        minLat: Double,
        maxLat: Double,
        minLon: Double,
        maxLon: Double
    ): List<TrackPoint>

    /**
     * Les points de [trackId] parmi [ids] : les voisins hors zone d'un passage dans la zone
     * visible, pour que le trait qui en sort soit le vrai. Au plus quelques centaines
     * d'identifiants par appel (limite de variables de SQLite).
     */
    @Query("SELECT * FROM track_points WHERE trackId = :trackId AND id IN (:ids) ORDER BY id ASC")
    suspend fun getPointsByIds(trackId: Long, ids: List<Long>): List<TrackPoint>

    /**
     * Emprise de [trackId] par tranches de [size] identifiants comptées depuis [minId], pour
     * les identifiants de [fromId] (compris) à [untilId] (exclu) : voir
     * `TrackRepository.pointBuckets`, qui lit la trace bloc par bloc. D'un seul coup, le
     * regroupement triait toute la trace en mémoire (environ 120 Mo pour 1,5 million de
     * points, mesuré).
     */
    @Query(
        "SELECT (id - :minId) / :size AS bucket, " +
                "MIN(latitude) AS minLat, MAX(latitude) AS maxLat, " +
                "MIN(longitude) AS minLon, MAX(longitude) AS maxLon " +
                "FROM track_points WHERE trackId = :trackId AND id >= :fromId AND id < :untilId " +
                "GROUP BY bucket"
    )
    suspend fun getBucketBounds(
        trackId: Long,
        minId: Long,
        size: Long,
        fromId: Long,
        untilId: Long
    ): List<com.example.data.model.BucketBounds>

    /** Le premier identifiant de [trackId] à partir de [fromId], null s'il n'y en a plus. */
    @Query("SELECT MIN(id) FROM track_points WHERE trackId = :trackId AND id >= :fromId")
    suspend fun getNextPointId(trackId: Long, fromId: Long): Long?

    /** Les points de [trackId] strictement entre [afterId] et [beforeId], dans l'ordre. */
    @Query(
        "SELECT * FROM track_points WHERE trackId = :trackId " +
                "AND id > :afterId AND id < :beforeId ORDER BY id ASC"
    )
    suspend fun getPointsBetween(trackId: Long, afterId: Long, beforeId: Long): List<TrackPoint>

    // ------------------------------------------------------------------
    // Fusion de parcours, entièrement côté base : les points sont recopiés
    // par SQLite sans jamais transiter par la mémoire de l'application.
    // ------------------------------------------------------------------

    @Query("SELECT MAX(id) FROM track_points WHERE trackId = :trackId")
    suspend fun getMaxPointId(trackId: Long): Long?

    /** Retire la marque de rupture du premier point d'un parcours après [afterId]. */
    @Query(
        "UPDATE track_points SET isDiscontinuous = 0 WHERE id = " +
                "(SELECT MIN(id) FROM track_points WHERE trackId = :trackId AND id > :afterId)"
    )
    suspend fun clearFirstPointAfterDiscontinuity(trackId: Long, afterId: Long)

    /** Le point qui précède [beforeId] dans [trackId], ou null s'il n'y en a pas. */
    @Query("SELECT * FROM track_points WHERE trackId = :trackId AND id < :beforeId ORDER BY id DESC LIMIT 1")
    suspend fun getPointBefore(trackId: Long, beforeId: Long): TrackPoint?

    /**
     * Le premier point qui ouvre un tronçon après [afterId], null s'il n'y en a plus : le
     * tronçon de [afterId] finit juste avant lui, ou avec le parcours.
     */
    @Query("SELECT MIN(id) FROM track_points WHERE trackId = :trackId AND id > :afterId AND isDiscontinuous = 1")
    suspend fun getNextBreakId(trackId: Long, afterId: Long): Long?

    /**
     * Le point qui ouvre le tronçon de [pointId] (lui-même, s'il le fait), null si aucune
     * rupture ne le précède : le tronçon part alors du premier point du parcours, qui ne
     * porte pas toujours la marque.
     */
    @Query("SELECT * FROM track_points WHERE trackId = :trackId AND id <= :pointId AND isDiscontinuous = 1 ORDER BY id DESC LIMIT 1")
    suspend fun getSegmentOpening(trackId: Long, pointId: Long): TrackPoint?

    @Query("SELECT * FROM track_points WHERE trackId = :trackId ORDER BY id ASC LIMIT 1")
    suspend fun getFirstPoint(trackId: Long): TrackPoint?

    @Query("SELECT * FROM track_points WHERE trackId = :trackId ORDER BY id DESC LIMIT 1")
    suspend fun getLastPoint(trackId: Long): TrackPoint?

    /** Chaque tracé KML d'origine d'un parcours : son premier point et son nombre de points. */
    @Query("SELECT placemarkId, MIN(id) AS firstId, COUNT(*) AS count FROM track_points WHERE trackId = :trackId GROUP BY placemarkId")
    suspend fun countPointsByPlacemark(trackId: Long): List<PlacemarkCount>

    /** Le dernier point d'un tracé KML d'origine dans le parcours : la fin de ce tracé. */
    @Query("SELECT * FROM track_points WHERE trackId = :trackId AND placemarkId = :placemarkId ORDER BY id DESC LIMIT 1")
    suspend fun getLastPointOfPlacemark(trackId: Long, placemarkId: Long): TrackPoint?

    @Query("SELECT MAX(id) FROM track_points")
    suspend fun getMaxPointIdGlobal(): Long?

    @Query("SELECT COUNT(*) FROM track_points WHERE trackId = :trackId AND id > :afterId")
    suspend fun countPointsAfter(trackId: Long, afterId: Long): Int

    /**
     * Recopie les points de [sourceId] à la fin de [destinationId].
     *
     * Le ORDER BY est indispensable : sans lui le planificateur pourrait parcourir
     * l'index (trackId, latitude) et recopier les points dans l'ordre des latitudes.
     * La borne [maxSourceId] permet de recopier un parcours dans lui-même sans
     * relire les lignes que l'on vient d'écrire.
     */
    @Query(
        "INSERT INTO track_points (trackId, latitude, longitude, altitude, speed, timestamp, isDiscontinuous, segmentColor, placemarkId) " +
                "SELECT :destinationId, latitude, longitude, altitude, speed, timestamp, isDiscontinuous, segmentColor, placemarkId " +
                "FROM track_points WHERE trackId = :sourceId AND id <= :maxSourceId ORDER BY id ASC"
    )
    suspend fun copyPointsInto(destinationId: Long, sourceId: Long, maxSourceId: Long)

    /**
     * Recopie dans [destinationId] les points de [sourceId] dont l'identifiant va de
     * [fromId] inclus à [untilId] exclu. C'est ce qui permet au découpage de verser
     * une tranche du parcours d'origine dans un parcours neuf sans charger un seul
     * point en mémoire.
     *
     * Le `ORDER BY` est indispensable pour la même raison que dans [copyPointsInto] :
     * sans lui, le planificateur peut emprunter l'index (trackId, latitude) et
     * recopier les points dans l'ordre des latitudes plutôt que dans celui du trajet.
     *
     * Pour la dernière tranche, passer `Long.MAX_VALUE` en [untilId].
     */
    @Query(
        "INSERT INTO track_points (trackId, latitude, longitude, altitude, speed, timestamp, isDiscontinuous, segmentColor, placemarkId) " +
                "SELECT :destinationId, latitude, longitude, altitude, speed, timestamp, isDiscontinuous, segmentColor, placemarkId " +
                "FROM track_points WHERE trackId = :sourceId AND id >= :fromId AND id < :untilId ORDER BY id ASC"
    )
    suspend fun copyPointRangeInto(
        destinationId: Long,
        sourceId: Long,
        fromId: Long,
        untilId: Long
    )

    /**
     * Retire la marque de rupture du premier point d'un parcours.
     *
     * Une tranche découpée commence précisément sur le point qui ouvrait un nouveau
     * tronçon : dans son parcours d'origine c'était une rupture, dans le parcours
     * neuf c'est simplement le début du tracé. Laisser la marque ferait ouvrir un
     * tronçon vide avant le premier point.
     */
    @Query(
        "UPDATE track_points SET isDiscontinuous = 0 " +
                "WHERE id = (SELECT MIN(id) FROM track_points WHERE trackId = :trackId)"
    )
    suspend fun clearFirstPointDiscontinuity(trackId: Long)

    /** Marque le premier point inséré après [afterId] comme début d'un nouveau tronçon. */
    @Query(
        "UPDATE track_points SET isDiscontinuous = 1 " +
                "WHERE id = (SELECT MIN(id) FROM track_points WHERE trackId = :trackId AND id > :afterId)"
    )
    suspend fun markFirstPointAfterAsDiscontinuous(trackId: Long, afterId: Long)

    @Query("DELETE FROM track_points WHERE trackId = :trackId AND id <= :maxId")
    suspend fun deletePointsUpTo(trackId: Long, maxId: Long)

    /** Derniers points d'une trace (ordre décroissant), pour reprendre un enregistrement. */
    @Query("SELECT * FROM track_points WHERE trackId = :trackId ORDER BY id DESC LIMIT :limit")
    suspend fun getLastPoints(trackId: Long, limit: Int): List<TrackPoint>

    /** Lecture paginée par clé, pour exporter une trace sans la charger entièrement. */
    @Query("SELECT * FROM track_points WHERE trackId = :trackId AND id > :afterId ORDER BY id ASC LIMIT :limit")
    suspend fun getPointsPage(trackId: Long, afterId: Long, limit: Int): List<TrackPoint>

    // ------------------------------------------------------------------
    // Insertions : ABORT, et surtout pas REPLACE.
    //
    // Toutes les insertions passent un id à 0, donc laissent SQLite l'attribuer : un
    // conflit de clé primaire ne peut pas se produire aujourd'hui. Mais REPLACE
    // signifie DELETE puis INSERT, et track_points est lié à tracks par une clé
    // étrangère ON DELETE CASCADE : le jour où un Track serait réinséré avec un id
    // existant, la suppression implicite emporterait tous ses points. Un parcours de
    // plusieurs millions de points disparaîtrait sans le moindre message.
    //
    // ABORT fait échouer l'insertion à la place. Le piège ne peut plus se refermer.
    // ------------------------------------------------------------------

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertTrack(track: Track): Long

    @Update
    suspend fun updateTrack(track: Track)

    /** « Tout afficher » / « Tout masquer » : une seule écriture pour toute une catégorie. */
    @Query("UPDATE tracks SET isSelectedForMap = :shown WHERE id IN (:trackIds)")
    suspend fun setShownOnMap(trackIds: List<Long>, shown: Boolean)

    /**
     * L'œil d'un parcours : bascule faite par la base elle-même, d'après la valeur
     * qu'elle tient, et non d'après la copie de l'écran. Deux appuis rapprochés lisaient
     * la même copie, pas encore rafraîchie, et affichaient deux fois au lieu de basculer
     * deux fois.
     */
    @Query("UPDATE tracks SET isSelectedForMap = NOT isSelectedForMap WHERE id = :trackId")
    suspend fun toggleShownOnMap(trackId: Long)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertTrackPoint(point: TrackPoint): Long

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertTrackPoints(points: List<TrackPoint>)

    // Variantes bloquantes, utilisées par l'import en flux : le parsing SAX est
    // synchrone et ne peut pas appeler de fonction suspend. À n'appeler que
    // depuis un thread d'arrière-plan.
    @Insert(onConflict = OnConflictStrategy.ABORT)
    fun insertTrackBlocking(track: Track): Long

    @Update
    fun updateTrackBlocking(track: Track)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    fun insertTrackPointsBlocking(points: List<TrackPoint>)

    @Query("DELETE FROM tracks WHERE id = :trackId")
    suspend fun deleteTrack(trackId: Long)

    // ------------------------------------------------------------------
    // Tracés d'un KML importé (voir TrackPlacemark).
    // ------------------------------------------------------------------

    @Insert
    fun insertPlacemarkBlocking(placemark: TrackPlacemark): Long

    /** Les tracés KML auxquels renvoient les points d'un parcours. */
    @Query(
        "SELECT * FROM placemarks WHERE id IN " +
            "(SELECT DISTINCT placemarkId FROM track_points WHERE trackId = :trackId AND placemarkId IS NOT NULL)"
    )
    suspend fun getPlacemarksForTrack(trackId: Long): List<TrackPlacemark>

    @Query("SELECT * FROM placemarks WHERE id IN (SELECT DISTINCT placemarkId FROM track_points WHERE trackId = :trackId AND placemarkId IS NOT NULL)")
    fun getPlacemarksForTrackBlocking(trackId: Long): List<TrackPlacemark>

    /** Des tracés par identifiant (par paquets de 500 au plus : limite de variables de SQLite). */
    @Query("SELECT * FROM placemarks WHERE id IN (:ids)")
    suspend fun getPlacemarksByIds(ids: List<Long>): List<TrackPlacemark>

    /** Retire les tracés auxquels plus aucun point ne renvoie. */
    @Query("DELETE FROM placemarks WHERE id NOT IN (SELECT DISTINCT placemarkId FROM track_points WHERE placemarkId IS NOT NULL)")
    suspend fun deleteOrphanPlacemarks()

    // ------------------------------------------------------------------
    // Corbeille : un parcours supprimé y reste trente jours (voir Track.deletedAt).
    // ------------------------------------------------------------------

    /** Les parcours de la corbeille, du plus récemment supprimé au plus ancien. */
    // `deletedAt = 0` : en cours d'effacement (voir markForErase) — affiché jusqu'au bout.
    @Query("SELECT * FROM tracks WHERE deletedAt IS NOT NULL ORDER BY deletedAt DESC")
    fun getTrashedTracks(): Flow<List<Track>>

    /** Met à la corbeille, et retire de la carte : un parcours supprimé ne s'y dessine plus. */
    @Query("UPDATE tracks SET deletedAt = :now, isSelectedForMap = 0 WHERE id = :trackId")
    suspend fun moveToTrash(trackId: Long, now: Long)

    /**
     * Marque des parcours comme en cours d'effacement, qui prend une quinzaine de
     * secondes sur un gros fichier : `deletedAt` passe à 0, la date la plus ancienne qui
     * soit. La corbeille les montre « en cours d'effacement », sans « Restaurer », jusqu'à
     * ce qu'ils disparaissent ; et si l'application est arrêtée en plein travail, la purge
     * du démarrage ([TrackRepository.purgeTrash]) les reprend, puisque 0 précède toute
     * date d'expiration.
     */
    @Query("UPDATE tracks SET deletedAt = 0, isSelectedForMap = 0 WHERE id IN (:trackIds)")
    suspend fun markForErase(trackIds: List<Long>)

    @Query("SELECT COUNT(*) FROM track_points WHERE trackId IN (:trackIds)")
    suspend fun countPointsOfTracks(trackIds: List<Long>): Long

    // Jamais un parcours en cours d'effacement (deletedAt = 0) : il reviendrait dans
    // l'historique pendant que ses points continuent de partir.
    @Query("UPDATE tracks SET deletedAt = NULL WHERE id = :trackId AND deletedAt > 0")
    suspend fun restoreFromTrash(trackId: Long)

    @Query("DELETE FROM track_points WHERE trackId = :trackId")
    suspend fun deletePointsForTrack(trackId: Long)

    /**
     * Efface au plus [limit] points d'un parcours, et dit combien. Appelé en boucle pour
     * effacer un gros parcours par petites écritures : un seul `DELETE` de plusieurs
     * millions de lignes écrit autant de pages dans le journal WAL, ce qui échoue sur
     * un téléphone presque plein — précisément quand on vide la corbeille pour faire
     * de la place.
     */
    @Query("DELETE FROM track_points WHERE id IN (SELECT id FROM track_points WHERE trackId = :trackId LIMIT :limit)")
    suspend fun deletePointChunk(trackId: Long, limit: Int): Int

    /** Les parcours de la corbeille et leur nombre de points, du plus récent au plus ancien. */
    @Query(
        "SELECT t.id AS trackId, (SELECT COUNT(*) FROM track_points p WHERE p.trackId = t.id) AS pointCount " +
            "FROM tracks t WHERE t.deletedAt IS NOT NULL AND t.deletedAt > 0 ORDER BY t.deletedAt DESC, t.id DESC"
    )
    suspend fun getTrashedPointCounts(): List<TrashedPointCount>

    /** Les parcours de la corbeille mis à la corbeille avant [before]. */
    @Query("SELECT id FROM tracks WHERE deletedAt IS NOT NULL AND deletedAt < :before")
    suspend fun getTrashedIdsBefore(before: Long): List<Long>

    /** Mémorise la pause d'un enregistrement, sans réécrire le reste de la ligne. */
    @Query("UPDATE tracks SET isPaused = :paused WHERE id = :trackId")
    suspend fun setTrackPaused(trackId: Long, paused: Boolean)

    /** Lignes laissées par un import interrompu : voir `Track.IMPORT_PLACEHOLDER_START_TIME`. */
    @Query("DELETE FROM track_points WHERE trackId IN (SELECT id FROM tracks WHERE startTime = ${Track.IMPORT_PLACEHOLDER_START_TIME})")
    fun deleteImportPlaceholderPointsBlocking()

    @Query("DELETE FROM tracks WHERE startTime = ${Track.IMPORT_PLACEHOLDER_START_TIME}")
    fun deleteImportPlaceholdersBlocking()
}

/** Un parcours de la corbeille et son nombre de points (voir [TrackDao.getTrashedPointCounts]). */
data class TrashedPointCount(val trackId: Long, val pointCount: Long)

/** Ligne de [TrackDao.countPointsByPlacemark]. */
data class PlacemarkCount(val placemarkId: Long?, val firstId: Long, val count: Int)
