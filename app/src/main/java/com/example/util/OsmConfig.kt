package com.example.util

import android.content.Context
import android.preference.PreferenceManager
import com.example.BuildConfig
import org.osmdroid.config.Configuration
import java.io.File

object OsmConfig {
    @Volatile
    private var isInitialized = false

    fun init(context: Context) {
        if (isInitialized) return
        synchronized(this) {
            if (isInitialized) return

            val appContext = context.applicationContext
            val prefs = PreferenceManager.getDefaultSharedPreferences(appContext)
            val config = Configuration.getInstance()

            // 1. Les réglages d'osmdroid, par défaut ou enregistrés, d'abord
            config.load(appContext, prefs)

            // 2. Identité annoncée aux serveurs de tuiles, comme l'exige la politique
            // d'usage d'OpenStreetMap : elle demande une version réelle, pour pouvoir
            // écarter une version précise si elle se comportait mal. Le « 1.0 » figé
            // qui traînait ici n'a jamais correspondu à quoi que ce soit de publié.
            // Sans espace : c'est un jeton de user-agent.
            config.userAgentValue =
                "MesParcours/${BuildConfig.VERSION_NAME} (${appContext.packageName})"

            // 3. Le défaut d'osmdroid (2 téléchargements de tuiles en parallèle) suffisait
            // à peine en Mapnik, dont les tuiles PNG sont légères ; en vue
            // satellite, les tuiles JPEG de Google pèsent bien plus lourd et le même
            // écran plein (souvent 20-40 tuiles) se remplissait alors visiblement au
            // compte-gouttes. De même, le cache mémoire par défaut (9 tuiles au-delà de
            // l'écran) redemandait des tuiles à peine quittées au moindre zoom ou
            // recentrage.
            config.tileDownloadThreads = 10.toShort()
            config.cacheMapTileCount = 24.toShort()

            // 4. Cache des tuiles dans le stockage **interne** (`cacheDir`), après config.load().
            //
            // Il était dans `externalCacheDir`, lisible par toute application ayant la
            // permission de stockage sur Android 9 et antérieur : les tuiles gardées
            // trahissaient les zones consultées, domicile compris. Relevé par trois audits
            // avant d'être corrigé. L'ancien dossier est effacé une fois, hors du fil
            // principal : il peut peser des centaines de mégaoctets.
            appContext.externalCacheDir?.let { external ->
                val legacy = File(external, "osmdroid")
                if (legacy.exists()) Thread({ legacy.deleteRecursively() }, "ménage-tuiles").start()
            }
            val osmdroidBasePath = tileCacheDir(appContext)
            val osmdroidTileCache = File(osmdroidBasePath, "tiles")

            if (!osmdroidBasePath.exists()) {
                osmdroidBasePath.mkdirs()
            }
            if (!osmdroidTileCache.exists()) {
                osmdroidTileCache.mkdirs()
            }

            config.osmdroidBasePath = osmdroidBasePath
            config.osmdroidTileCache = osmdroidTileCache

            // 5. Mémorise les chemins de configuration dans les préférences
            config.save(appContext, prefs)

            isInitialized = true
        }
    }

    /** Dossier d'osmdroid (cache de tuiles compris), interne à l'application. */
    fun tileCacheDir(context: Context): File = File(context.applicationContext.cacheDir, "osmdroid")
}
