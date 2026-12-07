@file:Suppress("DEPRECATION")

package com.example.ui.screen

import com.example.ui.component.LocalFoldPosture
import com.example.ui.component.FoldPosture
import com.example.ui.component.StatsPanelMaxWidth
import com.example.ui.component.readableWidth
import com.example.R
import androidx.compose.ui.res.stringResource
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import com.example.ui.component.pressClickable
import com.example.ui.component.pressScale
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddLocationAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.GpsFixed
import androidx.compose.material.icons.rounded.GpsOff
import androidx.compose.material.icons.rounded.LocationDisabled
import androidx.compose.material.icons.rounded.LocationOff
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.rounded.CropSquare
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.GpsStatus
import com.example.data.model.LiveStats
import com.example.data.model.Track
import com.example.ui.component.CookieShape
import com.example.ui.component.LocalAppMessenger
import com.example.ui.component.GoToRequest
import com.example.ui.component.MapViewContainer
import com.example.ui.component.PlaceSearchDialog
import com.example.ui.component.MpDialog
import kotlinx.coroutines.launch
import com.example.ui.component.MpSheet
import com.example.ui.component.SheetHeader
import com.example.ui.component.ShapeBadge
import com.example.ui.component.TrackTile
import com.example.ui.theme.DisplayFontFamily
import com.example.ui.theme.LocalRecordingColor
import com.example.ui.viewmodel.TrackViewModel
import com.example.util.FormatUtils
import com.example.util.TrackStylePreferences
import java.util.Locale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.unit.Constraints
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import com.example.ui.component.DockBottomMargin
import com.example.ui.component.DockHeight
import com.example.ui.component.spaceBesideDock
import androidx.compose.foundation.layout.BoxWithConstraints
import com.example.ui.component.DockReservedHeight

enum class AlertState {
    LOST, FOUND
}

/** État des commandes du bas : chacun redessine le même bouton principal. */
private enum class ControlsMode { IDLE, CHOICE, RECORDING, PAUSED }

/**
 * Onglet « Carte » (appelé « Enregistrer » jusqu'après la 2.6) : la carte plein écran,
 * et par-dessus, comme sur la maquette, la pastille d'état du GPS, le bouton de fond de
 * carte, la carte de statistiques et le bouton principal qui se transforme d'un état à
 * l'autre (Démarrer → choix → Pause/Arrêter → Reprendre/Arrêter).
 */
