package com.example.ui.screen

import androidx.annotation.StringRes
import com.example.R
import androidx.compose.ui.res.stringResource
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.IconButton
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.FileCopy
import androidx.compose.material.icons.rounded.FolderZip
import com.example.ui.viewmodel.exportFileNames
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Handyman
import androidx.compose.material.icons.rounded.Hiking
import androidx.compose.material.icons.rounded.Merge
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Polyline
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.RestoreFromTrash
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Straighten
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material3.TextButton
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import com.example.data.model.Track
import com.example.ui.component.DockBottomMargin
import com.example.ui.component.DockHeight
import com.example.ui.component.spaceBesideDock
import com.example.ui.component.ReadableWidth
import com.example.ui.component.readableInset
import com.example.ui.component.TrackThicknessControl
import com.example.ui.component.BackgroundMotif
import com.example.ui.component.CookieShape
import com.example.ui.component.LocalHistoryEntrance
import com.example.ui.component.trackContainer
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material3.ripple
import com.example.ui.component.PressDepth
import com.example.ui.component.pressClickable
import com.example.ui.component.pressScale
import com.example.ui.component.LocalAppMessenger
import com.example.ui.component.MpDialog
import com.example.ui.component.MpFilledButton
import com.example.ui.component.MpSheet
import com.example.ui.component.MpSwitch
import com.example.ui.component.MpTextButton
import com.example.ui.component.ShapeBadge
import com.example.ui.component.SheetHeader
import com.example.ui.component.SunShape
import com.example.ui.component.TrackTile
import com.example.ui.viewmodel.TrackViewModel
import com.example.util.FormatUtils
import com.example.util.TrackStylePreferences
import kotlinx.coroutines.delay

/** Les trois catégories de l'historique, qui ne se recouvrent pas. */
private enum class HistoryCategory(@StringRes val labelRes: Int) {
    RECORDED(R.string.history_recorded),
    IMPORTED(R.string.history_imported),
    MERGED(R.string.history_merged)
}

