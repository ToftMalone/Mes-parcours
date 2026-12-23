package com.example.ui.screen

import com.example.ui.component.readableWidth
import androidx.compose.foundation.layout.fillMaxHeight
import com.example.R
import androidx.compose.ui.res.stringResource
import androidx.compose.runtime.DisposableEffect
import androidx.compose.material.icons.rounded.Download
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.TrendingDown
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material.icons.rounded.WrongLocation
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.Track
import com.example.data.model.TrackPoint
import com.example.ui.component.BackgroundMotif
import com.example.ui.component.CookieShape
import androidx.compose.foundation.interaction.MutableInteractionSource
import com.example.ui.component.PressDepth
import com.example.ui.component.RollingNumberText
import com.example.ui.component.pressScale
import com.example.ui.component.LocalAppMessenger
import com.example.ui.component.MapViewContainer
import com.example.ui.component.MpDialog
import com.example.ui.component.MpSheet
import com.example.ui.component.ShapeBadge
import com.example.ui.component.SheetHeader
import com.example.ui.component.SunShape
import com.example.ui.component.trackKindLabel
import com.example.ui.theme.DisplayFontFamily
import com.example.ui.theme.StatXlTextStyle
import com.example.ui.viewmodel.TrackViewModel
import com.example.ui.viewmodel.exportFileNames
import com.example.util.FormatUtils
import com.example.util.TrackStylePreferences
import com.example.util.haversineMeters
import kotlinx.coroutines.delay

/** Hauteur de la carte en tête de fiche ; le tiroir de statistiques la recouvre de 32 dp. */
private val MAP_HEIGHT = 340.dp
private val DRAWER_TOP = 308.dp

/** Ce que le tiroir des chiffres empiète sur la carte (ses coins arrondis la laissent voir). */
private val DRAWER_OVERLAP = MAP_HEIGHT - DRAWER_TOP

/** Carte la plus haute sur une tablette tenue à la verticale. */
private val MAP_MAX_HEIGHT = 520.dp

/** En deçà, la fiche garde sa carte en haut même à l'horizontale. */
private val SIDE_BY_SIDE_MIN_WIDTH = 600.dp

/**
 * Dans une fenêtre très basse (couvercle du Flip, écran partagé), la carte cède la place :
 * le tiroir montre au moins [DRAWER_MIN_VISIBLE] au-dessus des boutons du bas
 * ([ACTIONS_HEIGHT], marges comprises), la carte garde au moins [MAP_MIN_HEIGHT], de quoi
 * poser le bouton retour. Avec ses 340 dp, elle repoussait tout le tiroir sous les
 * boutons : ni titre ni chiffre, rien à faire défiler. Seule une page de moins de 516 dp
 * est concernée ; celle d'un téléphone actuel en portrait dépasse 600 dp.
 */
private val DRAWER_MIN_VISIBLE = 120.dp
private val ACTIONS_HEIGHT = 88.dp
private val MAP_MIN_HEIGHT = 112.dp

