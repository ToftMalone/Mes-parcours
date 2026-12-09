package com.example.ui.screen

import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material.icons.rounded.Route
import com.example.R
import androidx.compose.ui.res.stringResource
import androidx.activity.compose.BackHandler
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import com.example.ui.component.LocalContainerTrack
import com.example.ui.component.LocalDetailVisibilityScope
import com.example.ui.component.LocalHistoryEntrance
import com.example.ui.component.LocalSharedTransitionScope
import com.example.ui.component.predictiveBackScale
import com.example.ui.component.rememberPredictiveTransition
import com.example.ui.component.trackContainer
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.ui.component.aboveDock
import com.example.ui.component.DockReservedHeight
import com.example.ui.component.FloatingDock
import com.example.ui.component.FloatingDockHost
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ShareLocation
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import com.example.ui.component.AppMessageHost
import com.example.ui.component.AppMessenger
import com.example.ui.component.LocalAppMessenger
import com.example.ui.component.MpDialog
import com.example.ui.component.ShapeBadge
import com.example.ui.viewmodel.TrackViewModel
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.example.BuildConfig
import com.example.data.model.GpsStatus
import com.example.data.model.TrackPoint
import com.example.util.EnvironmentUtils

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun MainScreen(
    viewModel: TrackViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isTracking by viewModel.isTracking.collectAsState()

    // Écran de bienvenue : une seule fois, au tout premier lancement — voir
    // OnboardingPreferences. Tant qu'il n'est pas passé, rien de ce qui suit (suivi
    // GPS, recherche de mise à jour) ne doit démarrer : c'est le rôle du retour
    // anticipé plus bas.
    var onboardingCompleted by remember {
        mutableStateOf(com.example.util.OnboardingPreferences.isCompleted(context))
    }

    // Distingue « déjà passé avant ce lancement » de « vient de se terminer à
    // l'instant » : sans cette photo prise une fois pour toutes, la redemande
    // automatique ci-dessous se redéclencherait juste après la propre demande de
    // l'écran de bienvenue, dès que l'utilisateur y refuserait la permission.
    val onboardingWasAlreadyCompletedAtStart = remember { onboardingCompleted }

    // Mise à jour détectée par UpdatePrompt : conservée ici pour afficher un badge
    // persistant dans les réglages une fois le bandeau ignoré, et pour pouvoir le
    // rouvrir depuis là sans redémarrer l'application.
    var availableUpdate by remember { mutableStateOf<com.example.util.update.AvailableUpdate?>(null) }
    var updateReopenTrigger by remember { mutableStateOf(0) }

    var hasLocationPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        )
    }

    var hasBackgroundPermission by remember {
        mutableStateOf(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED
            } else {
                true
            }
        )
    }

    var showBackgroundRationaleDialog by remember { mutableStateOf(false) }

    val backgroundPermissionLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        hasBackgroundPermission = isGranted
    }

    val launcher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val grantedForeground = permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
                permissions[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        hasLocationPermission = grantedForeground

        if (grantedForeground && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val bgGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED
            hasBackgroundPermission = bgGranted
            if (!bgGranted) {
                showBackgroundRationaleDialog = true
            }
        }

        // C'est cette réponse — accordée ou non — qui referme l'écran de bienvenue :
        // le choix de l'utilisateur est fait, il peut voir l'application. Il pourra
        // toujours accorder la permission plus tard depuis l'onglet Carte.
        if (!onboardingCompleted) {
            com.example.util.OnboardingPreferences.setCompleted(context)
            onboardingCompleted = true
        }
    }

    // Redemande automatiquement au lancement tant que la permission manque, comme
    // avant l'ajout de l'accueil — mais seulement pour un utilisateur qui l'avait
    // déjà passé lors d'un lancement précédent. Pour un premier lancement, c'est
    // WelcomeScreen qui déclenche la demande, sur un appui explicite et expliqué :
    // redemander ici aussitôt l'accueil refermé redemanderait une seconde fois,
    // sans explication, la permission que l'utilisateur vient tout juste de refuser.
    LaunchedEffect(Unit) {
        if (!onboardingWasAlreadyCompletedAtStart) return@LaunchedEffect

        val permissionsToRequest = mutableListOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissionsToRequest.add(Manifest.permission.POST_NOTIFICATIONS)
        }

        if (!hasLocationPermission) {
            launcher.launch(permissionsToRequest.toTypedArray())
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && !hasBackgroundPermission) {
            showBackgroundRationaleDialog = true
        }
    }

    if (!onboardingCompleted) {
        WelcomeScreen(
            onRequestPermissions = {
                val permissionsToRequest = mutableListOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    permissionsToRequest.add(Manifest.permission.POST_NOTIFICATIONS)
                }
                launcher.launch(permissionsToRequest.toTypedArray())
            },
            modifier = modifier
        )
        return
    }

    // Chaîne d'altitude utilisée hors enregistrement — pendant un enregistrement,
    // c'est TrackingService qui s'en charge.
    val altitudeResolver = remember(context) { com.example.util.AltitudeResolver(context) }
    val altitudeSmoother = remember { com.example.util.AltitudeSmoother() }

    // Sérialisé sur un seul thread : le lisseur porte un état interne que deux relevés
    // traités en parallèle corrompraient. Même raison que pointExecutor dans
    // TrackingService.
    val altitudeExecutor = remember { java.util.concurrent.Executors.newSingleThreadExecutor() }
    val altitudeScope = remember(altitudeExecutor) {
        kotlinx.coroutines.CoroutineScope(
            altitudeExecutor.asCoroutineDispatcher() + kotlinx.coroutines.SupervisorJob()
        )
    }
    DisposableEffect(altitudeExecutor) {
        onDispose {
            altitudeScope.cancel()
            altitudeExecutor.shutdown()
        }
    }

    val lifecycleOwner = androidx.compose.ui.platform.LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner, hasLocationPermission, isTracking) {
        val fusedLocationClient = LocationServices.getFusedLocationProviderClient(context)
        var callback: LocationCallback? = null
        var isLocationUpdatesActive = false
        var isStoppedOrDisposed = false
 
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_START) {
                isStoppedOrDisposed = false
                if (hasLocationPermission && !isTracking && callback == null) {
                    val isFineLocation = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                    val isCoarseLocation = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
                    if (!isFineLocation && !isCoarseLocation) {
                        return@LifecycleEventObserver
                    }

                    val lm = context.getSystemService(android.content.Context.LOCATION_SERVICE) as android.location.LocationManager
                    val isGpsEnabled = try { lm.isProviderEnabled(android.location.LocationManager.GPS_PROVIDER) } catch (e: Exception) { false }
                    val isNetworkEnabled = try { lm.isProviderEnabled(android.location.LocationManager.NETWORK_PROVIDER) } catch (e: Exception) { false }
                    val hasNoProvider = !isGpsEnabled && !isNetworkEnabled

                    // La simulation fabrique un point bleu qui tourne dans Paris. C'est
                    // un outil de développement, et elle doit être gardée par
                    // BuildConfig.DEBUG comme celle de TrackingService (invariant 8) :
                    // la détection d'émulateur est heuristique — elle teste par exemple
                    // si Build.PRODUCT contient « sdk » — et se déclenche donc parfois
                    // sur un vrai appareil. En version publiée, l'utilisateur y verrait
                    // sa position remplacée par une position inventée.
                    if (BuildConfig.DEBUG && (EnvironmentUtils.isEmulatorOrCloud(context) || hasNoProvider)) {
                        viewModel.updateGpsStatus(GpsStatus.SIMULATION)
                        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Default).launch {
                            var simLat = 48.8566
                            var simLng = 2.3522
                            var simAlt = 100.0
                            var angle = 0.0
                            while (!isStoppedOrDisposed) {
                                angle += 0.05
                                val speedKmh = 12.0 + (Math.random() * 3.0)
                                val speedMps = speedKmh / 3.6
                                simLat += 0.00012 * Math.cos(angle)
                                simLng += 0.00018 * Math.sin(angle)
                                simAlt += (Math.random() - 0.5) * 1.5

                                val locPoint = TrackPoint(
                                    trackId = -1,
                                    latitude = simLat,
                                    longitude = simLng,
                                    altitude = simAlt,
                                    speed = speedMps.toFloat(),
                                    timestamp = System.currentTimeMillis()
                                )
                                viewModel.updateUserLocation(locPoint)
                                kotlinx.coroutines.delay(2000L)
                            }
                        }
                        return@LifecycleEventObserver
                    }

                    // Aucun fournisseur actif : on le signale, plutôt que d'afficher
                    // une position que l'appareil n'a pas.
                    if (hasNoProvider) {
                        viewModel.updateGpsStatus(GpsStatus.DISABLED)
                        return@LifecycleEventObserver
                    }

                    val interval = 1000L
                    val minInterval = 500L
 
                    val priority = if (isFineLocation) Priority.PRIORITY_HIGH_ACCURACY else Priority.PRIORITY_BALANCED_POWER_ACCURACY
 
                    val locationRequest = LocationRequest.Builder(priority, interval)
                        .setMinUpdateIntervalMillis(minInterval)
                        .build()
 
                    val cb = object : LocationCallback() {
                        override fun onLocationResult(locationResult: LocationResult) {
                            val location = locationResult.lastLocation
                            if (location != null) {
                                viewModel.updateGpsStatus(GpsStatus.FOUND)
                                viewModel.updateGpsAccuracy(location.accuracy)
                                val locPoint = TrackPoint(
                                    trackId = -1,
                                    latitude = location.latitude,
                                    longitude = location.longitude,
                                    altitude = location.altitude,
                                    speed = location.speed,
                                    timestamp = location.time
                                )
                                viewModel.updateUserLocation(locPoint)

                                // Ce rappel arrive sur le thread principal, et la
                                // conversion vers le niveau de la mer lit les données
                                // de géoïde : elle doit se faire en arrière-plan.
                                altitudeScope.launch {
                                    val fix = altitudeResolver.resolve(location)
                                    if (fix != null) {
                                        val smoothed = altitudeSmoother.add(fix.metersAboveSeaLevel)
                                        viewModel.updateAltitude(fix.copy(metersAboveSeaLevel = smoothed))
                                    }
                                }
                            } else {
                                viewModel.updateGpsStatus(GpsStatus.SEARCHING)
                            }
                        }
                    }
                    callback = cb
 
                    try {
                        fusedLocationClient.requestLocationUpdates(locationRequest, cb, android.os.Looper.getMainLooper())
                            .addOnSuccessListener {
                                if (!isStoppedOrDisposed) {
                                    isLocationUpdatesActive = true
                                } else {
                                    try {
                                        fusedLocationClient.removeLocationUpdates(cb)
                                    } catch (ex: Exception) {
                                        com.example.util.DebugLog.e("Écran", "exception rattrapée (MainScreen.kt:318)", ex)
                                    }
                                }
                            }
                    } catch (e: Exception) {
                        isLocationUpdatesActive = false
                        com.example.util.DebugLog.e("Écran", "exception rattrapée (MainScreen.kt:324)", e)
                    }
                }
            } else if (event == androidx.lifecycle.Lifecycle.Event.ON_STOP) {
                isStoppedOrDisposed = true
                callback?.let {
                    if (isLocationUpdatesActive) {
                        try {
                            fusedLocationClient.removeLocationUpdates(it)
                        } catch (e: Exception) {
                            com.example.util.DebugLog.e("Écran", "exception rattrapée (MainScreen.kt:334)", e)
                        }
                        isLocationUpdatesActive = false
                    }
                    callback = null
                }
            }
        }
 
        lifecycleOwner.lifecycle.addObserver(observer)
 
        onDispose {
            isStoppedOrDisposed = true
            lifecycleOwner.lifecycle.removeObserver(observer)
            callback?.let {
                if (isLocationUpdatesActive) {
                    try {
                        fusedLocationClient.removeLocationUpdates(it)
                    } catch (e: Exception) {
                        com.example.util.DebugLog.e("Écran", "exception rattrapée (MainScreen.kt:353)", e)
                    }
                    isLocationUpdatesActive = false
                }
            }
        }
    }

    // Gardés si Android recrée l'activité (le téléphone change de thème, l'appli revient
    // après avoir été arrêtée) : sans cela, elle repartait sur la carte, fiche refermée.
    // Plier ou déplier un pliant ne la recrée plus du tout (configChanges du manifeste).
    var currentTab by rememberSaveable { mutableStateOf("carte") }
    // Un onglet gardé sous un nom que plus rien ne reconnaît (« enregistrer », avant que
    // l'onglet ne devienne « Carte ») laisserait l'écran vide : retour à la carte.
    if (currentTab !in TAB_ORDER) currentTab = "carte"
    var viewingDetailedTrackId by rememberSaveable { mutableStateOf<Long?>(null) }
    // Parcours ouvert depuis sa carte de l'historique (voir `trackContainer`).
    var containerFor by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(currentTab) { com.example.util.DebugLog.i("Écran", "Onglet affiché : $currentTab") }
    LaunchedEffect(viewingDetailedTrackId) {
        com.example.util.DebugLog.i("Écran", viewingDetailedTrackId?.let { "Fiche détail ouverte : #$it" } ?: "Aucune fiche détail ouverte")
    }

    // Tablette tenue à l'horizontale (ou tout écran aussi large et assez haut) : la liste
    // de l'historique et la fiche d'un parcours côte à côte, à la demande de l'auteur. La
    // fiche ne recouvre plus la liste, elle s'ouvre à droite (HistoryDetailPane).
    val configuration = LocalConfiguration.current
    val paneDetail = currentTab == "historique" &&
        configuration.screenWidthDp >= TWO_PANE_MIN_WIDTH_DP &&
        configuration.screenHeightDp >= TWO_PANE_MIN_HEIGHT_DP

    // Le retour système ramène à l'onglet Carte depuis les autres onglets
    if (viewingDetailedTrackId == null && currentTab != "carte") {
        BackHandler {
            currentTab = "carte"
        }
    }
    // … et referme d'abord la fiche ouverte à côté de la liste.
    BackHandler(enabled = paneDetail && viewingDetailedTrackId != null) {
        viewModel.selectTrack(null)
        viewingDetailedTrackId = null
    }

    // La vue de détail recouvre les onglets, mais sans faire sortir MainScreen de la
    // composition : un `return` anticipé emportait avec lui UpdatePrompt, qui perdait
    // alors l'état de la mise à jour déjà détectée. Chaque aller-retour vers un
    // parcours relançait donc une requête réseau et rouvrait le bandeau que
    // l'utilisateur venait d'écarter.
    // La fiche qui recouvre les onglets : aucune quand elle s'ouvre à côté de la liste.
    val detailId = if (paneDetail) null else viewingDetailedTrackId
    // Seulement pour placer les messages au-dessus du bouton d'action d'un outil ouvert.
    // Jamais pour la mise en page de l'outil : appliquée d'ici, la marge du dock changeait
    // un tour après l'outil, donc en pleine animation (voir ToolsTab).
    var toolOpen by remember { mutableStateOf(false) }

    // Chaque onglet retrouve son état quand on y revient : la catégorie et le défilement
    // de l'historique surtout. Sans cela, ouvrir un parcours importé puis revenir ramenait
    // sur « Enregistrés », en haut de la liste : la fiche recouvre les onglets en les
    // retirant de la composition, et `rememberSaveable` ne garde rien de ce qui en sort.
    val tabStates = rememberSaveableStateHolder()

    // Fond opaque **obligatoire** sous la transition : sans lui, on voit à travers.
    //
    // Le thème hérite de `Theme.DeviceDefault`, dont le fond de fenêtre est sombre.
    // Pendant un fondu, les deux écrans sont à demi transparents en même temps, et ce
    // fond apparaissait entre les deux — d'où le voile noir signalé à l'ouverture d'un
    // parcours comme au retour.
    // Messages brefs en bas d'écran (import réussi, export, erreurs…), partagés par
    // tous les écrans : voir AppMessageHost.
    val messenger = remember { AppMessenger() }

    CompositionLocalProvider(LocalAppMessenger provides messenger) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Glissement entre les onglets et la vue de détail, plutôt qu'une bascule
        // sèche. Le sens du glissement suit la navigation — la vue de détail entre par
        // la droite comme un écran qu'on empile, en sort par la droite comme on le
        // dépile — pour rester lisible en un coup d'œil plutôt que décoratif.
        //
        // **Aucun fondu sur ces deux branches, et c'est voulu.** Deux écrans opaques
        // qui glissent l'un sur l'autre ne laissent jamais rien paraître entre eux :
        // le calcul le montre, l'écran sortant recule d'un cinquième de largeur quand
        // l'entrant en parcourt une entière, si bien qu'ils se recouvrent d'un bout à
        // l'autre du mouvement. Ajouter un fondu par-dessus ne rendait pas la
        // transition plus douce : il la rendait transparente, donc translucide sur le
        // fond de la fenêtre.
        //
        // Le retour suit le doigt (retour prédictif) : la fiche n'a plus son propre
        // `BackHandler`, le geste est géré ici, où vit la transition.
        //
        // Ouverte depuis sa carte de l'historique, la fiche naît de la carte, qui
        // s'agrandit jusqu'à elle, et s'y referme au retour (`trackContainer`) : ni
        // glissement ni fondu des écrans dans ce cas, la carte porte tout le mouvement.
        val detailBack = rememberPredictiveTransition(
            target = detailId,
            backEnabled = detailId != null,
            backTo = null,
            onBack = {
                viewModel.selectTrack(null)
                viewingDetailedTrackId = null
            },
            label = "detail_transition",
            // Fiche ouverte depuis sa carte, historique dessous : elle rétrécit sous le
            // doigt, puis rentre dans sa carte ; sinon la transition suit le doigt.
            seekWithGesture = {
                val id = containerFor
                !(id != null && id == viewingDetailedTrackId && currentTab == "historique" &&
                    viewModel.allTracks.value.any { it.id == id })
            }
        )
        val detailTransition = detailBack.transition
        val shownTracks by viewModel.allTracks.collectAsState()
        // Le parcours ouvert depuis sa carte, tant que la transformation tient : pendant
        // l'ouverture, la fiche, et le retour jusqu'au bout — seulement si l'historique
        // est l'onglet dessous et que le parcours y est encore (supprimé depuis la fiche,
        // il n'a plus de carte où se refermer).
        val containerTrack = containerFor?.takeIf { id ->
            (detailId == id || detailTransition.currentState == id) &&
                currentTab == "historique" && shownTracks.any { it.id == id }
        }
        LaunchedEffect(detailId, detailTransition.currentState) {
            if (detailId == null && detailTransition.currentState == null) containerFor = null
        }
        SharedTransitionLayout(modifier = Modifier.fillMaxSize()) {
        CompositionLocalProvider(
            LocalSharedTransitionScope provides this,
            LocalContainerTrack provides containerTrack
        ) {
        detailTransition.AnimatedContent(
            transitionSpec = {
                if (containerTrack != null && (targetState == containerTrack || initialState == containerTrack)) {
                    EnterTransition.None togetherWith ExitTransition.KeepUntilTransitionsFinished
                } else if (targetState != null && initialState == null) {
                    slideInHorizontally(tween(220)) { it } togetherWith
                        slideOutHorizontally(tween(220)) { -it / 5 }
                } else if (targetState == null && initialState != null) {
                    // La fiche qu'on referme passe au-dessus des onglets qu'elle découvre :
                    // c'est elle qui s'en va, et le geste de retour la fait suivre au doigt.
                    (slideInHorizontally(tween(220)) { -it / 5 } togetherWith
                        slideOutHorizontally(tween(220)) { it }).apply { targetContentZIndex = -1f }
                } else {
                    // Passage direct d'un parcours à un autre : sans glissement, il
                    // faut bien un fondu. Le fond opaque posé ci-dessus lui sert de
                    // toile, il ne peut donc pas laisser voir la fenêtre.
                    fadeIn(tween(150)) togetherWith fadeOut(tween(150))
                }
            },
            modifier = Modifier.fillMaxSize()
        ) { id ->
        CompositionLocalProvider(
            LocalDetailVisibilityScope provides this,
            // Au retour d'une fiche, la liste se retrouve telle quelle, sans cascade.
            LocalHistoryEntrance provides !(id == null && detailTransition.currentState != null)
        ) {
            if (id != null) {
                DetailView(
                    trackId = id,
                    viewModel = viewModel,
                    onBackClick = { viewingDetailedTrackId = null },
                    onResumeTrack = {
                        viewingDetailedTrackId = null
                        currentTab = "carte"
                    },
                    // Le dock reste affiché par-dessus la fiche : elle s'arrête au-dessus de lui.
                    modifier = modifier
                        .trackContainer(id, isCard = false)
                        .predictiveBackScale { detailBack.gesture }
                        .aboveDock()
                )
            } else tabStates.SaveableStateProvider("onglets") {
                Scaffold(
                modifier = modifier.fillMaxSize().testTag("main_screen")
            ) { scaffoldPadding ->
                // Le dock flotte au-dessus du contenu, qui défile dessous : chaque écran
                // garde en bas de quoi faire remonter ses dernières lignes au-dessus de lui.
                val innerPadding = PaddingValues(
                    top = scaffoldPadding.calculateTopPadding(),
                    bottom = scaffoldPadding.calculateBottomPadding() + DockReservedHeight
                )
                Box(
                    modifier = Modifier.fillMaxSize()
                ) {
                    // Changement d'onglet en « fondu enchaîné » (Material) : l'onglet quitté
                    // s'efface vite, le nouveau arrive en glissant un peu du côté de son
                    // bouton dans le dock. Il se faisait d'un coup. Pas de grand
                    // glissement ici : contrairement à la fiche, rien ne s'empile.
                    // Le fondu porte sur l'onglet entier, à la taille de l'écran : les
                    // ombres de ses cartes ne sont pas tranchées (voir « L'ombre tranchée »).
                    AnimatedContent(
                        targetState = currentTab,
                        transitionSpec = {
                            val direction = if (TAB_ORDER.indexOf(targetState) >= TAB_ORDER.indexOf(initialState)) 1 else -1
                            (fadeIn(tween(210, delayMillis = 70)) +
                                slideInHorizontally(tween(280)) { direction * it / 14 }) togetherWith
                                fadeOut(tween(90))
                        },
                        label = "tab_transition",
                        modifier = Modifier.fillMaxSize()
                    ) { tab ->
                    tabStates.SaveableStateProvider(tab) {
                    when (tab) {
                        "carte" -> {
                            MapTab(
                                viewModel = viewModel,
                                hasLocationPermission = hasLocationPermission,
                                onRequestPermission = {
                                    val permissionsToRequest = mutableListOf(
                                        Manifest.permission.ACCESS_FINE_LOCATION,
                                        Manifest.permission.ACCESS_COARSE_LOCATION
                                    )
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        permissionsToRequest.add(Manifest.permission.POST_NOTIFICATIONS)
                                    }
                                    if (!hasLocationPermission) {
                                        launcher.launch(permissionsToRequest.toTypedArray())
                                    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && !hasBackgroundPermission) {
                                        showBackgroundRationaleDialog = true
                                    }
                                },
                                modifier = Modifier.fillMaxSize(),
                                onNavigateToDetails = { id ->
                                    viewingDetailedTrackId = id
                                }
                            )
                        }
                        // Toujours dans une rangée, la liste en premier : passer d'un volet à
                        // deux (tablette qu'on tourne) ne la déplace pas dans la composition,
                        // et elle garde sa catégorie et son défilement.
                        "historique" -> Row(Modifier.fillMaxSize()) {
                            HistoryTab(
                                viewModel = viewModel,
                                modifier = if (paneDetail) Modifier.width(HISTORY_PANE_WIDTH).fillMaxHeight()
                                    else Modifier.weight(1f).fillMaxHeight(),
                                // La liste défile sous la barre flottante : l'écran
                                // gère lui-même ses marges plutôt que de s'arrêter net
                                // au-dessus d'elle.
                                contentPadding = innerPadding,
                                onOpenRecording = { currentTab = "carte" },
                                onOpenTools = { currentTab = "outils" },
                                onNavigateToDetails = { id ->
                                    viewingDetailedTrackId = id
                                },
                                onOpenFromCard = { id ->
                                    // À côté de la liste, la carte ne s'agrandit pas en fiche.
                                    if (!paneDetail) containerFor = id
                                    viewingDetailedTrackId = id
                                },
                                onResumeTrack = {
                                    viewingDetailedTrackId = null
                                    currentTab = "carte"
                                }
                            )
                            if (paneDetail) {
                                HistoryDetailPane(
                                    trackId = viewingDetailedTrackId,
                                    viewModel = viewModel,
                                    onClose = { viewingDetailedTrackId = null },
                                    onResumeTrack = {
                                        viewingDetailedTrackId = null
                                        currentTab = "carte"
                                    },
                                    modifier = Modifier.weight(1f).fillMaxHeight()
                                )
                            }
                        }
                        "outils" -> {
                            ToolsTab(
                                viewModel = viewModel,
                                onNavigateToDetails = { id ->
                                    viewingDetailedTrackId = id
                                },
                                // Un outil ouvert s'arrête lui-même au-dessus du dock.
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = innerPadding,
                                onInToolChanged = { toolOpen = it },
                                onOpenHistory = { currentTab = "historique" }
                            )
                        }
                        "parametres" -> {
                            SettingsTab(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = innerPadding,
                                availableUpdate = availableUpdate,
                                onShowUpdate = { updateReopenTrigger++ }
                            )
                        }
                    }
                    }
                    }
                }
            }
            }
        }
        }
        }
        }

        // Recherche d'une nouvelle version au démarrage. Ne montre rien tant qu'il
        // n'y en a pas, et reste inerte tant qu'UpdateConfig n'est pas renseigné.
        //
        // Composé en permanence, y compris pendant l'affichage d'un parcours en
        // détail : c'est ce qui lui permet de garder la mise à jour déjà trouvée.
        // Seul son affichage est suspendu, pour ne pas recouvrir la vue de détail.
        // Le dock ne disparaît jamais, à la demande de l'auteur : ni dans un outil, ni
        // dans une page de réglages, ni sur la fiche d'un parcours. Posé hors de la
        // transition, il ne glisse pas avec les écrans. Un onglet touché depuis la fiche
        // la referme.
        FloatingDockHost(visible = true, modifier = Modifier.align(Alignment.BottomCenter)) { m ->
            FloatingDock(
                currentTab = currentTab,
                onTabSelected = {
                    // Refermer la fiche comme son bouton retour : la sélection vidée, ses
                    // points cessent d'être relus à chaque déplacement de la carte.
                    if (viewingDetailedTrackId != null) viewModel.selectTrack(null)
                    viewingDetailedTrackId = null
                    currentTab = it
                },
                showUpdateBadge = availableUpdate != null,
                isRecording = isTracking,
                modifier = m
            )
        }

        UpdatePrompt(
            reopenTrigger = updateReopenTrigger,
            isVisible = detailId == null,
            onUpdateAvailable = { availableUpdate = it }
        )

        if (showBackgroundRationaleDialog && detailId == null) {
            MpDialog(
                onDismissRequest = { showBackgroundRationaleDialog = false },
                icon = {
                    ShapeBadge(
                        icon = Icons.Rounded.ShareLocation,
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                },
                title = stringResource(R.string.bg_rationale_title),
                body = stringResource(R.string.bg_rationale_body),
                dismissLabel = stringResource(R.string.common_later),
                confirmLabel = stringResource(R.string.common_allow),
                onConfirm = {
                    showBackgroundRationaleDialog = false
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        backgroundPermissionLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                    }
                }
            )
        }

        // Le garde-fou des outils : ce qu'une modification change en dehors des traces
        // visées, avant de la garder (voir TrackViewModel.guardToolResult).
        val structureWarning by viewModel.structureWarning.collectAsState()
        structureWarning?.let { warning ->
            StructureWarningDialog(warning.lines, viewModel::answerStructureWarning)
        }

        // Juste au-dessus du dock, ou de ce qui est posé dessus et qu'un message ne doit pas
        // masquer. Les 168 dp de l'historique dataient d'avant le dock : le message
        // recouvrait le bouton d'import, dont seul le bas dépassait ; sur une fiche ou un
        // outil, il cachait les boutons d'action.
        AppMessageHost(
            messenger = messenger,
            bottomPadding = when {
                // Boutons d'action d'une fiche ou d'un outil : 60 dp, posés 16 dp au-dessus
                // de l'emplacement du dock (92 dp, voir aboveDock).
                detailId != null || (currentTab == "outils" && toolOpen) -> 176.dp
                // Bouton d'import ou barre de la sélection : 60 à 70 dp, 16 dp au-dessus de
                // la place réservée au dock.
                currentTab == "historique" -> DockReservedHeight + 92.dp
                // Le dock : 64 dp posés 28 dp au-dessus de la barre système.
                else -> 100.dp
            },
            modifier = Modifier.align(Alignment.BottomCenter)
        )
    }
    }
}