@Composable
fun HistoryTab(
    viewModel: TrackViewModel,
    onNavigateToDetails: (Long) -> Unit,
    onResumeTrack: (Long) -> Unit = {},
    modifier: Modifier = Modifier,
    /** Marges laissées par la barre d'état et la barre de navigation flottante. */
    contentPadding: PaddingValues = PaddingValues(),
    /** « Démarrer un enregistrement » (état vide) et « Voir l'enregistrement ». */
    onOpenRecording: () -> Unit = {},
    /** « Ouvrir les outils », depuis l'état vide des fusionnés. */
    onOpenTools: () -> Unit = {},
    /** Appui sur une carte : la fiche s'ouvre depuis elle (voir `trackContainer`). */
    onOpenFromCard: (Long) -> Unit = onNavigateToDetails
) {
    val tracks by viewModel.allTracks.collectAsState()
    val newTrackIds by viewModel.newTrackIds.collectAsState()
    val isTracking by viewModel.isTracking.collectAsState()
    val context = LocalContext.current
    val messenger = LocalAppMessenger.current
    var selectedCategory by rememberSaveable { mutableStateOf(HistoryCategory.RECORDED) }

    // Parcours dont la feuille d'actions, la palette ou la confirmation de suppression
    // est ouverte ; null = fermée. On garde l'identifiant plutôt que le parcours : la
    // liste se recompose à chaque écriture, et la feuille doit montrer l'état à jour.
    var actionsTrackId by remember { mutableStateOf<Long?>(null) }
    var colorTrackId by remember { mutableStateOf<Long?>(null) }
    var deleteTrackId by remember { mutableStateOf<Long?>(null) }
    var refusedTrackId by remember { mutableStateOf<Long?>(null) }

    // Mode sélection, demandé par le père de l'auteur : cocher plusieurs parcours, ou
    // tous, et agir sur la sélection d'un coup. Les identifiants disparus (supprimés,
    // fusionnés) sortent d'eux-mêmes de la sélection.
    var selecting by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf(emptySet<Long>()) }
    var confirmBulkDelete by remember { mutableStateOf(false) }
    var showTrash by remember { mutableStateOf(false) }
    val trashed by viewModel.trashedTracks.collectAsState()
    val trashProgress by viewModel.trashEraseProgress.collectAsState()
    val importProgress by viewModel.importProgress.collectAsState()
    var confirmBulkMerge by remember { mutableStateOf(false) }
    val exitSelection = {
        selecting = false
        selectedIds = emptySet()
    }
    androidx.activity.compose.BackHandler(enabled = selecting) { exitSelection() }

    // Un gros fichier prend plus d'une minute : si l'utilisateur a quitté l'historique entre-temps
    // (autre onglet, enregistrement en cours), ouvrir la fiche d'un coup le surprendrait.
    // Sert aussi à l'export : un message « Réessayer » peut survivre à l'onglet, ses
    // lanceurs seraient alors désinscrits, et les relancer ferait planter l'application.
    val stillOnHistory = remember { booleanArrayOf(true) }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { stillOnHistory[0] = false } }

    val filePickerLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.GetContent()
    ) { uri ->
        uri?.let {
            viewModel.importTrack(
                context = context,
                uri = it,
                onSuccess = { trackId ->
                    messenger.show(context.getString(R.string.track_imported_toast), Icons.Rounded.TaskAlt)
                    if (stillOnHistory[0]) {
                        viewModel.selectTrack(trackId)
                        onNavigateToDetails(trackId)
                    }
                },
                onError = { error ->
                    messenger.show(error, Icons.Rounded.Error, isError = true)
                }
            )
        }
    }
    // Export de la sélection, demandé par l'auteur : un parcours sort en GPX ou en KML
    // comme depuis sa fiche ; plusieurs, dans une archive ZIP ou en un fichier chacun.
    // Les parcours visés sont figés à l'ouverture de la feuille : la sélection peut
    // changer pendant que le sélecteur de fichiers d'Android est ouvert.
    var exportTargets by remember { mutableStateOf<List<Track>?>(null) }
    var exportAsZip by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(true) }
    // L'export en attente du sélecteur de fichiers, par identifiants : il survit ainsi à
    // une recréation de l'activité, les parcours étant relus à l'arrivée du résultat.
    // Après la mort du processus, la liste n'est pas encore relue à ce moment-là :
    // l'export est abandonné et son fichier vide effacé (exportLost).
    var pendingExportIds by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(longArrayOf()) }
    var pendingExportFormat by androidx.compose.runtime.saveable.rememberSaveable {
        mutableStateOf(TrackViewModel.ExportFormat.GPX.name)
    }
    val pendingExport: () -> Pair<List<Track>, TrackViewModel.ExportFormat>? = pending@{
        val ids = pendingExportIds
        if (ids.isEmpty()) return@pending null
        val byId = viewModel.allTracks.value.associateBy { it.id }
        val targets = ids.toList().mapNotNull { byId[it] }
        if (targets.size != ids.size) return@pending null
        targets to TrackViewModel.ExportFormat.valueOf(pendingExportFormat)
    }
    // On ne retrouve plus les parcours visés (supprimés entre-temps, ou liste pas encore
    // relue après la mort du processus) : le fichier vide que le sélecteur vient de créer
    // (createdUri, null s'il n'y en a pas) est effacé, plutôt que laissé sous un nom d'export.
    val exportLost: (android.net.Uri?) -> Unit = { createdUri ->
        com.example.util.DebugLog.w("Action", "Export de la sélection : parcours introuvables")
        if (createdUri != null) {
            runCatching { android.provider.DocumentsContract.deleteDocument(context.contentResolver, createdUri) }
        }
        messenger.show(context.getString(R.string.selection_export_lost), Icons.Rounded.Error, isError = true)
    }
    // Export d'un parcours seul lancé d'ici : seul celui-là s'affiche dans la barre,
    // pas un export lancé depuis une fiche.
    var singleExportId by remember { mutableStateOf<Long?>(null) }
    val selectionExport by viewModel.selectionExport.collectAsState()
    val exportingTrackId by viewModel.exportingTrackId.collectAsState()
    androidx.compose.runtime.LaunchedEffect(exportingTrackId) {
        if (exportingTrackId == null) singleExportId = null
    }
    val operationProgress by viewModel.operationProgress.collectAsState()
    lateinit var relaunchExport: (Boolean) -> Unit
    val exportFailed: (String) -> Unit = { err ->
        val zip = exportAsZip
        if (stillOnHistory[0]) {
            messenger.show(
                context.getString(R.string.export_failed, err),
                Icons.Rounded.Error,
                isError = true,
                actionLabel = context.getString(R.string.common_retry),
                onAction = { if (stillOnHistory[0]) relaunchExport(zip) }
            )
        } else {
            messenger.show(context.getString(R.string.export_failed, err), Icons.Rounded.Error, isError = true)
        }
    }
    // Un parcours seul : même chemin que la fiche (saveGPXToUri / saveKMLToUri).
    val singleExportLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.CreateDocument("*/*")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val (targets, format) = pendingExport()
            ?: return@rememberLauncherForActivityResult exportLost(uri)
        val track = targets.singleOrNull() ?: return@rememberLauncherForActivityResult exportLost(uri)
        val name = exportFileNames(listOf(track.name), format.extension).single()
        singleExportId = track.id
        val ok = { messenger.show(context.getString(R.string.export_done, name), Icons.Rounded.DownloadDone) }
        if (format == TrackViewModel.ExportFormat.GPX) {
            viewModel.saveGPXToUri(context, uri, track, onSuccess = ok, onError = exportFailed)
        } else {
            viewModel.saveKMLToUri(context, uri, track, onSuccess = ok, onError = exportFailed)
        }
    }
    val zipExportLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val (targets, format) = pendingExport()
            ?: return@rememberLauncherForActivityResult exportLost(uri)
        viewModel.exportTracks(
            context, uri, targets, format, asZip = true,
            onSuccess = { n -> messenger.show(context.getString(R.string.selection_export_done_zip, n), Icons.Rounded.DownloadDone) },
            onError = exportFailed
        )
    }
    val folderExportLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val (targets, format) = pendingExport()
            ?: return@rememberLauncherForActivityResult exportLost(null)
        viewModel.exportTracks(
            context, uri, targets, format, asZip = false,
            onSuccess = { n -> messenger.show(context.getString(R.string.selection_export_done_files, n), Icons.Rounded.DownloadDone) },
            onError = exportFailed
        )
    }
    relaunchExport = relaunch@{ zip ->
        val (targets, format) = pendingExport() ?: return@relaunch exportLost(null)
        if (viewModel.selectionExport.value != null || viewModel.exportingTrackId.value != null) {
            messenger.show(context.getString(R.string.selection_export_busy), Icons.Rounded.Download)
            return@relaunch
        }
        // Un lanceur désinscrit lève une exception : rattrapée, jamais un plantage.
        runCatching {
            if (targets.size == 1) {
                singleExportLauncher.launch(exportFileNames(listOf(targets.single().name), format.extension).single())
            } else if (zip) {
                val day = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.FRANCE).format(java.util.Date())
                zipExportLauncher.launch(context.getString(R.string.selection_export_zip_name, day))
            } else {
                folderExportLauncher.launch(null)
            }
        }.onFailure {
            com.example.util.DebugLog.e("Action", "Export de la sélection : sélecteur non lancé", it)
            messenger.show(
                context.getString(R.string.export_failed, context.getString(R.string.err_export_open)),
                Icons.Rounded.Error,
                isError = true
            )
        }
    }
    val startExport: (List<Track>, TrackViewModel.ExportFormat) -> Unit = { targets, format ->
        com.example.util.DebugLog.i(
            "Action",
            "Exporter la sélection : ${targets.size} parcours en $format" +
                if (targets.size > 1) (if (exportAsZip) ", archive ZIP" else ", fichiers séparés") else ""
        )
        pendingExportIds = targets.map { it.id }.toLongArray()
        pendingExportFormat = format.name
        relaunchExport(exportAsZip)
    }

    // Un seul import à la fois : le bouton flottant est désactivé pendant l'import, mais
    // celui de l'état vide (« Importer un fichier ») ne l'était pas — et la catégorie est
    // justement vide tant que le premier import n'a pas fini. Deux imports en même temps
    // se disputaient la barre de progression et doublaient la charge sur la base.
    val importFile = {
        if (viewModel.importProgress.value == null) filePickerLauncher.launch("*/*")
        else messenger.show(context.getString(R.string.import_already_running), Icons.Rounded.UploadFile)
    }

    // Trois catégories qui ne se recouvrent pas : un parcours fusionné quitte celle
    // dont il venait, sinon il apparaîtrait deux fois dans l'historique.
    //
    // Les fusions faites entre le retrait de l'onglet et son retour portent isMerged
    // à false en base : elles restent donc dans leur catégorie d'origine. Rien ne
    // permet de les reconnaître après coup, et les déplacer d'office serait pire que
    // de les laisser où l'utilisateur les a vues jusqu'ici.
    val byCategory = mapOf(
        HistoryCategory.RECORDED to tracks.filter { !it.isImported && !it.isMerged },
        HistoryCategory.IMPORTED to tracks.filter { it.isImported && !it.isMerged },
        HistoryCategory.MERGED to tracks.filter { it.isMerged }
    )
    val shown = byCategory.getValue(selectedCategory)
    // La sélection ne vaut que pour la catégorie affichée : changer d'onglet la vide.
    LaunchedEffect(selectedCategory) { selectedIds = emptySet() }

    // L'entrée échelonnée des cartes (StaggeredHistoryCard) ne vaut que pour celles qui
    // sont à l'écran quand la liste — ou une catégorie — s'affiche. Chaque carte la jouait
    // à sa première composition, donc aussi en arrivant par le défilement, avec un
    // décalage qui croît avec son rang : après un défilement rapide, la liste restait vide
    // près d'une demi-seconde avant que les cartes ne remontent. Les cartes visibles sont
    // toutes composées à la première image, de haut en bas ; deux images plus tard, la
    // fenêtre se ferme. Le rang de chacune est son ordre d'arrivée, et non sa place dans la
    // liste : au retour d'une fiche, la liste reprend là où elle était, et sa première
    // carte visible n'a pas à attendre le rang qu'elle occupe tout en bas.
    val entrance = remember(selectedCategory) { EntranceOrder() }
    // Pas d'entrée au retour d'une fiche : la liste se retrouve telle quelle, et la carte
    // où la fiche se referme doit être en place (voir LocalHistoryEntrance).
    val playEntrance = LocalHistoryEntrance.current
    var entranceOpen by remember(selectedCategory) { mutableStateOf(playEntrance) }
    LaunchedEffect(selectedCategory, shown.isNotEmpty()) {
        if (shown.isNotEmpty()) {
            withFrameNanos { }
            withFrameNanos { }
            entranceOpen = false
        }
    }
    val selectedTracks = shown.filter { it.id in selectedIds }
    val mergeable = selectedTracks.filter { !viewModel.isBeingRecorded(it) }

    // Reprise d'une trace : refusée, avec explication, tant qu'un enregistrement court.
    val resume: (Track) -> Unit = { track ->
        if (isTracking) {
            refusedTrackId = track.id
        } else {
            viewModel.resumeTrack(context, track.id) {
                messenger.show(context.getString(R.string.recording_resumed, track.name), Icons.Rounded.Polyline)
                onResumeTrack(track.id)
            }
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Fenêtre basse (écran partagé, téléphone en paysage) : l'en-tête et le dock ne
        // laissaient à la liste que la place d'un parcours, que le bouton d'import
        // recouvrait, menu ⋮ compris. L'en-tête y défile avec la liste, et l'import quitte
        // le dessus de la liste (voir ImportPlace).
        val short = maxHeight < SHORT_HISTORY_HEIGHT
        // Sur tablette, la page se resserre au milieu (voir ReadableWidth) ; la liste défile
        // toujours sur toute la largeur.
        val side = readableInset(maxWidth)
        val besideRoom = importRoomBesideDock(maxWidth)
        val fabWidth = importFabWidth()
        val importPlace = when {
            besideRoom >= fabWidth -> ImportPlace.BESIDE_DOCK
            short -> ImportPlace.HEADER
            else -> ImportPlace.ABOVE_DOCK
        }
        // La dernière carte doit pouvoir remonter au-dessus de ce qui flotte sur le dock :
        // le bouton d'import d'un téléphone en portrait, la barre de la sélection.
        val listBottom = contentPadding.calculateBottomPadding() +
            if ((selecting && !short) || importPlace == ImportPlace.ABOVE_DOCK) 96.dp else 16.dp
        // Fenêtre basse : la barre de la sélection se pose en haut, sur le titre, plutôt que
        // sur le dock, où elle cachait la rangée de la sélection et le premier parcours. Le
        // titre s'agrandit pour lui faire sa place, sans qu'elle déborde sur les catégories.
        val density = LocalDensity.current
        var selectionBarHeight by remember { mutableStateOf(SELECTION_BAR_HEIGHT) }
        val titleMinHeight by animateDpAsState(
            if (short && selecting) selectionBarHeight else 0.dp,
            label = "titre_selection"
        )

        // Titre, catégories et rangée de la sélection : fixes au-dessus de la liste, ou
        // premier élément de celle-ci dans une fenêtre basse.
        val header: @Composable () -> Unit = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 16.dp, top = if (short) 4.dp else 20.dp)
                    .heightIn(min = titleMinHeight)
            ) {
                Text(
                    text = stringResource(R.string.history_title),
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.weight(1f)
                )
                if (importPlace == ImportPlace.HEADER) {
                    ImportPill(onClick = importFile, progress = importProgress)
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = if (short) 8.dp else 16.dp, bottom = 12.dp)
                    .testTag("history_categories")
            ) {
                HistoryCategory.entries.forEach { category ->
                    CategoryChip(
                        // Identifiant stable, indépendant du libellé affiché.
                        tag = category.name,
                        label = stringResource(category.labelRes),
                        count = byCategory.getValue(category).size,
                        selected = category == selectedCategory,
                        onClick = { selectedCategory = category },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // La rangée reste là même sans parcours à montrer : la corbeille doit rester
            // accessible quand on vient de supprimer le dernier.
            if (shown.isNotEmpty() || trashed.isNotEmpty()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .padding(start = 8.dp, end = 8.dp)
                ) {
                    if (selecting) {
                        IconButton(onClick = exitSelection, modifier = Modifier.testTag("selection_close")) {
                            Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.selection_close_cd))
                        }
                        Text(
                            pluralStringResource(R.plurals.selection_count, selectedTracks.size, selectedTracks.size),
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.weight(1f)
                        )
                        val allSelected = selectedTracks.size == shown.size
                        TextButton(
                            onClick = { selectedIds = if (allSelected) emptySet() else shown.map { it.id }.toSet() },
                            modifier = Modifier.testTag("history_select_all")
                        ) {
                            Text(
                                stringResource(if (allSelected) R.string.common_deselect_all else R.string.common_select_all),
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    } else {
                        // La corbeille n'apparaît que lorsqu'elle contient quelque chose : elle
                        // se déplie quand on y met le premier parcours, se replie une fois
                        // vidée. Pas d'ombre sur ce bouton : le fondu ne tranche rien.
                        androidx.compose.animation.AnimatedVisibility(
                            visible = trashed.isNotEmpty(),
                            enter = androidx.compose.animation.fadeIn() + androidx.compose.animation.expandHorizontally(),
                            exit = androidx.compose.animation.fadeOut() + androidx.compose.animation.shrinkHorizontally()
                        ) {
                            TextButton(
                                onClick = { showTrash = true },
                                modifier = Modifier.testTag("history_open_trash")
                            ) {
                                // Le bouton secoue sa corbeille à chaque parcours qui y entre.
                                val shake = remember { Animatable(0f) }
                                var lastCount by remember { mutableStateOf(trashed.size) }
                                LaunchedEffect(trashed.size) {
                                    if (trashed.size > lastCount) {
                                        shake.snapTo(0f)
                                        shake.animateTo(0f, androidx.compose.animation.core.keyframes {
                                            durationMillis = 420
                                            -14f at 70
                                            12f at 160
                                            -8f at 250
                                            4f at 330
                                        })
                                    }
                                    lastCount = trashed.size
                                }
                                Icon(
                                    Icons.Rounded.Delete,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp).graphicsLayer { rotationZ = shake.value }
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    trashProgress?.let { stringResource(R.string.trash_button_emptying, it) }
                                        ?: stringResource(R.string.trash_button, trashed.size),
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        }
                        Spacer(modifier = Modifier.weight(1f))
                        if (shown.isNotEmpty()) {
                            TextButton(
                                onClick = { selecting = true },
                                modifier = Modifier.testTag("history_start_selection")
                            ) {
                                Icon(Icons.Rounded.Checklist, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.selection_start), style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }
            }
        }

        val emptyAction = when (selectedCategory) {
            HistoryCategory.RECORDED -> onOpenRecording
            HistoryCategory.IMPORTED -> importFile
            HistoryCategory.MERGED -> onOpenTools
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                // En paysage, la barre de navigation à trois boutons et le trou de
                // l'appareil photo se mettent sur le côté : rien ne doit passer dessous.
                .windowInsetsPadding(SideInsets)
        ) {
            if (!short) {
                Spacer(modifier = Modifier.height(contentPadding.calculateTopPadding()))
                Column(Modifier.padding(horizontal = side)) { header() }
            }

            Box(modifier = Modifier.weight(1f)) {
                if (shown.isEmpty()) {
                    if (short) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                        ) {
                            Spacer(modifier = Modifier.height(contentPadding.calculateTopPadding()))
                            Column(Modifier.padding(horizontal = side)) { header() }
                            CategoryEmptyState(
                                category = selectedCategory,
                                onAction = emptyAction,
                                compact = true,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                            Spacer(modifier = Modifier.height(contentPadding.calculateBottomPadding() + 16.dp))
                        }
                    } else {
                        CategoryEmptyState(
                            category = selectedCategory,
                            onAction = emptyAction,
                            modifier = Modifier.padding(start = side, end = side, bottom = contentPadding.calculateBottomPadding())
                        )
                    }
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(
                            start = side,
                            end = side,
                            top = if (short) contentPadding.calculateTopPadding() else 0.dp,
                            bottom = listBottom
                        ),
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("history_list")
                    ) {
                        if (short) item(key = HEADER_ITEM_KEY, contentType = HEADER_ITEM_KEY) { Column { header() } }
                        itemsIndexed(shown, key = { _, it -> it.id }) { _, track ->
                            StaggeredHistoryCard(if (entranceOpen) entrance else null) {
                                val toggle = {
                                    selectedIds = if (track.id in selectedIds) selectedIds - track.id else selectedIds + track.id
                                }
                                TrackHistoryCard(
                                    track = track,
                                    trackColor = Color(trackDisplayColor(track)),
                                    onClick = { if (selecting) toggle() else onOpenFromCard(track.id) },
                                    onLongClick = {
                                        if (!selecting) {
                                            selecting = true
                                            selectedIds = setOf(track.id)
                                        } else toggle()
                                    },
                                    selectionMode = selecting,
                                    selected = track.id in selectedIds,
                                    isNew = track.id in newTrackIds,
                                    isSelectedForMap = track.isSelectedForMap,
                                    onMapSelectionToggle = { viewModel.toggleTrackSelectionForMap(track) },
                                    onColorClick = { colorTrackId = track.id },
                                    onMoreClick = { actionsTrackId = track.id }
                                )
                            }
                        }
                    }
                }
            }
        }

        // La barre d'actions de la sélection et le bouton d'import se relaient en
        // glissant : l'un descend quand l'autre monte, au lieu de s'échanger d'un coup.
        com.example.ui.component.SlideUpPresence(
            visible = selecting,
            fromTop = short,
            modifier = Modifier
                .align(if (short) Alignment.TopCenter else Alignment.BottomCenter)
                .widthIn(max = ReadableWidth)
                .windowInsetsPadding(SideInsets)
                .padding(
                    start = 16.dp,
                    end = 16.dp,
                    top = if (short) contentPadding.calculateTopPadding() + 4.dp else 0.dp,
                    bottom = if (short) 0.dp else contentPadding.calculateBottomPadding() + 16.dp
                )
        ) {
            SelectionActionBar(
                count = selectedTracks.size,
                canMerge = mergeable.size >= 2,
                onShow = { viewModel.setTracksShownOnMap(selectedTracks, true) },
                onHide = { viewModel.setTracksShownOnMap(selectedTracks, false) },
                onMerge = { confirmBulkMerge = true },
                onExport = { exportTargets = selectedTracks },
                onDelete = { confirmBulkDelete = true },
                exportProgress = when {
                    selectionExport != null -> selectionExport?.let { e ->
                        SelectionExportShown(
                            e.done, e.total,
                            ((e.done + (operationProgress ?: 0f)) / e.total).coerceIn(0f, 1f)
                        )
                    }
                    exportingTrackId != null && exportingTrackId == singleExportId ->
                        SelectionExportShown(0, 1, (operationProgress ?: 0f).coerceIn(0f, 1f))
                    else -> null
                },
                modifier = Modifier.onSizeChanged { selectionBarHeight = with(density) { it.height.toDp() } }
            )
        }
        when (importPlace) {
            ImportPlace.ABOVE_DOCK -> com.example.ui.component.SlideUpPresence(
                visible = !selecting,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .windowInsetsPadding(SideInsets)
                    .padding(end = 16.dp, bottom = contentPadding.calculateBottomPadding() + 16.dp)
            ) {
                ImportFab(onClick = importFile, progress = importProgress)
            }
            // À droite du dock, centré sur lui : une bande aussi haute que le dock et ses
            // deux marges de 28 dp, posée sur la barre de navigation comme lui.
            ImportPlace.BESIDE_DOCK -> com.example.ui.component.SlideUpPresence(
                visible = !selecting,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom))
                    .windowInsetsPadding(SideInsets)
                    .padding(end = IMPORT_DOCK_GAP)
                    .height(DockHeight + DockBottomMargin * 2)
            ) {
                Box(contentAlignment = Alignment.CenterEnd, modifier = Modifier.fillMaxHeight()) {
                    ImportFab(
                        onClick = importFile,
                        progress = importProgress,
                        progressWidth = besideRoom.coerceAtMost(IMPORT_PROGRESS_WIDTH)
                    )
                }
            }
            // Dans l'en-tête (ImportPill).
            ImportPlace.HEADER -> Unit
        }
    }

    // ------------------------------------------------------------ Feuilles

    tracks.firstOrNull { it.id == actionsTrackId }?.let { track ->
        TrackActionsSheet(
            track = track,
            trackColor = Color(trackDisplayColor(track)),
            onDismiss = { actionsTrackId = null },
            onToggleMap = { viewModel.toggleTrackSelectionForMap(track) },
            onChangeColor = {
                actionsTrackId = null
                colorTrackId = track.id
            },
            onResume = {
                actionsTrackId = null
                resume(track)
            },
            // Pas de suppression pour le parcours en cours : voir TrackRepository.deleteTrack.
            onDelete = if (viewModel.isBeingRecorded(track)) null else {
                {
                    actionsTrackId = null
                    deleteTrackId = track.id
                }
            }
        )
    }

    tracks.firstOrNull { it.id == colorTrackId }?.let { track ->
        TrackColorSheet(
            track = track,
            onDismiss = { colorTrackId = null },
            onApply = { color, widthDp ->
                viewModel.setTrackStyle(track, color, widthDp)
                colorTrackId = null
            }
        )
    }

    // ------------------------------------------------------------ Dialogues

    tracks.firstOrNull { it.id == deleteTrackId }?.let { track ->
        DeleteTrackDialog(
            trackName = track.name,
            onDismiss = { deleteTrackId = null },
            onConfirm = {
                deleteTrackId = null
                viewModel.deleteTrack(track.id) { deleted ->
                    if (deleted) messenger.show(context.getString(R.string.track_deleted_toast), Icons.Rounded.Delete)
                    else messenger.show(context.getString(R.string.delete_refused_recording), Icons.Rounded.Error, isError = true)
                }
            }
        )
    }

    if (showTrash) {
        TrashSheet(
            tracks = trashed,
            progress = trashProgress,
            onRestore = { track ->
                viewModel.restoreFromTrash(track.id) {
                    messenger.show(context.getString(R.string.trash_restored, track.name), Icons.Rounded.RestoreFromTrash)
                }
            },
            onEmpty = {
                viewModel.emptyTrash(
                    onDone = { count ->
                        messenger.show(context.resources.getQuantityString(R.plurals.trash_emptied, count, count), Icons.Rounded.DeleteForever)
                    },
                    onError = { message -> messenger.show(message, Icons.Rounded.DeleteForever, isError = true) }
                )
            },
            onDismiss = { showTrash = false }
        )
    }

    if (confirmBulkDelete && selectedTracks.isNotEmpty()) {
        val count = selectedTracks.size
        MpDialog(
            onDismissRequest = { confirmBulkDelete = false },
            icon = {
                ShapeBadge(
                    icon = Icons.Rounded.DeleteForever,
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    shape = RoundedCornerShape(22.dp)
                )
            },
            title = pluralStringResource(R.plurals.selection_delete_title, count, count),
            body = stringResource(R.string.selection_delete_body),
            dismissLabel = stringResource(R.string.common_cancel),
            confirmLabel = stringResource(R.string.common_delete),
            onConfirm = {
                confirmBulkDelete = false
                viewModel.deleteTracks(selectedTracks.map { it.id }) { deleted, refused ->
                    if (refused > 0) {
                        messenger.show(context.getString(R.string.delete_refused_recording), Icons.Rounded.Error, isError = true)
                    } else {
                        messenger.show(context.resources.getQuantityString(R.plurals.selection_deleted_toast, deleted, deleted), Icons.Rounded.Delete)
                    }
                    exitSelection()
                }
            },
            confirmContainerColor = MaterialTheme.colorScheme.error,
            confirmContentColor = MaterialTheme.colorScheme.onError,
            confirmTestTag = "dialog_bulk_delete_confirm"
        )
    }

    if (confirmBulkMerge && mergeable.size >= 2) {
        // Même règle que l'outil Fusionner : le plus ancien accueille les autres et
        // donne son nom au résultat.
        val destination = mergeable.minBy { it.startTime }
        MpDialog(
            onDismissRequest = { confirmBulkMerge = false },
            icon = {
                ShapeBadge(
                    icon = Icons.Rounded.Merge,
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    shape = RoundedCornerShape(22.dp)
                )
            },
            title = stringResource(R.string.selection_merge_title, mergeable.size),
            body = stringResource(R.string.selection_merge_body, destination.name),
            dismissLabel = stringResource(R.string.common_cancel),
            confirmLabel = stringResource(R.string.selection_merge),
            onConfirm = {
                confirmBulkMerge = false
                val count = mergeable.size
                viewModel.mergeTracks(
                    context = context,
                    trackIds = mergeable.sortedBy { it.startTime }.map { it.id },
                    destinationTrackId = destination.id,
                    mergedName = destination.name,
                    onSuccess = {
                        messenger.show(context.getString(R.string.merge_done_body, destination.name, count), Icons.Rounded.Merge)
                        exitSelection()
                    },
                    onError = { error -> messenger.show(error, Icons.Rounded.Error, isError = true) }
                )
            },
            confirmTestTag = "dialog_bulk_merge_confirm"
        )
    }

    exportTargets?.let { targets ->
        val several = targets.size > 1
        MpSheet(onDismissRequest = { exportTargets = null }) {
            if (several) {
                SheetHeader(
                    stringResource(R.string.selection_export_title, targets.size),
                    stringResource(
                        if (exportAsZip) R.string.selection_export_subtitle_zip
                        else R.string.selection_export_subtitle_files
                    )
                )
                Spacer(modifier = Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    SegmentButton(
                        stringResource(R.string.selection_export_zip), Icons.Rounded.FolderZip,
                        selected = exportAsZip,
                        onClick = { exportAsZip = true },
                        testTag = "selection_export_zip",
                        modifier = Modifier.weight(1f)
                    )
                    SegmentButton(
                        stringResource(R.string.selection_export_files), Icons.Rounded.FileCopy,
                        selected = !exportAsZip,
                        onClick = { exportAsZip = false },
                        testTag = "selection_export_files",
                        modifier = Modifier.weight(1f)
                    )
                }
            } else {
                SheetHeader(stringResource(R.string.export_sheet_title), stringResource(R.string.export_sheet_subtitle))
            }
            Spacer(modifier = Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                ExportCard(
                    format = "GPX",
                    description = stringResource(R.string.export_gpx_description),
                    container = MaterialTheme.colorScheme.primaryContainer,
                    content = MaterialTheme.colorScheme.onPrimaryContainer,
                    onClick = {
                        exportTargets = null
                        startExport(targets, TrackViewModel.ExportFormat.GPX)
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("selection_export_gpx")
                )
                ExportCard(
                    format = "KML",
                    description = stringResource(R.string.export_kml_description),
                    container = MaterialTheme.colorScheme.tertiaryContainer,
                    content = MaterialTheme.colorScheme.onTertiaryContainer,
                    onClick = {
                        exportTargets = null
                        startExport(targets, TrackViewModel.ExportFormat.KML)
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("selection_export_kml")
                )
            }
        }
    }

    tracks.firstOrNull { it.id == refusedTrackId }?.let { track ->
        ResumeRefusedDialog(
            trackName = track.name,
            onDismiss = { refusedTrackId = null },
            onOpenRecording = {
                refusedTrackId = null
                onOpenRecording()
            }
        )
    }
}

/**
 * En deçà de cette hauteur de fenêtre (écran partagé, téléphone en paysage), l'en-tête
 * de l'historique défile avec la liste : fixe, il ne lui laissait qu'un parcours.
 */
private val SHORT_HISTORY_HEIGHT = 600.dp

/** Marge du bouton d'import au bord de l'écran, et au dock quand il se pose à côté. */
private val IMPORT_DOCK_GAP = 16.dp

/** Bouton d'import déplié, libellé à part : 18 dp de marge, l'icône, 10 dp, 22 dp de marge. */
private val IMPORT_FAB_CHROME = 74.dp

/** Largeur de la carte de progression qui remplace le bouton d'import pendant un import. */
private val IMPORT_PROGRESS_WIDTH = 260.dp

/** Clé de l'en-tête, quand il défile avec la liste. */
private const val HEADER_ITEM_KEY = "entete"

/** Hauteur de la barre de la sélection avant sa première mesure (police non agrandie). */
private val SELECTION_BAR_HEIGHT = 68.dp

/**
 * Côtés de l'écran à laisser libres : en paysage, la barre de navigation à trois boutons
 * et le trou de l'appareil photo se mettent sur le côté. Nuls en portrait.
 */
private val SideInsets: WindowInsets
    @Composable get() = WindowInsets.navigationBars
        .union(WindowInsets.displayCutout)
        .only(WindowInsetsSides.Horizontal)

/** Ordre d'arrivée des cartes composées pendant l'entrée échelonnée de la liste. */
private class EntranceOrder {
    var next = 0
}

/**
 * Fait apparaître une carte de l'historique en glissant, avec un léger décalage selon
 * son ordre d'arrivée dans [entrance] — seulement si [entrance] est donné à sa première
 * composition, c'est-à-dire à l'affichage de la liste et non au défilement —, et anime
 * aussi son emplacement dans la liste ([LazyItemScope.animateItem]) —
 * utile lors d'une suppression ou d'un changement de catégorie, où les cartes
 * restantes glissent à leur nouvelle place plutôt que de sauter.
 *
 * Le décalage entre cartes est plafonné : au-delà d'une douzaine, attendre son tour
 * prendrait plus de temps que l'utilisateur n'en met à faire défiler jusque-là. C'est
 * une garniture, pas un ralentissement — une appli consultée parfois d'une main en
 * plein trajet ne doit pas faire patienter pour lire ses statistiques.
 *
 * **Le glissement est piloté à la main, et surtout pas confié à `AnimatedVisibility`**,
 * qui **rogne son contenu à ses propres bornes** dès qu'une transition le déplace. Un
 * contenu descendu d'un sixième de sa hauteur s'y trouve donc tranché net en bas —
 * coin arrondi et ombre compris. Mesuré image par image sur l'enregistrement d'écran
 * de l'auteur : pendant toute l'animation la carte s'arrêtait sur un bord franc avec
 * le fond juste en dessous, pas un pixel d'ombre, puis l'ombre réapparaissait d'un
 * coup à la dernière image. C'est exactement le défaut rapporté.
 *
 * Un `graphicsLayer` ne rogne rien (`clip` vaut `false` par défaut) : ce qui déborde
 * se dessine entier d'un bout à l'autre du mouvement.
 *
 * **Aucun fondu progressif ici non plus, et pour une raison distincte.** Dès qu'une
 * opacité *intermédiaire* est appliquée, Android compose l'élément hors écran dans un
 * tampon **aux dimensions exactes de la carte** : tout ce qui déborde se retrouve
 * tranché. Les cartes de la refonte ne portent plus d'ombre, mais la règle tient pour
 * qui leur en redonnerait une. Le fondu qu'`animateItem()` applique de lui-même est
 * coupé pour cette raison (`fadeInSpec` et `fadeOutSpec` ne sont pas nuls par défaut,
 * ce que son nom ne laisse pas deviner). Seule l'opacité **binaire** ci-dessous est
 * permise : à zéro, rien n'est dessiné, il n'y a donc rien à trancher.
 *
 * Ne réintroduire ni fondu progressif ni transition d'`AnimatedVisibility` sur un
 * élément qui porte une ombre sans lui retirer d'abord son élévation.
 */
@Composable
private fun LazyItemScope.StaggeredHistoryCard(entrance: EntranceOrder?, content: @Composable () -> Unit) {
    // Décidé une fois pour toutes, à la première composition de la carte : une carte qui
    // arrive en défilant (sans [entrance]) est là tout de suite, en place.
    val rank = remember { entrance?.let { it.next++ } }
    // 1 = carte encore décalée vers le bas, 0 = en place.
    val slide = remember { Animatable(if (rank != null) 1f else 0f) }
    var visible by remember { mutableStateOf(rank == null) }
    LaunchedEffect(Unit) {
        if (rank == null) return@LaunchedEffect
        delay(minOf(rank, 12) * 30L)
        visible = true
        slide.animateTo(0f, tween(260))
    }
    Box(
        modifier = Modifier
            .animateItem(fadeInSpec = null, fadeOutSpec = null)
            .graphicsLayer {
                translationY = slide.value * 24.dp.toPx()
                // Tout ou rien : la carte n'est pas dessinée avant son tour. Une
                // valeur intermédiaire trancherait son ombre (voir ci-dessus).
                alpha = if (visible) 1f else 0f
            }
            // La marge des cartes est la leur, et non celle de la liste : dans une fenêtre
            // basse, l'en-tête défile dans la liste et va, lui, d'un bord à l'autre.
            .padding(horizontal = 16.dp)
    ) {
        content()
    }
}

/**
 * Couleur d'affichage d'un parcours : son choix explicite, à défaut celle de son
 * fichier, à défaut celle par défaut de sa catégorie.
 *
 * Simple raccourci pour ne pas réécrire les quatre arguments sur chaque carte.
 */
private fun trackDisplayColor(track: Track): Int =
    TrackStylePreferences.resolveTrackColor(
        displayColor = track.displayColor,
        sourceColor = track.sourceColor,
        isImported = track.isImported,
        isMerged = track.isMerged
    )

/**
 * Puce de catégorie : pleine et arrondie en pilule quand elle est choisie, en
 * rectangle doux sinon — le changement de rayon est l'animation de la maquette.
 */
@Composable
private fun CategoryChip(
    tag: String,
    label: String,
    count: Int,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val radius by animateDpAsState(if (selected) 24.dp else 10.dp, spring(0.6f, 800f), label = "chip_radius")
    val container by animateColorAsState(if (selected) colors.primary else colors.surfaceContainer, label = "chip_bg")
    val content by animateColorAsState(if (selected) colors.onPrimary else colors.onSurfaceVariant, label = "chip_fg")
    val press = remember { MutableInteractionSource() }
    Row(
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .pressScale(press)
            .height(48.dp)
            .clip(RoundedCornerShape(radius))
            .background(container)
            .pressClickable(press, onClick = onClick)
            .testTag("history_category_$tag")
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
            color = content,
            maxLines = 1
        )
        Spacer(modifier = Modifier.width(6.dp))
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .heightIn(min = 20.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(if (selected) colors.onPrimary else colors.surfaceContainerHighest)
                .padding(horizontal = 6.dp)
        ) {
            Text(
                text = count.toString(),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = if (selected) colors.primary else colors.onSurfaceVariant
            )
        }
    }
}