@Composable
fun DetailView(
    trackId: Long,
    viewModel: TrackViewModel,
    onBackClick: () -> Unit,
    onResumeTrack: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val messenger = LocalAppMessenger.current
    val isTracking by viewModel.isTracking.collectAsState()
    val activeTrackId by viewModel.currentTrackId.collectAsState()

    val goBack = {
        viewModel.selectTrack(null)
        onBackClick()
    }

    // Le retour système est géré par MainScreen, où vit la transition : il la fait
    // suivre au doigt (retour prédictif). Un `BackHandler` ici l'emporterait sur lui.

    // Lie la sélection au chargement
    LaunchedEffect(trackId) {
        viewModel.selectTrack(trackId)
    }

    // Les deux flux sont partagés par toutes les fiches. À l'ouverture, ils portent encore
    // le parcours regardé avant, le temps que la base réponde pour celui-ci — toujours
    // quand la fiche précédente a été quittée par le dock, qui ne vide pas la sélection.
    // La fiche affichait alors le nom et les chiffres de l'autre parcours, et sa carte se
    // centrait sur lui pour de bon (elle ne se centre qu'une fois). Elle ne prend donc que
    // ce qui la concerne, et le garde : refermée, elle glisse avec son contenu au lieu de
    // retomber sur le squelette de chargement au moment où la sélection se vide.
    val track by rememberShownFor(trackId, viewModel.selectedTrack, null) { it?.id == trackId }
    val points by rememberShownFor(trackId, viewModel.selectedTrackPoints, emptyList()) {
        it.firstOrNull()?.trackId == trackId
    }

    // Les points arrivent après le parcours lui-même. Sans ce délai, un parcours dont
    // les points sont encore en lecture passerait une fraction de seconde pour « vide »,
    // son avertissement clignotant avant la carte.
    var pointsSettled by remember(trackId) { mutableStateOf(false) }
    LaunchedEffect(trackId) {
        delay(800)
        pointsSettled = true
    }

    var isRenaming by rememberSaveable { mutableStateOf(false) }
    var renameText by rememberSaveable { mutableStateOf("") }
    var showExport by rememberSaveable { mutableStateOf(false) }
    var showDelete by rememberSaveable { mutableStateOf(false) }
    var showRefused by rememberSaveable { mutableStateOf(false) }

    // Nom de fichier proposé au sélecteur d'Android : le même que depuis la sélection de
    // l'historique.
    fun fileNameFor(t: Track, extension: String) = exportFileNames(listOf(t.name), extension).single()

    // L'export et son message survivent à la fiche, pas ses lanceurs : « Réessayer » touché
    // une fois la fiche quittée relancerait un lanceur désinscrit, donc un plantage.
    val stillShown = remember { booleanArrayOf(true) }
    DisposableEffect(Unit) { onDispose { stillShown[0] = false } }

    lateinit var launchGpx: () -> Unit
    lateinit var launchKml: () -> Unit

    fun onExportResult(fileName: String, retry: () -> Unit) = Pair(
        { messenger.show(context.getString(R.string.export_done, fileName), Icons.Rounded.DownloadDone) },
        { err: String ->
            val canRetry = stillShown[0]
            messenger.show(
                context.getString(R.string.export_failed, err),
                Icons.Rounded.Error,
                isError = true,
                actionLabel = if (canRetry) context.getString(R.string.common_retry) else null,
                onAction = if (canRetry) ({ if (stillShown[0]) retry() }) else null
            )
        }
    )

    val gpxLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*")
    ) { uri ->
        uri?.let {
            track?.let { t ->
                val (ok, fail) = onExportResult(fileNameFor(t, ".gpx")) { launchGpx() }
                viewModel.saveGPXToUri(context, it, t, onSuccess = ok, onError = fail)
            }
        }
    }

    val kmlLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*")
    ) { uri ->
        uri?.let {
            track?.let { t ->
                val (ok, fail) = onExportResult(fileNameFor(t, ".kml")) { launchKml() }
                viewModel.saveKMLToUri(context, it, t, onSuccess = ok, onError = fail)
            }
        }
    }
    fun openPicker(launcher: ActivityResultLauncher<String>, extension: String) {
        val t = track ?: return
        // Vérifié avant d'ouvrir le sélecteur, qui crée aussitôt le fichier : refusé après
        // coup, l'export laisserait un fichier vide sous un nom normal.
        if (viewModel.selectionExport.value != null || viewModel.exportingTrackId.value != null) {
            messenger.show(context.getString(R.string.selection_export_busy), Icons.Rounded.Download)
            return
        }
        runCatching { launcher.launch(fileNameFor(t, extension)) }.onFailure {
            com.example.util.DebugLog.e("Action", "Export d'une fiche : sélecteur non lancé", it)
            messenger.show(
                context.getString(R.string.export_failed, context.getString(R.string.err_export_open)),
                Icons.Rounded.Error,
                isError = true
            )
        }
    }
    launchGpx = { openPicker(gpxLauncher, ".gpx") }
    launchKml = { openPicker(kmlLauncher, ".kml") }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("detail_screen")
    ) {
        // À l'horizontale (tablette, Galaxy Fold ouvert, téléphone couché), la carte prend
        // la gauche sur toute la hauteur, les chiffres la droite. Empilés, la carte n'était
        // qu'une bande, et sur le Fold les chiffres passaient sous les boutons.
        val sideBySide = maxWidth >= SIDE_BY_SIDE_MIN_WIDTH && maxWidth > maxHeight
        val drawerWidth = (maxWidth * 0.45f).coerceIn(360.dp, 520.dp)
        // Empilés, la carte prend 38 % de la hauteur, entre 340 et 520 dp : un téléphone
        // garde ses 340 dp (un Flip ouvert, très haut, gagne quelques dp), une tablette
        // tenue à la verticale l'agrandit. Une fenêtre très basse la réduit (voir
        // DRAWER_MIN_VISIBLE).
        val mapHeight = (maxHeight * 0.38f).coerceIn(MAP_HEIGHT, MAP_MAX_HEIGHT)
            .coerceAtMost(maxHeight - ACTIONS_HEIGHT - DRAWER_MIN_VISIBLE + DRAWER_OVERLAP)
            .coerceAtLeast(MAP_MIN_HEIGHT)
        val currentTrack = track
        val trackColor = currentTrack?.let {
            Color(
                TrackStylePreferences.resolveTrackColor(
                    it.displayColor, it.sourceColor, it.isImported, it.isMerged
                )
            )
        } ?: MaterialTheme.colorScheme.primary

        // Utilisé à la fois pour la couleur de la carte (rouge tant que l'enregistrement
        // continue, sans quoi ce Détail affiche la trace en cours dans sa couleur par
        // défaut, comme si elle était déjà terminée) et pour le bouton « Reprendre ».
        val isCurrentRecording = currentTrack != null &&
            (currentTrack.isRecording || (isTracking && activeTrackId == currentTrack.id))

        val isEmpty = currentTrack != null && points.isEmpty() && pointsSettled &&
            currentTrack.totalDistance == 0.0
        val isLoading = currentTrack == null

        // ------------------------------------------------------------ Carte
        Box(
            modifier = Modifier
                .then(
                    if (sideBySide) Modifier.fillMaxHeight().width(maxWidth - drawerWidth + DRAWER_OVERLAP)
                    else Modifier.fillMaxWidth().height(mapHeight)
                )
                .background(MaterialTheme.colorScheme.surfaceContainer)
        ) {
            when {
                isLoading || (points.isEmpty() && !isEmpty) -> MapLoadingPlaceholder()
                isEmpty -> NoCoordinatesPlaceholder()
                else -> {
                    MapViewContainer(
                        points = points,
                        modifier = Modifier.fillMaxSize(),
                        isInteractivityEnabled = false,
                        isImported = currentTrack!!.isImported,
                        isMerged = currentTrack.isMerged,
                        sourceColor = currentTrack.sourceColor,
                        displayColor = currentTrack.displayColor,
                        displayWidthDp = currentTrack.displayWidthDp,
                        isCurrentTracking = isCurrentRecording,
                        onViewportChanged = { viewModel.updateMapViewport(it) }
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .statusBarsPadding()
                            // À côté des chiffres, la légende ne passe pas sous leur tiroir.
                            .padding(top = 22.dp, end = if (sideBySide) 16.dp + DRAWER_OVERLAP else 16.dp)
                    ) {
                        LegendChip(stringResource(R.string.legend_start), MaterialTheme.colorScheme.primary)
                        LegendChip(
                            stringResource(if (isCurrentRecording) R.string.legend_position else R.string.legend_finish),
                            MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            // L'enfoncement se pose après les marges : son centre est celui du bouton.
            val backPress = remember { MutableInteractionSource() }
            Surface(
                onClick = goBack,
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                contentColor = MaterialTheme.colorScheme.onSurface,
                shadowElevation = 4.dp,
                interactionSource = backPress,
                modifier = Modifier
                    .statusBarsPadding()
                    .padding(start = 16.dp, top = 12.dp)
                    .pressScale(backPress, PressDepth.Icon)
                    .size(48.dp)
                    .testTag("back_button")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.common_back), modifier = Modifier.size(24.dp))
                }
            }
        }

        // ------------------------------------------------- Tiroir de statistiques
        Column(
            modifier = Modifier
                .then(
                    if (sideBySide) Modifier.align(Alignment.TopEnd).width(drawerWidth).fillMaxHeight()
                    else Modifier.fillMaxSize().padding(top = mapHeight - DRAWER_OVERLAP)
                )
                .clip(
                    if (sideBySide) RoundedCornerShape(topStart = 32.dp, bottomStart = 32.dp)
                    else RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)
                )
                .background(MaterialTheme.colorScheme.background)
                .verticalScroll(rememberScrollState())
                // À côté de la carte, le tiroir monte jusqu'en haut : sous la barre d'état.
                // Empilé, sur tablette, il se resserre au milieu (voir ReadableWidth).
                .then(if (sideBySide) Modifier.statusBarsPadding() else Modifier.readableWidth())
                .padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 120.dp)
                .navigationBarsPadding()
        ) {
            when {
                currentTrack == null -> StatsSkeleton()
                isEmpty -> EmptyTrackContent(
                    track = currentTrack,
                    trackColor = trackColor,
                    onDelete = { showDelete = true }
                )
                else -> TrackStatsContent(
                    track = currentTrack,
                    trackColor = trackColor,
                    points = points,
                    onRename = {
                        renameText = currentTrack.name
                        isRenaming = true
                    }
                )
            }
        }

        // ------------------------------------------------------- Actions en bas
        if (currentTrack != null && !isEmpty) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .then(
                        if (sideBySide) {
                            Modifier
                                .align(Alignment.BottomEnd)
                                .width(drawerWidth)
                                .clip(RoundedCornerShape(bottomStart = 32.dp))
                        } else Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                    )
                    .background(MaterialTheme.colorScheme.background)
                    .navigationBarsPadding()
                    .then(if (sideBySide) Modifier else Modifier.readableWidth())
                    .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp)
            ) {
                val exportingId by viewModel.exportingTrackId.collectAsState()
                if (exportingId == currentTrack.id) {
                    // Pendant l'export, la barre d'avancement prend la place des deux
                    // boutons : une dizaine de secondes sur un gros fichier, sans signe
                    // de vie jusque-là.
                    val fraction by viewModel.operationProgress.collectAsState()
                    val shown by androidx.compose.animation.core.animateFloatAsState(
                        fraction ?: 0f, androidx.compose.animation.core.tween(400), label = "export_progress"
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp)
                            .testTag("export_progress"),
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            stringResource(R.string.export_progress, ((fraction ?: 0f) * 100).toInt()),
                            style = MaterialTheme.typography.labelLarge
                        )
                        com.example.ui.component.WaveProgress(progress = shown, modifier = Modifier.padding(top = 6.dp))
                    }
                    return@Row
                }
                if (!isCurrentRecording) {
                    BottomAction(
                        text = stringResource(R.string.detail_resume_track),
                        shortText = stringResource(R.string.action_resume),
                        icon = Icons.Rounded.Route,
                        container = MaterialTheme.colorScheme.primary,
                        content = MaterialTheme.colorScheme.onPrimary,
                        onClick = {
                            if (isTracking) {
                                showRefused = true
                            } else {
                                viewModel.resumeTrack(context, currentTrack.id) {
                                    messenger.show(context.getString(R.string.recording_resumed, currentTrack.name), Icons.Rounded.Route)
                                    viewModel.selectTrack(null)
                                    onBackClick()
                                    onResumeTrack?.invoke()
                                }
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("resume_track_button")
                    )
                }
                BottomAction(
                    text = stringResource(R.string.detail_export),
                    icon = Icons.Rounded.IosShare,
                    container = MaterialTheme.colorScheme.secondaryContainer,
                    content = MaterialTheme.colorScheme.onSecondaryContainer,
                    onClick = { showExport = true },
                    modifier = (if (isCurrentRecording) Modifier.weight(1f) else Modifier)
                        .testTag("export_button")
                )
            }
        }
    }

    // ------------------------------------------------------------ Feuilles

    if (showExport && track != null) {
        MpSheet(onDismissRequest = { showExport = false }) {
            SheetHeader(stringResource(R.string.export_sheet_title), stringResource(R.string.export_sheet_subtitle))
            Spacer(modifier = Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                ExportCard(
                    format = "GPX",
                    description = stringResource(R.string.export_gpx_description),
                    container = MaterialTheme.colorScheme.primaryContainer,
                    content = MaterialTheme.colorScheme.onPrimaryContainer,
                    onClick = {
                        showExport = false
                        launchGpx()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("export_gpx_button")
                )
                ExportCard(
                    format = "KML",
                    description = stringResource(R.string.export_kml_description),
                    container = MaterialTheme.colorScheme.tertiaryContainer,
                    content = MaterialTheme.colorScheme.onTertiaryContainer,
                    onClick = {
                        showExport = false
                        launchKml()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("export_kml_button")
                )
            }
        }
    }

    // ------------------------------------------------------------ Dialogues

    if (isRenaming) {
        val current = track
        MpDialog(
            onDismissRequest = { isRenaming = false },
            title = stringResource(R.string.rename_title),
            dismissLabel = stringResource(R.string.common_cancel),
            confirmLabel = stringResource(R.string.rename_title),
            confirmEnabled = renameText.isNotBlank(),
            onConfirm = {
                current?.let { viewModel.renameTrack(it, renameText) }
                isRenaming = false
                messenger.show(context.getString(R.string.track_renamed_toast), Icons.Rounded.Edit)
            }
        ) {
            OutlinedTextField(
                value = renameText,
                onValueChange = { renameText = it },
                singleLine = true,
                label = { Text(stringResource(R.string.rename_field_label)) },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp)
                    .testTag("rename_track_field")
            )
        }
    }

    if (showDelete) {
        track?.let { t ->
            DeleteTrackDialog(
                trackName = t.name,
                onDismiss = { showDelete = false },
                onConfirm = {
                    showDelete = false
                    // Un enregistrement qui vient de démarrer est vide, donc présente lui
                    // aussi ce bouton : c'est le dépôt qui refuse, et l'on reste ici.
                    viewModel.deleteTrack(t.id) { deleted ->
                        if (deleted) {
                            messenger.show(context.getString(R.string.track_deleted_toast), Icons.Rounded.Delete)
                            goBack()
                        } else {
                            messenger.show(context.getString(R.string.delete_refused_recording), Icons.Rounded.Error, isError = true)
                        }
                    }
                }
            )
        }
    }

    if (showRefused) {
        track?.let { t ->
            ResumeRefusedDialog(
                trackName = t.name,
                onDismiss = { showRefused = false },
                onOpenRecording = {
                    showRefused = false
                    viewModel.selectTrack(null)
                    onResumeTrack?.invoke() ?: onBackClick()
                }
            )
        }
    }
}

