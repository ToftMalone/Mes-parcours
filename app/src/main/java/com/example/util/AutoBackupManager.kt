package com.example.util

import com.example.R
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.Toast
import androidx.core.app.NotificationCompat
import com.example.data.local.AppDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object AutoBackupManager {
    private const val TAG = "AutoBackupManager"
    private const val CHANNEL_ID = "auto_backup_channel"
    private const val NOTIFICATION_ID = 8801

    fun performAutoBackup(context: Context, trackId: Long) {
        com.example.util.DebugLog.d("Sauvegarde", "performAutoBackup(trackId=$trackId)")
        if (!AutoBackupPreferences.isAutoBackupEnabled(context)) {
            Log.d(TAG, "Auto backup is disabled in settings")
            com.example.util.DebugLog.d("Sauvegarde", "Sauvegarde automatique désactivée dans les réglages")
            return
        }

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val db = AppDatabase.getInstance(context)
                val track = db.trackDao.getTrackById(trackId) ?: return@launch

                val startTime = if (track.startTime > 0) track.startTime else System.currentTimeMillis()
                val dateFormat = SimpleDateFormat("yyyy-MM-dd_HH'h'mm", Locale.US)
                val dateStr = dateFormat.format(Date(startTime))
                val baseFileName = "Mes_parcours_$dateStr"

                val isGpx = AutoBackupPreferences.isFormatGpx(context)
                val isKml = AutoBackupPreferences.isFormatKml(context)

                if (!isGpx && !isKml) return@launch

                val formatsList = mutableListOf<String>()
                if (isGpx) formatsList.add("GPX")
                if (isKml) formatsList.add("KML")

                var localSuccess = false

                // Les points sont relus page par page et écrits au fil de l'eau : une
                // trace très dense est sauvegardée intégralement sans saturer la mémoire.

                // 1. Export GPX s'il est demandé
                if (isGpx) {
                    val ok = MediaStoreExporter.saveToLocalDownloadsStreaming(
                        context = context,
                        fileName = "$baseFileName.gpx",
                        mimeType = "application/gpx+xml"
                    ) { out ->
                        val writer = Exporter.GpxWriter(out)
                        writer.start(track)
                        forEachPointOf(db, trackId, null) { writer.add(it) }
                        writer.finish()
                    }
                    if (ok) localSuccess = true
                }

                // 2. Export KML s'il est demandé
                if (isKml) {
                    val ok = MediaStoreExporter.saveToLocalDownloadsStreaming(
                        context = context,
                        fileName = "$baseFileName.kml",
                        mimeType = "application/vnd.google-earth.kml+xml"
                    ) { out ->
                        Exporter.writeKml(
                            out,
                            track,
                            db.trackDao.getPlacemarksForTrackBlocking(trackId).associateBy { it.id },
                            TrackStylePreferences.getThicknessDp(context)
                        ) { range, action -> forEachPointOf(db, trackId, range, action) }
                    }
                    if (ok) localSuccess = true
                }

                if (localSuccess) {
                    val formatsStr = formatsList.joinToString(", ")
                    val summaryMsg = context.getString(R.string.autobackup_summary, formatsStr)
                    Log.d(TAG, summaryMsg)
                    com.example.util.DebugLog.d("Sauvegarde", summaryMsg)

                    withContext(Dispatchers.Main) {
                        showToastAndNotification(context, summaryMsg)
                    }
                }

            } catch (e: Exception) {
                android.util.Log.e(TAG, "Error performing auto backup", e)
                com.example.util.DebugLog.e("Sauvegarde", "Échec de la sauvegarde automatique", e)
            }
        }
    }

    /** Parcourt tous les points d'une trace, page par page. */
    private suspend fun forEachPointOf(
        db: AppDatabase,
        trackId: Long,
        /** Seulement les points dont l'identifiant est dans cette plage ; null : tous. */
        range: LongRange?,
        action: (com.example.data.model.TrackPoint) -> Unit
    ) {
        if (range == null) com.example.util.DebugLog.d("Sauvegarde", "forEachPointOf(db=$db, trackId=$trackId)")
        var afterId = range?.let { it.first - 1 } ?: 0L
        val lastId = range?.last ?: Long.MAX_VALUE
        while (true) {
            val page = db.trackDao.getPointsPage(trackId, afterId, 2_000)
            if (page.isEmpty()) break
            for (point in page) {
                if (point.id > lastId) return
                action(point)
            }
            afterId = page.last().id
        }
    }

    private fun showToastAndNotification(context: Context, message: String) {
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        }

        try {
            val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    context.getString(R.string.autobackup_channel_name),
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = context.getString(R.string.autobackup_channel_description)
                }
                notificationManager.createNotificationChannel(channel)
            }

            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_menu_save)
                .setContentTitle(context.getString(R.string.autobackup_done_title))
                .setContentText(message)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setAutoCancel(true)
                .build()

            notificationManager.notify(NOTIFICATION_ID, notification)
        } catch (e: Exception) {
            android.util.Log.e(TAG, "Error showing notification", e)
            com.example.util.DebugLog.e("Sauvegarde", "Échec de la notification de sauvegarde", e)
        }
    }
}