/**
 * Carte d'un parcours dans l'historique : tuile colorée, nom, date, trois chiffres,
 * puis l'œil qui l'affiche sur la carte et le menu d'actions.
 *
 * La tuile colorée ouvre toujours la palette du parcours, comme la pastille qu'elle
 * remplace ; la feuille d'actions y mène aussi, pour qui ne devinerait pas le geste.
 */
// combinedClickable : l'appui long ouvre le mode sélection.
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun TrackHistoryCard(
    track: Track,
    onClick: () -> Unit,
    isSelectedForMap: Boolean = false,
    onMapSelectionToggle: (Boolean) -> Unit = {},
    /** Ouvre la palette de ce parcours ; null rend la tuile inerte. */
    onColorClick: (() -> Unit)? = null,
    /** Ouvre la feuille d'actions ; null masque le bouton. */
    onMoreClick: (() -> Unit)? = null,
    /** Couleur d'affichage de ce parcours précis. */
    trackColor: Color = Color(
        TrackStylePreferences.defaultColorFor(track.isImported, track.isMerged)
    ),
    /** Appui long : entre dans le mode sélection ; null le désactive. */
    onLongClick: (() -> Unit)? = null,
    /**
     * Mode sélection : la carte entière coche ou décoche le parcours, et une case
     * remplace l'œil et le menu, qui n'auraient plus de sens.
     */
    selectionMode: Boolean = false,
    selected: Boolean = false,
    /** Parcours importé pas encore ouvert : une pastille « Nouveau » le signale. */
    isNew: Boolean = false
) {
    val colors = MaterialTheme.colorScheme
    val cardBg by animateColorAsState(
        if (selectionMode && selected) colors.secondaryContainer else colors.surfaceContainerLow,
        label = "card_bg"
    )
    val press = remember { MutableInteractionSource() }
    val tilePress = remember { MutableInteractionSource() }
    val morePress = remember { MutableInteractionSource() }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            // La carte s'agrandit jusqu'à devenir la fiche, et s'y referme au retour.
            .trackContainer(track.id, isCard = true)
            .pressScale(press, PressDepth.Card)
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(cardBg)
            .combinedClickable(
                interactionSource = press,
                indication = ripple(),
                onClick = onClick,
                onLongClick = onLongClick
            )
            .padding(start = 12.dp, end = 6.dp, top = 14.dp, bottom = 14.dp)
            .testTag("track_card_${track.id}")
    ) {
        TrackTile(
            color = trackColor,
            modifier = if (onColorClick != null && !selectionMode) {
                Modifier
                    .pressScale(tilePress, PressDepth.Icon)
                    .clip(RoundedCornerShape(14.dp))
                    .pressClickable(tilePress, onClick = onColorClick)
                    .testTag("track_color_button_${track.id}")
            } else Modifier
        )

        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = track.name,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                // Un parcours qui porte encore la couleur de son fichier le dit : c'est
                // la seule origine possible d'une couleur de fichier ici.
                if (track.sourceColor != null && track.displayColor == null) {
                    OutlinedTag(stringResource(R.string.tag_google_earth))
                }
                if (isNew) NewTag()
            }
            Text(
                text = trackSubtitle(track),
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                color = colors.onSurfaceVariant,
                maxLines = 1,
                modifier = Modifier.padding(top = 2.dp)
            )
            // Un chiffre qui ne tient plus passe à la ligne. Dans une rangée, le dernier
            // prenait la place restante et se faisait couper : « 38 » au lieu de « 386 m »
            // sur l'écran extérieur d'un Galaxy Fold (344 dp), l'unité perdue à 360 dp.
            // Tant que tout tient, la disposition est celle d'une rangée.
            @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
            androidx.compose.foundation.layout.FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(top = 6.dp)
            ) {
                CardStat(Icons.Rounded.Straighten, FormatUtils.formatDistanceShort(track.totalDistance))
                CardStat(Icons.Rounded.Schedule, FormatUtils.formatDurationShort(track.duration))
                CardStat(Icons.Rounded.TrendingUp, FormatUtils.formatElevationShort(track.elevationGain))
            }
        }

        if (selectionMode) {
            SelectionCheck(selected = selected, modifier = Modifier.padding(end = 10.dp).testTag("track_check_${track.id}"))
            return@Row
        }

        val eyeBg by animateColorAsState(
            if (isSelectedForMap) colors.primaryContainer else colors.surfaceContainer,
            label = "eye_bg"
        )
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(eyeBg)
                .clickable { onMapSelectionToggle(!isSelectedForMap) }
                .testTag("map_toggle_${track.id}")
        ) {
            Icon(
                imageVector = if (isSelectedForMap) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                contentDescription = stringResource(if (isSelectedForMap) R.string.track_hide_from_map else R.string.track_show_on_map),
                tint = if (isSelectedForMap) colors.onPrimaryContainer else colors.onSurfaceVariant,
                modifier = Modifier.size(22.dp)
            )
        }

        if (onMoreClick != null) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .pressScale(morePress, PressDepth.Icon)
                    .size(width = 28.dp, height = 44.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .pressClickable(morePress, onClick = onMoreClick)
                    .testTag("track_actions_${track.id}")
            ) {
                Icon(
                    imageVector = Icons.Rounded.MoreVert,
                    contentDescription = stringResource(R.string.track_actions),
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}

/** Date, ou provenance pour un parcours importé ou fusionné. */
@Composable
private fun trackSubtitle(track: Track): String = when {
    track.isMerged -> stringResource(R.string.track_subtitle_merged, FormatUtils.formatShortDate(track.startTime))
    track.isImported -> stringResource(R.string.track_subtitle_imported, FormatUtils.formatShortDate(track.startTime))
    else -> FormatUtils.formatDayDate(track.startTime)
}

@Composable
private fun CardStat(icon: ImageVector, value: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(15.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1
        )
    }
}