// ------------------------------------------------------------------ Contenus

@Composable
private fun TrackStatsContent(
    track: Track,
    trackColor: Color,
    points: List<TrackPoint>,
    onRename: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = track.name,
            style = DetailTitleStyle(),
            color = colors.onBackground,
            modifier = Modifier
                .weight(1f)
                .testTag("detail_track_name")
        )
        val renamePress = remember { MutableInteractionSource() }
        Surface(
            onClick = onRename,
            shape = CircleShape,
            color = colors.surfaceContainer,
            contentColor = colors.onSurface,
            interactionSource = renamePress,
            modifier = Modifier
                .pressScale(renamePress, PressDepth.Icon)
                .size(44.dp)
                .testTag("rename_track_button")
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Edit, contentDescription = stringResource(R.string.rename_track_cd), modifier = Modifier.size(22.dp))
            }
        }
    }
    TrackMeta(track, trackColor)

    Spacer(modifier = Modifier.height(16.dp))
    // Les chiffres défilent une fois la fiche en place : 220 ms de glissement, ou 380 ms
    // quand elle naît de sa carte de l'historique (voir trackContainer).
    val rollStart = if (com.example.ui.component.LocalContainerTrack.current == track.id) 400 else 180
    // Distance et durée : la carte vedette, sur toute la largeur, avec un soleil qui
    // dépasse du coin (le motif ne compte pas dans sa hauteur, voir BackgroundMotif).
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(colors.primaryContainer)
    ) {
        BackgroundMotif(
            shape = SunShape,
            color = colors.primary.copy(alpha = 0.16f),
            size = 118.dp,
            alignment = Alignment.TopEnd,
            offset = DpOffset(34.dp, (-46).dp),
            clockwise = false,
            turnMillis = 32_000,
            breathMillis = 7_500
        )
        Row(
            verticalAlignment = Alignment.Bottom,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 16.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.detail_stat_distance), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = colors.onPrimaryContainer)
                // Les chiffres de la fiche défilent à son ouverture, en cascade : la
                // distance dès la fiche en place (rollStart), puis la durée, puis les
                // quatre cartes.
                RollingNumberText(
                    FormatUtils.formatDistanceShort(track.totalDistance),
                    style = StatXlTextStyle.copy(fontSize = 52.sp, lineHeight = 54.sp, letterSpacing = (-1).sp),
                    color = colors.onPrimaryContainer,
                    delayMillis = rollStart,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(stringResource(R.string.detail_stat_duration), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = colors.onPrimaryContainer)
                RollingNumberText(
                    FormatUtils.formatDurationShort(track.duration),
                    style = MaterialTheme.typography.headlineSmall.copy(fontSize = 28.sp, lineHeight = 32.sp),
                    color = colors.onPrimaryContainer,
                    delayMillis = rollStart + 60,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
    }

    Spacer(modifier = Modifier.height(8.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        StatCard(stringResource(R.string.detail_stat_avg_speed), FormatUtils.formatSpeed(track.avgSpeed), rollDelay = rollStart + 120, modifier = Modifier.weight(1f))
        StatCard(stringResource(R.string.detail_stat_max_speed), FormatUtils.formatSpeed(track.maxSpeed), rollDelay = rollStart + 160, modifier = Modifier.weight(1f))
    }
    Spacer(modifier = Modifier.height(8.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        StatCard(
            stringResource(R.string.detail_stat_elev_gain), "+" + FormatUtils.formatElevationShort(track.elevationGain),
            icon = Icons.Rounded.TrendingUp, iconTint = colors.primary, rollDelay = rollStart + 200, modifier = Modifier.weight(1f)
        )
        StatCard(
            stringResource(R.string.detail_stat_elev_loss), "−" + FormatUtils.formatElevationShort(track.elevationLoss),
            icon = Icons.Rounded.TrendingDown, iconTint = colors.tertiary, rollDelay = rollStart + 240, modifier = Modifier.weight(1f)
        )
    }

    val profile = remember(points) { altitudeProfile(points) }
    if (profile != null) {
        Spacer(modifier = Modifier.height(8.dp))
        // Le bout de l'axe porte la distance du parcours, celle de la carte du haut. Celle
        // que mesure le profil n'en est qu'une approximation : il ne voit que les points
        // affichés (silhouette d'un gros fichier), et ne filtre pas le bruit du GPS comme
        // le fait le calcul des statistiques — la même fiche annonçait deux distances.
        // Le profil d'un enregistrement en cours, dont la distance n'est écrite qu'à la
        // fin, garde la sienne.
        val total = if (track.totalDistance > 0.0) track.totalDistance else profile.totalMeters
        AltitudeProfileCard(profile, FormatUtils.formatDistanceShort(total))
    }
}

@Composable
private fun EmptyTrackContent(track: Track, trackColor: Color, onDelete: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Text(track.name, style = DetailTitleStyle(), color = colors.onBackground)
    TrackMeta(track, trackColor)
    Spacer(modifier = Modifier.height(18.dp))
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(colors.tertiaryContainer)
            .padding(18.dp)
    ) {
        Icon(Icons.Rounded.Info, contentDescription = null, tint = colors.onTertiaryContainer, modifier = Modifier.size(24.dp))
        Column {
            Text(
                stringResource(R.string.detail_empty_title),
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = colors.onTertiaryContainer
            )
            Text(
                stringResource(R.string.detail_empty_body),
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 20.sp),
                color = colors.onTertiaryContainer,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
    }
    Spacer(modifier = Modifier.height(8.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(R.string.detail_stat_distance, R.string.detail_stat_duration, R.string.detail_stat_elevation).forEach { labelRes ->
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(22.dp))
                    .background(colors.surfaceContainerLow)
                    .padding(14.dp)
            ) {
                Text(stringResource(labelRes), fontSize = 12.sp, color = colors.onSurfaceVariant)
                Text("—", style = MaterialTheme.typography.headlineSmall.copy(fontSize = 22.sp), color = colors.onSurface)
            }
        }
    }
    Spacer(modifier = Modifier.height(16.dp))
    BottomAction(
        text = stringResource(R.string.detail_delete_empty),
        icon = Icons.Rounded.Delete,
        container = colors.errorContainer,
        content = colors.onErrorContainer,
        onClick = onDelete,
        height = 52.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("delete_empty_track_button")
    )
}

@Composable
private fun DetailTitleStyle() = MaterialTheme.typography.headlineMedium.copy(
    fontFamily = DisplayFontFamily,
    fontSize = 28.sp,
    lineHeight = 31.sp
)

/** « ● Enregistré · Dim. 27 sept. · 09:14 ». */
@Composable
private fun TrackMeta(track: Track, trackColor: Color) {
    val category = trackKindLabel(track)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.padding(top = 6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(trackColor)
        )
        Text(
            stringResource(R.string.track_meta, category, FormatUtils.formatDayDate(track.startTime)),
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun StatCard(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    iconTint: Color = Color.Unspecified,
    rollDelay: Int = 0
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(24.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (icon != null) Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(16.dp))
            Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
        RollingNumberText(
            value,
            style = MaterialTheme.typography.headlineSmall.copy(fontSize = 24.sp, lineHeight = 28.sp),
            color = MaterialTheme.colorScheme.onSurface,
            delayMillis = rollDelay,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 4.dp)
        )
    }
}

@Composable
private fun LegendChip(label: String, dot: Color) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .height(28.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .padding(horizontal = 10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(dot)
        )
        Text(label, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun BottomAction(
    text: String,
    icon: ImageVector,
    container: Color,
    content: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 60.dp,
    /**
     * Libellé de repli quand [text] ne tient pas sur une ligne : « Reprendre la trace »
     * passait à la ligne dans un bouton de hauteur fixe, et l'on ne lisait que
     * « Reprendre la » (écran extérieur d'un Galaxy Flip, 360 dp).
     */
    shortText: String? = null
) {
    val press = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(height / 2),
        color = container,
        contentColor = content,
        interactionSource = press,
        modifier = modifier.pressScale(press).height(height)
    ) {
        val style = MaterialTheme.typography.labelLarge
        val row: @Composable (String) -> Unit = { label ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                modifier = Modifier.padding(horizontal = 22.dp)
            ) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(24.dp))
                Text(label, style = style, maxLines = 1)
            }
        }
        if (shortText == null) {
            row(text)
        } else {
            BoxWithConstraints(propagateMinConstraints = true) {
                val measurer = rememberTextMeasurer()
                val density = LocalDensity.current
                val needed = remember(text, style, density) {
                    with(density) { measurer.measure(text, style).size.width.toDp() }
                }
                // Marges, icône et écart : ce qu'il reste au libellé.
                row(if (needed <= maxWidth - 22.dp * 2 - 24.dp - 8.dp) text else shortText)
            }
        }
    }
}