@Composable
fun MapTab(
    viewModel: TrackViewModel,
    hasLocationPermission: Boolean,
    onRequestPermission: () -> Unit,
    modifier: Modifier = Modifier,
    onNavigateToDetails: (Long) -> Unit = {}
) {
    val context = LocalContext.current
    val messenger = LocalAppMessenger.current
    val isTracking by viewModel.isTracking.collectAsState()
    val isPaused by viewModel.isPaused.collectAsState()
    val liveStats by viewModel.liveStats.collectAsState()
    val livePoints by viewModel.livePoints.collectAsState()
    val currentTrackId by viewModel.currentTrackId.collectAsState()
    val selectedImportedPoints by viewModel.selectedImportedPoints.collectAsState()
    val bypassZoomThreshold by viewModel.bypassZoomThreshold.collectAsState()
    val allTracks by viewModel.allTracks.collectAsState()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var segmentToDelete by remember { mutableStateOf<com.example.data.repository.TrackRepository.TrackSegment?>(null) }

    // Démarrer : au premier appui, propose « nouveau parcours » ou « reprendre une
    // trace » au lieu de démarrer directement — s'il existe une trace à reprendre.
    var showStartOptions by remember { mutableStateOf(false) }
    var showResumePicker by remember { mutableStateOf(false) }

    var recenterTrigger by remember { mutableIntStateOf(0) }
    var goTo by remember { mutableStateOf<GoToRequest?>(null) }
    var toolsExpanded by remember { mutableStateOf(false) }
    var showSearch by remember { mutableStateOf(false) }
    var isAutoFollowActive by remember { mutableStateOf(viewModel.isAutoFollowActiveMap) }
    LaunchedEffect(isAutoFollowActive) {
        viewModel.isAutoFollowActiveMap = isAutoFollowActive
    }

    val gpsStatus by viewModel.gpsStatus.collectAsState()
    val gpsAccuracy by viewModel.gpsAccuracy.collectAsState()
    val currentUserLocation by viewModel.currentUserLocation.collectAsState()
    val currentAltitude by viewModel.currentAltitude.collectAsState()
    val isAppInForeground by viewModel.isAppInForeground.collectAsState()

    // Part de l'état courant : sinon chaque arrivée sur l'onglet, signal déjà
    // acquis, annonçait « Signal GPS trouvé » comme s'il venait de revenir.
    var delayedGpsStatus by remember { mutableStateOf(gpsStatus) }
    var activeAlertState by remember { mutableStateOf<AlertState?>(null) }

    LaunchedEffect(isAppInForeground) {
        if (isAppInForeground) {
            activeAlertState = null
        }
    }

    LaunchedEffect(activeAlertState) {
        if (activeAlertState != null) {
            kotlinx.coroutines.delay(2500L)
            activeAlertState = null
        }
    }

    LaunchedEffect(gpsStatus) {
        if (!isAppInForeground) {
            delayedGpsStatus = gpsStatus
            return@LaunchedEffect
        }
        if (gpsStatus == GpsStatus.FOUND) {
            val wasLost = delayedGpsStatus == GpsStatus.SEARCHING
            delayedGpsStatus = GpsStatus.FOUND
            if (wasLost) {
                activeAlertState = AlertState.FOUND
            }
        } else if (gpsStatus == GpsStatus.SEARCHING) {
            val wasFound = delayedGpsStatus == GpsStatus.FOUND
            // Trois secondes de confirmation avant d'annoncer une perte : un passage
            // sous un pont ne mérite pas une alerte.
            kotlinx.coroutines.delay(3000L)
            if (gpsStatus == GpsStatus.SEARCHING) {
                delayedGpsStatus = gpsStatus
                if (wasFound) {
                    activeAlertState = AlertState.LOST
                }
            }
        }
    }

    val mode = when {
        isTracking && isPaused -> ControlsMode.PAUSED
        isTracking -> ControlsMode.RECORDING
        showStartOptions -> ControlsMode.CHOICE
        else -> ControlsMode.IDLE
    }
    val signalFound = delayedGpsStatus == GpsStatus.FOUND
    val currentAlt = currentAltitude?.metersAboveSeaLevel
    val currentSpeed = currentUserLocation?.speed?.toDouble() ?: liveStats.currentSpeedMps

    // Hauteur de la carte de statistiques, pour poser le bandeau des tracés masqués
    // juste en dessous : elle grandit quand un enregistrement démarre.
    var statsCardHeightPx by remember { mutableIntStateOf(0) }

    // Déploiement de l'alerte de signal depuis le point du GPS (voir plus bas).
    var alertBoxOrigin by remember { mutableStateOf(Offset.Zero) }
    var gpsDotCenter by remember { mutableStateOf<Offset?>(null) }
    var shownAlert by remember { mutableStateOf<AlertState?>(null) }
    LaunchedEffect(activeAlertState) {
        activeAlertState?.let { shownAlert = it }
    }
    val alertReveal by animateFloatAsState(
        targetValue = if (activeAlertState != null) 1f else 0f,
        animationSpec = tween(450, easing = FastOutSlowInEasing),
        label = "gps_alert_reveal",
        finishedListener = { if (it == 0f) shownAlert = null }
    )
    val density = LocalDensity.current
    // Les boutons de la carte s'arrêtent sous la carte de statistiques et sous le bandeau
    // des tracés masqués (positions dans la fenêtre, comme celle de l'onglet).
    var zoomBannerBottomPx by remember { mutableStateOf<Float?>(null) }
    var tabTopPx by remember { mutableStateOf(0f) }

    // Mode Flex (Galaxy Flip ou Fold posé à moitié plié), à la demande de l'auteur : la
    // carte sur la moitié haute, les chiffres et les boutons sur la moitié basse, où l'on
    // touche l'écran sans le faire basculer. Seulement si la moitié haute a de quoi
    // montrer une carte. Hauteurs dans l'onglet, la charnière étant donnée dans la fenêtre.
    val posture = LocalFoldPosture.current
    val tabletop = (posture as? FoldPosture.Tabletop)?.let { hinge ->
        with(density) {
            val top = (hinge.hingeTopPx - tabTopPx).toDp()
            val bottom = (hinge.hingeBottomPx - tabTopPx).toDp()
            if (top >= TABLETOP_MIN_MAP_HEIGHT) top to bottom else null
        }
    }
    // Le bandeau des tracés masqués passe sous la carte de statistiques ; à moitié plié,
    // elle n'est plus sur la carte, et il remonte en haut de celle-ci.
    val zoomBannerTop = if (tabletop != null) 12.dp else with(density) { statsCardHeightPx.toDp() } + 36.dp

    val startNew = {
        viewModel.startRecording(context, context.getString(R.string.track_new_name), "Parcours")
        showStartOptions = false
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .onGloballyPositioned { tabTopPx = it.positionInRoot().y }
    ) {
        MapViewContainer(
            points = livePoints,
            modifier = (if (tabletop != null) Modifier.fillMaxWidth().height(tabletop.first) else Modifier.fillMaxSize())
                .testTag("main_map"),
            isInteractivityEnabled = true,
            recenterTrigger = recenterTrigger,
            currentUserLocation = currentUserLocation,
            overlayTracks = selectedImportedPoints,
            isCurrentTracking = isTracking,
            isPaused = isTracking && isPaused,
            zoomBannerTopPadding = zoomBannerTop,
            onZoomBannerBottom = { zoomBannerBottomPx = it },
            isAutoFollowActive = isAutoFollowActive,
            onAutoFollowChanged = { isAutoFollowActive = it },
            initialCenterLat = viewModel.lastMapCenterLat,
            initialCenterLng = viewModel.lastMapCenterLng,
            initialZoom = viewModel.lastMapZoom,
            bypassZoomThreshold = bypassZoomThreshold,
            onBypassZoomThresholdChanged = { viewModel.setBypassZoomThreshold(it) },
            onMapStateChanged = { lat, lng, zoom ->
                viewModel.lastMapCenterLat = lat
                viewModel.lastMapCenterLng = lng
                viewModel.lastMapZoom = zoom
            },
            onViewportChanged = { viewModel.updateMapViewport(it) },
            onLongPressTrack = { trackId, pointId ->
                scope.launch { segmentToDelete = viewModel.findSegment(trackId, pointId) }
            },
            goTo = goTo
        )

        // --- Haut de l'écran : la carte de statistiques, à la place qu'occupait
        // l'ancien bandeau d'altitude — à la demande de l'auteur, qui a gardé le
        // dessin de la maquette mais voulu retrouver la disposition d'avant. Les
        // alertes de signal la recouvrent le temps de s'afficher, comme avant.
        if (hasLocationPermission) {
            Column(
                horizontalAlignment = Alignment.End,
                modifier = Modifier
                    // Sur tablette, le bandeau ne traverse plus l'écran : 600 dp au plus,
                    // centré (le bandeau des tracés masqués le suit, voir MapViewContainer).
                    .readableWidth(StatsPanelMaxWidth + 40.dp)
                    // À moitié plié, juste sous la charnière ; sinon en haut de la carte.
                    .then(
                        if (tabletop != null) Modifier.padding(start = 20.dp, end = 20.dp, top = tabletop.second + 16.dp)
                        else Modifier.statusBarsPadding().padding(start = 20.dp, end = 20.dp, top = 24.dp)
                    )
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .onSizeChanged { statsCardHeightPx = it.height }
                        .onGloballyPositioned { alertBoxOrigin = it.positionInRoot() }
                ) {
                    StatsCard(
                        mode = mode,
                        stats = liveStats,
                        currentSpeedMps = currentSpeed,
                        currentAltitude = currentAlt,
                        gpsIndicator = {
                            Box(
                                modifier = Modifier.onGloballyPositioned { c ->
                                    gpsDotCenter = c.positionInRoot() + Offset(c.size.width / 2f, c.size.height / 2f)
                                }
                            ) { GpsDot(found = signalFound) }
                        }
                    )
                    // Le point du GPS se déploie en alerte, puis s'y replie, à la demande
                    // de l'auteur. Pendant le repli, l'alerte qui vient de finir reste
                    // affichée ([shownAlert]) : sans elle, il n'y aurait plus rien à replier.
                    val shown = activeAlertState ?: shownAlert
                    if (shown != null && alertReveal > 0f) {
                        val revealModifier = Modifier
                            .matchParentSize()
                            .circularReveal(alertReveal, gpsDotCenter?.let { it - alertBoxOrigin })
                        when (shown) {
                            AlertState.LOST -> GpsAlert(
                                lost = true,
                                subtitle = stringResource(if (isTracking) R.string.gps_alert_lost_resume else R.string.gps_alert_lost_waiting),
                                modifier = revealModifier
                            )
                            AlertState.FOUND -> GpsAlert(
                                lost = false,
                                subtitle = gpsAccuracy?.let { stringResource(R.string.gps_alert_accuracy, it.toInt()) } ?: stringResource(R.string.gps_alert_found_position),
                                modifier = revealModifier
                            )
                        }
                    }
                }
            }
        } else {
            GpsChip(
                icon = Icons.Rounded.LocationDisabled,
                text = stringResource(R.string.gps_disabled),
                modifier = Modifier
                    .statusBarsPadding()
                    .padding(start = 16.dp, top = 12.dp)
                    .alpha(0.5f)
            )
        }

        // --- Bas de l'écran, à droite, comme avant et aux mêmes tailles : recentrage
        // (56 dp), puis le bouton secondaire (56 dp) et le bouton principal (72 dp). En
        // écran partagé ou en paysage, ils se répartissent en colonnes au lieu de monter
        // sur la carte de statistiques (voir MapButtonsLayout).
        if (hasLocationPermission) {
            val gapPx = with(density) { 16.dp.toPx() }
            val statsBottomPx = alertBoxOrigin.y + statsCardHeightPx
            val topLimitPx = (maxOf(statsBottomPx, zoomBannerBottomPx ?: 0f) - tabTopPx + gapPx).toInt()
            MapButtonsLayout(
                topLimitPx = topLimitPx,
                modifier = Modifier
                    .fillMaxSize()
                    .navigationBarsPadding()
            ) {
                // Outils de la carte, repliés par défaut : la flèche déploie la liste, qui ne
                // contient pour l'instant que la recherche d'un lieu. Le bouton grossit en
                // apparaissant, comme ceux du choix au démarrage : `AnimatedVisibility`
                // (fondu et dépliement) tranchait son ombre pendant toute l'animation (voir
                // « L'ombre tranchée » dans CLAUDE.md). Le groupe garde la hauteur et la
                // largeur de sa liste dépliée : déplier la loupe ne doit pas faire changer
                // les boutons de colonne, ni déplacer la flèche sous le doigt. C'est la flèche,
                // en bas du groupe, qui s'aligne sur les autres boutons (MAP_TOOLS_ID).
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.Bottom),
                    modifier = Modifier
                        .layoutId(MAP_TOOLS_ID)
                        .heightIn(min = MAP_TOOLS_EXPANDED_HEIGHT)
                        .widthIn(min = 48.dp)
                ) {
                    if (toolsExpanded) {
                        PoppingRoundButton(
                            icon = Icons.Rounded.Search,
                            description = stringResource(R.string.action_search_place),
                            size = 48.dp,
                            iconSize = 22.dp,
                            container = MaterialTheme.colorScheme.surfaceContainerLow,
                            content = MaterialTheme.colorScheme.primary,
                            testTag = "map_search_button",
                            onClick = { showSearch = true }
                        )
                    }
                    RoundButton(
                        icon = if (toolsExpanded) Icons.Rounded.KeyboardArrowDown else Icons.Rounded.KeyboardArrowUp,
                        description = stringResource(if (toolsExpanded) R.string.action_map_tools_hide else R.string.action_map_tools_show),
                        size = MAP_TOOLS_TOGGLE_SIZE,
                        iconSize = 24.dp,
                        container = MaterialTheme.colorScheme.surfaceContainerLow,
                        content = MaterialTheme.colorScheme.onSurfaceVariant,
                        testTag = "map_tools_toggle",
                        onClick = { toolsExpanded = !toolsExpanded }
                    )
                }
                if (currentUserLocation != null || livePoints.isNotEmpty()) {
                    RoundButton(
                        icon = Icons.Rounded.MyLocation,
                        description = stringResource(R.string.action_recenter),
                        size = 56.dp,
                        iconSize = 24.dp,
                        container = if (isAutoFollowActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerLow,
                        content = if (isAutoFollowActive) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
                        testTag = "recenter_button",
                        onClick = {
                            isAutoFollowActive = true
                            recenterTrigger++
                        }
                    )
                }

                RecordingControls(
                    mode = mode,
                    onStart = {
                        if (allTracks.isEmpty()) startNew() else showStartOptions = true
                    },
                    onNewTrack = startNew,
                    onResumeExisting = { showResumePicker = true },
                    onCancelChoice = { showStartOptions = false },
                    onPauseResume = {
                        if (isPaused) viewModel.resumeRecording(context) else viewModel.pauseRecording(context)
                    },
                    onStop = {
                        viewModel.stopRecording(context)
                        currentTrackId?.let { id -> onNavigateToDetails(id) }
                    },
                    canResumeExisting = allTracks.isNotEmpty()
                )
            }
        } else {
            PermissionDeniedOverlay(onGrantClick = onRequestPermission)
        }
    }

    if (showSearch) {
        PlaceSearchDialog(
            onDismiss = { showSearch = false },
            onFound = { lat, lon ->
                showSearch = false
                isAutoFollowActive = false
                toolsExpanded = false
                goTo = GoToRequest(lat, lon)
            }
        )
    }

    // Appui prolongé sur un tracé de la carte : on confirme avant de retirer le morceau,
    // en le nommant — le tracé KML d'origine quand il en a un, sinon sa longueur.
    segmentToDelete?.let { segment ->
        val trackName = allTracks.find { it.id == segment.trackId }?.name.orEmpty()
        val length = FormatUtils.formatDistanceShort(segment.distanceMeters)
        MpDialog(
            onDismissRequest = { segmentToDelete = null },
            icon = {
                ShapeBadge(
                    icon = Icons.Rounded.DeleteForever,
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    shape = RoundedCornerShape(22.dp)
                )
            },
            title = stringResource(R.string.segment_delete_title),
            body = segment.name?.let { stringResource(R.string.segment_delete_body_named, it, length, trackName) }
                ?: stringResource(R.string.segment_delete_body, length, trackName),
            dismissLabel = stringResource(R.string.common_cancel),
            confirmLabel = stringResource(R.string.common_delete),
            confirmContainerColor = MaterialTheme.colorScheme.error,
            confirmContentColor = MaterialTheme.colorScheme.onError,
            confirmTestTag = "segment_delete_confirm",
            onConfirm = {
                segmentToDelete = null
                viewModel.removeSegment(
                    segment,
                    onSuccess = { messenger.show(context.getString(R.string.segment_deleted), Icons.Rounded.DeleteForever) },
                    onError = { messenger.show(it, Icons.Rounded.DeleteForever, isError = true) }
                )
            }
        )
    }

    if (showResumePicker) {
        ResumeTrackPickerSheet(
            tracks = allTracks,
            onDismiss = { showResumePicker = false },
            onTrackSelected = { track ->
                viewModel.resumeTrack(context, track.id) {
                    messenger.show(context.getString(R.string.recording_resumed, track.name), Icons.Rounded.PlayArrow)
                }
                showResumePicker = false
                showStartOptions = false
            }
        )
    }
}