@Composable
private fun NewTag() {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .height(20.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.primary)
            .padding(horizontal = 7.dp)
            .testTag("track_new_tag")
    ) {
        Text(
            text = stringResource(R.string.tag_new),
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onPrimary,
            maxLines = 1
        )
    }
}

@Composable
private fun OutlinedTag(text: String) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .height(20.dp)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp))
            .padding(horizontal = 7.dp)
    ) {
        Text(
            text = text,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
    }
}

/** Case du mode sélection, dans le dessin des cases de l'outil Fusionner. */
@Composable
private fun SelectionCheck(selected: Boolean, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    // Cocher remplit la case en couleur et fait « éclore » la coche, qui grossit un
    // peu au-delà de sa taille puis s'y pose ; décocher la reprend aussitôt.
    val fill by animateColorAsState(if (selected) colors.primary else Color.Transparent, tween(150), label = "check_fill")
    val edge by animateColorAsState(if (selected) colors.primary else colors.onSurfaceVariant, tween(150), label = "check_edge")
    val tick by animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = if (selected) spring(dampingRatio = 0.45f, stiffness = 600f) else tween(100),
        label = "check_tick"
    )
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(26.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(fill)
            .border(2.dp, edge, RoundedCornerShape(8.dp))
    ) {
        if (tick > 0.01f) Icon(
            Icons.Rounded.Check,
            contentDescription = if (selected) stringResource(R.string.common_selected_cd) else null,
            tint = colors.onPrimary,
            modifier = Modifier.size(20.dp).graphicsLayer { scaleX = tick; scaleY = tick }
        )
    }
}