@Composable
internal fun ExportCard(
    format: String,
    description: String,
    container: Color,
    content: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val press = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(28.dp),
        color = container,
        contentColor = content,
        interactionSource = press,
        modifier = modifier.pressScale(press, PressDepth.Card)
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Text(format, style = StatXlTextStyle.copy(fontSize = 30.sp, lineHeight = 34.sp, letterSpacing = 0.sp))
            Text(
                description,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 18.sp),
                modifier = Modifier.padding(top = 6.dp)
            )
        }
    }
}

// --------------------------------------------------------- Chargement et vide

/** Carte en cours de chargement : un cookie qui tourne sur un fond neutre. */
@Composable
private fun MapLoadingPlaceholder() {
    val transition = rememberInfiniteTransition(label = "detail_loading")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(2400, easing = LinearEasing), RepeatMode.Restart),
        label = "detail_loading_angle"
    )
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.horizontalGradient(
                    listOf(
                        MaterialTheme.colorScheme.surfaceContainer,
                        MaterialTheme.colorScheme.surfaceContainerHigh,
                        MaterialTheme.colorScheme.surfaceContainer
                    )
                )
            )
            .testTag("detail_loading")
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .rotate(angle)
                .clip(CookieShape)
                .background(MaterialTheme.colorScheme.primary)
        )
    }
}