/** Ordre des onglets dans le dock : le nouvel onglet arrive du côté de son bouton. */
private val TAB_ORDER = listOf("carte", "historique", "outils", "parametres")

/** Largeur d'écran à partir de laquelle l'historique et la fiche se mettent côte à côte. */
private const val TWO_PANE_MIN_WIDTH_DP = 840

/** … et hauteur : un téléphone couché, assez large, n'a pas la place de deux volets. */
private const val TWO_PANE_MIN_HEIGHT_DP = 600

/** Largeur de la liste quand la fiche s'ouvre à côté d'elle. */
private val HISTORY_PANE_WIDTH = 400.dp

/**
 * Volet de droite de l'historique sur tablette : la fiche du parcours touché dans la
 * liste, ou une invitation à en choisir un. Un parcours remplace l'autre en fondu, comme
 * le passage d'une fiche à une autre. Le volet s'arrête au-dessus du dock, qui reste
 * affiché, et sous la barre d'état ; ses coins arrondis le détachent de la liste.
 */
@Composable
private fun HistoryDetailPane(
    trackId: Long?,
    viewModel: TrackViewModel,
    onClose: () -> Unit,
    onResumeTrack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier = modifier
            // Consommées ici : la fiche ne les compte pas une seconde fois.
            .windowInsetsPadding(WindowInsets.statusBars)
            .aboveDock()
            .padding(top = 8.dp, end = 16.dp, bottom = 8.dp)
            .clip(RoundedCornerShape(28.dp))
            .border(1.dp, colors.outlineVariant, RoundedCornerShape(28.dp))
            .testTag("history_detail_pane")
    ) {
        AnimatedContent(
            targetState = trackId,
            transitionSpec = { fadeIn(tween(150)) togetherWith fadeOut(tween(150)) },
            label = "volet_fiche",
            modifier = Modifier.fillMaxSize()
        ) { id ->
            if (id != null) {
                DetailView(
                    trackId = id,
                    viewModel = viewModel,
                    onBackClick = onClose,
                    onResumeTrack = onResumeTrack,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .background(colors.surfaceContainerLow)
                        .padding(32.dp)
                        .testTag("history_detail_pane_empty")
                ) {
                    ShapeBadge(
                        icon = Icons.Rounded.Route,
                        containerColor = colors.secondaryContainer,
                        contentColor = colors.onSecondaryContainer,
                        shape = com.example.ui.component.CookieShape,
                        size = 96.dp,
                        iconSize = 44.dp
                    )
                    Spacer(Modifier.height(20.dp))
                    Text(
                        stringResource(R.string.history_pane_empty_title),
                        style = MaterialTheme.typography.headlineSmall.copy(fontFeatureSettings = null),
                        color = colors.onSurface,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        stringResource(R.string.history_pane_empty_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

/**
 * Le garde-fou des outils : la liste de ce que la modification change en dehors des
 * traces visées, et le choix entre annuler et appliquer quand même. Fermer le dialogue
 * (retour, voile) annule : rien ne doit changer sans un « oui » franc.
 */
@Composable
internal fun StructureWarningDialog(lines: List<String>, onAnswer: (Boolean) -> Unit) {
    MpDialog(
        onDismissRequest = { onAnswer(false) },
        icon = {
            ShapeBadge(
                icon = Icons.Rounded.Warning,
                containerColor = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer
            )
        },
        title = stringResource(R.string.guard_title),
        body = stringResource(R.string.guard_body),
        dismissLabel = stringResource(R.string.guard_cancel),
        confirmLabel = stringResource(R.string.guard_apply),
        onConfirm = { onAnswer(true) },
        confirmTestTag = "guard_apply"
    ) {
        lines.forEach { line ->
            Text(
                "• $line",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
    }
}
