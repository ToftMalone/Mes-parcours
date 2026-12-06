package com.example

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.text.TextLayoutResult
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
import com.example.ui.component.FoldPosture
import com.example.ui.component.LocalFoldPosture
import com.example.ui.component.ReadableWidth
import com.example.ui.component.StatsPanelMaxWidth
import com.example.ui.component.aboveDock
import com.example.ui.screen.DetailView
import com.example.ui.screen.HistoryTab
import com.example.ui.screen.TrackingTab
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.TrackViewModel
import com.example.util.FormatUtils
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import kotlinx.coroutines.cancel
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

/** L'écran extérieur d'un Galaxy Z Fold 5. */
private const val COUVERTURE_FOLD = "w344dp-h882dp-normal-long-notround-any-port-420dpi-keyshidden-nonav"

/** L'écran extérieur d'un Galaxy Z Flip (le couvercle). */
private const val COUVERCLE_FLIP = "w360dp-h374dp-normal-notlong-notround-any-port-xhdpi-keyshidden-nonav"

/** Un Galaxy Fold ouvert, tenu à l'horizontale. */
private const val FOLD_OUVERT_PAYSAGE = "w829dp-h690dp-large-notlong-notround-any-land-420dpi-keyshidden-nonav"

/** Une tablette de 11 pouces tenue à l'horizontale. */
private const val TABLETTE_PAYSAGE = "w1280dp-h800dp-xlarge-notlong-notround-any-land-xhdpi-keyshidden-nonav"

/** Un Galaxy Z Flip ouvert. */
private const val FLIP_OUVERT = "w411dp-h1006dp-normal-long-notround-any-port-420dpi-keyshidden-nonav"