@Composable
private fun NoCoordinatesPlaceholder() {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .testTag("detail_no_coordinates")
    ) {
        ShapeBadge(
            icon = Icons.Rounded.WrongLocation,
            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
            shape = SunShape,
            size = 96.dp,
            iconSize = 44.dp
        )
        Text(
            stringResource(R.string.detail_no_coordinates),
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** Squelette du tiroir pendant que le parcours se charge. */
@Composable
private fun StatsSkeleton() {
    val block = MaterialTheme.colorScheme.surfaceContainer
    @Composable
    fun Bar(width: Float, height: Dp, radius: Dp) = Box(
        modifier = Modifier
            .fillMaxWidth(width)
            .height(height)
            .clip(RoundedCornerShape(radius))
            .background(block)
    )
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Bar(0.7f, 28.dp, 14.dp)
        Bar(0.4f, 16.dp, 8.dp)
        Spacer(modifier = Modifier.height(0.dp))
        Bar(1f, 88.dp, 28.dp)
        repeat(2) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                repeat(2) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(76.dp)
                            .clip(RoundedCornerShape(24.dp))
                            .background(block)
                    )
                }
            }
        }
    }
}

// ------------------------------------------------------------ Profil d'altitude

private class AltitudeProfile(
    /** Distance cumulée (m) et altitude (m) de chaque point retenu. */
    val distances: FloatArray,
    val altitudes: FloatArray,
    val totalMeters: Double,
    val min: Double,
    val max: Double
)