// ------------------------------------------------------------------ Pastilles

@Composable
private fun GpsChip(icon: ImageVector, text: String, modifier: Modifier = Modifier) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier
            .height(48.dp)
            .shadow(6.dp, RoundedCornerShape(24.dp))
            .clip(RoundedCornerShape(24.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .padding(start = 14.dp, end = 18.dp)
            .testTag("gps_status_chip")
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp))
        Text(text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }
}

/**
 * Ne dessine le contenu que dans un cercle centré sur [center], qui grandit avec
 * [progress] : à 0, un point de la taille de celui du GPS ; à 1, de quoi couvrir tout
 * le bloc. Un découpage au dessin, pas une forme de `clip` : rien n'est remis en page à
 * chaque image. Sans [center] connu, le cercle part du bord droit, où est le point.
 */
private fun Modifier.circularReveal(progress: Float, center: Offset?): Modifier = drawWithContent {
    val c = center ?: Offset(size.width, size.height / 2f)
    val maxRadius = maxOf(
        c.getDistance(),
        (c - Offset(size.width, 0f)).getDistance(),
        (c - Offset(0f, size.height)).getDistance(),
        (c - Offset(size.width, size.height)).getDistance()
    )
    val start = 5.dp.toPx()
    val radius = start + (maxRadius - start) * progress
    clipPath(Path().apply { addOval(Rect(c, radius)) }) {
        this@drawWithContent.drawContent()
    }
}