/**
 * Barre d'actions du mode sélection, à la place du bouton d'import. Les actions qui
 * ne s'appliquent pas à la sélection courante restent visibles mais grisées : leur
 * place ne bouge pas d'une sélection à l'autre.
 */
@Composable
private fun SelectionActionBar(
    count: Int,
    canMerge: Boolean,
    onShow: () -> Unit,
    onHide: () -> Unit,
    onMerge: () -> Unit,
    onExport: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    /** Un export de la sélection en cours : la barre en montre l'avancement à la place des actions. */
    exportProgress: SelectionExportShown? = null
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = colors.surfaceContainerHigh,
        shadowElevation = 6.dp,
        modifier = modifier.testTag("selection_action_bar")
    ) {
        // Changement de contenu animé à l'intérieur de la surface, jamais sur elle : il
        // rognerait son ombre (voir « L'ombre tranchée » dans CLAUDE.md).
        Box(Modifier.animateContentSize(spring(dampingRatio = 0.8f, stiffness = 380f))) {
            if (exportProgress != null) {
                SelectionExportProgress(exportProgress)
            } else {
                // Cinq actions : chacune prend sa part de la largeur, sans quoi « Supprimer »
                // sortait de la barre sur un téléphone de 360 dp.
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 6.dp)
                ) {
                    val cell = Modifier.weight(1f)
                    SelectionAction(Icons.Rounded.Visibility, stringResource(R.string.selection_show), count > 0, onShow, "selection_show", modifier = cell)
                    SelectionAction(Icons.Rounded.VisibilityOff, stringResource(R.string.selection_hide), count > 0, onHide, "selection_hide", modifier = cell)
                    SelectionAction(Icons.Rounded.Merge, stringResource(R.string.selection_merge), canMerge, onMerge, "selection_merge", modifier = cell)
                    SelectionAction(Icons.Rounded.Download, stringResource(R.string.selection_export), count > 0, onExport, "selection_export", modifier = cell)
                    SelectionAction(Icons.Rounded.Delete, stringResource(R.string.common_delete), count > 0, onDelete, "selection_delete", tint = colors.error, modifier = cell)
                }
            }
        }
    }
}

