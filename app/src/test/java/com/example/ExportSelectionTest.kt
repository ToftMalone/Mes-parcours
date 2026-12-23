package com.example

import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsProvider
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.model.Track
import com.example.data.model.TrackPoint
import com.example.data.repository.TrackRepository
import com.example.ui.component.DockReservedHeight
import com.example.ui.screen.HistoryTab
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.TrackViewModel
import com.example.ui.viewmodel.exportFileNames
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Export de la sélection de l'historique, demandé par l'auteur : un parcours en GPX ou en
 * KML comme depuis sa fiche, plusieurs dans une archive ZIP ou en un fichier chacun dans
 * un dossier. Les fichiers doivent contenir tous les points (invariant 3), ne jamais
 * s'écraser entre parcours du même nom, et un échec ne doit pas laisser d'archive
 * tronquée.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = RobolectricDeviceQualifiers.Pixel8, sdk = [34])
class ExportSelectionTest {

    @get:Rule val compose = androidx.compose.ui.test.junit4.createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var repository: TrackRepository
    private lateinit var viewModel: TrackViewModel
    private val jobs = mutableListOf<kotlinx.coroutines.Job>()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        repository = TrackRepository.createForTesting(db)
        viewModel = TrackViewModel(repository, context)
    }

    @After
    fun tearDown() {
        jobs.forEach { it.cancel() }
        viewModel.viewModelScope.cancel()
    }

    /** Un parcours de [points] points nommé [name]. */
    private fun track(name: String, points: Int, offset: Int): Track = runBlocking {
        val start = 1_790_500_000_000L - offset * 86_400_000L
        val id = db.trackDao.insertTrack(
            Track(name = name, startTime = start, endTime = start + 3_600_000, totalDistance = 5_000.0, duration = 3_600)
        )
        db.trackDao.insertTrackPoints((0 until points).map { i ->
            TrackPoint(
                trackId = id,
                latitude = 45.76 + offset + i * 0.0006,
                longitude = 1.86 + i * 0.0003,
                altitude = 650.0 + i,
                timestamp = start + i * 1_000L
            )
        })
        db.trackDao.getTrackById(id)!!
    }

    /** Lance l'export et attend son issue : le nombre de fichiers, ou le message d'erreur. */
    private fun export(uri: android.net.Uri, tracks: List<Track>, format: TrackViewModel.ExportFormat, asZip: Boolean): Pair<Int?, String?> {
        var done: Int? = null
        var error: String? = null
        var finished = false
        viewModel.exportTracks(context, uri, tracks, format, asZip,
            onSuccess = { done = it; finished = true },
            onError = { error = it; finished = true })
        val deadline = System.currentTimeMillis() + 20_000
        while (!finished && System.currentTimeMillis() < deadline) {
            shadowOf(android.os.Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        assertTrue("l'export n'a pas fini", finished)
        assertNull("l'avancement reste affiché", viewModel.selectionExport.value)
        return done to error
    }

    @Test
    fun les_noms_sont_nettoyes_et_ne_se_repetent_jamais() {
        assertEquals(
            listOf("Sortie.gpx", "Sortie (2).gpx", "sortie (3).gpx", "a_b_c.gpx", "parcours.gpx", "Tour_du_lac.gpx"),
            exportFileNames(listOf("Sortie", "Sortie", "sortie", "a/b:c", "  ", "Tour du lac"), ".gpx")
        )
    }

    @Test
    fun l_archive_zip_contient_chaque_parcours_entier() {
        val tracks = listOf(track("Sortie", 2_500, 0), track("Sortie", 40, 1), track("Lac", 7, 2))
        val file = File(context.cacheDir, "export.zip")
        val (count, error) = export(android.net.Uri.fromFile(file), tracks, TrackViewModel.ExportFormat.GPX, asZip = true)
        assertNull(error)
        assertEquals(3, count)
        val entries = linkedMapOf<String, String>()
        java.util.zip.ZipInputStream(file.inputStream()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                entries[entry.name] = zip.readBytes().toString(Charsets.UTF_8)
            }
        }
        assertEquals(listOf("Sortie.gpx", "Sortie (2).gpx", "Lac.gpx"), entries.keys.toList())
        assertEquals(listOf(2_500, 40, 7), entries.values.map { Regex("<trkpt ").findAll(it).count() })
        entries.values.forEach { assertTrue(it.trimEnd().endsWith("</gpx>")) }
    }

    @Test
    fun l_archive_kml_garde_le_format_kml() {
        val tracks = listOf(track("Un", 12, 0), track("Deux", 9, 1))
        val file = File(context.cacheDir, "export_kml.zip")
        val (count, _) = export(android.net.Uri.fromFile(file), tracks, TrackViewModel.ExportFormat.KML, asZip = true)
        assertEquals(2, count)
        val names = mutableListOf<String>()
        java.util.zip.ZipInputStream(file.inputStream()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                names += entry.name
                assertTrue(zip.readBytes().toString(Charsets.UTF_8).trimEnd().endsWith("</kml>"))
            }
        }
        assertEquals(listOf("Un.kml", "Deux.kml"), names)
    }

    /** Installe le fournisseur factice sur un dossier vide, et le renvoie. */
    private fun documents(failing: Set<String> = emptySet()): File {
        val root = File(context.cacheDir, "dossier").apply { deleteRecursively(); mkdirs() }
        FakeDocuments.root = root
        FakeDocuments.failing = failing
        // Un fournisseur de documents doit être exporté et protégé par MANAGE_DOCUMENTS,
        // comme ceux d'Android.
        Robolectric.buildContentProvider(FakeDocuments::class.java).create(
            android.content.pm.ProviderInfo().apply {
                authority = FakeDocuments.AUTHORITY
                exported = true
                grantUriPermissions = true
                readPermission = android.Manifest.permission.MANAGE_DOCUMENTS
                writePermission = android.Manifest.permission.MANAGE_DOCUMENTS
            }
        )
        return root
    }

    @Test
    fun les_fichiers_separes_vont_dans_le_dossier_choisi() {
        val root = documents()
        val tree = DocumentsContract.buildTreeDocumentUri(FakeDocuments.AUTHORITY, "racine")
        val tracks = listOf(track("Sortie", 30, 0), track("Sortie", 20, 1))
        val (count, error) = export(tree, tracks, TrackViewModel.ExportFormat.GPX, asZip = false)
        assertNull(error)
        assertEquals(2, count)
        assertEquals(setOf("Sortie.gpx", "Sortie (2).gpx"), root.list()!!.toSet())
        assertEquals(30, Regex("<trkpt ").findAll(File(root, "Sortie.gpx").readText()).count())
        assertEquals(20, Regex("<trkpt ").findAll(File(root, "Sortie (2).gpx").readText()).count())
    }

    @Test
    fun un_echec_dans_un_dossier_ne_laisse_que_les_fichiers_entiers() {
        val root = documents(failing = setOf("Deux.gpx"))
        val tree = DocumentsContract.buildTreeDocumentUri(FakeDocuments.AUTHORITY, "racine")
        val tracks = listOf(track("Un", 30, 0), track("Deux", 20, 1), track("Trois", 10, 2))
        val (count, error) = export(tree, tracks, TrackViewModel.ExportFormat.GPX, asZip = false)
        assertNull(count)
        assertTrue("l'échec n'est pas signalé", error != null)
        // Le premier reste entier, celui qui a échoué est effacé, le troisième n'est pas tenté.
        assertEquals(setOf("Un.gpx"), root.list()!!.toSet())
        assertNull(viewModel.exportingTrackId.value)
    }

    @Test
    fun une_archive_qui_echoue_est_effacee() {
        val root = documents(failing = setOf("export.zip"))
        File(root, "export.zip").createNewFile()
        val doc = DocumentsContract.buildDocumentUri(FakeDocuments.AUTHORITY, "export.zip")
        val (count, error) = export(doc, listOf(track("Un", 3_000, 0), track("Deux", 20, 1)), TrackViewModel.ExportFormat.GPX, asZip = true)
        assertNull(count)
        assertTrue("l'échec n'est pas signalé", error != null)
        assertFalse("l'archive inachevée est restée", File(root, "export.zip").exists())
    }

    @Test
    fun un_nom_trop_long_n_est_pas_coupe_au_milieu_d_un_emoji() {
        val name = exportFileNames(listOf("a".repeat(119) + "\uD83D\uDEB2"), ".gpx").single()
        assertEquals("a".repeat(119) + ".gpx", name)
    }

    @Test
    fun l_export_d_un_seul_parcours_qui_echoue_est_efface() {
        val root = documents(failing = setOf("Un.gpx"))
        File(root, "Un.gpx").createNewFile()
        val doc = DocumentsContract.buildDocumentUri(FakeDocuments.AUTHORITY, "Un.gpx")
        var error: String? = null
        viewModel.saveGPXToUri(context, doc, track("Un", 3_000, 0), onSuccess = {}, onError = { error = it })
        val deadline = System.currentTimeMillis() + 20_000
        while (error == null && System.currentTimeMillis() < deadline) {
            shadowOf(android.os.Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        assertTrue("l'échec n'est pas signalé", error != null)
        assertFalse("le fichier tronqué est resté", File(root, "Un.gpx").exists())
    }

    /** Refusé après coup, l'export laissait un fichier vide : le sélecteur l'avait déjà créé. */
    @Test
    fun la_fiche_n_ouvre_pas_le_selecteur_pendant_un_autre_export() {
        val shown = track("Un", 5, 0)
        viewModel.selectTrack(shown.id)
        compose.setContent {
            MyApplicationTheme(darkTheme = false) {
                com.example.ui.screen.DetailView(viewModel = viewModel, trackId = shown.id, onBackClick = {})
            }
        }
        waitForTag("export_button")
        viewModel.showSelectionExportForTesting(TrackViewModel.SelectionExport(0, 2))
        compose.onNodeWithTag("export_button").performClick()
        waitForTag("export_gpx_button")
        compose.onNodeWithTag("export_gpx_button").performClick()
        compose.waitForIdle()
        assertNull("le sélecteur s'est ouvert", shadowOf(compose.activity).nextStartedActivityForResult)
        // L'autre export fini, le même bouton l'ouvre bien.
        viewModel.showSelectionExportForTesting(null)
        compose.onNodeWithTag("export_button").performClick()
        waitForTag("export_gpx_button")
        compose.onNodeWithTag("export_gpx_button").performClick()
        compose.waitForIdle()
        assertTrue("le sélecteur ne s'ouvre plus", shadowOf(compose.activity).nextStartedActivityForResult != null)
    }

    @Test
    fun un_seul_export_a_la_fois() {
        val tracks = listOf(track("Un", 5, 0))
        viewModel.showSelectionExportForTesting(TrackViewModel.SelectionExport(0, 2))
        var refused: String? = null
        viewModel.saveGPXToUri(context, android.net.Uri.fromFile(File(context.cacheDir, "x.gpx")), tracks[0],
            onSuccess = {}, onError = { refused = it })
        assertEquals(context.getString(R.string.selection_export_busy), refused)
        assertNull("l'export refusé a pris la place de l'autre", viewModel.exportingTrackId.value)
        refused = null
        viewModel.exportTracks(context, android.net.Uri.fromFile(File(context.cacheDir, "y.zip")), tracks,
            TrackViewModel.ExportFormat.GPX, asZip = true, onSuccess = {}, onError = { refused = it })
        assertEquals(context.getString(R.string.selection_export_busy), refused)
        viewModel.showSelectionExportForTesting(null)
    }

    /** Deux parcours dans l'historique, mode sélection ouvert. */
    private fun selectionMode() {
        track("A", 5, 0); track("B", 5, 1)
        jobs += kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main).launch { viewModel.allTracks.collect {} }
        compose.setContent {
            MyApplicationTheme(darkTheme = false) {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                    HistoryTab(
                        viewModel = viewModel,
                        onNavigateToDetails = {},
                        contentPadding = PaddingValues(top = 32.dp, bottom = DockReservedHeight),
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
        waitForTag("track_card_1")
        compose.onNodeWithTag("history_start_selection").performClick()
        waitForTag("selection_export")
    }

    @Test
    fun un_seul_parcours_s_exporte_en_gpx_ou_kml() {
        selectionMode()
        compose.onNodeWithTag("track_card_1").performClick()
        compose.onNodeWithTag("selection_export").performClick()
        waitForTag("selection_export_gpx")
        assertTrue(exists("selection_export_kml"))
        assertFalse(exists("selection_export_zip"))
    }

    @Test
    fun plusieurs_parcours_proposent_zip_ou_fichiers_separes() {
        selectionMode()
        compose.onNodeWithTag("history_select_all").performClick()
        compose.onNodeWithTag("selection_export").performClick()
        waitForTag("selection_export_zip")
        assertTrue(exists("selection_export_files"))
        assertTrue(exists("selection_export_gpx"))
        assertTrue(exists("selection_export_kml"))
    }

    @Test
    fun la_barre_montre_l_avancement_de_l_export() {
        track("A", 5, 0)
        jobs += kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main).launch { viewModel.allTracks.collect {} }
        compose.setContent {
            MyApplicationTheme(darkTheme = false) {
                HistoryTab(viewModel = viewModel, onNavigateToDetails = {}, contentPadding = PaddingValues(0.dp), modifier = Modifier.fillMaxSize())
            }
        }
        waitForTag("history_start_selection")
        compose.onNodeWithTag("history_start_selection").performClick()
        waitForTag("selection_export")
        viewModel.showSelectionExportForTesting(TrackViewModel.SelectionExport(1, 3))
        waitForTag("selection_export_progress")
        assertFalse(exists("selection_export"))
        viewModel.showSelectionExportForTesting(null)
        waitForTag("selection_export")
    }

    private fun exists(tag: String) =
        compose.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun waitForTag(tag: String) = compose.waitUntil(10_000) { exists(tag) }

    /** Fournisseur de documents minimal : un dossier plat sur le disque, comme le choisirait l'utilisateur. */
    class FakeDocuments : DocumentsProvider() {
        companion object {
            const val AUTHORITY = "com.example.test.documents"
            lateinit var root: File
            /** Documents qui s'ouvrent en lecture seule : leur écriture échoue. */
            var failing: Set<String> = emptySet()
        }

        override fun onCreate() = true

        override fun queryRoots(projection: Array<out String>?): Cursor = MatrixCursor(arrayOf(DocumentsContract.Root.COLUMN_ROOT_ID))

        override fun queryDocument(documentId: String, projection: Array<out String>?): Cursor =
            MatrixCursor(arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME)).apply {
                addRow(arrayOf(documentId, documentId))
            }

        override fun queryChildDocuments(parentDocumentId: String, projection: Array<out String>?, sortOrder: String?): Cursor =
            MatrixCursor(arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID))

        override fun isChildDocument(parentDocumentId: String, documentId: String) = true

        override fun createDocument(parentDocumentId: String, mimeType: String, displayName: String): String {
            File(root, displayName).createNewFile()
            return displayName
        }

        override fun deleteDocument(documentId: String) {
            File(root, documentId).delete()
        }

        override fun openDocument(documentId: String, mode: String, signal: CancellationSignal?): ParcelFileDescriptor =
            ParcelFileDescriptor.open(
                File(root, documentId),
                if (documentId in failing) ParcelFileDescriptor.MODE_READ_ONLY else ParcelFileDescriptor.parseMode(mode)
            )
    }
}