/**
 * Tablettes et pliants (Galaxy Fold, Flip), demandés par l'auteur après captures sur les
 * tailles réelles : chiffres rognés et libellé coupé sur les écrans extérieurs, pages
 * étirées sur tablette, fiche réduite à une bande à l'horizontale, mode Flex. Chaque test
 * échoue sur le code d'avant ; le dernier vérifie qu'un téléphone garde tout comme avant.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = RobolectricDeviceQualifiers.Pixel8, sdk = [34])
class TablettesPliantsTest {

    @get:Rule val compose = createComposeRule()

    private lateinit var db: AppDatabase
    private lateinit var viewModel: TrackViewModel
    private lateinit var repository: TrackRepository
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
        // Ni la base fermée : voir ScreensScreenshotTest.tearDown.
        viewModel.viewModelScope.cancel()
    }

    /** Un parcours enregistré de 18,4 km et 386 m de dénivelé, identifiant 1. */
    private fun seed(): Long = runBlocking {
        val start = 1_790_500_000_000L
        val id = db.trackDao.insertTrack(
            Track(
                name = "Boucle du lac de Vassivière", startTime = start, endTime = start + 15_120_000,
                totalDistance = 18_400.0, duration = 15_120, elevationGain = 386.0, elevationLoss = 386.0,
                avgSpeed = 1.2, maxSpeed = 2.7
            )
        )
        db.trackDao.insertTrackPoints((0 until 60).map { i ->
            TrackPoint(trackId = id, latitude = 45.76 + i * 0.0006, longitude = 1.86, altitude = 650.0 + i, timestamp = start + i * 60_000L)
        })
        id
    }

    private fun docked(tab: String, aboveDock: Boolean = false, content: @androidx.compose.runtime.Composable (Modifier) -> Unit) {
        compose.setContent {
            MyApplicationTheme(darkTheme = false) {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                    content(Modifier.fillMaxSize().then(if (aboveDock) Modifier.aboveDock() else Modifier))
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

    private fun detail(id: Long) = docked("historique", aboveDock = true) { m ->
        DetailView(trackId = id, viewModel = viewModel, onBackClick = {}, modifier = m)
    }

    private fun waitForTag(tag: String) {
        compose.waitUntil(10_000) { compose.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
    }

    /** Où l'élément est réellement posé, sans le rogner à ses parents. */
    private fun SemanticsNode.box() = Rect(positionInRoot, size.toSize())

    private fun bounds(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().box()

    private fun layoutOf(node: SemanticsNode): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(results)
        return results.single()
    }

    private fun px(dp: Float) = dp * compose.density.density

    // ------------------------------------------------------------ Points 2 et 3

    @Config(qualifiers = COUVERTURE_FOLD)
    @Test
    fun ecran_exterieur_du_fold_le_denivele_d_une_carte_n_est_pas_rogne() {
        seed(); history(); waitForTag("track_card_1")
        compose.waitForIdle()
        val text = FormatUtils.formatElevationShort(386.0)
        val node = compose.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode()
        val layout = layoutOf(node)
        // Rogné, le chiffre passait à la ligne dans un texte d'une ligne : la suite débordait.
        assertFalse("« $text » rogné sur l'écran extérieur du Fold", layout.didOverflowHeight)
        assertTrue("le dénivelé sort de sa carte", node.box().right <= bounds("track_card_1").right)
    }

    @Config(qualifiers = COUVERCLE_FLIP)
    @Test
    fun couvercle_du_flip_le_bouton_reprendre_n_est_pas_coupe() {
        val id = seed(); detail(id); waitForTag("resume_track_button")
        compose.waitForIdle()
        val context = ApplicationProvider.getApplicationContext<Context>()
        val labels = listOf(context.getString(com.example.R.string.detail_resume_track), context.getString(com.example.R.string.action_resume))
        val node = labels.firstNotNullOf { label ->
            compose.onAllNodesWithText(label, useUnmergedTree = true).fetchSemanticsNodes().firstOrNull()
        }
        // Coupé, le libellé passait à la ligne dans un bouton de hauteur fixe : la seconde
        // ligne débordait. (`didOverflowWidth` ne dit rien ici : Compose le lève pour tout
        // texte plus court que sa place.)
        assertFalse("libellé de « Reprendre » coupé sur le couvercle du Flip", layoutOf(node).didOverflowHeight)
        assertTrue("libellé hors de son bouton", node.box().right <= bounds("resume_track_button").right)
    }

    @Test
    fun telephone_le_bouton_garde_son_libelle_entier() {
        val id = seed(); detail(id); waitForTag("resume_track_button")
        val context = ApplicationProvider.getApplicationContext<Context>()
        compose.onNodeWithText(context.getString(com.example.R.string.detail_resume_track), useUnmergedTree = true).fetchSemanticsNode()
    }

    // ------------------------------------------------- Fiche dans une fenêtre très basse

    @Config(qualifiers = COUVERCLE_FLIP)
    @Test
    fun couvercle_du_flip_la_fiche_montre_son_titre_au_dessus_de_ses_boutons() {
        val id = seed(); detail(id); waitForTag("detail_track_name")
        waitForTag("resume_track_button")
        compose.waitForIdle()
        // Avec ses 340 dp de carte sur 282 dp de page, la fiche repoussait tout le tiroir
        // des chiffres sous ses boutons : ni titre ni chiffre, rien à faire défiler.
        assertTrue(
            "le titre de la fiche passe sous ses boutons",
            bounds("detail_track_name").bottom <= bounds("resume_track_button").top
        )
    }

    // ------------------------------------------------------------ Point 4

    @Config(qualifiers = TABLETTE_PAYSAGE)
    @Test
    fun tablette_les_cartes_de_l_historique_tiennent_dans_la_largeur_de_lecture() {
        seed(); history(); waitForTag("track_card_1")
        compose.waitForIdle()
        val card = bounds("track_card_1")
        val screen = compose.onNodeWithTag("history_list", useUnmergedTree = true).fetchSemanticsNode().box()
        assertTrue("carte étirée sur ${card.width / compose.density.density} dp", card.width <= px(ReadableWidth.value))
        assertEquals("carte décentrée", screen.center.x, card.center.x, 2f)
    }

    @Config(qualifiers = TABLETTE_PAYSAGE)
    @Test
    fun tablette_le_bandeau_des_statistiques_ne_traverse_plus_l_ecran() {
        repository.updateGpsStatus(com.example.data.model.GpsStatus.FOUND)
        docked("enregistrer") { m ->
            TrackingTab(viewModel = viewModel, hasLocationPermission = true, onRequestPermission = {}, modifier = m)
        }
        waitForTag("live_stats_panel")
        compose.waitForIdle()
        assertTrue("bandeau trop large", bounds("live_stats_panel").width <= px(StatsPanelMaxWidth.value) + 1f)
    }

    // ------------------------------------------------------------ Point 5

    @Config(qualifiers = FOLD_OUVERT_PAYSAGE)
    @Test
    fun fold_a_l_horizontale_la_fiche_met_la_carte_a_gauche_et_les_chiffres_a_droite() {
        val id = seed(); detail(id); waitForTag("detail_track_name")
        compose.waitForIdle()
        val screen = compose.onNodeWithTag("detail_screen", useUnmergedTree = true).fetchSemanticsNode().box()
        val title = bounds("detail_track_name")
        val resume = bounds("resume_track_button")
        assertTrue("le titre n'est pas à droite de la carte", title.left >= screen.center.x)
        assertTrue("les boutons ne sont pas sous les chiffres", resume.left >= screen.center.x)
        // Les chiffres commencent en haut de l'écran, et non sous une bande de carte de
        // 340 dp qui les poussait sous les boutons.
        assertTrue("le titre reste sous la carte", title.top < px(150f))
        assertTrue("le titre passe sous les boutons", title.bottom <= resume.top)
    }

    // ------------------------------------------------------------ Point 7

    @Config(qualifiers = FLIP_OUVERT)
    @Test
    fun flip_pose_a_moitie_plie_la_carte_en_haut_les_boutons_en_bas() {
        repository.updateGpsStatus(com.example.data.model.GpsStatus.FOUND)
        repository.setTrackingState(true)
        repository.updateLiveStats(LiveStats(durationSec = 1462, distanceMeters = 3440.0, currentSpeedMps = 3.6))
        // Charnière au milieu de l'écran, 8 dp de haut.
        val hingeTop = px(499f).toInt()
        val hingeBottom = px(507f).toInt()
        compose.setContent {
            CompositionLocalProvider(LocalFoldPosture provides FoldPosture.Tabletop(hingeTop, hingeBottom)) {
                MyApplicationTheme(darkTheme = false) {
                    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                        TrackingTab(viewModel = viewModel, hasLocationPermission = true, onRequestPermission = {}, modifier = Modifier.fillMaxSize())
                        FloatingDockHost(visible = true, modifier = Modifier.align(Alignment.BottomCenter)) { m ->
                            FloatingDock(currentTab = "enregistrer", onTabSelected = {}, showUpdateBadge = false, modifier = m)
                        }
                    }
                }
            }
        }
        waitForTag("stop_fab")
        compose.waitForIdle()
        assertTrue("la carte passe sous la charnière", bounds("tracking_map").bottom <= hingeTop + 1f)
        assertTrue("les chiffres restent sur la carte", bounds("live_stats_panel").top >= hingeBottom)
        listOf("stop_fab", "pause_resume_fab", "map_tools_toggle").forEach {
            assertTrue("$it reste sur la moitié haute", bounds(it).top >= hingeBottom)
        }
    }

    @Config(qualifiers = FLIP_OUVERT)
    @Test
    fun flip_a_plat_rien_ne_change() {
        repository.updateGpsStatus(com.example.data.model.GpsStatus.FOUND)
        docked("enregistrer") { m ->
            TrackingTab(viewModel = viewModel, hasLocationPermission = true, onRequestPermission = {}, modifier = m)
        }
        waitForTag("live_stats_panel")
        compose.waitForIdle()
        val map = bounds("tracking_map")
        val screen = compose.onRoot(useUnmergedTree = true).fetchSemanticsNode().box()
        assertEquals("la carte ne prend plus tout l'écran", screen.height, map.height, 1f)
        assertTrue("les chiffres ne sont plus en haut", bounds("live_stats_panel").top < px(120f))
    }

}