@Composable
private fun GpsAlert(lost: Boolean, subtitle: String, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val bg = if (lost) colors.error else colors.primary
    val fg = if (lost) colors.onError else colors.onPrimary
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
        modifier = modifier
            .clip(RoundedCornerShape(24.dp))
            .background(bg)
            .padding(horizontal = 18.dp)
            .testTag(if (lost) "gps_lost_alert" else "gps_found_alert")
    ) {
        Icon(if (lost) Icons.Rounded.GpsOff else Icons.Rounded.GpsFixed, contentDescription = null, tint = fg, modifier = Modifier.size(28.dp))
        Column {
            Text(stringResource(if (lost) R.string.gps_alert_lost_title else R.string.gps_alert_found_title), fontSize = 17.sp, fontWeight = FontWeight.Bold, color = fg)
            Text(subtitle, fontSize = 13.sp, color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/**
 * État du GPS dans la carte de statistiques, comme le point de l'ancien bandeau :
 * plein quand le signal est là, qui pulse pendant la recherche. L'animation infinie
 * ne vit que pendant la recherche — une horloge d'animation permanente empêcherait
 * le processeur de se reposer (voir « Audit batterie de la 1.2 »).
 */
@Composable
private fun GpsDot(found: Boolean) {
    if (found) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary)
                .testTag("gps_dot_found")
        )
    } else {
        val pulse = rememberInfiniteTransition(label = "gps_dot")
        val scale by pulse.animateFloat(
            initialValue = 0.5f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Reverse),
            label = "gps_dot_scale"
        )
        val tertiary = MaterialTheme.colorScheme.tertiary
        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(18.dp).testTag("gps_dot_searching")) {
            Box(
                modifier = Modifier
                    .size(18.dp)
                    .graphicsLayer { scaleX = scale; scaleY = scale; alpha = 1.2f - scale }
                    .clip(CircleShape)
                    .background(tertiary)
            )
            Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(tertiary))
        }
    }
}

