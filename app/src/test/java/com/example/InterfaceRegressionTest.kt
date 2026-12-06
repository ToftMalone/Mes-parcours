package com.example

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.model.Track
import com.example.data.model.TrackPoint
import com.example.data.repository.TrackRepository
import com.example.ui.component.DockReservedHeight
import com.example.ui.component.FloatingDock
import com.example.ui.component.FloatingDockHost
import com.example.ui.screen.DetailView
import com.example.ui.screen.HistoryTab
import com.example.ui.screen.ToolsTab
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.TrackViewModel
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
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

/**
 * Défauts d'interface trouvés à la relecture d'après la 2.5, chacun vérifié image par
 * image avant correction : la fiche qui montrait d'abord le parcours regardé avant, l'outil
 * qui plongeait derrière le dock en se refermant, et les cartes de l'historique qui
 * restaient invisibles près d'une demi-seconde après un défilement. S'y ajoutent l'œil
 * d'un parcours : deux appuis rapprochés qui le laissaient ouvert, et l'œil ouvert
 * d'office à l'import. Et, après la 2.6, l'icône du dock qui sautait au changement
 * d'onglet.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = RobolectricDeviceQualifiers.Pixel8, sdk = [34])
class InterfaceRegressionTest {

    @get:Rule val compose = androidx.compose.ui.test.junit4.createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private lateinit var db: AppDatabase
    private lateinit var viewModel: TrackViewModel
    private lateinit var repository: TrackRepository
    private val jobs = mutableListOf<kotlinx.coroutines.Job>()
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

    /** [count] parcours « Parcours n », du plus récent (n = 0, identifiant 1) au plus ancien. */
    private fun seed(count: Int) = runBlocking {
        for (n in 0 until count) {
            val start = 1_790_500_000_000L - n * 86_400_000L
            val id = db.trackDao.insertTrack(
                Track(name = "Parcours $n", startTime = start, endTime = start + 3_600_000, totalDistance = 5_000.0, duration = 3_600)
            )
            db.trackDao.insertTrackPoints((0 until 30).map { i ->
                TrackPoint(
                    trackId = id,
                    latitude = 45.76 + n + i * 0.0006,
                    longitude = 1.86 + i * 0.0003,
                    altitude = 650.0 + i,
                    timestamp = start + i * 60_000L
                )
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

    private fun waitForTag(tag: String) {
        compose.waitUntil(10_000) { compose.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
    }

    /**
     * Vrai si l'élément [tag] est réellement dessiné : son texte sombre est à l'écran. La
     * vue est dessinée à la main sur le fil principal : `captureToImage` attend une image
     * du système, qui ne vient pas tant que l'horloge des tests est arrêtée.
     */
    private fun isDrawn(tag: String): Boolean {
        val bounds = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
        var dark = 0
        compose.runOnUiThread {
            val content = compose.activity.findViewById<android.view.ViewGroup>(android.R.id.content)
            val root = content.getChildAt(0)
            val bitmap = android.graphics.Bitmap.createBitmap(root.width, root.height, android.graphics.Bitmap.Config.ARGB_8888)
            root.draw(android.graphics.Canvas(bitmap))
            val left = bounds.left.toInt().coerceIn(0, root.width - 1)
            val right = bounds.right.toInt().coerceIn(left + 1, root.width)
            val top = bounds.top.toInt().coerceIn(0, root.height - 1)
            val bottom = bounds.bottom.toInt().coerceIn(top + 1, root.height)
            for (x in left until right step 2) {
                for (y in top until bottom step 2) {
                    val c = bitmap.getPixel(x, y)
                    if (android.graphics.Color.red(c) + android.graphics.Color.green(c) + android.graphics.Color.blue(c) < 300) dark++
                }
            }
        }
        return dark > 50
    }

    @Test
    fun la_fiche_n_affiche_jamais_le_parcours_regarde_avant() {
        seed(2)
        // Fiche du parcours « Parcours 0 », puis celle de « Parcours 1 » sans que la
        // sélection ait été vidée entre les deux : c'est ce que faisait le dock, et ce que
        // font encore les outils (sélection posée juste avant l'ouverture).
        var shownId by mutableLongStateOf(1L)
        compose.setContent {
            MyApplicationTheme(darkTheme = false) {
                key(shownId) { DetailView(trackId = shownId, viewModel = viewModel, onBackClick = {}) }
            }
        }
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Parcours 0").fetchSemanticsNodes().isNotEmpty() }

        compose.mainClock.autoAdvance = false
        compose.runOnUiThread {
            shownId = 2L
            // L'horloge arrêtée ne laisse pas passer l'avis de changement d'état : sans
            // lui, la fiche ne serait recomposée qu'à la reprise de l'horloge.
            androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
        }
        compose.mainClock.advanceTimeByFrame()
        assertTrue(
            "la fiche du second parcours n'a pas été composée",
            compose.onAllNodesWithTag("detail_screen").fetchSemanticsNodes().isNotEmpty()
        )
        assertTrue(
            "la fiche du second parcours montre le nom du premier",
            compose.onAllNodesWithText("Parcours 0").fetchSemanticsNodes().isEmpty()
        )

        compose.mainClock.autoAdvance = true
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Parcours 1").fetchSemanticsNodes().isNotEmpty() }
        assertTrue(compose.onAllNodesWithText("Parcours 0").fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun un_outil_qui_se_ferme_garde_sa_place_au_dessus_du_dock() {
        seed(3)
        compose.setContent {
            MyApplicationTheme(darkTheme = false) {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                    ToolsTab(viewModel = viewModel, contentPadding = tabPadding, modifier = Modifier.fillMaxSize())
                    FloatingDockHost(visible = true, modifier = Modifier.align(Alignment.BottomCenter)) { m ->
                        FloatingDock(currentTab = "outils", onTabSelected = {}, showUpdateBadge = false, modifier = m)
                    }
                }
            }
        }
        waitForTag("open_merge_tool_button")
        compose.onNodeWithTag("open_merge_tool_button").performClick()
        waitForTag("confirm_merge_button")
        compose.waitForIdle()
        val open = compose.onNodeWithTag("confirm_merge_button").getBoundsInRoot()
        // L'outil s'arrête de lui-même au-dessus du dock (92 dp, barre système comprise) :
        // c'est ce qui lui évite d'en recevoir la marge de l'extérieur, un tour trop tard.
        val screen = compose.onRoot().getBoundsInRoot()
        assertTrue("le bouton de l'outil passe sous le dock", open.bottom <= screen.bottom - 92.dp)

        // L'outil repart vers la droite : son bouton glisse avec lui, sans descendre.
        compose.mainClock.autoAdvance = false
        compose.onNodeWithTag("merge_tool_back_button").performClick()
        repeat(3) {
            compose.mainClock.advanceTimeByFrame()
            val leaving = compose.onNodeWithTag("confirm_merge_button").getBoundsInRoot()
            assertEquals("le bouton de l'outil qui se ferme a quitté sa place", open.bottom.value, leaving.bottom.value, 0.5f)
        }
    }

    private fun history() {
        compose.setContent {
            MyApplicationTheme(darkTheme = false) {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                    HistoryTab(viewModel = viewModel, onNavigateToDetails = {}, contentPadding = tabPadding, modifier = Modifier.fillMaxSize())
                }
            }
        }
    }

    @Test
    fun les_cartes_qui_arrivent_en_defilant_sont_dessinees_tout_de_suite() {
        seed(60)
        preloadTracks()
        history()
        waitForTag("history_list")
        compose.mainClock.advanceTimeBy(2_000)

        compose.mainClock.autoAdvance = false
        compose.onNodeWithTag("history_list").performScrollToIndex(45)
        compose.mainClock.advanceTimeByFrame()
        // « Parcours 45 » : identifiant 46.
        assertTrue("carte arrivée en défilant, encore invisible", isDrawn("track_card_46"))
    }

    @Test
    fun la_liste_garde_son_entree_echelonnee_a_l_affichage() {
        seed(10)
        preloadTracks()
        compose.mainClock.autoAdvance = false
        history()
        compose.mainClock.advanceTimeByFrame()
        // La quatrième carte attend son tour (90 ms), puis glisse en place.
        assertFalse("entrée échelonnée perdue", isDrawn("track_card_4"))
        compose.mainClock.advanceTimeBy(800)
        assertTrue(isDrawn("track_card_4"))
    }

    @Test
    fun deux_appuis_sur_l_oeil_remettent_le_parcours_comme_avant() {
        seed(1)
        val copy = runBlocking { db.trackDao.getTrackById(1)!! }
        assertFalse(copy.isSelectedForMap)
        // Deux appuis rapprochés : l'écran n'a pas encore reçu la première écriture, et
        // passe deux fois la même copie.
        viewModel.toggleTrackSelectionForMap(copy)
        viewModel.toggleTrackSelectionForMap(copy)
        val deadline = System.currentTimeMillis() + 5_000
        while (System.currentTimeMillis() < deadline) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            Thread.sleep(20)
        }
        assertFalse(
            "deux appuis sur l'œil ont laissé le parcours affiché",
            runBlocking { db.trackDao.getTrackById(1)!!.isSelectedForMap }
        )
    }

    /**
     * Un parcours importé arrive l'œil ouvert, à la demande de l'auteur : on importe un
     * tracé pour le voir sur la carte. Les autres (enregistrés, fusionnés, issus d'un
     * outil) gardent leurs règles.
     */
    @Test
    fun un_parcours_importe_arrive_affiche_sur_la_carte() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val file = java.io.File(context.cacheDir, "balade.gpx")
        file.writeText(
            "<?xml version=\"1.0\"?><gpx><trk><name>Balade</name><trkseg>" +
                "<trkpt lat=\"45.76\" lon=\"1.86\"><time>2026-05-01T08:00:00Z</time></trkpt>" +
                "<trkpt lat=\"45.77\" lon=\"1.87\"><time>2026-05-01T08:10:00Z</time></trkpt>" +
                "</trkseg></trk></gpx>"
        )
        val id = runBlocking { repository.importTrackFromUri(context, android.net.Uri.fromFile(file)) }
        val imported = runBlocking { db.trackDao.getTrackById(id)!! }
        assertTrue(imported.isImported)
        assertTrue("un parcours importé arrive l'œil fermé", imported.isSelectedForMap)
        assertEquals(
            "il fait partie des tracés que la carte dessine",
            listOf(id),
            runBlocking { db.trackDao.getSelectedImportedTracksFlow().first().map { it.id } }
        )
    }

    /**
     * Le dock au changement d'onglet, image par image : l'icône de l'onglet qu'on quitte
     * se recentre en glissant. Son libellé sortait de la rangée d'un coup vers 200 ms, et
     * l'icône, plaquée à gauche jusque-là, sautait de 14 dp en une image ; celle de
     * l'onglet ouvert sautait de même vers la gauche à la première image.
     */
    @Test
    fun le_dock_recentre_l_icone_de_l_onglet_quitte_sans_saut() {
        var tab by androidx.compose.runtime.mutableStateOf("enregistrer")
        compose.setContent {
            MyApplicationTheme(darkTheme = false) {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                    FloatingDockHost(visible = true, modifier = Modifier.align(Alignment.BottomCenter)) { m ->
                        FloatingDock(currentTab = tab, onTabSelected = { tab = it }, showUpdateBadge = false, modifier = m)
                    }
                }
            }
        }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        compose.mainClock.advanceTimeBy(3_000)
        compose.onNodeWithTag("tab_button_history").performClick()
        // Réduit, l'onglet quitté se nomme par son icône : c'est elle qu'on suit.
        val label = ApplicationProvider.getApplicationContext<Context>().getString(com.example.R.string.nav_record)
        fun iconInTab(): Float? {
            val icons = compose.onAllNodes(androidx.compose.ui.test.hasContentDescription(label), useUnmergedTree = true)
                .fetchSemanticsNodes()
            val icon = icons.singleOrNull() ?: return null
            val tabNode = compose.onNodeWithTag("tab_button_tracking").fetchSemanticsNode()
            return icon.positionInRoot.x - tabNode.positionInRoot.x
        }
        val positions = (1..40).mapNotNull {
            compose.mainClock.advanceTimeBy(16)
            iconInTab()
        }
        assertTrue("l'icône de l'onglet quitté n'a pas été suivie", positions.size > 30)
        val biggest = positions.zipWithNext { a, b -> kotlin.math.abs(b - a) }.max()
        val limit = with(compose.density) { 4.dp.toPx() }
        assertTrue("l'icône saute de ${biggest / compose.density.density} dp d'une image à l'autre", biggest <= limit)
    }
}
