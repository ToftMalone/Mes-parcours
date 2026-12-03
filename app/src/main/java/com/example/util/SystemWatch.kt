package com.example.util

import android.Manifest
import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.Application
import android.app.ApplicationExitInfo
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.GnssStatus
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.content.ContextCompat
import java.util.concurrent.atomic.AtomicLong
import kotlin.concurrent.thread

/**
 * Ce que le journal relève **du téléphone lui-même**, en plus de ce que fait
 * l'application : demandé par l'auteur, « très très très verbeux ». Chaque point répond
 * à une question qu'un journal de l'application seule laissait sans réponse :
 *
 * - **Pourquoi le processus précédent s'est arrêté** (`ApplicationExitInfo`, Android 11+) :
 *   tué par manque de mémoire, gelé (« L'application ne répond pas »), arrêté par
 *   l'utilisateur, mis à jour… Le journal ne voyait jusqu'ici qu'un nouveau
 *   « Démarrage du processus », sans savoir ce qui avait précédé. Un plantage Java est
 *   déjà écrit par le journal lui-même ; un gel, un plantage natif ou un arrêt par
 *   Android ne l'étaient pas.
 * - **Fil principal bloqué** : un chien de garde le relance chaque seconde et, s'il
 *   ne répond plus depuis deux secondes, note où il est arrêté (pile d'appels). C'est
 *   la cause d'un « ça a figé », que rien ne notait.
 * - **État du téléphone qui change** : GPS coupé ou rallumé, économie d'énergie, mise
 *   en veille profonde (Doze), écran, charge, batterie (tous les 5 %), mode avion,
 *   heure ou fuseau, langue, réseau (Wi-Fi, données, connexion réelle ou non),
 *   échauffement. Un enregistrement qui s'arrête, une carte qui reste blanche, une mise à
 *   jour qui échoue s'expliquent souvent par là.
 * - **Autorisations et restrictions** (localisation précise, approximative, en
 *   arrière-plan, notifications, optimisation de la batterie, restriction d'arrière-plan,
 *   compartiment de veille d'Android, installation d'applications) : relevées à chaque
 *   retour au premier plan, notées quand elles ont changé.
 * - **Satellites** pendant l'enregistrement ([GnssWatch]) : visibles, utilisés, qualité
 *   du signal, toutes les trente secondes et à chaque perte ou retour du positionnement.
 *
 * Rien de tout cela ne tourne sous Robolectric (tests) : un fil de surveillance et des
 * récepteurs par application créée, soit des centaines sur une suite de tests.
 */
object SystemWatch {

    private const val TAG = "Système"

    private val isRobolectric = Build.FINGERPRINT == "robolectric"

    fun install(app: Application) {
        if (isRobolectric) return
        runCatching { logExitReasons(app) }.onFailure { DebugLog.w(TAG, "Raisons d'arrêt illisibles", it) }
        runCatching { startMainThreadWatchdog() }.onFailure { DebugLog.w(TAG, "Chien de garde impossible", it) }
        runCatching { registerSystemReceivers(app) }.onFailure { DebugLog.w(TAG, "Récepteurs système impossibles", it) }
        runCatching { registerNetworkCallback(app) }.onFailure { DebugLog.w(TAG, "Suivi du réseau impossible", it) }
        runCatching { registerThermalListener(app) }.onFailure { DebugLog.w(TAG, "Suivi de la température impossible", it) }
    }

    // ------------------------------------------------------------ Arrêts précédents