// ------------------------------------------------------------------ Statistiques

private fun kmValue(meters: Double) = String.format(Locale.FRANCE, "%.2f", meters / 1000.0)

private fun speedValue(mps: Double) = String.format(Locale.FRANCE, "%.1f", (mps * 3.6).coerceAtLeast(0.0))

private fun altitudeValue(meters: Double?) = meters?.let { Math.round(it).toString() } ?: "—"

/**
 * Chiffres qui défilent un à un, comme un compteur mécanique : seul le chiffre qui
 * change bouge. Les positions sont comptées depuis la droite, pour qu'un chiffre de
 * plus à gauche (« 9,99 » → « 10,00 ») ne fasse pas rouler tous les autres.
 */
@Composable
private fun RollingNumber(text: String, style: TextStyle, modifier: Modifier = Modifier) {
    Row(modifier = modifier) {
        text.forEachIndexed { index, ch ->
            key(text.length - index) {
                if (ch.isDigit()) {
                    AnimatedContent(
                        targetState = ch,
                        transitionSpec = {
                            slideInVertically(tween(220)) { it } togetherWith slideOutVertically(tween(220)) { -it }
                        },
                        label = "rolling_digit",
                        modifier = Modifier.clipToBounds()
                    ) { digit -> Text(digit.toString(), style = style) }
                } else {
                    Text(ch.toString(), style = style)
                }
            }
        }
    }
}

/**
 * Bandeau de statistiques, **à la taille de l'ancien** — une seule rangée de
 * chiffres, à la demande de l'auteur qui voulait garder la place d'avant pour la
 * carte — mais dans le dessin de la refonte : fond de surface, Bricolage pour les
 * chiffres, unités dans les libellés, point d'état du GPS à droite.
 */
@Composable
private fun StatsCard(
    mode: ControlsMode,
    stats: LiveStats,
    currentSpeedMps: Double,
    currentAltitude: Double?,
    modifier: Modifier = Modifier,
    gpsIndicator: @Composable () -> Unit = {}
) {
    val colors = MaterialTheme.colorScheme
    val value = TextStyle(
        fontFamily = DisplayFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 18.sp,
        lineHeight = 22.sp,
        fontFeatureSettings = "tnum",
        color = colors.onSurface
    )
    val recording = mode == ControlsMode.RECORDING || mode == ControlsMode.PAUSED
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .shadow(8.dp, RoundedCornerShape(24.dp))
            .clip(RoundedCornerShape(24.dp))
            .background(colors.surfaceContainerLow)
            .padding(start = 16.dp, end = 14.dp, top = 10.dp, bottom = 10.dp)
            .testTag("live_stats_panel")
    ) {
        if (recording) {
            // Point d'enregistrement devant la distance ; il passe à l'orange de la
            // pause quand l'enregistrement est suspendu.
            Box(
                modifier = Modifier
                    .padding(end = 10.dp)
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(if (mode == ControlsMode.PAUSED) colors.tertiary else LocalRecordingColor.current)
                    .testTag(if (mode == ControlsMode.PAUSED) "stats_paused_dot" else "stats_recording_dot")
            )
            // Distance, vitesse, altitude : les trois chiffres du bandeau d'avant. La
            // durée n'y figure pas, à la demande de l'auteur.
            CompactStat(stringResource(R.string.stat_distance), kmValue(stats.distanceMeters), "km", value, Modifier.weight(1f))
            CompactStat(stringResource(R.string.stat_speed), speedValue(currentSpeedMps), "km/h", value, Modifier.weight(1f))
            CompactStat(stringResource(R.string.stat_altitude), altitudeValue(currentAltitude), "m", value, Modifier.weight(1f))
        } else {
            CompactStat(stringResource(R.string.stat_speed), speedValue(currentSpeedMps), "km/h", value, Modifier.weight(1f))
            CompactStat(stringResource(R.string.stat_altitude), altitudeValue(currentAltitude), "m", value, Modifier.weight(1f))
        }
        Box(modifier = Modifier.padding(start = 6.dp)) { gpsIndicator() }
    }
}

