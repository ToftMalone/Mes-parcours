package com.example

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.model.LiveStats
import com.example.data.model.Track
import com.example.data.model.TrackPoint
import com.example.data.repository.TrackRepository
import com.example.ui.component.DockReservedHeight
import com.example.ui.component.FloatingDock
import com.example.ui.component.FloatingDockHost
import com.example.ui.component.aboveDock
import com.example.ui.screen.DetailView
import com.example.ui.screen.HistoryTab
import com.example.ui.screen.TrackingTab
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.TrackViewModel
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** La fenêtre des captures de l'auteur : l'appli dans une moitié d'écran partagé. */
private const val ECRAN_PARTAGE = "w411dp-h413dp-normal-notlong-notround-any-port-420dpi-keyshidden-nonav"

/** Le même téléphone couché : même hauteur, et de la place à côté du dock. */
private const val PAYSAGE = "w914dp-h411dp-normal-long-notround-any-land-420dpi-keyshidden-nonav"

/**
 * Fenêtre basse et paysage, rapportés par l'auteur captures à l'appui : en écran partagé,
 * les boutons d'Enregistrer montaient sur la carte de statistiques, le bouton d'import
 * couvrait le premier parcours de l'historique (menu ⋮ compris), l'écran vide débordait
 * sur les catégories et sous le dock, et la fin des feuilles était hors d'atteinte. Chaque
 * test échoue sur le code d'avant la correction ; le dernier vérifie qu'un téléphone en
 * portrait garde la disposition d'avant.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = ECRAN_PARTAGE, sdk = [34])
class FenetreBasseTest {

    @get:Rule val compose = createComposeRule()

    private lateinit var db: AppDatabase
    private lateinit var viewModel: TrackViewModel
    private lateinit var repository: TrackRepository
    private val jobs = mutableListOf<kotlinx.coroutines.Job>()

    /** Barre d'état et dock flottant, tels que MainScreen les réserve. */
    private val tabPadding = PaddingValues(top = 32.dp, bottom = DockReservedHeight)

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        repository = TrackRepository.createForTesting(db)
        viewModel = TrackViewModel(repository, context)
    }

    @After
    fun tearDown() {
        jobs.forEach { it.cancel() }
        // Ni la base fermée : voir ScreensScreenshotTest.tearDown.
        viewModel.viewModelScope.cancel()
    }

    /** Quatre parcours enregistrés, du plus récent (identifiant 1) au plus ancien. */
    private fun seed() = runBlocking {
        for (n in 0 until 4) {
            val start = 1_790_500_000_000L - n * 86_400_000L
            val id = db.trackDao.insertTrack(
                Track(name = "Parcours $n", startTime = start, endTime = start + 3_600_000, totalDistance = 5_000.0, duration = 3_600)
            )
            db.trackDao.insertTrackPoints((0 until 30).map { i ->
                TrackPoint(trackId = id, latitude = 45.76 + i * 0.0006, longitude = 1.86, altitude = 650.0, timestamp = start + i * 60_000L)
            })
        }
    }

    /** Charge la liste des parcours avant de composer (voir ScreensScreenshotTest.preloadTracks). */
    private fun preloadTracks() {
        jobs += kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main).launch {
            viewModel.allTracks.collect {}
        }
        val deadline = System.currentTimeMillis() + 10_000
        while (viewModel.allTracks.value.isEmpty() && System.currentTimeMillis() < deadline) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            Thread.sleep(20)
        }
        check(viewModel.allTracks.value.isNotEmpty()) { "Parcours non chargés" }
    }

    /** L'onglet [tab] tel que MainScreen le montre, le dock par-dessus. */
    private fun docked(tab: String, content: @androidx.compose.runtime.Composable (Modifier) -> Unit) {
        compose.setContent {
            MyApplicationTheme(darkTheme = false) {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                    content(Modifier.fillMaxSize())
                    FloatingDockHost(visible = true, modifier = Modifier.align(Alignment.BottomCenter)) { m ->
                        FloatingDock(currentTab = tab, onTabSelected = {}, showUpdateBadge = false, modifier = m)
                    }
                }
            }
        }
    }

    private fun history() = docked("historique") { m ->
        HistoryTab(viewModel = viewModel, onNavigateToDetails = {}, contentPadding = tabPadding, modifier = m)
    }

    private fun recording(permission: Boolean = true) {
        repository.updateGpsStatus(com.example.data.model.GpsStatus.FOUND)
        repository.updateAltitude(com.example.util.AltitudeFix(184.0, 3f))
        // Une position connue : le bouton Recentrer s'affiche, un de plus à caser.
        repository.updateUserLocation(TrackPoint(trackId = 0, latitude = 45.76, longitude = 1.86, altitude = 184.0, timestamp = 0))
        docked("enregistrer") { m ->
            TrackingTab(viewModel = viewModel, hasLocationPermission = permission, onRequestPermission = {}, modifier = m)
        }
    }

    private fun startLive() {
        repository.setTrackingState(true)
        repository.updateLiveStats(LiveStats(durationSec = 1462, distanceMeters = 3440.0, currentSpeedMps = 3.6))
    }

    private fun waitForTag(tag: String) {
        compose.waitUntil(10_000) { compose.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
    }

    /**
     * Où l'élément [tag] est réellement posé. Pas `boundsInRoot`, rogné à ses parents : un
     * contenu qui déborde de sa boîte (l'écran vide d'avant, plus haut que sa place) y
     * paraissait en place.
     */
    private fun bounds(tag: String): Rect {
        val node = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode()
        return Rect(node.positionInRoot, node.size.toSize())
    }

    /** Le dock entier : son étiquette est posée sous sa marge intérieure de 8 dp. */
    private fun dock(): Rect = bounds("bottom_nav_bar").inflate(with(compose.density) { 8.dp.toPx() })

    /** Les boutons de la carte, sous la carte de statistiques et au-dessus du dock (ou à côté). */
    private fun assertButtonsClear(tags: List<String>, besideDock: Boolean = false) {
        compose.waitForIdle()
        val stats = bounds("live_stats_panel")
        val dock = dock()
        tags.forEach { tag ->
            val b = bounds(tag)
            assertTrue("$tag monte sur la carte de statistiques", b.top >= stats.bottom)
            if (besideDock) assertTrue("$tag empiète sur le dock", b.left >= dock.right || b.bottom <= dock.top)
            else assertTrue("$tag passe sous le dock", b.bottom <= dock.top)
        }
    }

    // ------------------------------------------------------------ Enregistrer

    @Test
    fun au_choix_les_boutons_restent_entre_les_statistiques_et_le_dock() {
        seed(); preloadTracks(); recording(); waitForTag("action_fab")
        compose.onNodeWithTag("action_fab").performClick()
        waitForTag("start_new_track_fab")
        assertButtonsClear(
            listOf("map_tools_toggle", "recenter_button", "cancel_start_options_fab", "resume_existing_track_fab", "start_new_track_fab")
        )
        // Le bouton principal reste en bas à droite.
        val main = bounds("start_new_track_fab")
        listOf("map_tools_toggle", "recenter_button", "cancel_start_options_fab", "resume_existing_track_fab").forEach {
            assertTrue("$it plus bas que le bouton principal", bounds(it).bottom <= main.bottom + 1f)
        }
    }

    @Test
    fun en_enregistrement_les_boutons_restent_entre_les_statistiques_et_le_dock() {
        startLive(); recording(); waitForTag("stop_fab")
        // Outils dépliés : la loupe ne doit pas non plus monter sur les statistiques.
        compose.onNodeWithTag("map_tools_toggle").performClick()
        waitForTag("map_search_button")
        assertButtonsClear(listOf("map_search_button", "map_tools_toggle", "recenter_button", "pause_resume_fab", "stop_fab"))
    }

    @Test
    fun la_carte_sans_localisation_defile_jusqu_a_son_bouton() {
        recording(permission = false); waitForTag("grant_permission_button")
        // Jusqu'au bout : la carte doit pouvoir remonter au-dessus du dock.
        compose.onNode(hasScrollAction() and hasAnyDescendant(hasTestTag("grant_permission_button")))
            .performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 10_000f) }
        compose.waitForIdle()
        assertTrue("« Autoriser » reste sous le dock", bounds("grant_permission_button").bottom <= dock().top)
    }

    // ------------------------------------------------------------ Historique

    @Test
    fun le_bouton_d_import_ne_couvre_aucun_parcours() {
        seed(); history(); waitForTag("track_card_1")
        compose.waitForIdle()
        val import = bounds("import_button")
        for (id in 1L..4L) {
            if (compose.onAllNodesWithTag("track_card_$id", useUnmergedTree = true).fetchSemanticsNodes().isEmpty()) continue
            assertFalse("l'import couvre le parcours $id", import.overlaps(bounds("track_card_$id")))
        }
        assertTrue("le premier parcours, menu compris, passe sous le dock", bounds("track_actions_1").bottom <= dock().top)
        assertEquals("marge des cartes", with(compose.density) { 16.dp.toPx() }, bounds("track_card_1").left, 1f)
    }

    /**
     * L'écran vide d'avant ne débordait pas : sa colonne, plus haute que sa place, écrasait
     * ce qui venait après l'illustration. Titre, phrase et bouton tombaient à une hauteur
     * nulle, et seul le halo restait, posé sur les catégories.
     */
    @Test
    fun l_ecran_vide_tient_entre_les_categories_et_le_dock() {
        history(); waitForTag("history_empty_recorded")
        compose.waitForIdle()
        val context = ApplicationProvider.getApplicationContext<Context>()
        val categories = bounds("history_categories")
        val title = compose.onNodeWithText(context.getString(R.string.empty_recorded_title), useUnmergedTree = true)
            .fetchSemanticsNode().let { Rect(it.positionInRoot, it.size.toSize()) }
        val button = bounds("empty_state_action_button")
        assertTrue("le titre de l'écran vide est écrasé", title.height > 0f)
        assertTrue("l'écran vide déborde sur les catégories", title.top >= categories.bottom)
        assertTrue("le bouton de l'écran vide est écrasé", button.height >= with(compose.density) { 44.dp.toPx() })
        assertTrue("le bouton de l'écran vide passe sous le dock", button.bottom <= dock().top)
    }

    @Test
    fun la_barre_de_selection_laisse_voir_la_selection_et_le_premier_parcours() {
        seed(); history(); waitForTag("history_start_selection")
        compose.onNodeWithTag("history_start_selection").performClick()
        waitForTag("selection_action_bar")
        compose.waitForIdle()
        val bar = bounds("selection_action_bar")
        listOf("history_categories", "selection_close", "history_select_all", "track_card_1").forEach {
            assertFalse("$it sous la barre de la sélection", bar.overlaps(bounds(it)))
        }
    }

    @Test
    fun la_feuille_apparence_du_trace_defile_jusqu_a_appliquer() {
        seed(); history(); waitForTag("track_color_button_1")
        compose.onNodeWithTag("track_color_button_1").performClick()
        waitForTag("color_apply_button")
        compose.onNodeWithTag("color_apply_button").performScrollTo().assertIsDisplayed().performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("color_apply_button").fetchSemanticsNodes().isEmpty() }
    }

    // ------------------------------------------------------------ Paysage

    // ------------------------------------------------------------ Fiche

    @Test
    fun la_fiche_montre_son_titre_au_dessus_de_ses_boutons() {
        seed()
        docked("historique") { m ->
            DetailView(trackId = 1, viewModel = viewModel, onBackClick = {}, modifier = m.aboveDock())
        }
        waitForTag("detail_track_name")
        waitForTag("resume_track_button")
        compose.waitForIdle()
        // Avec ses 340 dp de carte sur 321 dp de page, la fiche repoussait tout le tiroir
        // des chiffres sous ses boutons : ni titre ni chiffre, rien à faire défiler.
        assertTrue(
            "le titre de la fiche passe sous ses boutons",
            bounds("detail_track_name").bottom <= bounds("resume_track_button").top
        )
    }

    @Config(qualifiers = PAYSAGE)
    @Test
    fun en_paysage_les_boutons_d_enregistrer_se_posent_a_cote_du_dock() {
        startLive(); recording(); waitForTag("stop_fab")
        assertButtonsClear(listOf("map_tools_toggle", "recenter_button", "pause_resume_fab", "stop_fab"), besideDock = true)
        val dock = dock()
        val stop = bounds("stop_fab")
        assertTrue("le bouton principal n'est pas à côté du dock", stop.left >= dock.right)
        assertEquals("le bouton principal n'est pas à la hauteur du dock", dock.center.y, stop.center.y, 2f)
    }

    @Config(qualifiers = PAYSAGE)
    @Test
    fun en_paysage_l_import_se_pose_a_cote_du_dock() {
        seed(); history(); waitForTag("track_card_1")
        compose.waitForIdle()
        val dock = dock()
        val import = bounds("import_button")
        assertTrue("l'import n'est pas à côté du dock", import.left >= dock.right)
        assertEquals("l'import n'est pas à la hauteur du dock", dock.center.y, import.center.y, 2f)
        // Le libellé tient : le bouton reste déplié.
        assertTrue(compose.onAllNodesWithText("Importer GPX / KML").fetchSemanticsNodes().isNotEmpty())
    }

    // ------------------------------------------------------------ Portrait

    @Config(qualifiers = RobolectricDeviceQualifiers.Pixel8)
    @Test
    fun sur_un_telephone_en_portrait_rien_ne_bouge() {
        seed(); history(); waitForTag("track_card_1")
        compose.waitForIdle()
        val dock = dock()
        val import = bounds("import_button")
        // Bouton déplié, 16 dp au-dessus de la place réservée au dock.
        val density = compose.density.density
        assertEquals(dock.top - (DockReservedHeight.value - 92f + 16f) * density, import.bottom, 2f)
        assertTrue(compose.onAllNodesWithText("Importer GPX / KML").fetchSemanticsNodes().isNotEmpty())
        // L'en-tête reste fixe au-dessus de la liste, et les cartes gardent leur marge.
        assertTrue(bounds("history_categories").bottom <= bounds("history_list").top)
        assertEquals(16f * density, bounds("track_card_1").left, 1f)
    }
}