    private fun logExitReasons(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        val am = context.getSystemService(ActivityManager::class.java) ?: return
        val prefs = context.getSharedPreferences("journal_systeme", Context.MODE_PRIVATE)
        val lastSeen = prefs.getLong("dernier_arret_note", 0L)
        val exits = am.getHistoricalProcessExitReasons(context.packageName, 0, 10)
            .filter { it.timestamp > lastSeen }
            .sortedBy { it.timestamp }
        for (exit in exits) {
            val when_ = java.text.SimpleDateFormat("dd/MM HH:mm:ss", java.util.Locale.FRANCE).format(java.util.Date(exit.timestamp))
            val line = "Arrêt précédent du processus le $when_ : ${reasonName(exit.reason)}" +
                (exit.description?.let { " — $it" } ?: "") +
                ", importance ${exit.importance}, mémoire ${exit.pss / 1024} Mo (pss) / ${exit.rss / 1024} Mo (rss)"
            val serious = exit.reason in setOf(
                ApplicationExitInfo.REASON_ANR, ApplicationExitInfo.REASON_CRASH,
                ApplicationExitInfo.REASON_CRASH_NATIVE, ApplicationExitInfo.REASON_LOW_MEMORY,
                ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE, ApplicationExitInfo.REASON_INITIALIZATION_FAILURE
            )
            if (serious) DebugLog.w(TAG, line) else DebugLog.i(TAG, line)
            // Un gel joint la pile de chaque fil au moment où Android l'a constaté :
            // celle du fil principal dit ce qui bloquait.
            if (exit.reason == ApplicationExitInfo.REASON_ANR) {
                runCatching {
                    exit.traceInputStream?.bufferedReader()?.use { reader ->
                        val trace = reader.lineSequence().take(80).joinToString("\n")
                        DebugLog.w(TAG, "Piles au moment du gel :\n$trace")
                    }
                }
            }
        }
        exits.maxOfOrNull { it.timestamp }?.let { prefs.edit().putLong("dernier_arret_note", it).apply() }
    }

    private fun reasonName(reason: Int): String = when (reason) {
        ApplicationExitInfo.REASON_EXIT_SELF -> "arrêt par l'application elle-même"
        ApplicationExitInfo.REASON_SIGNALED -> "tué par un signal du système"
        ApplicationExitInfo.REASON_LOW_MEMORY -> "TUÉ PAR MANQUE DE MÉMOIRE"
        ApplicationExitInfo.REASON_CRASH -> "PLANTAGE (Java)"
        ApplicationExitInfo.REASON_CRASH_NATIVE -> "PLANTAGE NATIF"
        ApplicationExitInfo.REASON_ANR -> "GEL (« l'application ne répond pas »)"
        ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "échec au démarrage"
        ApplicationExitInfo.REASON_PERMISSION_CHANGE -> "autorisation retirée"
        ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "trop de ressources consommées"
        ApplicationExitInfo.REASON_USER_REQUESTED -> "arrêt demandé par l'utilisateur (Forcer l'arrêt…)"
        ApplicationExitInfo.REASON_USER_STOPPED -> "arrêté par l'utilisateur"
        ApplicationExitInfo.REASON_DEPENDENCY_DIED -> "un composant dont elle dépend s'est arrêté"
        ApplicationExitInfo.REASON_OTHER -> "autre raison du système"
        ApplicationExitInfo.REASON_FREEZER -> "gelée par le système en arrière-plan"
        ApplicationExitInfo.REASON_PACKAGE_STATE_CHANGE -> "application désactivée ou modifiée"
        ApplicationExitInfo.REASON_PACKAGE_UPDATED -> "mise à jour de l'application"
        else -> "raison inconnue ($reason)"
    }

    // ------------------------------------------------------------ Fil principal

    private fun startMainThreadWatchdog() {
        val main = Handler(Looper.getMainLooper())
        val lastBeat = AtomicLong(SystemClock.uptimeMillis())
        thread(name = "Chien de garde", isDaemon = true, priority = Thread.MIN_PRIORITY) {
            var blockedSince = -1L
            while (true) {
                main.post { lastBeat.set(SystemClock.uptimeMillis()) }
                // uptimeMillis s'arrête quand le téléphone dort : une veille ne passe
                // jamais pour un blocage.
                val before = SystemClock.uptimeMillis()
                Thread.sleep(1_000L)
                // Mais il continue quand Android **gèle le processus** en arrière-plan
                // (Android 11+) : au dégel, ce fil et le fil principal repartent
                // ensemble, avec un dernier battement vieux de plusieurs minutes. Sans
                // cette garde, chaque retour au premier plan notait un faux « BLOQUÉ »,
                // pile du fil principal au repos à l'appui — de quoi lancer un diagnostic
                // sur un gel qui n'a jamais eu lieu. Une pause qui a duré bien plus que
                // demandé dit que ce fil a été suspendu lui aussi : on repart de zéro.
                if (SystemClock.uptimeMillis() - before > 1_500L) {
                    lastBeat.set(SystemClock.uptimeMillis())
                    continue
                }
                val beat = lastBeat.get()
                val silence = SystemClock.uptimeMillis() - beat
                if (silence >= 2_000L) {
                    if (blockedSince < 0) {
                        blockedSince = beat
                        val stack = Looper.getMainLooper().thread.stackTrace.take(40)
                            .joinToString("\n") { "    à $it" }
                        DebugLog.w("Fil principal", "BLOQUÉ depuis $silence ms (l'écran ne répond plus). Il est ici :\n$stack")
                    }
                } else if (blockedSince >= 0) {
                    DebugLog.w("Fil principal", "Débloqué, après ${beat - blockedSince} ms")
                    blockedSince = -1L
                }
            }
        }
    }