@Composable
private fun CompactStat(label: String, value: String, unit: String?, style: TextStyle, modifier: Modifier) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = modifier) {
        Text(
            label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, letterSpacing = 0.2.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
        Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.padding(top = 2.dp)) {
            RollingNumber(value, style)
            if (unit != null) {
                // Hauteur de ligne explicite : héritée du style par défaut (24 sp), elle
                // rendait l'unité plus haute que le chiffre, qui la calait alors en haut.
                Text(
                    unit,
                    fontSize = 10.sp,
                    lineHeight = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    modifier = Modifier.padding(start = 2.dp, bottom = 3.dp)
                )
            }
        }
    }
}

// ------------------------------------------------------------------ Commandes

/**
 * Bouton rond de la refonte, aux tailles des boutons d'avant : 72 dp pour l'action
 * principale, 56 dp pour les secondaires, 48 dp pour annuler.
 */
@Composable
private fun RoundButton(
    icon: ImageVector,
    description: String,
    size: Dp,
    iconSize: Dp,
    container: androidx.compose.ui.graphics.Color,
    content: androidx.compose.ui.graphics.Color,
    testTag: String,
    onClick: () -> Unit
) {
    val bg by animateColorAsState(container, label = "round_bg")
    val fg by animateColorAsState(content, label = "round_fg")
    val press = remember { MutableInteractionSource() }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .pressScale(press)
            .size(size)
            .shadow(8.dp, CircleShape)
            .clip(CircleShape)
            .background(bg)
            .pressClickable(press, onClick = onClick)
            .testTag(testTag)
    ) {
        Crossfade(targetState = icon, animationSpec = tween(160), label = "round_icon") { ic ->
            Icon(ic, contentDescription = description, tint = fg, modifier = Modifier.size(iconSize))
        }
    }
}

/**
 * Bouton rond qui apparaît en grossissant : une échelle ne rogne rien,
 * contrairement à une transition d'AnimatedVisibility, et l'opacité reste franche
 * (voir « L'ombre tranchée » dans CLAUDE.md).
 */
@Composable
private fun PoppingRoundButton(
    icon: ImageVector,
    description: String,
    size: Dp,
    iconSize: Dp,
    container: androidx.compose.ui.graphics.Color,
    content: androidx.compose.ui.graphics.Color,
    testTag: String,
    onClick: () -> Unit
) {
    val appear = remember { Animatable(0.6f) }
    LaunchedEffect(Unit) { appear.animateTo(1f, spring(dampingRatio = 0.6f, stiffness = 500f)) }
    Box(modifier = Modifier.graphicsLayer { scaleX = appear.value; scaleY = appear.value }) {
        RoundButton(icon, description, size, iconSize, container, content, testTag, onClick)
    }
}

/** Ce que montre le bouton principal dans un état donné. */
private class MainButton(
    val icon: ImageVector,
    val description: String,
    val container: androidx.compose.ui.graphics.Color,
    val content: androidx.compose.ui.graphics.Color,
    val testTag: String,
    val onClick: () -> Unit
)

/**
 * Les boutons d'enregistrement, de haut en bas et aux tailles d'avant, dans le dessin de
 * la refonte, posés par [MapButtonsLayout]. Le bouton du bas (72 dp) est toujours l'action
 * principale : Démarrer, Nouveau parcours pendant le choix, Arrêter pendant
 * l'enregistrement. Au-dessus (56 dp) : Pause ou Reprendre, ou « Reprendre une trace »
 * pendant le choix ; et au-dessus encore, pendant le choix seulement, Annuler (48 dp).
 */
