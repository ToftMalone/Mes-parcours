package com.example.util.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext

/** Empreinte en hexadécimal minuscule, la forme qu'emploie `sha256sum`. */
private fun ByteArray.toHexString(): String =
    joinToString("") { "%02x".format(it) }

/**
 * Téléchargement de l'APK d'une nouvelle version, puis passage de relais à
 * l'installateur d'Android.
 *
 * L'installation silencieuse est impossible pour une application ordinaire : le
 * système affiche toujours son propre écran de confirmation. Tout ce que l'on peut
 * faire, c'est lui présenter le fichier.
 */
object UpdateDownloader {

    private const val TIMEOUT_MS = 15_000
    private const val BUFFER_SIZE = 64 * 1024

    /** Taille au-delà de laquelle un APK est refusé : l'application en fait une vingtaine de Mio. */
    private const val MAX_APK_BYTES = 200L * 1024 * 1024

    /** Place laissée libre après le téléchargement, pour ne jamais remplir le téléphone. */
    private const val FREE_SPACE_MARGIN = 100L * 1024 * 1024

    /**
     * Dossier de destination, dans le stockage **interne** de l'application.
     *
     * Le stockage externe conviendrait par bien des aspects — aucune permission
     * requise, effacé avec l'application — mais il reste modifiable par toute autre
     * application détenant la permission de stockage sur Android 9 et antérieur, que
     * l'on continue de couvrir. Or l'empreinte est vérifiée pendant l'écriture,
     * plusieurs secondes avant que l'utilisateur n'appuie sur « Installer » : dans
     * cet intervalle, un fichier posé là pouvait être remplacé, et la vérification
     * déjà faite ne protégeait plus rien. Android refuse bien un APK signé d'une
     * autre clé **portant le même nom de paquet**, mais un APK au nom de paquet
     * différent s'installerait sans obstacle — validé de confiance par un
     * utilisateur en pleine mise à jour.
     *
     * Le stockage interne, lui, est inaccessible aux autres applications sur toutes
     * les versions d'Android. D'où aussi l'entrée `files-path` de `file_paths.xml` :
     * c'est le FileProvider qui expose ensuite le fichier au seul installateur.
     */
    private fun downloadDir(context: Context): File =
        File(context.filesDir, "updates")

    private fun apkFile(context: Context, update: AvailableUpdate): File? {
        val dir = downloadDir(context)
        if (!dir.exists() && !dir.mkdirs()) return null
        return File(dir, "mes-parcours-${update.versionCode}.apk")
    }