    // ------------------------------------------------------------ État du téléphone

    private var lastBatteryStep = -1

    private fun registerSystemReceivers(context: Context) {
        val filter = IntentFilter().apply {
            addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
            addAction(PowerManager.ACTION_DEVICE_IDLE_MODE_CHANGED)
            addAction(LocationManager.PROVIDERS_CHANGED_ACTION)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
            addAction(Intent.ACTION_BATTERY_LOW)
            addAction(Intent.ACTION_BATTERY_OKAY)
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(Intent.ACTION_AIRPLANE_MODE_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_LOCALE_CHANGED)
            addAction(Intent.ACTION_DEVICE_STORAGE_LOW)
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                val power = c.getSystemService(PowerManager::class.java)
                when (intent.action) {
                    PowerManager.ACTION_POWER_SAVE_MODE_CHANGED ->
                        DebugLog.i(TAG, "Économie d'énergie : ${onOff(power?.isPowerSaveMode)}")
                    PowerManager.ACTION_DEVICE_IDLE_MODE_CHANGED ->
                        DebugLog.i(TAG, "Veille profonde (Doze) : ${onOff(power?.isDeviceIdleMode)}")
                    LocationManager.PROVIDERS_CHANGED_ACTION -> DebugLog.i(TAG, "Localisation du téléphone : ${locationState(c)}")
                    Intent.ACTION_SCREEN_ON -> DebugLog.i(TAG, "Écran allumé")
                    Intent.ACTION_SCREEN_OFF -> DebugLog.i(TAG, "Écran éteint")
                    Intent.ACTION_USER_PRESENT -> DebugLog.i(TAG, "Téléphone déverrouillé")
                    Intent.ACTION_POWER_CONNECTED -> DebugLog.i(TAG, "Chargeur branché")
                    Intent.ACTION_POWER_DISCONNECTED -> DebugLog.i(TAG, "Chargeur débranché")
                    Intent.ACTION_BATTERY_LOW -> DebugLog.w(TAG, "Batterie faible")
                    Intent.ACTION_BATTERY_OKAY -> DebugLog.i(TAG, "Batterie de nouveau suffisante")
                    Intent.ACTION_BATTERY_CHANGED -> {
                        val level = intent.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1)
                        val scale = intent.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, 100)
                        if (level < 0 || scale <= 0) return
                        val percent = level * 100 / scale
                        // Noté par pas de 5 % : cette diffusion arrive à chaque variation
                        // de tension ou de température.
                        val step = percent / 5
                        if (step != lastBatteryStep) {
                            lastBatteryStep = step
                            val temp = intent.getIntExtra(android.os.BatteryManager.EXTRA_TEMPERATURE, 0) / 10f
                            DebugLog.d(TAG, "Batterie : $percent %, ${temp} °C")
                        }
                    }
                    Intent.ACTION_AIRPLANE_MODE_CHANGED ->
                        DebugLog.i(TAG, "Mode avion : ${onOff(intent.getBooleanExtra("state", false))}")
                    Intent.ACTION_TIMEZONE_CHANGED -> DebugLog.i(TAG, "Fuseau horaire changé : ${java.util.TimeZone.getDefault().id}")
                    Intent.ACTION_TIME_CHANGED -> DebugLog.i(TAG, "Heure du téléphone changée à la main ou par le réseau")
                    Intent.ACTION_LOCALE_CHANGED -> DebugLog.i(TAG, "Langue du téléphone changée : ${java.util.Locale.getDefault()}")
                    @Suppress("DEPRECATION")
                    Intent.ACTION_DEVICE_STORAGE_LOW -> DebugLog.w(TAG, "Stockage du téléphone presque plein")
                }
            }
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        DebugLog.i(TAG, "Au démarrage : localisation ${locationState(context)}, économie d'énergie " +
            onOff(context.getSystemService(PowerManager::class.java)?.isPowerSaveMode))
    }

    private fun onOff(value: Boolean?) = when (value) {
        true -> "activée"
        false -> "désactivée"
        null -> "inconnue"
    }

    /** GPS et localisation par le réseau, tels que les réglages d'Android les laissent. */
    fun locationState(context: Context): String {
        val lm = context.getSystemService(LocationManager::class.java) ?: return "inconnue"
        fun provider(name: String) = runCatching { lm.isProviderEnabled(name) }.getOrDefault(false)
        val global = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) lm.isLocationEnabled.toString() else "?"
        return "générale $global, GPS ${provider(LocationManager.GPS_PROVIDER)}, réseau ${provider(LocationManager.NETWORK_PROVIDER)}"
    }

    @SuppressLint("MissingPermission")
    private fun registerNetworkCallback(context: Context) {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return
        var lastDescription = ""
        cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) = DebugLog.i(TAG, "Réseau disponible")
            override fun onLost(network: Network) {
                lastDescription = ""
                DebugLog.w(TAG, "Réseau perdu : plus de connexion (tuiles de carte et mises à jour impossibles)")
            }
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                val kind = when {
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "données mobiles"
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
                    else -> "autre"
                }
                val description = "$kind, Internet joignable ${caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)}, " +
                    "non facturé ${caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)}"
                // Les capacités se republient souvent à l'identique (débit estimé) :
                // seul un changement réel est noté.
                if (description != lastDescription) {
                    lastDescription = description
                    DebugLog.i(TAG, "Réseau : $description")
                }
            }
            override fun onBlockedStatusChanged(network: Network, blocked: Boolean) =
                DebugLog.i(TAG, "Réseau bloqué pour l'application (économiseur de données, restriction) : $blocked")
        })
    }

    private fun registerThermalListener(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        val power = context.getSystemService(PowerManager::class.java) ?: return
        power.addThermalStatusListener { status ->
            val name = when (status) {
                PowerManager.THERMAL_STATUS_NONE -> "normale"
                PowerManager.THERMAL_STATUS_LIGHT -> "légèrement chaud"
                PowerManager.THERMAL_STATUS_MODERATE -> "chaud"
                PowerManager.THERMAL_STATUS_SEVERE -> "TRÈS CHAUD (le téléphone ralentit)"
                PowerManager.THERMAL_STATUS_CRITICAL -> "CRITIQUE"
                PowerManager.THERMAL_STATUS_EMERGENCY -> "URGENCE"
                PowerManager.THERMAL_STATUS_SHUTDOWN -> "ARRÊT IMMINENT"
                else -> "inconnue ($status)"
            }
            if (status >= PowerManager.THERMAL_STATUS_SEVERE) DebugLog.w(TAG, "Température : $name")
            else DebugLog.i(TAG, "Température : $name")
        }
    }

    // ------------------------------------------------------------ Autorisations

    private var lastPermissions = ""

    /**
     * Autorisations et restrictions de l'application. Appelé à chaque retour au premier
     * plan ; noté au premier appel, puis seulement quand quelque chose a changé — une
     * autorisation retirée dans les réglages d'Android entre deux ouvertures.
     */
    fun logPermissionsIfChanged(context: Context) {
        if (isRobolectric) return
        val description = runCatching { permissions(context) }.getOrElse { "illisibles (${it.javaClass.simpleName})" }
        if (description == lastPermissions) return
        lastPermissions = description
        DebugLog.i("Autorisations", description)
    }

    private fun permissions(context: Context): String {
        fun granted(permission: String) =
            ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
        val parts = mutableListOf(
            "localisation précise ${granted(Manifest.permission.ACCESS_FINE_LOCATION)}",
            "approximative ${granted(Manifest.permission.ACCESS_COARSE_LOCATION)}"
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            parts += "en arrière-plan (« Toujours ») ${granted(Manifest.permission.ACCESS_BACKGROUND_LOCATION)}"
        }
        parts += "notifications ${androidx.core.app.NotificationManagerCompat.from(context).areNotificationsEnabled()}"
        val power = context.getSystemService(PowerManager::class.java)
        parts += "batterie non optimisée ${power?.isIgnoringBatteryOptimizations(context.packageName)}"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val am = context.getSystemService(ActivityManager::class.java)
            parts += "arrière-plan restreint ${am?.isBackgroundRestricted}"
            val usage = context.getSystemService(android.app.usage.UsageStatsManager::class.java)
            parts += "compartiment de veille ${usage?.appStandbyBucket?.let(::bucketName)}"
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            parts += "installation d'applications ${context.packageManager.canRequestPackageInstalls()}"
        }
        parts += "localisation du téléphone : ${locationState(context)}"
        return parts.joinToString(", ")
    }

    private fun bucketName(bucket: Int) = when (bucket) {
        android.app.usage.UsageStatsManager.STANDBY_BUCKET_ACTIVE -> "actif"
        android.app.usage.UsageStatsManager.STANDBY_BUCKET_WORKING_SET -> "usage fréquent"
        android.app.usage.UsageStatsManager.STANDBY_BUCKET_FREQUENT -> "usage régulier"
        android.app.usage.UsageStatsManager.STANDBY_BUCKET_RARE -> "RARE (tâches de fond retardées)"
        45 -> "RESTREINT (tâches de fond très limitées)"
        else -> "inconnu ($bucket)"
    }
}

