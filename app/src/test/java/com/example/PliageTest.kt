package com.example

import android.Manifest
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.model.Track
import com.example.data.model.TrackPoint
import com.example.util.OnboardingPreferences
import org.junit.After
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** L'écran extérieur d'un Galaxy Z Fold 5. */
private const val COUVERTURE_FOLD = "w344dp-h882dp-normal-long-notround-any-port-420dpi-keyshidden-nonav"

/** Le même Fold, ouvert. */
private const val FOLD_OUVERT = "w690dp-h829dp-large-notlong-notround-any-port-420dpi-keyshidden-nonav"

/** Une tablette de 11 pouces tenue à l'horizontale. */
private const val TABLETTE_PAYSAGE = "w1280dp-h800dp-xlarge-notlong-notround-any-land-xhdpi-keyshidden-nonav"

/**
 * Pliants (Galaxy Fold, Flip) : plier ou déplier change la taille de l'écran, et Android
 * recréait l'activité. L'appli repartait alors sur Enregistrer : fiche refermée, outil
 * refermé, points posés sur la carte perdus. Le premier test échoue sur l'ancien
 * manifeste ; les deux suivants, sur l'ancien état non sauvegardé. Le dernier : sur une
 * tablette tenue à l'horizontale, la fiche s'ouvre à côté de la liste au lieu de la
 * recouvrir.
 *
 * L'appli entière tourne ici, `MainActivity` comprise : la base est celle de l'appli.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = COUVERTURE_FOLD, sdk = [34])
class PliageTest {

    @get:Rule val compose = createEmptyComposeRule()

    private var scenario: ActivityScenario<MainActivity>? = null

    @Before
    fun setUp() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        // Ni l'accueil ni les demandes d'autorisation : l'appli s'ouvre sur ses onglets.
        Shadows.shadowOf(app).grantPermissions(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
            Manifest.permission.ACCESS_BACKGROUND_LOCATION,
            Manifest.permission.POST_NOTIFICATIONS
        )
        OnboardingPreferences.setCompleted(app)
    }

    @After
    fun tearDown() {
        scenario?.close()
    }

    private fun has(tag: String) =
        compose.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun waitForTag(tag: String) = compose.waitUntil(10_000) { has(tag) }

    private fun open(tab: String, shows: String) {
        waitForTag(tab)
        compose.onNodeWithTag(tab).performClick()
        waitForTag(shows)
    }

    @Test
    fun deplier_ne_recree_pas_l_activite() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val before = controller.get()
        open("tab_button_history", "history_categories")

        RuntimeEnvironment.setQualifiers(FOLD_OUVERT)
        controller.configurationChange()

        assertSame("déplier le téléphone recrée l'activité", before, controller.get())
        compose.waitForIdle()
        assertTrue("l'historique n'est plus affiché après le dépliage", has("history_categories"))
        controller.pause().stop().destroy()
    }

    @Test
    fun une_activite_recreee_garde_l_outil_ouvert() {
        scenario = ActivityScenario.launch(MainActivity::class.java)
        open("tab_button_tools", "open_merge_tool_button")
        compose.onNodeWithTag("open_merge_tool_button").performClick()
        // La page de l'outil, avec ou sans assez de parcours dans la base de l'appli.
        waitForTag("merge_tool")

        scenario!!.recreate()

        waitForTag("merge_tool")
    }

    /** Un parcours dans la base de l'appli, qui refuse le fil principal. */
    private fun insertTrack(): Long {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        return kotlinx.coroutines.runBlocking(kotlinx.coroutines.Dispatchers.IO) {
            val dao = AppDatabase.getInstance(app).trackDao
            val start = 1_790_500_000_000L
            val trackId = dao.insertTrack(
                Track(name = "Tour du lac", startTime = start, endTime = start + 3_600_000, totalDistance = 5_000.0, duration = 3_600)
            )
            dao.insertTrackPoints((0 until 20).map { i ->
                TrackPoint(trackId = trackId, latitude = 45.76 + i * 0.0006, longitude = 1.86, altitude = 650.0, timestamp = start + i * 60_000L)
            })
            trackId
        }
    }

    @Test
    fun une_activite_recreee_garde_la_fiche_ouverte() {
        val id = insertTrack()
        scenario = ActivityScenario.launch(MainActivity::class.java)
        open("tab_button_history", "track_card_$id")
        compose.onNodeWithTag("track_card_$id").performClick()
        waitForTag("detail_screen")

        scenario!!.recreate()

        waitForTag("detail_screen")
        waitForTag("detail_track_name")
    }

    @Config(qualifiers = TABLETTE_PAYSAGE)
    @Test
    fun tablette_la_fiche_s_ouvre_a_cote_de_la_liste() {
        val id = insertTrack()
        scenario = ActivityScenario.launch(MainActivity::class.java)
        open("tab_button_history", "track_card_$id")
        // Rien de choisi : le volet de droite y invite.
        waitForTag("history_detail_pane_empty")

        compose.onNodeWithTag("track_card_$id").performClick()

        waitForTag("detail_track_name")
        assertTrue("la fiche recouvre la liste", has("history_categories") && has("track_card_$id"))
        assertTrue("la fiche n'est pas dans le volet de droite", has("history_detail_pane"))
    }
}