    /**
     * Télécharge l'APK en signalant l'avancement de 0 à 1.
     *
     * Renvoie null si le téléchargement échoue. L'écriture se fait dans un fichier
     * temporaire renommé à la fin : un téléchargement interrompu ne laisse jamais un
     * APK tronqué que l'on tenterait ensuite d'installer.
     */
    suspend fun download(
        context: Context,
        update: AvailableUpdate,
        onProgress: (Float) -> Unit
    ): File? = withContext(Dispatchers.IO) {
        com.example.util.DebugLog.i(LOG_TAG, "Téléchargement de ${update.versionName} (${update.versionCode}) : ${update.apkUrl}")
        /** Abandon noté avec sa raison : sans elle, une mise à jour qui échoue chez l'utilisateur reste inexplicable. */
        fun fail(reason: String): File? {
            com.example.util.DebugLog.w(LOG_TAG, "Téléchargement abandonné : $reason")
            return null
        }
        val target = apkFile(context, update) ?: return@withContext fail("dossier de téléchargement impossible à créer")
        val partial = File(target.parentFile, target.name + ".part")

        var connection: HttpURLConnection? = null
        try {
            connection = (URL(update.apkUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                instanceFollowRedirects = true
            }
            if (connection.responseCode != HttpURLConnection.HTTP_OK) return@withContext fail("réponse ${connection.responseCode}")

            val total = connection.contentLengthLong
            // Taille bornée, annoncée comme reçue : l'empreinte n'est vérifiée qu'à la
            // fin, donc tout ce qu'envoie le serveur est d'abord écrit. Sans borne, un
            // manifeste altéré — ou une réponse en découpage par blocs qui ne finit pas —
            // remplissait le stockage interne, comme la corbeille l'avait déjà fait.
            if (total > MAX_APK_BYTES) return@withContext fail("taille annoncée démesurée : $total octets")
            val needed = (if (total > 0) total else MAX_APK_BYTES) + FREE_SPACE_MARGIN
            val free = target.parentFile?.usableSpace ?: 0L
            if (free < needed) return@withContext fail("place insuffisante : $free octets libres, $needed nécessaires")
            var downloaded = 0L

            // Empreinte calculée pendant l'écriture : relire le fichier ensuite
            // doublerait les entrées-sorties pour rien.
            val digest = MessageDigest.getInstance("SHA-256")

            partial.delete()
            connection.inputStream.use { input ->
                partial.outputStream().use { output ->
                    val buffer = ByteArray(BUFFER_SIZE)
                    while (true) {
                        // Rend le téléchargement annulable : fermer la boîte de
                        // dialogue annule la coroutine, et l'on s'arrête ici.
                        coroutineContext.ensureActive()

                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        digest.update(buffer, 0, read)
                        downloaded += read
                        if (downloaded > MAX_APK_BYTES) throw java.io.IOException("APK démesuré")
                        if (total > 0) onProgress((downloaded.toFloat() / total).coerceIn(0f, 1f))
                    }
                    output.flush()
                }
            }

            // Taille annoncée non respectée : le fichier est incomplet.
            //
            // Ce contrôle ne suffit pas à lui seul : `contentLength` vaut -1 quand le
            // serveur répond en découpage par blocs, et l'on ne saurait alors pas
            // qu'un téléchargement s'est arrêté en route. C'est l'empreinte qui
            // tranche vraiment, quand la publication en annonce une.
            if (total > 0 && partial.length() != total) {
                val received = partial.length()
                partial.delete()
                return@withContext fail("fichier incomplet : $received octets sur $total")
            }

            if (update.sha256 != digest.digest().toHexString()) {
                // Fichier corrompu, tronqué, ou servi par autre chose que la
                // publication attendue : on ne le présente pas à l'installateur.
                partial.delete()
                return@withContext fail("empreinte différente de celle annoncée")
            }

            target.delete()
            if (!partial.renameTo(target)) {
                partial.delete()
                return@withContext fail("renommage impossible")
            }

            // Après le renommage, pas avant : l'analyseur d'archives d'Android n'a
            // à lire qu'un fichier portant l'extension attendue.
            if (!isExpectedApk(context, target, update)) {
                target.delete()
                return@withContext fail("APK refusé (autre application, autre version, ou release absente du téléphone)")
            }
            onProgress(1f)
            com.example.util.DebugLog.i(LOG_TAG, "Téléchargement terminé et vérifié : $downloaded octets")
            target
        } catch (e: Exception) {
            partial.delete()
            if (e is kotlinx.coroutines.CancellationException) {
                com.example.util.DebugLog.i(LOG_TAG, "Téléchargement annulé")
                null
            } else {
                fail("${e.javaClass.simpleName} ${e.message}")
            }
        } finally {
            connection?.disconnect()
        }
    }

    /**
     * L'APK téléchargé est-il bien une mise à jour de **cette** application, dans la
     * version annoncée ?
     *
     * L'empreinte SHA-256 ne répond pas à cette question : elle vient du même
     * `update.json` que l'adresse de l'APK, et quiconque peut remplacer l'un peut
     * remplacer l'autre. Elle écarte un fichier abîmé en route, pas un fichier
     * substitué.
     *
     * Ce qui protège vraiment, c'est la signature : Android refuse une mise à jour
     * signée d'une autre clé — **mais seulement pour un même nom de paquet**. Un APK
     * au nom différent s'installerait comme une seconde application, présentée à un
     * utilisateur qui croit mettre à jour celle-ci. D'où ce contrôle-ci, qui ramène
     * tout fichier accepté dans le cas où Android vérifie lui-même la signature.
     *
     * **Encore faut-il que ce paquet soit déjà installé.** Android ne compare la
     * signature qu'à celle d'une application en place : sur un téléphone qui n'a pas la
     * release — un APK de debug seul, par exemple — l'APK téléchargé s'installait comme
     * une application neuve, signée de n'importe quelle clé. Quiconque prenait la main
     * sur le compte GitHub y faisait ainsi installer **son** application, sans même avoir
     * volé la clé de signature, l'utilisateur croyant mettre à jour « Mes parcours ».
     * Une mise à jour ne vise donc qu'une release présente (`isInstalled`).
     *
     * Le certificat n'est volontairement pas comparé ici : une fois le nom de paquet
     * garanti et la release en place, ce serait refaire le contrôle d'Android, avec le risque — invérifiable
     * sans appareil — qu'une version d'Android ne rende pas la signature d'une
     * archive non installée et fasse refuser à tort toutes les mises à jour.
     *
     * Le numéro de version doit aussi correspondre à celui du manifeste : un APK
     * différent de celui annoncé n'a aucune raison légitime d'être servi.
     *
     * Le nom attendu est celui de la release ([BuildConfig.UPDATE_PACKAGE_NAME]), et
     * non `context.packageName`, qui porte le suffixe `.debug` dans un APK de debug.
     */
    private fun isExpectedApk(context: Context, apk: File, update: AvailableUpdate): Boolean {
        val pm = context.packageManager
        val info = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(apk.path, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageArchiveInfo(apk.path, 0)
            }
        } catch (e: Exception) {
            com.example.util.DebugLog.w(LOG_TAG, "APK illisible par Android", e)
            null
        } ?: return false
        com.example.util.DebugLog.i(
            LOG_TAG,
            "APK téléchargé : paquet ${info.packageName}, version ${PackageInfoCompat.getLongVersionCode(info)}, " +
                "release installée ${isInstalled(pm, BuildConfig.UPDATE_PACKAGE_NAME)}"
        )

        return info.packageName == BuildConfig.UPDATE_PACKAGE_NAME &&
            PackageInfoCompat.getLongVersionCode(info) == update.versionCode.toLong() &&
            isInstalled(pm, BuildConfig.UPDATE_PACKAGE_NAME)
    }