/**
 * Profil d'altitude tiré des points affichés.
 *
 * Ce sont les points d'affichage (silhouette et détail de la zone visible, voir
 * l'invariant 3), jamais relus pour l'occasion : pour une courbe de 84 dp de haut,
 * quelques centaines de points suffisent largement. Ils sont remis dans l'ordre du
 * parcours (par identifiant) et dédoublonnés, silhouette et détail pouvant se
 * recouvrir.
 *
 * Pas de profil sans altitude exploitable : un KML sans `<ele>` porte des altitudes
 * toutes nulles, qui dessineraient une ligne plate trompeuse.
 */
private fun altitudeProfile(points: List<TrackPoint>): AltitudeProfile? {
    if (points.size < 2) return null
    val ordered = points.distinctBy { it.id }.sortedBy { it.id }
    val alts = ordered.map { it.altitude }
    val min = alts.min()
    val max = alts.max()
    if (max - min < 1.0) return null

    val distances = FloatArray(ordered.size)
    var total = 0.0
    for (i in 1 until ordered.size) {
        // Un tronçon qui reprend après une pause ne compte pas la distance à vol
        // d'oiseau qui le sépare du précédent, comme partout ailleurs.
        if (!ordered[i].isDiscontinuous) {
            val a = ordered[i - 1]
            val b = ordered[i]
            total += haversineMeters(a.latitude, a.longitude, b.latitude, b.longitude)
        }
        distances[i] = total.toFloat()
    }
    if (total <= 0.0) return null
    return AltitudeProfile(distances, alts.map { it.toFloat() }.toFloatArray(), total, min, max)
}

