package com.example

import com.example.ui.component.FloatingDock
import com.example.ui.component.FloatingDockHost
import com.example.ui.component.aboveDock
import androidx.compose.foundation.background
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import android.content.Context
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.model.Track
import com.example.data.model.TrackPoint
import com.example.data.repository.TrackRepository
import com.example.ui.screen.DetailView
import com.example.ui.screen.HistoryTab
import com.example.ui.screen.SettingsTab
import com.example.ui.screen.MapTab
import com.example.data.model.LiveStats
import com.example.util.update.AvailableUpdate
import com.example.ui.screen.ToolsTab
import com.example.ui.screen.WelcomeScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.TrackViewModel
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.captureScreenRoboImage
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Captures des écrans de la refonte, peuplés comme la maquette : de quoi comparer le
 * rendu réel de Compose à la maquette sans téléphone sous la main.
 *
 * Même principe que `DesignSystemScreenshotTest` : l'intégration continue enregistre
 * les images (`-Proborazzi.test.record=true`) et les joint à son exécution. Rien n'est
 * comparé à une référence ; un test n'échoue que sur une exception.
 *
 * `captureScreenRoboImage` photographie toutes les fenêtres, feuilles et dialogues
 * compris — `onRoot()` ne verrait que l'écran sous eux.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = RobolectricDeviceQualifiers.Pixel8, sdk = [34])
class ScreensScreenshotTest {

    @get:Rule val compose = createComposeRule()

    private lateinit var db: AppDatabase
    private lateinit var viewModel: TrackViewModel
    private lateinit var repository: TrackRepository

    /** Barre d'état et dock flottant, tels que MainScreen les réserve. */
    private val tabPadding = PaddingValues(top = 32.dp, bottom = com.example.ui.component.DockReservedHeight)