    /** [packageName] est installé : Android comparera alors la signature de la mise à jour à la sienne. */
    private fun isInstalled(pm: PackageManager, packageName: String): Boolean = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(packageName, 0)
        }
        true
    } catch (e: PackageManager.NameNotFoundException) {
        false
    }

    /**
     * Depuis Android 8, installer un APK exige que l'utilisateur ait autorisé cette
     * application précise à installer des applications inconnues.
     */
    fun canRequestInstall(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }

    /** Écran de réglages où accorder cette autorisation. */
    fun unknownSourcesSettingsIntent(context: Context): Intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES)
            .setData(Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /**
     * Intention ouvrant l'installateur système sur l'APK téléchargé.
     *
     * Le fichier est exposé par le FileProvider : passer un `file://` déclencherait
     * une FileUriExposedException depuis Android 7.
     */
    fun installIntent(context: Context, apk: File): Intent {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apk
        )
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    /**
     * Emplacement des téléchargements avant le passage au stockage interne.
     *
     * Une installation mise à jour depuis une version antérieure y garde un APK d'une
     * vingtaine de mégaoctets que plus rien ne viendrait effacer. On le nettoie donc
     * en même temps que les autres, une fois pour toutes.
     */
    private fun legacyDownloadDir(context: Context): File? =
        context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)

    /** Supprime les APK déjà téléchargés : ils ne servent plus après installation. */
    fun clearDownloads(context: Context) {
        for (dir in listOfNotNull(downloadDir(context), legacyDownloadDir(context))) {
            dir.listFiles()
                ?.filter { it.name.startsWith("mes-parcours-") }
                ?.forEach { it.delete() }
        }
    }
}