@Composable
private fun AltitudeProfileCard(profile: AltitudeProfile, totalLabel: String) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(colors.surfaceContainerLow)
            .padding(16.dp)
            .testTag("altitude_profile")
    ) {
        Row(modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.detail_altitude_profile), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = colors.onSurface, modifier = Modifier.weight(1f))
            Text(
                "${FormatUtils.formatElevationShort(profile.min).removeSuffix(" m")} – ${FormatUtils.formatElevationShort(profile.max)}",
                fontSize = 13.sp,
                color = colors.onSurfaceVariant
            )
        }
        val line = colors.primary
        val area = colors.primaryContainer
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(84.dp)
                .padding(top = 10.dp)
        ) {
            val w = size.width
            val h = size.height
            val span = (profile.max - profile.min).toFloat()
            // Une marge en haut, pour que le sommet ne touche pas le bord.
            fun y(alt: Float) = h - (alt - profile.min.toFloat()) / span * h * 0.85f
            fun x(d: Float) = d / profile.totalMeters.toFloat() * w
            val curve = Path().apply {
                moveTo(x(profile.distances[0]), y(profile.altitudes[0]))
                for (i in 1 until profile.distances.size) lineTo(x(profile.distances[i]), y(profile.altitudes[i]))
            }
            val fill = Path().apply {
                addPath(curve)
                lineTo(w, h)
                lineTo(0f, h)
                close()
            }
            drawPath(fill, area)
            drawPath(curve, line, style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        Row(modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp)) {
            Text("0 km", fontSize = 11.sp, color = colors.onSurfaceVariant, modifier = Modifier.weight(1f))
            Text(totalLabel, fontSize = 11.sp, color = colors.onSurfaceVariant)
        }
    }
}

/**
 * La dernière valeur de [flow] qui concerne la fiche [key] ([matches]), [empty] tant
 * qu'aucune ne l'a fait. Lue tout de suite si le flux l'a déjà : pas d'image de
 * chargement pour rien quand la base a répondu avant l'ouverture.
 */
@Composable
private fun <T> rememberShownFor(
    key: Long,
    flow: kotlinx.coroutines.flow.StateFlow<T>,
    empty: T,
    matches: (T) -> Boolean
): androidx.compose.runtime.State<T> {
    val shown = remember(key) { mutableStateOf(flow.value.takeIf(matches) ?: empty) }
    LaunchedEffect(key, flow) {
        flow.collect { if (matches(it)) shown.value = it }
    }
    return shown
}