/** Ce que montre la barre pendant un export : [done] parcours écrits sur [total], [fraction] du tout. */
private data class SelectionExportShown(val done: Int, val total: Int, val fraction: Float)

@Composable
private fun SelectionExportProgress(progress: SelectionExportShown) {
    val shown by androidx.compose.animation.core.animateFloatAsState(
        targetValue = progress.fraction.coerceIn(0f, 1f),
        animationSpec = tween(400),
        label = "selection_export_progress"
    )
    val percent = (progress.fraction.coerceIn(0f, 1f) * 100).toInt()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 14.dp)
            .testTag("selection_export_progress")
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(24.dp))
            Text(
                if (progress.total > 1) {
                    stringResource(R.string.selection_export_progress, (progress.done + 1).coerceAtMost(progress.total), progress.total, percent)
                } else {
                    stringResource(R.string.export_progress, percent)
                },
                style = MaterialTheme.typography.labelLarge.copy(fontSize = 15.sp)
            )
        }
        Spacer(Modifier.height(8.dp))
        com.example.ui.component.WaveProgress(progress = shown, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun SelectionAction(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    testTag: String,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    modifier: Modifier = Modifier
) {
    val color = if (enabled) tint else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
    val press = remember { MutableInteractionSource() }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .pressScale(press)
            .clip(RoundedCornerShape(20.dp))
            .pressClickable(press, enabled = enabled, onClick = onClick)
            .padding(horizontal = 2.dp, vertical = 8.dp)
            .testTag(testTag)
    ) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(24.dp))
        Text(
            label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = color,
            maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Bouton flottant « Importer GPX / KML », au-dessus de la barre de navigation.
 *
 * **Pendant un import, il devient sa propre barre de progression** : il s'élargit,
 * affiche le pourcentage et une vague qui avance, puis redevient bouton. Un fichier
 * Google Earth de 2,9 millions de points prend plus d'une minute et demie, sans rien
 * à l'écran jusque-là. Le bouton est désactivé le temps de l'import.
 *
 * Le changement de taille s'anime **à l'intérieur** de la surface : `animateContentSize`
 * rogne à ses bornes, et posé sur la surface il trancherait son ombre (voir « L'ombre
 * tranchée » dans CLAUDE.md).
 */
@Composable
private fun ImportFab(
    onClick: () -> Unit,
    progress: com.example.data.repository.TrackRepository.ImportProgress?,
    modifier: Modifier = Modifier,
    /** Largeur de la carte de progression : moindre à côté du dock, si la place manque. */
    progressWidth: Dp = IMPORT_PROGRESS_WIDTH
) {
    val press = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        enabled = progress == null,
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        shadowElevation = 6.dp,
        interactionSource = press,
        modifier = modifier.pressScale(press).testTag("import_button")
    ) {
        Box(Modifier.animateContentSize(spring(dampingRatio = 0.8f, stiffness = 380f))) {
            if (progress == null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .height(60.dp)
                        .padding(start = 18.dp, end = 22.dp)
                ) {
                    Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(24.dp))
                    Text(stringResource(R.string.history_import_fab), style = MaterialTheme.typography.labelLarge.copy(fontSize = 15.sp))
                }
            } else {
                ImportProgressContent(progress.fraction, progressWidth)
            }
        }
    }
}

/**
 * Où se pose le bouton d'import. Flottant au-dessus du dock, il recouvrait dans une
 * fenêtre basse le seul parcours visible, menu ⋮ compris.
 */
private enum class ImportPlace {
    /** Bouton flottant au-dessus du dock, à droite : un téléphone en portrait. */
    ABOVE_DOCK,

    /** À droite du dock et à sa hauteur, quand la largeur le permet (paysage, tablette). */
    BESIDE_DOCK,

    /** Pastille ronde dans l'en-tête ([ImportPill]) : fenêtre basse et étroite. */
    HEADER
}

/**
 * Largeur libre à droite du dock pour le bouton d'import, marges ôtées (16 dp du bord,
 * 16 dp du dock). Le dock est centré entre les barres de navigation (FloatingDockHost) ;
 * un trou d'appareil photo de ce côté reprend de la place au bouton.
 */
@Composable
private fun importRoomBesideDock(width: Dp): Dp {
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val navigationBars = WindowInsets.navigationBars
    val cutout = WindowInsets.displayCutout
    return with(density) {
        val navLeft = navigationBars.getLeft(this, direction).toDp()
        val navRight = navigationBars.getRight(this, direction).toDp()
        val cutoutRight = cutout.getRight(this, direction).toDp()
        spaceBesideDock(width - navLeft - navRight) -
            (cutoutRight - navRight).coerceAtLeast(0.dp) - IMPORT_DOCK_GAP * 2
    }
}

/**
 * Largeur du bouton d'import déplié : son libellé, mesuré à la taille de police du
 * téléphone, plus son icône et ses marges (voir [ImportFab]).
 */
@Composable
private fun importFabWidth(): Dp {
    val measurer = rememberTextMeasurer()
    val label = stringResource(R.string.history_import_fab)
    val style = MaterialTheme.typography.labelLarge.copy(fontSize = 15.sp)
    val density = LocalDensity.current
    return remember(label, style, density) {
        with(density) { measurer.measure(label, style).size.width.toDp() }
    } + IMPORT_FAB_CHROME
}

/**
 * Bouton d'import d'une fenêtre basse et étroite (écran partagé) : une pastille ronde,
 * l'icône seule, dans l'en-tête plutôt que par-dessus la liste. Pendant un import, un
 * anneau en dit l'avancement, le pourcentage au centre ; la pastille est alors inactive,
 * comme le bouton déplié.
 */
@Composable
private fun ImportPill(
    onClick: () -> Unit,
    progress: com.example.data.repository.TrackRepository.ImportProgress?,
    modifier: Modifier = Modifier
) {
    val press = remember { MutableInteractionSource() }
    val fraction = progress?.fraction
    val description = when {
        progress == null -> stringResource(R.string.history_import_fab)
        fraction != null -> stringResource(R.string.import_progress, (fraction * 100).toInt())
        else -> stringResource(R.string.import_progress_unknown)
    }
    Surface(
        onClick = onClick,
        enabled = progress == null,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        interactionSource = press,
        modifier = modifier
            .pressScale(press, PressDepth.Icon)
            .size(48.dp)
            .semantics { contentDescription = description }
            .testTag("import_button")
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (progress == null) {
                Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(24.dp))
            } else {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.testTag("import_progress")) {
                    val ring = Modifier.size(44.dp)
                    val track = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.15f)
                    if (fraction != null) {
                        // L'anneau glisse d'un pour cent au suivant au lieu de sauter.
                        val shown by animateFloatAsState(fraction, tween(400), label = "import_pill")
                        CircularProgressIndicator(progress = { shown }, modifier = ring, strokeWidth = 3.dp, trackColor = track)
                        Text(
                            stringResource(R.string.progress_percent, (fraction * 100).toInt()),
                            style = MaterialTheme.typography.labelSmall
                        )
                    } else {
                        CircularProgressIndicator(modifier = ring, strokeWidth = 3.dp, trackColor = track)
                        Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun ImportProgressContent(fraction: Float?, width: Dp) {
    // La barre glisse d'un pour cent au suivant au lieu de sauter.
    val shown by androidx.compose.animation.core.animateFloatAsState(
        targetValue = fraction ?: 0f,
        animationSpec = tween(400),
        label = "import_progress"
    )
    // L'icône monte et redescend doucement : le travail continue même quand le
    // pourcentage marque une pause (fin de lecture des styles, grosses écritures).
    val bob = androidx.compose.animation.core.rememberInfiniteTransition(label = "import_bob")
    val lift by bob.animateFloat(
        initialValue = 0f,
        targetValue = -3f,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(
            tween(600),
            androidx.compose.animation.core.RepeatMode.Reverse
        ),
        label = "import_lift"
    )
    Column(
        modifier = Modifier
            .width(width)
            .padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 12.dp)
            .testTag("import_progress")
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(
                Icons.Rounded.UploadFile,
                contentDescription = null,
                modifier = Modifier.size(24.dp).graphicsLayer { translationY = lift.dp.toPx() }
            )
            Text(
                if (fraction != null) stringResource(R.string.import_progress, (fraction * 100).toInt())
                else stringResource(R.string.import_progress_unknown),
                style = MaterialTheme.typography.labelLarge.copy(fontSize = 15.sp)
            )
        }
        Spacer(Modifier.height(8.dp))
        if (fraction != null) {
            com.example.ui.component.WaveProgress(
                progress = shown,
                trackColor = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.15f)
            )
        } else {
            androidx.compose.material3.LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp))
            )
        }
    }
}

// --------------------------------------------------------------------- États vides

/** Ce que montre l'état vide d'une catégorie. */
private class EmptyContent(
    val icon: ImageVector,
    val bg: Color,
    val fg: Color,
    val shape: Shape,
    /** La forme pâle qui tourne derrière l'illustration, dans la version pleine. */
    val halo: Shape,
    val haloSize: Dp,
    val title: String,
    val body: String,
    val button: String,
    val buttonIcon: ImageVector
)

