package com.example

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.audio.CaptureSource
import com.example.audio.RecordingPhase
import com.example.data.preferences.ThemePreference
import com.example.ui.EditorViewModel
import com.example.ui.MainViewModel
import com.example.ui.VoiceoverViewModel
import com.example.ui.components.MiniPlayerBar
import com.example.ui.screens.EditorScreen
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.RecordScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.VoiceoverScreen
import com.example.ui.screens.WebBrowserScreen
import com.example.ui.theme.SoundCapTheme
import com.example.widget.SoundCapWidget
import kotlinx.coroutines.flow.MutableStateFlow

object AppRoutes {
    const val RECORD = "record"
    const val LIBRARY = "library"
    const val VOICEOVER = "voiceover"
    const val BROWSER = "browser"
    const val SETTINGS = "settings"
    const val EDITOR = "editor/{recordingId}"

    fun editorRoute(recordingId: Long) = "editor/$recordingId"
}

private data class NavTab(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String,
)

private val NAV_TABS = listOf(
    NavTab(AppRoutes.RECORD, R.string.nav_record, Icons.Rounded.Mic, Icons.Outlined.Mic, "nav_record"),
    NavTab(AppRoutes.LIBRARY, R.string.nav_library, Icons.Rounded.LibraryMusic, Icons.Outlined.LibraryMusic, "nav_library"),
    NavTab(AppRoutes.VOICEOVER, R.string.nav_voiceover, Icons.Rounded.RecordVoiceOver, Icons.Outlined.RecordVoiceOver, "nav_voiceover"),
    NavTab(AppRoutes.BROWSER, R.string.nav_browser, Icons.Rounded.Language, Icons.Outlined.Language, "nav_browser"),
    NavTab(AppRoutes.SETTINGS, R.string.nav_settings, Icons.Rounded.Settings, Icons.Outlined.Settings, "nav_settings"),
)

class MainActivity : ComponentActivity() {
    private val pendingIntentAction = MutableStateFlow<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        com.example.audio.configureAppCheck(this, intent)
        handleShortcutIntent(intent)
        enableEdgeToEdge()
        setContent {
            val mainVm: MainViewModel = viewModel()
            val settings by mainVm.settings.collectAsStateWithLifecycle()
            val useDark = when (settings.themePreference) {
                ThemePreference.DARK -> true
                ThemePreference.LIGHT -> false
                ThemePreference.SYSTEM -> isSystemInDarkTheme()
            }
            val shortcutAction by pendingIntentAction.collectAsStateWithLifecycle()
            SoundCapTheme(darkTheme = useDark) {
                SoundCapRoot(
                    mainVm = mainVm,
                    pendingAction = shortcutAction,
                    onConsumePendingAction = { pendingIntentAction.value = null },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleShortcutIntent(intent)
    }

    private fun handleShortcutIntent(intent: Intent?) {
        when (intent?.action) {
            SoundCapWidget.ACTION_QUICK_VOICE,
            SoundCapWidget.ACTION_QUICK_RECORD,
            SoundCapWidget.ACTION_OPEN_LIBRARY,
            -> pendingIntentAction.value = intent.action
        }
    }
}

@Composable
private fun SoundCapRoot(
    mainVm: MainViewModel,
    pendingAction: String?,
    onConsumePendingAction: () -> Unit,
) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }

    val settings by mainVm.settings.collectAsStateWithLifecycle()
    val captureSnapshot by mainVm.captureSnapshot.collectAsStateWithLifecycle()
    val selectedSource by mainVm.selectedSource.collectAsStateWithLifecycle()
    val recordings by mainVm.filteredRecordings.collectAsStateWithLifecycle()
    val allRecordings by mainVm.recordings.collectAsStateWithLifecycle()
    val totalStorage by mainVm.totalStorageBytes.collectAsStateWithLifecycle()
    val searchQuery by mainVm.searchQuery.collectAsStateWithLifecycle()
    val activeFilter by mainVm.filterSource.collectAsStateWithLifecycle()
    val activeFolder by mainVm.filterFolder.collectAsStateWithLifecycle()
    val transcriptState by mainVm.transcriptState.collectAsStateWithLifecycle()
    val playbackState by mainVm.playbackState.collectAsStateWithLifecycle()
    val pickedLocalFile by mainVm.pickedLocalFile.collectAsStateWithLifecycle()
    val conversionState by mainVm.conversionState.collectAsStateWithLifecycle()
    val sleepTimerMinutes by mainVm.sleepTimerMinutes.collectAsStateWithLifecycle()
    val isMergeMode by mainVm.isMergeMode.collectAsStateWithLifecycle()
    val selectedForMergeIds by mainVm.selectedForMergeIds.collectAsStateWithLifecycle()
    val toolBusyMessage by mainVm.toolBusyMessage.collectAsStateWithLifecycle()
    val toolProgress by mainVm.toolProgress.collectAsStateWithLifecycle()
    val availableFolders = remember(allRecordings) {
        allRecordings.mapNotNull { it.folderName.trim().takeIf(String::isNotEmpty) }.distinct().sorted()
    }