@Composable
private fun RecordingControls(
    mode: ControlsMode,
    onStart: () -> Unit,
    onNewTrack: () -> Unit,
    onResumeExisting: () -> Unit,
    onCancelChoice: () -> Unit,
    onPauseResume: () -> Unit,
    onStop: () -> Unit,
    canResumeExisting: Boolean
) {
    val colors = MaterialTheme.colorScheme
    // Pas de colonne à soi : chaque bouton est un élément de MapButtonsLayout, qui peut les
    // répartir sur deux colonnes quand la hauteur manque.
    run {
        when (mode) {
            ControlsMode.CHOICE -> {
                key("cancel") {
                    PoppingRoundButton(
                        Icons.Rounded.Close, stringResource(R.string.common_cancel), 48.dp, 20.dp,
                        colors.surfaceContainerHighest, colors.onSurfaceVariant,
                        "cancel_start_options_fab", onCancelChoice
                    )
                }
                if (canResumeExisting) {
                    key("resume_existing") {
                        PoppingRoundButton(
                            Icons.Rounded.Route, stringResource(R.string.action_resume_existing), 56.dp, 24.dp,
                            colors.secondaryContainer, colors.onSecondaryContainer,
                            "resume_existing_track_fab", onResumeExisting
                        )
                    }
                }
            }
            ControlsMode.RECORDING, ControlsMode.PAUSED -> {
                val paused = mode == ControlsMode.PAUSED
                key("pause_resume") {
                    PoppingRoundButton(
                        if (paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                        stringResource(if (paused) R.string.action_resume else R.string.action_pause),
                        56.dp, 28.dp,
                        if (paused) colors.primary else colors.tertiaryContainer,
                        if (paused) colors.onPrimary else colors.onTertiaryContainer,
                        "pause_resume_fab", onPauseResume
                    )
                }
            }
            ControlsMode.IDLE -> Unit
        }

        // Le bouton principal : un seul composant, qui change de couleur et d'icône
        // d'un état à l'autre plutôt que d'être remplacé.
        val main = when (mode) {
            ControlsMode.IDLE -> MainButton(Icons.Rounded.RadioButtonChecked, stringResource(R.string.action_start), colors.primary, colors.onPrimary, "action_fab", onStart)
            ControlsMode.CHOICE -> MainButton(Icons.Rounded.AddLocationAlt, stringResource(R.string.action_new_track), colors.primary, colors.onPrimary, "start_new_track_fab", onNewTrack)
            else -> MainButton(Icons.Rounded.CropSquare, stringResource(R.string.action_stop), colors.errorContainer, colors.onErrorContainer, "stop_fab", onStop)
        }
        RoundButton(main.icon, main.description, 72.dp, 34.dp, main.container, main.content, main.testTag, main.onClick)
    }
}

/** Le groupe des outils de la carte déplié : la loupe (48 dp), 16 dp, la flèche (40 dp). */
private val MAP_TOOLS_EXPANDED_HEIGHT = 104.dp

/** En mode Flex, la moitié haute doit pouvoir montrer une carte ; sinon, rien ne change. */
private val TABLETOP_MIN_MAP_HEIGHT = 160.dp

/** La flèche qui déplie les outils de la carte, en bas de leur groupe. */
private val MAP_TOOLS_TOGGLE_SIZE = 40.dp

/** Repère du groupe des outils de la carte dans [MapButtonsLayout]. */
private const val MAP_TOOLS_ID = "outils_carte"

/** Le bouton principal s'arrête 108 dp au-dessus du bas : 16 dp au-dessus du dock (64 dp posés à 28 dp). */
private val ABOVE_DOCK_BOTTOM = 108.dp

/**
 * Un bouton de [MapButtonsLayout], et la hauteur de ce qui, en bas de lui, s'aligne sur la
 * ligne des boutons du bas : le bouton entier, ou la seule flèche du groupe des outils,
 * qui réserve au-dessus d'elle la place de sa loupe.
 */
private class MapButton(val placeable: Placeable, val anchor: Int)

/**
 * Les boutons de la carte, en bas à droite, donnés de haut en bas comme dans une colonne :
 * le dernier, le bouton principal, reste toujours en bas à droite. Tailles inchangées.
 *
 * - **Une seule colonne quand elle tient**, comme avant, le bouton principal 16 dp
 *   au-dessus du dock.
 * - **Sinon, plusieurs colonnes côte à côte**, remplies de bas en haut et de droite à
 *   gauche, jamais au-dessus de [topLimitPx] (le bas de la carte de statistiques, ou du
 *   bandeau des tracés masqués). En écran partagé (environ 410 dp de haut), la colonne
 *   montait jusque sur la carte de statistiques : rapporté par l'auteur, captures à
 *   l'appui. Le bouton du bas de chaque colonne est centré sur la même ligne que le bouton
 *   principal — pour le groupe des outils, sa flèche : centré en entier, le groupe, plus
 *   haut que sa flèche, la faisait descendre jusque sur le dock.
 * - **À côté du dock quand la place le permet** (paysage), à la demande de l'auteur : la
 *   ligne des boutons du bas passe alors au milieu du dock, ce qui leur rend 80 dp de haut.
 *   Sur un téléphone en portrait, il n'y a pas la place (voir spaceBesideDock).
 *
 * N'intercepte aucun toucher : seule une zone où l'on peut appuyer en reçoit, la carte
 * reste manipulable entre les boutons.
 */
@Composable
private fun MapButtonsLayout(topLimitPx: Int, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Layout(content = content, modifier = modifier) { measurables, constraints ->
        val gap = 16.dp.roundToPx()
        val end = 20.dp.roundToPx()
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val buttons = measurables.map {
            val placeable = it.measure(Constraints())
            val anchor = if (it.layoutId == MAP_TOOLS_ID) MAP_TOOLS_TOGGLE_SIZE.roundToPx() else placeable.height
            MapButton(placeable, anchor)
        }
        if (buttons.isEmpty()) return@Layout layout(width, height) {}
        // De bas en haut : le dernier enfant est le bouton principal.
        val bottomUp = buttons.asReversed()

        // Chaque colonne commence par son bouton du bas, centré sur [center], et s'arrête
        // sous [topLimitPx] ; le bouton suivant ouvre alors une colonne à sa gauche.
        fun columns(center: Int): List<List<MapButton>> {
            val cols = mutableListOf<MutableList<MapButton>>()
            var top = 0
            bottomUp.forEach { button ->
                val col = cols.lastOrNull()
                val h = button.placeable.height
                if (col != null && top - gap - h >= topLimitPx) {
                    col += button
                    top -= gap + h
                } else {
                    cols += mutableListOf(button)
                    top = center + button.anchor / 2 - h
                }
            }
            return cols
        }
        fun widthOf(cols: List<List<MapButton>>) =
            cols.sumOf { c -> c.maxOf { it.placeable.width } } + gap * (cols.size - 1)

        val besideCenter = height - (DockBottomMargin + DockHeight / 2).roundToPx()
        val beside = columns(besideCenter)
        val useBeside = widthOf(beside) <= spaceBesideDock(width.toDp()).roundToPx() - end - gap
        val center = if (useBeside) besideCenter else height - ABOVE_DOCK_BOTTOM.roundToPx() - bottomUp.first().anchor / 2
        val cols = if (useBeside) beside else columns(center)

        layout(width, height) {
            var right = width - end
            cols.forEach { col ->
                val colWidth = col.maxOf { it.placeable.width }
                var y = center + col.first().anchor / 2
                col.forEach { button ->
                    val p = button.placeable
                    y -= p.height
                    p.place(right - colWidth + (colWidth - p.width) / 2, y)
                    y -= gap
                }
                right -= colWidth + gap
            }
        }
    }
}

// ------------------------------------------------------------------ Reprise

@Composable
private fun ResumeTrackPickerSheet(
    tracks: List<Track>,
    onDismiss: () -> Unit,
    onTrackSelected: (Track) -> Unit
) {
    // La liste défile d'elle-même et « Annuler » reste en bas : la feuille, non (voir MpSheet).
    MpSheet(onDismissRequest = onDismiss, scrollable = false) {
        SheetHeader(stringResource(R.string.resume_picker_title), stringResource(R.string.resume_picker_subtitle))
        Spacer(modifier = Modifier.height(14.dp))
        Column(
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
        ) {
            tracks.forEach { track ->
                val color = androidx.compose.ui.graphics.Color(
                    TrackStylePreferences.resolveTrackColor(track.displayColor, track.sourceColor, track.isImported, track.isMerged)
                )
                val category = when {
                    track.isMerged -> stringResource(R.string.track_kind_merged)
                    track.isImported -> stringResource(R.string.track_kind_imported)
                    else -> stringResource(R.string.track_kind_recorded)
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(68.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .clickable { onTrackSelected(track) }
                        .padding(horizontal = 12.dp)
                        .testTag("resume_picker_track_${track.id}")
                ) {
                    TrackTile(color = color)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            track.name,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            "$category · ${FormatUtils.formatDayDate(track.startTime)} · ${FormatUtils.formatDistanceShort(track.totalDistance)}",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
        val cancelPress = remember { MutableInteractionSource() }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .pressScale(cancelPress)
                .fillMaxWidth()
                .height(52.dp)
                .clip(RoundedCornerShape(26.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .pressClickable(cancelPress, onClick = onDismiss)
                .testTag("resume_picker_cancel")
        ) {
            Text(stringResource(R.string.common_cancel), fontSize = 15.sp, fontWeight = FontWeight.Bold)
        }
    }
}

// ------------------------------------------------------------------ Permission

/**
 * Sans localisation : la carte reste visible mais voilée, et une carte explique ce
 * qui manque — plutôt qu'un écran vide qui ne dit pas où l'on est.
 */
@Composable
private fun PermissionDeniedOverlay(onGrantClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Box(modifier = Modifier.fillMaxSize().background(colors.background.copy(alpha = 0.72f)))
    // Posée à 130 dp du haut, la carte passait sous le dock en écran partagé ou en paysage,
    // et son bouton « Autoriser » devenait inaccessible : dans une fenêtre basse, elle
    // remonte sous la pastille « Localisation désactivée », rétrécit son dessin et défile.
    // Sur un écran large, elle garde une largeur de carte.
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val roomy = maxHeight >= PERMISSION_CARD_ROOMY_HEIGHT
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(start = 20.dp, end = 20.dp, top = if (roomy) 130.dp else 56.dp, bottom = DockReservedHeight)
        ) {
            PermissionDeniedCard(roomy, onGrantClick)
        }
    }
}

/** En dessous, la carte de « Sans localisation » ne tient plus entre 130 dp et le dock. */
private val PERMISSION_CARD_ROOMY_HEIGHT = 700.dp

@Composable
private fun PermissionDeniedCard(roomy: Boolean, onGrantClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .widthIn(max = 520.dp)
            .fillMaxWidth()
            .shadow(10.dp, RoundedCornerShape(36.dp))
            .clip(RoundedCornerShape(36.dp))
            .background(colors.surfaceContainerLow)
            .padding(start = 24.dp, end = 24.dp, top = if (roomy) 28.dp else 20.dp, bottom = 24.dp)
            .testTag("permission_denied_card")
    ) {
        ShapeBadge(
            icon = Icons.Rounded.LocationOff,
            containerColor = colors.errorContainer,
            contentColor = colors.onErrorContainer,
            shape = CookieShape,
            size = if (roomy) 112.dp else 80.dp,
            iconSize = if (roomy) 52.dp else 38.dp
        )
        Text(
            stringResource(R.string.permission_denied_title),
            fontFamily = DisplayFontFamily,
            fontSize = 26.sp,
            lineHeight = 30.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 20.dp)
        )
        Text(
            stringResource(R.string.permission_denied_body),
            fontSize = 15.sp,
            lineHeight = 22.sp,
            color = colors.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 10.dp)
        )
        val grantPress = remember { MutableInteractionSource() }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .padding(top = 22.dp)
                .pressScale(grantPress)
                .height(56.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(colors.primary)
                .pressClickable(grantPress, onClick = onGrantClick)
                .padding(horizontal = 28.dp)
                .testTag("grant_permission_button")
        ) {
            Icon(Icons.Rounded.LocationOn, contentDescription = null, tint = colors.onPrimary, modifier = Modifier.size(22.dp))
            Text(stringResource(R.string.permission_grant), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = colors.onPrimary)
        }
    }
}