@Composable
private fun emptyContent(category: HistoryCategory): EmptyContent {
    val colors = MaterialTheme.colorScheme
    // Le badge carré de « Fusionnés » dépassait des creux d'un cookie : il prend un
    // soleil plus grand, dont les creux passent au-delà de ses coins.
    return when (category) {
        HistoryCategory.RECORDED -> EmptyContent(
            Icons.Rounded.Hiking, colors.primaryContainer, colors.onPrimaryContainer, CookieShape,
            SunShape, 232.dp,
            stringResource(R.string.empty_recorded_title),
            stringResource(R.string.empty_recorded_body),
            stringResource(R.string.empty_recorded_button), Icons.Rounded.RadioButtonChecked
        )
        HistoryCategory.IMPORTED -> EmptyContent(
            Icons.Rounded.UploadFile, colors.tertiaryContainer, colors.onTertiaryContainer, SunShape,
            CookieShape, 232.dp,
            stringResource(R.string.empty_imported_title),
            stringResource(R.string.empty_imported_body),
            stringResource(R.string.empty_imported_button), Icons.Rounded.UploadFile
        )
        HistoryCategory.MERGED -> EmptyContent(
            Icons.Rounded.Merge, colors.secondaryContainer, colors.onSecondaryContainer, RoundedCornerShape(44.dp),
            SunShape, 258.dp,
            stringResource(R.string.empty_merged_title),
            stringResource(R.string.empty_merged_body),
            stringResource(R.string.empty_merged_button), Icons.Rounded.Handyman
        )
    }
}

/**
 * État vide d'une catégorie : une illustration sur forme expressive, un titre, une
 * phrase, et l'action qui remplit la catégorie — elle ne se trouve pas toujours dans
 * l'historique (enregistrer, fusionner), rien ne le laisserait deviner.
 *
 * **La version pleine ne se montre que si elle tient**, halo compris : dans une fenêtre
 * moins haute (écran partagé, petit téléphone), elle débordait au-dessus des catégories
 * et sous le dock. La version compacte ([CompactEmptyState]) prend alors sa place.
 */
@Composable
private fun CategoryEmptyState(
    category: HistoryCategory,
    onAction: () -> Unit,
    modifier: Modifier = Modifier,
    /** Version compacte d'office : l'état vide défile alors avec l'en-tête. */
    compact: Boolean = false
) {
    val e = emptyContent(category)
    if (compact) {
        CompactEmptyState(e, category, onAction, modifier)
        return
    }
    BoxWithConstraints(contentAlignment = Alignment.Center, modifier = modifier.fillMaxSize()) {
        if (fullEmptyStateHeight(e, maxWidth) <= maxHeight) FullEmptyState(e, category, onAction)
        else CompactEmptyState(e, category, onAction)
    }
}

/**
 * Hauteur de la version pleine dans une largeur [width] : l'illustration et les marges,
 * le titre et la phrase mesurés à la taille de police du téléphone, et ce que le halo
 * dépasse au-dessus et au-dessous de l'illustration quand il respire (+7 %).
 */
@Composable
private fun fullEmptyStateHeight(e: EmptyContent, width: Dp): Dp {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val titleStyle = MaterialTheme.typography.headlineSmall.copy(fontFeatureSettings = null)
    val bodyStyle = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp)
    return with(density) {
        val textWidth = (width - 72.dp).roundToPx().coerceAtLeast(1)
        val bounds = Constraints(maxWidth = textWidth)
        val title = measurer.measure(e.title, titleStyle, constraints = bounds).size.height.toDp()
        val body = measurer.measure(e.body, bodyStyle, constraints = bounds).size.height.toDp()
        val halo = ((e.haloSize * 1.07f - 168.dp) / 2).coerceAtLeast(0.dp)
        168.dp + 24.dp + title + 10.dp + body + 22.dp + 52.dp + halo * 2
    }
}

@Composable
private fun FullEmptyState(e: EmptyContent, category: HistoryCategory, onAction: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 36.dp)
            .testTag("history_empty_${category.name.lowercase()}")
    ) {
        // Un halo pâle qui tourne derrière le badge, d'une autre forme que lui : un
        // écran vide qui reste vivant. Il ne compte pas dans la mise en page.
        Box(contentAlignment = Alignment.Center) {
            BackgroundMotif(
                shape = e.halo,
                color = e.bg.copy(alpha = 0.5f),
                size = e.haloSize,
                clockwise = false,
                turnMillis = 36_000,
                breathMillis = 8_200
            )
            ShapeBadge(
                icon = e.icon,
                containerColor = e.bg,
                contentColor = e.fg,
                shape = e.shape,
                size = 168.dp,
                iconSize = 72.dp
            )
        }
        Spacer(modifier = Modifier.height(24.dp))
        Text(
            text = e.title,
            style = MaterialTheme.typography.headlineSmall.copy(fontFeatureSettings = null),
            color = colors.onSurface,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = e.body,
            style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp),
            color = colors.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(22.dp))
        MpFilledButton(
            text = e.button,
            icon = e.buttonIcon,
            onClick = onAction,
            height = 52.dp,
            modifier = Modifier.testTag("empty_state_action_button")
        )
    }
}

/**
 * État vide d'une fenêtre basse : l'illustration réduite à 56 dp et sans halo, à côté du
 * titre, la phrase sur toute la largeur, puis le bouton. Rien ne déborde sur les
 * catégories, et dans une fenêtre de 410 dp le bouton tient encore au-dessus du dock.
 */
@Composable
private fun CompactEmptyState(
    e: EmptyContent,
    category: HistoryCategory,
    onAction: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = modifier
            .fillMaxWidth()
            .wrapContentWidth()
            .widthIn(max = 560.dp)
            .padding(horizontal = 24.dp)
            .testTag("history_empty_${category.name.lowercase()}")
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ShapeBadge(
                icon = e.icon,
                containerColor = e.bg,
                contentColor = e.fg,
                shape = e.shape,
                size = 56.dp,
                iconSize = 28.dp
            )
            Spacer(modifier = Modifier.width(14.dp))
            Text(
                text = e.title,
                style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp, lineHeight = 24.sp),
                color = colors.onSurface,
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = e.body,
            style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 20.sp),
            color = colors.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(8.dp))
        MpFilledButton(
            text = e.button,
            icon = e.buttonIcon,
            onClick = onAction,
            height = 48.dp,
            modifier = Modifier.testTag("empty_state_action_button")
        )
    }
}

// ------------------------------------------------------------------ Feuilles

/** Feuille d'actions d'un parcours : carte, couleur, reprise, suppression. */
@Composable
private fun TrackActionsSheet(
    track: Track,
    trackColor: Color,
    onDismiss: () -> Unit,
    onToggleMap: () -> Unit,
    onChangeColor: () -> Unit,
    onResume: () -> Unit,
    onDelete: (() -> Unit)?
) {
    MpSheet(onDismissRequest = onDismiss) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TrackTile(color = trackColor, size = 48.dp, corner = 16.dp, iconSize = 26.dp)
            Column {
                Text(
                    track.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    "${FormatUtils.formatDistanceShort(track.totalDistance)} · ${FormatUtils.formatDurationShort(track.duration)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(modifier = Modifier.height(18.dp))
        Column(
            verticalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier.clip(RoundedCornerShape(24.dp))
        ) {
            SheetRow(Icons.Rounded.Visibility, stringResource(R.string.sheet_show_on_map), onClick = onToggleMap, testTag = "action_toggle_map") {
                MpSwitch(checked = track.isSelectedForMap, onCheckedChange = { onToggleMap() })
            }
            SheetRow(Icons.Rounded.Palette, stringResource(R.string.sheet_change_color), onClick = onChangeColor, testTag = "action_change_color") {
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(trackColor)
                )
            }
            SheetRow(Icons.Rounded.Polyline, stringResource(R.string.sheet_resume_track), onClick = onResume, testTag = "resume_track_card_button_${track.id}")
            if (onDelete != null) {
                SheetRow(
                    Icons.Rounded.Delete, stringResource(R.string.common_delete), onClick = onDelete,
                    color = MaterialTheme.colorScheme.error,
                    testTag = "delete_track_button_${track.id}"
                )
            }
        }
    }
}

@Composable
private fun SheetRow(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    color: Color = MaterialTheme.colorScheme.onSurface,
    testTag: String? = null,
    trailing: (@Composable () -> Unit)? = null
) {
    val press = remember { MutableInteractionSource() }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier
            .pressScale(press, PressDepth.Row)
            .fillMaxWidth()
            .height(60.dp)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .pressClickable(press, onClick = onClick)
            .padding(horizontal = 16.dp)
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
    ) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(24.dp))
        Text(
            label,
            style = MaterialTheme.typography.titleSmall,
            color = color,
            modifier = Modifier.weight(1f)
        )
        trailing?.invoke()
    }
}

/**
 * Apparence d'un parcours : sa couleur et l'épaisseur de son trait, choisies
 * ensemble puisque l'aperçu les montre ensemble.
 *
 * Le choix n'est appliqué qu'à « Appliquer » : on essaie une couleur ou une épaisseur
 * sur l'aperçu sans redessiner le tracé à chaque pastille touchée.
 *
 * Un parcours dont le fichier portait une couleur peut la retrouver : « Garder la
 * couleur Google Earth » remet `displayColor` à null, ce qui est exactement « couleur
 * d'origine » (voir TrackStylePreferences.resolveTrackColor). La proposer sur un GPX,
 * ou sur un enregistrement, serait une option qui ne fait rien : elle n'apparaît pas.
 */