    // Pending capture metadata while awaiting runtime permission / MediaProjection consent
    var pendingCaptureSource by remember { mutableStateOf<CaptureSource?>(null) }
    var pendingTitlePrefix by remember { mutableStateOf("SoundCap") }

    val projectionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val source = pendingCaptureSource ?: selectedSource
        val prefix = pendingTitlePrefix
        pendingCaptureSource = null
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            mainVm.startCaptureService(
                source = source,
                resultCode = result.resultCode,
                projectionData = result.data,
                titlePrefix = prefix,
            )
        }
    }

    fun launchMediaProjection(source: CaptureSource, prefix: String) {
        pendingCaptureSource = source
        pendingTitlePrefix = prefix
        val projMgr = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        projectionLauncher.launch(projMgr.createScreenCaptureIntent())
    }

    val permissionsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { grantMap ->
        val audioGranted = grantMap[Manifest.permission.RECORD_AUDIO]
            ?: (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
        val source = pendingCaptureSource ?: return@rememberLauncherForActivityResult
        val prefix = pendingTitlePrefix

        if (!audioGranted) {
            pendingCaptureSource = null
            return@rememberLauncherForActivityResult
        }

        val isMicOnly = source == CaptureSource.MICROPHONE || source == CaptureSource.MY_VOICE
        if (isMicOnly) {
            pendingCaptureSource = null
            mainVm.startCaptureService(source = source, titlePrefix = prefix)
        } else {
            launchMediaProjection(source, prefix)
        }
    }

    fun startRecordingFlow(source: CaptureSource, titlePrefix: String = "SoundCap") {
        val neededPermissions = mutableListOf<String>()
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            neededPermissions.add(Manifest.permission.RECORD_AUDIO)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            neededPermissions.add(Manifest.permission.POST_NOTIFICATIONS)
        }

        pendingCaptureSource = source
        pendingTitlePrefix = titlePrefix
        val isMicOnly = source == CaptureSource.MICROPHONE || source == CaptureSource.MY_VOICE

        if (neededPermissions.isNotEmpty()) {
            permissionsLauncher.launch(neededPermissions.toTypedArray())
        } else if (isMicOnly) {
            pendingCaptureSource = null
            mainVm.startCaptureService(source = source, titlePrefix = titlePrefix)
        } else {
            launchMediaProjection(source, titlePrefix)
        }
    }

    // Zero-permission SAF local audio/video file picker
    val openLocalPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            mainVm.onLocalFilePicked(uri)
        }
    }

    // Zero-permission SAF custom MP3 export destination
    val saveCustomLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("audio/mpeg"),
    ) { uri ->
        if (uri != null) {
            mainVm.completeCustomExport(uri)
        }
    }

    LaunchedEffect(mainVm) {
        mainVm.toastEvents.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    LaunchedEffect(pendingAction) {
        val action = pendingAction ?: return@LaunchedEffect
        onConsumePendingAction()
        when (action) {
            SoundCapWidget.ACTION_QUICK_VOICE -> {
                mainVm.selectSource(CaptureSource.MY_VOICE)
                navController.navigate(AppRoutes.RECORD) {
                    popUpTo(AppRoutes.RECORD) { saveState = true }
                    launchSingleTop = true
                }
                startRecordingFlow(CaptureSource.MY_VOICE, titlePrefix = "Voice")
            }
            SoundCapWidget.ACTION_QUICK_RECORD -> {
                navController.navigate(AppRoutes.RECORD) {
                    popUpTo(AppRoutes.RECORD) { saveState = true }
                    launchSingleTop = true
                }
                startRecordingFlow(selectedSource)
            }
            SoundCapWidget.ACTION_OPEN_LIBRARY -> {
                navController.navigate(AppRoutes.LIBRARY) {
                    popUpTo(AppRoutes.RECORD) { saveState = true }
                    launchSingleTop = true
                    restoreState = true
                }
            }
        }
    }

    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val isInEditor = currentRoute?.startsWith("editor/") == true

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp && !isInEditor

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            containerColor = MaterialTheme.colorScheme.background,
            bottomBar = {
                if (!isInEditor && !useRail) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        if (playbackState.activeKey != null && !playbackState.activeKey!!.startsWith("edit:")) {
                            MiniPlayerBar(
                                state = playbackState,
                                onTogglePause = { mainVm.playerController.togglePauseResume() },
                                onSeek = mainVm::seekPlayback,
                                onCycleSpeed = mainVm::cyclePlaybackSpeed,
                                onClose = mainVm::stopPlayback,
                                onPrevious = mainVm::playPrevious,
                                onNext = mainVm::playNext,
                            )
                        }
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface,
                            tonalElevation = 4.dp,
                        ) {
                            NAV_TABS.forEach { tab ->
                                val selected = currentRoute == tab.route
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = {
                                        navController.navigate(tab.route) {
                                            popUpTo(AppRoutes.RECORD) { saveState = true }
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                    },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = stringResource(tab.labelRes),
                                        )
                                    },
                                    label = { Text(stringResource(tab.labelRes)) },
                                    modifier = Modifier.testTag(tab.testTag),
                                )
                            }
                        }
                    }
                }
            },
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                if (useRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                    ) {
                        NAV_TABS.forEach { tab ->
                            val selected = currentRoute == tab.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = {
                                    navController.navigate(tab.route) {
                                        popUpTo(AppRoutes.RECORD) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = stringResource(tab.labelRes),
                                    )
                                },
                                label = { Text(stringResource(tab.labelRes)) },
                                modifier = Modifier.testTag(tab.testTag),
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
                    NavHost(
                        navController = navController,
                        startDestination = AppRoutes.RECORD,
                    ) {
                        composable(AppRoutes.RECORD) {
                            val isRecording = captureSnapshot.phase == RecordingPhase.RECORDING ||
                                captureSnapshot.phase == RecordingPhase.PAUSED
                            RecordScreen(
                                snapshot = captureSnapshot,
                                settings = settings,
                                selectedSource = selectedSource,
                                pickedLocalFile = pickedLocalFile,
                                conversionState = conversionState,
                                isPlayingPickedLocal = playbackState.activeKey?.startsWith("local:") == true &&
                                    playbackState.isPlaying,
                                onSelectSource = mainVm::selectSource,
                                onPrimaryRecordClick = {
                                    if (isRecording) {
                                        mainVm.stopCapture()
                                    } else {
                                        startRecordingFlow(selectedSource)
                                    }
                                },
                                onPauseResumeClick = {
                                    if (captureSnapshot.phase == RecordingPhase.PAUSED) {
                                        mainVm.resumeCapture()
                                    } else {
                                        mainVm.pauseCapture()
                                    }
                                },
                                onPickLocalFile = {
                                    openLocalPicker.launch(arrayOf("audio/*", "video/*"))
                                },
                                onTogglePlayPickedLocal = mainVm::togglePlayPickedLocal,
                                onConvertPickedLocal = mainVm::convertPickedLocalToMp3,
                                onClearPickedLocal = mainVm::clearPickedLocalFile,
                                onOpenBrowser = {
                                    navController.navigate(AppRoutes.BROWSER) {
                                        popUpTo(AppRoutes.RECORD) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                onOpenEditorForSaved = { savedId ->
                                    mainVm.dismissCaptureMessage()
                                    navController.navigate(AppRoutes.editorRoute(savedId))
                                },
                                onOpenLibrary = {
                                    navController.navigate(AppRoutes.LIBRARY) {
                                        popUpTo(AppRoutes.RECORD) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                onDismissBanner = mainVm::dismissCaptureMessage,
                                onToggleBlockSystemSounds = mainVm::setBlockSystemSounds,
                                onToggleNoiseCancel = mainVm::setNoiseCancelEnabled,
                                onNoiseCancelStrengthChange = mainVm::setNoiseCancelStrength,
                                onToggleEcho = mainVm::setEchoEnabled,
                                onEchoMixChange = mainVm::setEchoMix,
                                onEchoDelayChange = mainVm::setEchoDelayMs,
                                onToggleReverb = mainVm::setReverbEnabled,
                                onReverbMixChange = mainVm::setReverbMix,
                                onReverbRoomSizeChange = mainVm::setReverbRoomSize,
                                onVoiceBoostChange = mainVm::setVoiceBoost,
                                onApplyPreset = mainVm::applyPreset,
                                sleepTimerMinutes = sleepTimerMinutes,
                                onSelectSleepTimer = mainVm::setSleepTimerMinutes,
                                onAddLiveMarker = { mainVm.addLiveMarker() },
                                onToggleVox = mainVm::setVoxEnabled,
                                onVoxThresholdChange = mainVm::setVoxThresholdDb,
                            )
                        }

                        composable(AppRoutes.LIBRARY) {
                            LibraryScreen(
                                recordings = recordings,
                                totalCount = allRecordings.size,
                                totalStorageBytes = totalStorage,
                                searchQuery = searchQuery,
                                activeFilter = activeFilter,
                                playbackState = playbackState,
                                onSearchChange = mainVm::updateSearchQuery,
                                onFilterChange = mainVm::updateFilterSource,
                                onPlayToggle = mainVm::togglePlayRecording,
                                onEdit = { rec ->
                                    mainVm.stopPlayback()
                                    navController.navigate(AppRoutes.editorRoute(rec.id))
                                },
                                onDownloadToMusic = mainVm::downloadToMusic,
                                onSaveAsCustom = { rec ->
                                    mainVm.prepareCustomExport(rec)
                                    val fileName = if (rec.title.endsWith(".mp3", true)) rec.title else "${rec.title}.mp3"
                                    saveCustomLauncher.launch(fileName)
                                },
                                onShare = mainVm::shareRecording,
                                onRename = mainVm::renameRecording,
                                onDelete = mainVm::deleteRecording,
                                onImportLocalFile = {
                                    openLocalPicker.launch(arrayOf("audio/*", "video/*"))
                                    navController.navigate(AppRoutes.RECORD) {
                                        popUpTo(AppRoutes.RECORD) { saveState = true }
                                        launchSingleTop = true
                                    }
                                },
                                isMergeMode = isMergeMode,
                                selectedForMergeIds = selectedForMergeIds,
                                toolBusyMessage = toolBusyMessage,
                                toolProgress = toolProgress,
                                onToggleMergeMode = mainVm::toggleMergeMode,
                                onToggleMergeSelection = mainVm::toggleMergeSelection,
                                onMergeSelected = mainVm::mergeSelectedRecordings,
                                onSplitEqualParts = mainVm::splitRecordingEqualParts,
                                onSaveId3Tags = mainVm::saveId3Tags,
                                onSetAsSystemTone = mainVm::setAsSystemTone,
                                activeFolder = activeFolder,
                                availableFolders = availableFolders,
                                transcriptState = transcriptState,
                                onFolderFilterChange = mainVm::updateFilterFolder,
                                onSetFolder = mainVm::setRecordingFolder,
                                onOpenTranscript = mainVm::openTranscriptDialog,
                                onStartTranscribe = mainVm::transcribeRecording,
                                onSummarize = mainVm::summarizeRecording,
                                onGenerateChapters = mainVm::generateSmartChapters,
                                onDismissTranscript = mainVm::clearTranscriptState,
                                onCopyTranscriptToast = mainVm::notifyCopiedTranscript,
                                onConvertFormat = mainVm::convertFormat,
                                onAddMarker = mainVm::addMarker,
                                onDeleteMarker = mainVm::deleteMarker,
                                onSplitByMarkers = mainVm::splitByMarkers,
                                onSeekPlayback = mainVm::seekPlayback,
                            )
                        }

                        composable(AppRoutes.VOICEOVER) {
                            val voiceVm: VoiceoverViewModel = viewModel()
                            val voiceState by voiceVm.state.collectAsStateWithLifecycle()
                            val voicePlayback by voiceVm.playbackState.collectAsStateWithLifecycle()

                            LaunchedEffect(voiceVm) {
                                voiceVm.events.collect { msg ->
                                    snackbarHostState.showSnackbar(msg)
                                }
                            }

                            VoiceoverScreen(
                                state = voiceState,
                                playbackState = voicePlayback,
                                onScriptChange = voiceVm::updateScript,
                                onTitleChange = voiceVm::updateTitle,
                                onEngineModeChange = voiceVm::setEngineMode,
                                onModelTierChange = voiceVm::setModelTier,
                                onScriptModeChange = voiceVm::setScriptMode,
                                onLanguageChange = voiceVm::setLanguage,
                                onStyleChange = voiceVm::setStyle,
                                onCustomStyleChange = voiceVm::updateCustomStyleNote,
                                onPrimaryVoiceSelect = voiceVm::selectPrimaryVoice,
                                onSecondaryVoiceSelect = voiceVm::selectSecondaryVoice,
                                onSpeakerOneNameChange = voiceVm::updateSpeakerOneName,
                                onSpeakerTwoNameChange = voiceVm::updateSpeakerTwoName,
                                onBitrateChange = voiceVm::setBitrate,
                                onAutoExportChange = voiceVm::setAutoExport,
                                onBroadcastMasteringChange = voiceVm::setBroadcastMastering,
                                onInsertVocalTag = voiceVm::insertVocalTag,
                                onSaveCustomVoice = voiceVm::saveCustomClonedVoice,
                                onRemoveCustomVoice = voiceVm::removeCustomVoice,
                                onOpenVoiceCloneStudio = voiceVm::openVoiceCloneStudio,
                                onGoRecordSample = {
                                    mainVm.selectSource(CaptureSource.MY_VOICE)
                                    navController.navigate(AppRoutes.RECORD) {
                                        popUpTo(AppRoutes.RECORD) { saveState = true }
                                        launchSingleTop = true
                                    }
                                },
                                onApplySample = voiceVm::applySampleScript,
                                onRefreshOfflineStatus = voiceVm::refreshOfflineStatus,
                                onOpenOfflineDownloader = voiceVm::openOfflineVoicePackDownloader,
                                onGenerateClick = voiceVm::generateVoiceover,
                                onPreviewToggle = voiceVm::togglePreviewLastGenerated,
                                onOpenEditor = { recId ->
                                    mainVm.stopPlayback()
                                    navController.navigate(AppRoutes.editorRoute(recId))
                                },
                                onDownloadToMusic = voiceVm::downloadLastToMusic,
                                onShare = voiceVm::shareLastGenerated,
                            )
                        }

                        composable(AppRoutes.BROWSER) {
                            WebBrowserScreen(
                                snapshot = captureSnapshot,
                                onStartWebRecord = { pageTitle ->
                                    startRecordingFlow(CaptureSource.INTERNAL, titlePrefix = pageTitle)
                                },
                                onStopRecord = mainVm::stopCapture,
                            )
                        }

                        composable(AppRoutes.SETTINGS) {
                            SettingsScreen(
                                settings = settings,
                                onBitrateChange = mainVm::setBitrate,
                                onSampleRateChange = mainVm::setSampleRate,
                                onChannelsChange = mainVm::setChannels,
                                onDefaultSourceChange = mainVm::setDefaultSource,
                                onThemeChange = mainVm::setTheme,
                                onAutoExportChange = mainVm::setAutoExport,
                                onSkipSilenceChange = mainVm::setSkipSilence,
                                onBlockSystemSoundsChange = mainVm::setBlockSystemSounds,
                                onNoiseCancelChange = mainVm::setNoiseCancelEnabled,
                            )
                        }

                        composable(
                            route = AppRoutes.EDITOR,
                            arguments = listOf(navArgument("recordingId") { type = NavType.LongType }),
                        ) { entry ->
                            val recordingId = entry.arguments?.getLong("recordingId") ?: return@composable
                            val editorVm: EditorViewModel = viewModel()
                            val editorState by editorVm.state.collectAsStateWithLifecycle()
                            val editorPlayback by editorVm.playbackState.collectAsStateWithLifecycle()

                            LaunchedEffect(recordingId) {
                                editorVm.loadRecording(recordingId)
                            }
                            LaunchedEffect(editorVm) {
                                editorVm.events.collect { msg ->
                                    snackbarHostState.showSnackbar(msg)
                                }
                            }
                            LaunchedEffect(editorState.savedRecording) {
                                if (editorState.savedRecording != null) {
                                    editorVm.clearSavedFlag()
                                    navController.popBackStack()
                                }
                            }

                            EditorScreen(
                                state = editorState,
                                playbackState = editorPlayback,
                                onBack = {
                                    editorVm.stopPlayback()
                                    navController.popBackStack()
                                },
                                onUndo = editorVm::undo,
                                onRedo = editorVm::redo,
                                onZoomChange = editorVm::setZoom,
                                onZoomIn = editorVm::zoomIn,
                                onZoomOut = editorVm::zoomOut,
                                onResetZoom = editorVm::resetZoom,
                                onTrimChange = editorVm::updateTrimRange,
                                onTrimCommit = editorVm::commitTrimHistory,
                                onSelectionChange = editorVm::setSelection,
                                onClearSelection = editorVm::clearSelection,
                                onCutSelected = editorVm::cutSelectedRange,
                                onKeepOnlySelected = editorVm::keepOnlySelection,
                                onRemoveCutAt = editorVm::removeCutRegionAt,
                                onClearAllCuts = editorVm::clearAllCuts,
                                onSilenceThresholdChange = editorVm::setSilenceThreshold,
                                onMusicSensitivityChange = editorVm::setMusicSensitivity,
                                onAutoRemoveSilence = editorVm::autoRemoveSilence,
                                onAutoRemoveMusicGaps = editorVm::autoRemoveNonSpeechAndMusic,
                                onTogglePreview = editorVm::togglePreviewPlayback,
                                onSeek = editorVm::seekTo,
                                onSave = { saveAsCopy, title ->
                                    editorVm.saveEditedAudio(
                                        saveAsCopy = saveAsCopy,
                                        customTitle = title,
                                        bitrateKbps = settings.bitrateKbps,
                                        autoExport = settings.autoExportToMusic,
                                    )
                                },
                                onNormalizeChange = editorVm::setNormalizeEnabled,
                                onFadeInChange = editorVm::setFadeInMs,
                                onFadeOutChange = editorVm::setFadeOutMs,
                                onEqBandChange = editorVm::setEqBand,
                                onApplyEqPreset = editorVm::applyEqPreset,
                                onApplyVoiceChanger = editorVm::applyVoiceChangerPreset,
                                onSpeedChange = editorVm::setSpeedMultiplier,
                                onPitchChange = editorVm::setPitchSemitones,
                                onResetFx = editorVm::resetAudioFx,
                                onSplitAtPlayhead = { playhead ->
                                    editorVm.splitAtPlayhead(
                                        playheadMs = playhead,
                                        bitrateKbps = settings.bitrateKbps,
                                        autoExport = settings.autoExportToMusic,
                                    )
                                },
                                onAddMarker = { playhead -> editorVm.addMarkerAtPlayhead(playhead) },
                                onDeleteMarker = editorVm::deleteMarker,
                                onSplitByMarkers = {
                                    editorVm.splitByMarkers(
                                        bitrateKbps = settings.bitrateKbps,
                                        autoExport = settings.autoExportToMusic,
                                    )
                                },
                                onApplyBroadcastPreset = editorVm::applyBroadcastMasterPreset,
                                onHighPassChange = editorVm::setHighPass80Hz,
                                onCompressorChange = editorVm::setCompressorEnabled,
                                onCompressorAmountChange = editorVm::setCompressorAmount,
                                onLimiterChange = editorVm::setBroadcastLimiter,
                                onSetBgmTrack = editorVm::setBgmTrack,
                                onClearBgmTrack = editorVm::clearBgmTrack,
                                onBgmVolumeChange = editorVm::setBgmVolume,
                                onBgmAutoDuckChange = editorVm::setBgmAutoDuck,
                                onSetLoopStart = editorVm::setLoopStart,
                                onSetLoopEnd = editorVm::setLoopEnd,
                                onClearLoop = editorVm::clearLoop,
                                onSkipPreviewBy = editorVm::skipPreviewBy,
                                onCyclePreviewSpeed = editorVm::cyclePreviewSpeed,
                            )
                        }
                    }
                }
            }
        }
    }
}