    /**
     * L'écran tel que MainScreen le montre : le dock flottant par-dessus, toujours
     * affiché. [aboveDock] : la fiche d'un parcours, qui s'arrête au-dessus du dock
     * comme dans MainScreen (outils et pages de réglages le font d'eux-mêmes).
     */
    @androidx.compose.runtime.Composable
    private fun Docked(
        tab: String,
        aboveDock: Boolean = false,
        content: @androidx.compose.runtime.Composable (Modifier) -> Unit
    ) {
        androidx.compose.foundation.layout.Box(
            Modifier.fillMaxSize().background(androidx.compose.material3.MaterialTheme.colorScheme.background)
        ) {
            content(Modifier.fillMaxSize().then(if (aboveDock) Modifier.aboveDock() else Modifier))
            FloatingDockHost(visible = true, modifier = Modifier.align(androidx.compose.ui.Alignment.BottomCenter)) { m ->
                FloatingDock(currentTab = tab, onTabSelected = {}, showUpdateBadge = false, modifier = m)
            }
        }
    }

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = TrackRepository.createForTesting(db)
        viewModel = TrackViewModel(repository, context)
    }

    @After
    fun tearDown() {
        preloadJobs.forEach { it.cancel() }
        // On arrête d'abord le ViewModel, et l'on ne ferme **pas** la base.
        //
        // Fermer une base que des flux Room observent encore fait échouer leur
        // prochaine requête ; l'exception part alors dans une coroutine que personne
        // n'attend, et le test *suivant* en hérite (`UncaughtExceptionsBeforeTest`).
        // Le hasard de l'ordre et du temps de calcul ne l'exposait pas dans la CI de
        // développement, il l'a exposée à la publication de la 2.0. Une base en
        // mémoire n'a rien à libérer : elle disparaît avec son test.
        viewModel.viewModelScope.cancel()
    }

    /** Les parcours de la maquette, à peu de chose près. */
    private fun seed() = runBlocking {
        val day = 86_400_000L
        val base = 1_790_500_000_000L // fin septembre 2026
        fun t(
            name: String, daysAgo: Int, km: Double, minutes: Long, dplus: Double, color: Long,
            visible: Boolean, imported: Boolean = false, merged: Boolean = false, source: Long? = null
        ) = Track(
            name = name,
            startTime = base - daysAgo * day,
            endTime = base - daysAgo * day + minutes * 60_000,
            totalDistance = km * 1000,
            duration = minutes * 60,
            elevationGain = dplus,
            elevationLoss = dplus,
            avgSpeed = km * 1000 / (minutes * 60),
            maxSpeed = 2.7,
            isImported = imported,
            isMerged = merged,
            isSelectedForMap = visible,
            sourceColor = source?.toInt(),
            displayColor = if (source != null) null else color.toInt()
        )
        val tracks = listOf(
            t("Boucle du lac de Vassivière", 0, 18.4, 252, 386.0, 0xFFE8505B, true),
            t("Montée au col de la Croix", 8, 32.7, 125, 912.0, 0xFF2F7DE1, true),
            t("Balade des bords de Loire", 11, 6.1, 84, 42.0, 0xFFF2A516, false),
            t("Trajet Lyon → Annecy", 16, 142.0, 111, 1204.0, 0xFF8E5BE8, false),
            t("Tour du Mont-Blanc · étape 3", 25, 21.9, 460, 1480.0, 0xFF13A38A, false, imported = true),
            t("Sentier des douaniers", 30, 12.3, 210, 310.0, 0, true, imported = true, source = 0xFFFF7043),
            t("GR 34 · Perros-Guirec", 44, 9.8, 175, 188.0, 0xFFE0569B, false, imported = true)
        )
        for (track in tracks) {
            val id = db.trackDao.insertTrack(track)
            db.trackDao.insertTrackPoints((0 until 60).map { i ->
                TrackPoint(
                    trackId = id,
                    latitude = 45.76 + i * 0.0006,
                    longitude = 1.86 + kotlin.math.sin(i / 6.0) * 0.004,
                    altitude = 650.0 + kotlin.math.sin(i / 9.0) * 60,
                    timestamp = track.startTime + i * 60_000L
                )
            })
        }
    }

    private fun waitForTag(tag: String) {
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
    }

    /**
     * Charge la liste des parcours avant de composer l'écran. Room la lit en
     * arrière-plan et la rend par le fil principal : sur l'onglet Carte, à côté
     * de la carte osmdroid, ce retour n'était pas toujours traité pendant l'attente
     * de Compose, et « Démarrer » touché trop tôt voyait un historique vide — il
     * lançait alors l'enregistrement au lieu d'ouvrir le choix. On s'abonne donc
     * soi-même et l'on fait tourner le fil principal jusqu'à l'arrivée des parcours.
     */
    private fun preloadTracks() {
        val job = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main).launch {
            viewModel.allTracks.collect {}
        }
        val deadline = System.currentTimeMillis() + 10_000
        while (viewModel.allTracks.value.isEmpty() && System.currentTimeMillis() < deadline) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            Thread.sleep(20)
        }
        check(viewModel.allTracks.value.isNotEmpty()) { "Parcours non chargés" }
        preloadJobs += job
    }

    private val preloadJobs = mutableListOf<kotlinx.coroutines.Job>()

    private fun shoot(name: String, dark: Boolean) {
        compose.waitForIdle()
        captureScreenRoboImage("src/test/screenshots/refonte/${name}_${if (dark) "sombre" else "clair"}.png")
    }

    private fun history(dark: Boolean) {
        compose.setContent {
            MyApplicationTheme(darkTheme = dark) {
                Docked("historique") { m ->
                    HistoryTab(
                        viewModel = viewModel,
                        onNavigateToDetails = {},
                        contentPadding = tabPadding,
                        modifier = m
                    )
                }
            }
        }
    }

    @Test fun historique_selection() {
        seed(); history(false); waitForTag("history_list")
        compose.onNodeWithTag("history_start_selection").performClick()
        waitForTag("selection_action_bar")
        compose.onNodeWithTag("history_select_all").performClick()
        shoot("historique_selection", false)
    }

    @Test fun historique_export_selection() {
        seed(); history(false); waitForTag("history_list")
        compose.onNodeWithTag("history_start_selection").performClick()
        waitForTag("selection_action_bar")
        compose.onNodeWithTag("history_select_all").performClick()
        compose.onNodeWithTag("selection_export").performClick()
        waitForTag("selection_export_zip")
        captureScreenRoboImage("src/test/screenshots/refonte/historique_export_selection_clair.png")
    }

    @Test fun historique_export_en_cours() {
        seed(); history(false); waitForTag("history_list")
        compose.onNodeWithTag("history_start_selection").performClick()
        waitForTag("selection_action_bar")
        compose.onNodeWithTag("history_select_all").performClick()
        viewModel.showSelectionExportForTesting(TrackViewModel.SelectionExport(1, 3))
        waitForTag("selection_export_progress")
        shoot("historique_export_en_cours", false)
    }

    @Test fun historique_corbeille() {
        seed()
        runBlocking {
            val trashed = db.trackDao.getAllTracks().first().takeLast(2)
            trashed.forEach { repository.deleteTrack(it.id) }
        }
        history(false); waitForTag("history_open_trash")
        compose.onNodeWithTag("history_open_trash").performClick()
        waitForTag("trash_list")
        captureScreenRoboImage("src/test/screenshots/refonte/historique_corbeille_clair.png")
    }

    @Test fun historique_corbeille_vidage() {
        seed()
        runBlocking {
            val trashed = db.trackDao.getAllTracks().first().takeLast(2)
            trashed.forEach { repository.deleteTrack(it.id) }
            db.trackDao.markForErase(listOf(trashed.first().id))
        }
        repository.showTrashEraseProgressForTesting(42)
        history(false); waitForTag("history_open_trash")
        compose.onNodeWithTag("history_open_trash").performClick()
        waitForTag("trash_emptying")
        captureScreenRoboImage("src/test/screenshots/refonte/historique_corbeille_vidage_clair.png")
    }

    @Test fun historique_import() {
        seed()
        repository.showImportProgressForTesting(0.42f)
        // La liste aussi : sans elle, la capture partait parfois avant le chargement des
        // parcours, sur l'écran vide (vu en comparant deux séries de captures).
        history(false); waitForTag("import_progress"); waitForTag("history_list")
        shoot("historique_import", false)
    }

    @Test fun historique_import_sombre() {
        seed()
        repository.showImportProgressForTesting(0.42f)
        history(true); waitForTag("import_progress"); waitForTag("history_list")
        shoot("historique_import", true)
    }

    @Test fun historique_clair() { seed(); history(false); waitForTag("history_list"); shoot("historique", false) }
    @Test fun historique_sombre() { seed(); history(true); waitForTag("history_list"); shoot("historique", true) }

    @Test fun historique_vide() {
        history(false)
        waitForTag("history_empty_recorded")
        shoot("historique_vide", false)
    }

    @Test fun historique_actions() {
        seed(); history(false); waitForTag("history_list")
        compose.onNodeWithTag("track_actions_1").performClick()
        waitForTag("action_toggle_map")
        shoot("historique_actions", false)
    }

    @Test fun historique_couleur_google_earth() {
        seed(); history(false); waitForTag("history_list")
        compose.onNodeWithTag("history_category_IMPORTED").performClick()
        waitForTag("track_color_button_6")
        compose.onNodeWithTag("track_color_button_6").performClick()
        waitForTag("color_swatch_from_file")
        shoot("historique_couleur", false)
    }

    /**
     * Rapporté après la 2.1.0 : « quand il change l'épaisseur d'un parcours, la valeur a
     * changé dans la feuille d'un autre ». Ce test rejoue le geste — épaissir A,
     * appliquer, ouvrir B, l'affiner, rouvrir A, ouvrir C — et vérifie la base comme
     * l'écran. Il passe : le défaut n'a pas pu être reproduit ici (voir CLAUDE.md).
     */
    @Test fun epaisseur_propre_a_chaque_parcours() {
        seed(); history(false); waitForTag("history_list")
        fun champ() = compose.onNodeWithTag("track_thickness_field").fetchSemanticsNode()
            .config[androidx.compose.ui.semantics.SemanticsProperties.EditableText].text
        fun ouvrir(id: Long) {
            compose.onNodeWithTag("track_color_button_$id").performClick()
            waitForTag("track_thickness_field")
        }
        fun appliquer() {
            compose.onNodeWithTag("color_apply_button").performClick()
            compose.waitForIdle(); Thread.sleep(500); compose.waitForIdle()
        }
        fun epaisseurs() = runBlocking { (1L..7L).map { db.trackDao.getTrackById(it)!!.displayWidthDp } }

        ouvrir(1)
        repeat(6) { compose.onNodeWithTag("track_thickness_plus").performClick() }
        appliquer()
        assertEquals(listOf(7f, null, null, null, null, null, null), epaisseurs())

        ouvrir(2)
        assertEquals("B garde l'épaisseur générale", "4", champ())
        repeat(4) { compose.onNodeWithTag("track_thickness_minus").performClick() }
        appliquer()
        assertEquals(listOf(7f, 2f, null, null, null, null, null), epaisseurs())

        ouvrir(1)
        assertEquals("A garde la sienne", "7", champ())
        appliquer()
        ouvrir(3)
        assertEquals("C n'a hérité de rien", "4", champ())
    }

    @Test fun historique_suppression() {
        seed(); history(false); waitForTag("history_list")
        compose.onNodeWithTag("track_actions_3").performClick()
        waitForTag("delete_track_button_3")
        compose.onNodeWithTag("delete_track_button_3").performClick()
        waitForTag("dialog_delete_confirm_button")
        shoot("historique_suppression", false)
    }

    // ------------------------------------------------------------ Fiche détail

    private fun detail(trackId: Long, dark: Boolean) {
        compose.setContent {
            MyApplicationTheme(darkTheme = dark) {
                Docked("historique", aboveDock = true) { m ->
                    DetailView(trackId = trackId, viewModel = viewModel, onBackClick = {}, modifier = m)
                }
            }
        }
    }

    @Test fun detail_clair() { seed(); detail(1, false); waitForTag("altitude_profile"); shoot("detail", false) }
    @Test fun detail_sombre() { seed(); detail(1, true); waitForTag("altitude_profile"); shoot("detail", true) }

    @Test fun detail_export() {
        seed(); detail(1, false); waitForTag("export_button")
        compose.onNodeWithTag("export_button").performClick()
        waitForTag("export_gpx_button")
        shoot("detail_export", false)
    }

    @Test fun detail_export_en_cours() {
        seed()
        repository.showOperationProgressForTesting(0.42f)
        viewModel.showExportingForTesting(1L)
        detail(1, false); waitForTag("export_progress")
        shoot("detail_export_en_cours", false)
    }

    @Test fun outils_attente() {
        repository.showOperationProgressForTesting(0.42f)
        compose.setContent {
            MyApplicationTheme(darkTheme = false) {
                androidx.compose.foundation.layout.Box(
                    androidx.compose.ui.Modifier.fillMaxSize().background(androidx.compose.material3.MaterialTheme.colorScheme.background)
                ) {
                    // Centré comme dans l'application, où il prend la hauteur restante.
                    com.example.ui.screen.BusyState(
                        "Découpage en cours…", "Retrait de la portion choisie", 0.42f,
                        androidx.compose.ui.Modifier.fillMaxSize()
                    )
                }
            }
        }
        waitForTag("tool_progress")
        shoot("outils_attente", false)
    }

    /** Le garde-fou des outils, par-dessus l'attente qu'il interrompt. */
    @Test fun outils_garde_fou() {
        compose.setContent {
            MyApplicationTheme(darkTheme = false) {
                androidx.compose.foundation.layout.Box(
                    androidx.compose.ui.Modifier.fillMaxSize().background(androidx.compose.material3.MaterialTheme.colorScheme.background)
                ) {
                    com.example.ui.screen.BusyState(
                        "Découpage en cours…", "Retrait de la portion choisie", 1f,
                        androidx.compose.ui.Modifier.fillMaxSize()
                    )
                    com.example.ui.screen.StructureWarningDialog(
                        listOf(
                            "« Haybes » (France / Ardennes) disparaît",
                            "« Sedan » (France / Ardennes) perd 128 points",
                            "« Londres » (Étranger) change de place dans le fichier"
                        )
                    ) {}
                }
            }
        }
        waitForTag("guard_apply")
        shoot("outils_garde_fou", false)
    }

    @Test fun detail_vide() {
        runBlocking { db.trackDao.insertTrack(Track(name = "Balade des bords de Loire", startTime = 1_789_600_000_000L)) }
        detail(1, false)
        waitForTag("detail_no_coordinates")
        shoot("detail_vide", false)
    }

    // ------------------------------------------------------------------ Outils

    private fun tools(dark: Boolean) {
        compose.setContent {
            MyApplicationTheme(darkTheme = dark) {
                // Un outil ouvert s'arrête de lui-même au-dessus du dock.
                Docked("outils") { m ->
                    ToolsTab(viewModel = viewModel, contentPadding = tabPadding, modifier = m)
                }
            }
        }
    }

    @Test fun outils_clair() { tools(false); waitForTag("tools_tab"); shoot("outils", false) }
    @Test fun outils_sombre() { tools(true); waitForTag("tools_tab"); shoot("outils", true) }

    @Test fun outils_fusion() {
        seed(); tools(false); waitForTag("tools_tab")
        compose.onNodeWithTag("open_merge_tool_button").performClick()
        waitForTag("merge_source_1")
        compose.onNodeWithTag("merge_source_1").performClick()
        compose.onNodeWithTag("merge_source_2").performClick()
        shoot("outils_fusion", false)
    }

    @Test fun outils_fusion_manque() {
        tools(false); waitForTag("tools_tab")
        compose.onNodeWithTag("open_merge_tool_button").performClick()
        waitForTag("tool_need_tracks")
        shoot("outils_fusion_manque", false)
    }

    @Test fun outils_decoupe() {
        seed(); tools(true); waitForTag("tools_tab")
        compose.onNodeWithTag("open_split_tool_button").performClick()
        waitForTag("split_mode_gap")
        compose.onNodeWithTag("split_mode_gap").performClick()
        shoot("outils_decoupe", true)
    }

    @Test fun outils_prolonger() {
        seed(); tools(true); waitForTag("tools_tab")
        compose.onNodeWithTag("open_extend_tool_button").performScrollTo().performClick()
        waitForTag("extend_undo")
        shoot("outils_prolonger", true)
    }

    @Test fun outils_decoupe_carte() {
        seed(); tools(true); waitForTag("tools_tab")
        compose.onNodeWithTag("open_split_tool_button").performClick()
        waitForTag("split_mode_map")
        compose.onNodeWithTag("split_mode_map").performClick()
        waitForTag("cut_place_start")
        shoot("outils_decoupe_carte", true)
    }

    @Test fun outils_nettoyage() {
        seed(); tools(true); waitForTag("tools_tab")
        compose.onNodeWithTag("open_clean_tool_button").performScrollTo().performClick()
        waitForTag("clean_threshold_slider")
        shoot("outils_nettoyage", true)
    }

    // -------------------------------------------------------------- Paramètres

    private val sampleUpdate = AvailableUpdate(
        versionCode = 99,
        versionName = "1.5",
        apkUrl = "https://github.com/ToftMalone/Mes-parcours/releases/download/v1.5/mes-parcours.apk",
        notes = listOf("Nouvelle interface", "Profil d'altitude dans la fiche détail"),
        sha256 = "0".repeat(64)
    )

    private fun settings(dark: Boolean, update: AvailableUpdate? = null) {
        compose.setContent {
            MyApplicationTheme(darkTheme = dark) {
                // Une page de détail s'arrête d'elle-même au-dessus du dock.
                Docked("parametres") { m ->
                    SettingsTab(contentPadding = tabPadding, availableUpdate = update, modifier = m)
                }
            }
        }
    }

    @Test fun parametres_clair() { settings(false, sampleUpdate); waitForTag("settings_screen_root"); shoot("parametres", false) }
    @Test fun parametres_sombre() { settings(true); waitForTag("settings_screen_root"); shoot("parametres", true) }

    @Test fun parametres_nouveautes() {
        settings(false, sampleUpdate); waitForTag("settings_screen_root")
        compose.onNodeWithTag("version_badge").performScrollTo().performClick()
        waitForTag("release_notes_dialog")
        shoot("parametres_nouveautes", false)
    }

    @Test fun parametres_a_propos() {
        settings(false); waitForTag("settings_screen_root")
        compose.onNodeWithTag("open_about_button").performScrollTo().performClick()
        waitForTag("about_page")
        shoot("parametres_a_propos", false)
    }

    // ----------------------------------------------------------------- Accueil

    private fun welcome(dark: Boolean, pages: Int) {
        compose.setContent {
            MyApplicationTheme(darkTheme = dark) { WelcomeScreen(onRequestPermissions = {}) }
        }
        waitForTag("welcome_screen")
        repeat(pages) {
            compose.onNodeWithTag("welcome_next_button").performClick()
            compose.mainClock.advanceTimeBy(1_000)
        }
    }

    @Test fun accueil_1() { welcome(false, 0); shoot("accueil_1", false) }
    @Test fun accueil_1_sombre() { welcome(true, 0); shoot("accueil_1", true) }
    @Test fun accueil_2() { welcome(false, 1); shoot("accueil_2", false) }
    @Test fun accueil_3() { welcome(false, 2); waitForTag("welcome_continue_button"); shoot("accueil_3", false) }

    // --------------------------------------------------------------------- Carte

    private fun recording(dark: Boolean, permission: Boolean = true) {
        repository.updateGpsStatus(com.example.data.model.GpsStatus.FOUND)
        repository.updateGpsAccuracy(4f)
        repository.updateAltitude(com.example.util.AltitudeFix(184.0, 3f))
        compose.setContent {
            MyApplicationTheme(darkTheme = dark) {
                Docked("carte") { m ->
                    MapTab(viewModel = viewModel, hasLocationPermission = permission, onRequestPermission = {}, modifier = m)
                }
            }
        }
    }

    private fun startLive(paused: Boolean) {
        repository.setTrackingState(true)
        repository.setRecordingPaused(paused)
        repository.updateLiveStats(LiveStats(durationSec = 1462, distanceMeters = 3440.0, currentSpeedMps = 3.6))
    }

    @Test fun carte_clair() { recording(false); waitForTag("live_stats_panel"); shoot("carte", false) }
    @Test fun carte_sombre() { recording(true); waitForTag("live_stats_panel"); shoot("carte", true) }

    @Test fun carte_choix() {
        seed(); preloadTracks(); recording(false); waitForTag("action_fab")
        compose.onNodeWithTag("action_fab").performClick()
        waitForTag("start_new_track_fab")
        shoot("carte_choix", false)
    }

    @Test fun carte_en_cours() { startLive(false); recording(false); waitForTag("stop_fab"); shoot("carte_en_cours", false) }
    @Test fun carte_en_cours_sombre() { startLive(false); recording(true); waitForTag("stop_fab"); shoot("carte_en_cours", true) }
    /** Téléphone étroit (360 dp) : les quatre colonnes du bandeau doivent tenir. */
    @Config(qualifiers = RobolectricDeviceQualifiers.SmallPhone)
    @Test fun carte_en_cours_etroit() { startLive(false); recording(false); waitForTag("stop_fab"); shoot("carte_en_cours_etroit", false) }

    @Test fun carte_pause() { startLive(true); recording(false); waitForTag("stop_fab"); shoot("carte_pause", false) }

    @Test fun carte_sans_permission() {
        recording(false, permission = false)
        waitForTag("permission_denied_card")
        shoot("carte_sans_permission", false)
    }

    @Test fun carte_reprise() {
        seed(); preloadTracks(); recording(false); waitForTag("action_fab")
        compose.onNodeWithTag("action_fab").performClick()
        waitForTag("resume_existing_track_fab")
        compose.onNodeWithTag("resume_existing_track_fab").performClick()
        waitForTag("resume_picker_cancel")
        shoot("carte_reprise", false)
    }

    // ------------------------------------------------------------ Tablettes et pliants

    /** Tablette tenue à l'horizontale : la fiche s'ouvre à côté de la liste. */
    @Config(qualifiers = "w1280dp-h800dp-xlarge-notlong-notround-any-land-xhdpi-keyshidden-nonav")
    @Test fun tablette_deux_volets() {
        seed(); preloadTracks()
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        org.robolectric.Shadows.shadowOf(app).grantPermissions(
            android.Manifest.permission.ACCESS_FINE_LOCATION,
            android.Manifest.permission.ACCESS_COARSE_LOCATION,
            android.Manifest.permission.ACCESS_BACKGROUND_LOCATION,
            android.Manifest.permission.POST_NOTIFICATIONS
        )
        com.example.util.OnboardingPreferences.setCompleted(app)
        compose.setContent {
            MyApplicationTheme(darkTheme = false) { com.example.ui.screen.MainScreen(viewModel = viewModel) }
        }
        waitForTag("tab_button_history")
        compose.onNodeWithTag("tab_button_history").performClick()
        waitForTag("track_card_1")
        compose.onNodeWithTag("track_card_1").performClick()
        waitForTag("altitude_profile")
        shoot("tablette_deux_volets", false)
    }

    /** Galaxy Fold ouvert à l'horizontale : la carte à gauche, les chiffres à droite. */
    @Config(qualifiers = "w829dp-h690dp-large-notlong-notround-any-land-420dpi-keyshidden-nonav")
    @Test fun detail_fold_horizontal() { seed(); detail(1, false); waitForTag("altitude_profile"); shoot("detail_fold_horizontal", false) }

    /** Galaxy Flip posé à moitié plié (mode Flex) : la carte en haut, le reste en bas. */
    @Config(qualifiers = "w411dp-h1006dp-normal-long-notround-any-port-420dpi-keyshidden-nonav")
    @Test fun carte_mode_flex() {
        startLive(false)
        repository.updateGpsStatus(com.example.data.model.GpsStatus.FOUND)
        repository.updateGpsAccuracy(4f)
        repository.updateAltitude(com.example.util.AltitudeFix(184.0, 3f))
        val density = ApplicationProvider.getApplicationContext<Context>().resources.displayMetrics.density
        val hinge = com.example.ui.component.FoldPosture.Tabletop((499 * density).toInt(), (507 * density).toInt())
        compose.setContent {
            androidx.compose.runtime.CompositionLocalProvider(com.example.ui.component.LocalFoldPosture provides hinge) {
                MyApplicationTheme(darkTheme = false) {
                    Docked("carte") { m ->
                        MapTab(viewModel = viewModel, hasLocationPermission = true, onRequestPermission = {}, modifier = m)
                    }
                }
            }
        }
        waitForTag("stop_fab")
        shoot("carte_mode_flex", false)
    }

    /** Galaxy Fold ouvert, tenu à l'horizontale et posé à moitié plié : charnière au milieu. */
    @Config(qualifiers = "w829dp-h690dp-large-notlong-notround-any-land-420dpi-keyshidden-nonav")
    @Test fun carte_mode_flex_fold() {
        startLive(false)
        repository.updateGpsStatus(com.example.data.model.GpsStatus.FOUND)
        repository.updateGpsAccuracy(4f)
        repository.updateAltitude(com.example.util.AltitudeFix(184.0, 3f))
        val density = ApplicationProvider.getApplicationContext<Context>().resources.displayMetrics.density
        val hinge = com.example.ui.component.FoldPosture.Tabletop((345 * density).toInt(), (345 * density).toInt())
        compose.setContent {
            androidx.compose.runtime.CompositionLocalProvider(com.example.ui.component.LocalFoldPosture provides hinge) {
                MyApplicationTheme(darkTheme = false) {
                    Docked("carte") { m ->
                        MapTab(viewModel = viewModel, hasLocationPermission = true, onRequestPermission = {}, modifier = m)
                    }
                }
            }
        }
        waitForTag("stop_fab")
        shoot("carte_mode_flex_fold", false)
    }
}