/**
 * Satellites pendant l'enregistrement : combien sont visibles, combien servent à la
 * position, et la force de leur signal (C/N0, en dB-Hz : au-dessus de 30, bon ; sous 20,
 * mauvais). Noté toutes les trente secondes, et à chaque perte ou retour du
 * positionnement : de quoi distinguer, après coup, un trou dans le tracé dû au ciel
 * (forêt, vallée, tunnel) d'un trou dû à l'application.
 */
object GnssWatch {
    private var callback: GnssStatus.Callback? = null
    private var lastLog = 0L

    @SuppressLint("MissingPermission")
    fun start(context: Context) {
        if (callback != null || Build.FINGERPRINT == "robolectric") return
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return
        val lm = context.getSystemService(LocationManager::class.java) ?: return
        val cb = object : GnssStatus.Callback() {
            override fun onStarted() = DebugLog.i("Satellites", "Récepteur GNSS démarré")
            override fun onStopped() = DebugLog.i("Satellites", "Récepteur GNSS arrêté")
            override fun onFirstFix(ttffMillis: Int) = DebugLog.i("Satellites", "Première position obtenue en ${ttffMillis / 1000.0} s")
            override fun onSatelliteStatusChanged(status: GnssStatus) {
                val now = SystemClock.elapsedRealtime()
                if (now - lastLog < 30_000L) return
                lastLog = now
                var used = 0
                var cn0Sum = 0f
                for (i in 0 until status.satelliteCount) {
                    if (status.usedInFix(i)) {
                        used++
                        cn0Sum += status.getCn0DbHz(i)
                    }
                }
                val quality = if (used > 0) "%.0f".format(java.util.Locale.FRANCE, cn0Sum / used) else "—"
                DebugLog.d("Satellites", "${status.satelliteCount} visibles, $used utilisés, signal moyen $quality dB-Hz")
            }
        }
        runCatching {
            lm.registerGnssStatusCallback(cb, Handler(Looper.getMainLooper()))
            callback = cb
        }.onFailure { DebugLog.w("Satellites", "Suivi des satellites impossible", it) }
    }

    fun stop(context: Context) {
        val cb = callback ?: return
        callback = null
        runCatching { context.getSystemService(LocationManager::class.java)?.unregisterGnssStatusCallback(cb) }
    }
}