@Composable
private fun TrackColorSheet(
    track: Track,
    onDismiss: () -> Unit,
    onApply: (color: Int?, widthDp: Float) -> Unit
) {
    val context = LocalContext.current
    var pendingWidth by remember {
        mutableFloatStateOf(TrackStylePreferences.resolveThicknessDp(context, track.displayWidthDp))
    }
    val hasFileColor = track.sourceColor != null
    var keepFileColor by remember { mutableStateOf(hasFileColor && track.displayColor == null) }
    var pending by remember { mutableIntStateOf(trackDisplayColor(track)) }
    val previewColor = if (keepFileColor) track.sourceColor ?: pending else pending

    MpSheet(onDismissRequest = onDismiss) {
        SheetHeader(stringResource(R.string.style_title), track.name)
        Spacer(modifier = Modifier.height(14.dp))
        TrackColorPreview(color = Color(previewColor), widthDp = pendingWidth)

        if (hasFileColor) {
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .clickable { keepFileColor = !keepFileColor }
                    .padding(horizontal = 16.dp, vertical = 14.dp)
                    .testTag("color_swatch_from_file")
            ) {
                Icon(Icons.Rounded.Public, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.style_keep_file_color), style = MaterialTheme.typography.titleSmall)
                    Text(
                        stringResource(R.string.style_file_color_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                MpSwitch(checked = keepFileColor, onCheckedChange = { keepFileColor = it })
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
        // Les pastilles s'estompent tant que la couleur du fichier est gardée : deux
        // choix cochés à la fois se liraient comme un bug.
        val dim = if (keepFileColor) 0.38f else 1f
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer { alpha = dim }
                .testTag("category_color_picker")
        ) {
            TrackStylePreferences.COLOR_PALETTE.chunked(5).forEach { row ->
                Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    row.forEach { color ->
                        ColorSwatch(
                            color = Color(color),
                            selected = !keepFileColor && color == pending,
                            enabled = !keepFileColor,
                            onClick = { pending = color },
                            modifier = Modifier.testTag("color_swatch_$color")
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(18.dp))
        TrackThicknessControl(value = pendingWidth, onValueChange = { pendingWidth = it })

        Spacer(modifier = Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End), modifier = Modifier.fillMaxWidth()) {
            MpTextButton(stringResource(R.string.common_cancel), onDismiss)
            MpFilledButton(
                text = stringResource(R.string.common_apply),
                onClick = { onApply(if (keepFileColor) null else pending, pendingWidth) },
                modifier = Modifier.testTag("color_apply_button")
            )
        }
    }
}

/** Pastille de couleur : ronde au repos, carré arrondi cochée quand elle est choisie. */
@Composable
private fun ColorSwatch(
    color: Color,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val radius by animateDpAsState(if (selected) 16.dp else 26.dp, spring(0.6f, 800f), label = "swatch_radius")
    val scale by animateFloatAsState(if (selected) 1f else 0.86f, spring(0.6f, 800f), label = "swatch_scale")
    val press = remember { MutableInteractionSource() }
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .pressScale(press, PressDepth.Icon)
            .size(52.dp)
            .scale(scale)
            .clip(RoundedCornerShape(radius))
            .background(color)
            .pressClickable(press, enabled = enabled, onClick = onClick)
    ) {
        if (selected) {
            Icon(Icons.Rounded.Check, contentDescription = stringResource(R.string.style_color_chosen), tint = Color.White, modifier = Modifier.size(24.dp))
        }
    }
}

/**
 * Aperçu de l'apparence choisie : un tracé ondulé sur un fond de carte neutre, à
 * l'épaisseur réelle — dp convertis par la densité de l'écran, exactement comme
 * `TrackStylePreferences.getStrokeWidth` le fait pour la carte.
 */
@Composable
private fun TrackColorPreview(color: Color, widthDp: Float) {
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
    ) {
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(w * 0.03f, h * 0.68f)
            cubicTo(w * 0.22f, h * 0.30f, w * 0.38f, h * 0.95f, w * 0.55f, h * 0.55f)
            cubicTo(w * 0.70f, h * 0.20f, w * 0.85f, h * 0.30f, w * 0.97f, h * 0.36f)
        }
        drawPath(path, color, style = Stroke(width = widthDp.dp.toPx(), cap = StrokeCap.Round))
    }
}

// ----------------------------------------------------------------- Dialogues

@Composable
fun DeleteTrackDialog(trackName: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    MpDialog(
        onDismissRequest = onDismiss,
        icon = {
            ShapeBadge(
                icon = Icons.Rounded.DeleteForever,
                containerColor = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                shape = RoundedCornerShape(22.dp)
            )
        },
        title = stringResource(R.string.delete_dialog_title),
        body = stringResource(R.string.delete_dialog_body, trackName),
        dismissLabel = stringResource(R.string.common_cancel),
        confirmLabel = stringResource(R.string.common_delete),
        onConfirm = onConfirm,
        confirmContainerColor = MaterialTheme.colorScheme.error,
        confirmContentColor = MaterialTheme.colorScheme.onError,
        confirmTestTag = "dialog_delete_confirm_button"
    )
}

/** Reprise refusée : on ne peut enregistrer qu'une trace à la fois. */
@Composable
fun ResumeRefusedDialog(trackName: String, onDismiss: () -> Unit, onOpenRecording: () -> Unit) {
    MpDialog(
        onDismissRequest = onDismiss,
        icon = {
            ShapeBadge(
                icon = Icons.Rounded.RadioButtonChecked,
                containerColor = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                shape = CircleShape
            )
        },
        title = stringResource(R.string.resume_refused_title),
        body = stringResource(R.string.resume_refused_body, trackName),
        dismissLabel = stringResource(R.string.common_ok),
        confirmLabel = stringResource(R.string.resume_refused_confirm),
        onConfirm = onOpenRecording
    )
}

/**
 * La corbeille : les parcours supprimés, chacun avec ce qu'il lui reste de jours avant
 * l'effacement définitif et un bouton pour le restaurer. Le temps la vide (voir
 * `Track.deletedAt`) ; « Vider la corbeille », ajouté ensuite à la demande de l'auteur,
 * passe par un avertissement qu'on ne peut valider qu'au bout de trois secondes : ce
 * qui part de là ne revient plus, et la corbeille est née d'une suppression regrettée.
 */
@Composable
private fun TrashSheet(
    tracks: List<Track>,
    /** Avancement du vidage en cours, en pour cent ; null hors vidage. */
    progress: Int?,
    onRestore: (Track) -> Unit,
    onEmpty: () -> Unit,
    onDismiss: () -> Unit
) {
    var confirmEmpty by remember { mutableStateOf(false) }
    // Plus rien à montrer après la dernière restauration : la feuille se range.
    LaunchedEffect(tracks.isEmpty()) { if (tracks.isEmpty()) onDismiss() }
    MpSheet(onDismissRequest = onDismiss) {
        SheetHeader(stringResource(R.string.trash_title), stringResource(R.string.trash_subtitle))
        Spacer(modifier = Modifier.height(14.dp))
        val now = remember { System.currentTimeMillis() }
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .heightIn(max = 480.dp)
                .testTag("trash_list")
        ) {
            items(tracks, key = { it.id }) { track ->
                // deletedAt = 0 : en cours d'effacement (TrackDao.markForErase).
                val erasing = track.deletedAt == 0L
                val deletedAt = track.deletedAt ?: now
                val daysLeft = ((deletedAt + Track.TRASH_RETENTION_MS - now) / (24L * 60 * 60 * 1000))
                    .toInt().coerceAtLeast(0) + 1
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(track.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            if (erasing) stringResource(R.string.trash_item_erasing)
                            else pluralStringResource(
                                R.plurals.trash_item_subtitle, daysLeft,
                                FormatUtils.formatDistanceShort(track.totalDistance), daysLeft
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (!erasing && progress == null) TextButton(
                        onClick = { onRestore(track) },
                        modifier = Modifier.testTag("trash_restore_${track.id}")
                    ) {
                        Icon(Icons.Rounded.RestoreFromTrash, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.trash_restore), style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
        if (progress != null) {
            // Le vidage en cours, au pour cent près : les parcours ne disparaissent qu'une
            // fois vraiment effacés.
            Text(
                stringResource(R.string.trash_emptying, progress),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.testTag("trash_emptying")
            )
            Spacer(modifier = Modifier.height(8.dp))
            androidx.compose.material3.LinearProgressIndicator(
                progress = { progress / 100f },
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
            )
            Spacer(modifier = Modifier.height(12.dp))
        } else TextButton(
            onClick = { confirmEmpty = true },
            colors = androidx.compose.material3.ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("trash_empty")
        ) {
            Icon(Icons.Rounded.DeleteForever, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(stringResource(R.string.trash_empty), style = MaterialTheme.typography.labelLarge)
        }
    }

    if (confirmEmpty) {
        // Trois secondes avant de pouvoir confirmer : le temps de lire.
        var secondsLeft by remember { mutableIntStateOf(EMPTY_TRASH_DELAY_SECONDS) }
        LaunchedEffect(Unit) {
            while (secondsLeft > 0) {
                kotlinx.coroutines.delay(1_000)
                secondsLeft--
            }
        }
        MpDialog(
            onDismissRequest = { confirmEmpty = false },
            icon = {
                ShapeBadge(
                    icon = Icons.Rounded.DeleteForever,
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    shape = RoundedCornerShape(22.dp)
                )
            },
            title = stringResource(R.string.trash_empty_title),
            body = pluralStringResource(R.plurals.trash_empty_body, tracks.size, tracks.size),
            dismissLabel = stringResource(R.string.common_cancel),
            confirmLabel = if (secondsLeft > 0) stringResource(R.string.trash_empty_confirm_wait, secondsLeft)
            else stringResource(R.string.trash_empty_confirm),
            confirmEnabled = secondsLeft == 0,
            confirmContainerColor = MaterialTheme.colorScheme.error,
            confirmContentColor = MaterialTheme.colorScheme.onError,
            confirmTestTag = "trash_empty_confirm",
            onConfirm = {
                confirmEmpty = false
                onEmpty()
            }
        )
    }
}

private const val EMPTY_TRASH_DELAY_SECONDS = 3
