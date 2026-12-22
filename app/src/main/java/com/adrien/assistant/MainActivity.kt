package com.adrien.assistant

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Book
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.adrien.assistant.data.preferences.ThemeMode
import com.adrien.assistant.domain.FloatingBubbleService
import com.adrien.assistant.domain.QuietHoursPolicy
import com.adrien.assistant.ui.AdrienDestination
import com.adrien.assistant.ui.AdrienViewModel
import com.adrien.assistant.ui.components.BonjourSplashOverlay
import com.adrien.assistant.ui.screens.BackupSettingsScreen
import com.adrien.assistant.ui.screens.HomeScreen
import com.adrien.assistant.ui.screens.JournalScreen
import com.adrien.assistant.ui.screens.LaboScreen
import com.adrien.assistant.ui.screens.RemindersScreen
import com.adrien.assistant.ui.theme.AdrienTheme
import com.adrien.assistant.ui.theme.LocalAdrienVisualTokens

/**
 * Checklist Android 14+ (déjà déclarée dans AndroidManifest.xml) :
 * - android.permission.POST_NOTIFICATIONS (notification synchrone du service)
 * - android.permission.VIBRATE (haptique native)
 * - android.permission.FOREGROUND_SERVICE
 * - android.permission.FOREGROUND_SERVICE_MEDIA_PROJECTION
 * - android.permission.SYSTEM_ALERT_WINDOW (bulle flottante hors app uniquement)
 * - <service android:name=".domain.ScreenCaptureService"
 *            android:exported="false"
 *            android:foregroundServiceType="mediaProjection" />
 * - <service android:name=".domain.FloatingBubbleService"
 *            android:exported="false" />
 * - Zéro INTERNET et zéro RECORD_AUDIO ajoutés.
 */

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AdrienApp()
        }
    }

    override fun onStart() {
        super.onStart()
        hideFloatingBubbleOnForeground()
    }

    override fun onResume() {
        super.onResume()
        hideFloatingBubbleOnForeground()
    }

    override fun onStop() {
        val vm = runCatching { ViewModelProvider(this)[AdrienViewModel::class.java] }.getOrNull()
        vm?.setAppInForeground(false)
        // Affiche l'overlay uniquement hors application (jamais pendant rotation ni dialogue MediaProjection)
        if (!isChangingConfigurations &&
            vm != null &&
            vm.shouldShowBackgroundOverlay() &&
            Settings.canDrawOverlays(this)
        ) {
            val profile = vm.themeProfile.value
            val isDark = when (profile.mode) {
                ThemeMode.DARK -> true
                ThemeMode.LIGHT -> false
                ThemeMode.SYSTEM ->
                    (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                        Configuration.UI_MODE_NIGHT_YES
            }
            FloatingBubbleService.show(
                context = this,
                style = profile.avatarBubbleStyle,
                isDark = isDark,
                primaryArgb = profile.primaryHex.toInt(),
                secondaryArgb = profile.secondaryHex.toInt(),
                accentArgb = profile.accentHex.toInt(),
            )
        }
        super.onStop()
    }

    override fun onDestroy() {
        // Invalide tout jeton de consentement en attente lors d'une fermeture définitive
        if (!isChangingConfigurations) {
            runCatching {
                ViewModelProvider(this)[AdrienViewModel::class.java].invalidatePendingConsent()
            }
        }
        super.onDestroy()
    }

    private fun hideFloatingBubbleOnForeground() {
        runCatching {
            ViewModelProvider(this)[AdrienViewModel::class.java].setAppInForeground(true)
        }
        FloatingBubbleService.hide(this)
    }
}

/**
 * Contrats système isolés (MediaProjection + sélecteurs URI photo/vidéo + permission overlay).
 * Permet de garder WaveSphereAvatar.kt et ses @Preview 100 % découplés des launchers.
 */
private class VisionActivityLaunchers(
    val launchScreenCapture: () -> Unit,
    val launchPhotoPicker: () -> Unit,
    val launchVideoPicker: () -> Unit,
    val requestOverlayPermissionIfMissing: () -> Unit,
)

@Composable
private fun rememberVisionActivityLaunchers(
    onScreenConsentResult: (Int, android.content.Intent?) -> Unit,
    onScreenConsentError: (String) -> Unit,
    onNotificationDeniedNotice: () -> Unit,
    onPhotoSelected: (android.net.Uri) -> Unit,
    onVideoSelected: (android.net.Uri) -> Unit,
): VisionActivityLaunchers {
    val context = LocalContext.current

    val screenCaptureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        onScreenConsentResult(result.resultCode, result.data)
    }

    val openMediaProjectionConsent = remember(context, screenCaptureLauncher, onScreenConsentError) {
        {
            try {
                val mpManager = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                screenCaptureLauncher.launch(mpManager.createScreenCaptureIntent())
            } catch (_: ActivityNotFoundException) {
                onScreenConsentError("Capture d’écran non disponible sur cet appareil.")
            } catch (_: SecurityException) {
                onScreenConsentError("Autorisation de capture écran refusée par le système.")
            }
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (!granted) {
            onNotificationDeniedNotice()
        }
        // Poursuit vers le consentement MediaProjection sans boucle de redemande
        openMediaProjectionConsent()
    }

    val pickPhotoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) onPhotoSelected(uri)
    }

    val pickVideoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) onVideoSelected(uri)
    }

    return remember(
        context,
        openMediaProjectionConsent,
        notificationPermissionLauncher,
        pickPhotoLauncher,
        pickVideoLauncher,
    ) {
        VisionActivityLaunchers(
            launchScreenCapture = {
                val needsNotifPermission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.POST_NOTIFICATIONS,
                    ) != PackageManager.PERMISSION_GRANTED
                if (needsNotifPermission) {
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    openMediaProjectionConsent()
                }
            },
            launchPhotoPicker = { pickPhotoLauncher.launch(arrayOf("image/*")) },
            launchVideoPicker = { pickVideoLauncher.launch(arrayOf("video/*")) },
            requestOverlayPermissionIfMissing = {
                if (!Settings.canDrawOverlays(context)) {
                    runCatching {
                        val intent = Intent(
                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:${context.packageName}"),
                        )
                        context.startActivity(intent)
                    }
                }
            },
        )
    }
}

@Composable
private fun AdrienApp(vm: AdrienViewModel = viewModel()) {
    val themeSnapshot by vm.themeSnapshot.collectAsStateWithLifecycle()
    val themeProfile = themeSnapshot.activeProfile
    val businessState by vm.businessState.collectAsStateWithLifecycle()
    val experienceSnapshot by vm.experienceSnapshot.collectAsStateWithLifecycle()
    val lastHapticResult by vm.lastHapticResult.collectAsStateWithLifecycle()
    val humanReply by vm.humanReply.collectAsStateWithLifecycle()
    val isHumanBusy by vm.isHumanBusy.collectAsStateWithLifecycle()
    val searchQuery by vm.searchQuery.collectAsStateWithLifecycle()
    val searchFilter by vm.searchFilter.collectAsStateWithLifecycle()
    val searchResults by vm.unifiedSearchResults.collectAsStateWithLifecycle()
    val avatarState by vm.avatarState.collectAsStateWithLifecycle()
    val thoughtCloudText by vm.thoughtCloudText.collectAsStateWithLifecycle()
    val isThoughtCloudRequestedByUser by vm.thoughtCloudRequestedByUser.collectAsStateWithLifecycle()
    val visualPreviewMode by vm.visualPreviewMode.collectAsStateWithLifecycle()
    val isExplicitListeningActive by vm.isExplicitListeningActive.collectAsStateWithLifecycle()
    val visionState by vm.visionState.collectAsStateWithLifecycle()
    val isScreenShareActive by vm.isScreenShareActive.collectAsStateWithLifecycle()
    val forceReplayGreeting by vm.forceReplayGreeting.collectAsStateWithLifecycle()
    var activeDestination by rememberSaveable { mutableStateOf(AdrienDestination.HOME) }
    val snackbarHostState = remember { SnackbarHostState() }

    val visionLaunchers = rememberVisionActivityLaunchers(
        onScreenConsentResult = vm::onScreenShareConsentResult,
        onScreenConsentError = vm::onScreenShareSecurityError,
        onNotificationDeniedNotice = vm::onNotificationPermissionDenied,
        onPhotoSelected = vm::analyzePhoto,
        onVideoSelected = vm::analyzeVideo,
    )

    val showGreeting = !themeProfile.hasSeenGreeting || forceReplayGreeting

    LaunchedEffect(businessState.statusMessage) {
        val msg = businessState.statusMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        vm.clearStatusMessage()
    }

    AdrienTheme(profile = themeProfile) {
        val tokens = LocalAdrienVisualTokens.current
        val isNightOrQuiet = tokens.isDark ||
            QuietHoursPolicy.isWithinQuietHours(System.currentTimeMillis(), themeProfile)

        Box(modifier = Modifier.fillMaxSize()) {
            Scaffold(
                snackbarHost = { SnackbarHost(snackbarHostState) },
                bottomBar = {
                    NavigationBar {
                        AdrienDestination.entries.forEach { dest ->
                            val icon = when (dest) {
                                AdrienDestination.HOME -> Icons.Default.Home
                                AdrienDestination.REMINDERS -> Icons.Default.Notifications
                                AdrienDestination.JOURNAL -> Icons.Default.Book
                                AdrienDestination.LABO -> Icons.Default.Science
                                AdrienDestination.BACKUP -> Icons.Default.Tune
                            }
                            NavigationBarItem(
                                selected = activeDestination == dest,
                                onClick = { activeDestination = dest },
                                icon = { Icon(icon, contentDescription = dest.label) },
                                label = { Text(dest.label) },
                            )
                        }
                    }
                },
            ) { innerPadding ->
                Box(modifier = Modifier.padding(innerPadding)) {
                    when (activeDestination) {
                        AdrienDestination.HOME -> HomeScreen(
                            state = businessState,
                            avatarState = avatarState,
                            bubbleStyle = themeProfile.avatarBubbleStyle,
                            bubbleEnabled = themeProfile.bubbleEnabled,
                            thoughtCloudText = thoughtCloudText,
                            isThoughtCloudRequestedByUser = isThoughtCloudRequestedByUser,
                            isPreviewActive = visualPreviewMode != com.adrien.assistant.ui.VisualPreviewMode.HIDDEN,
                            isExplicitListeningActive = isExplicitListeningActive,
                            visionState = visionState,
                            isScreenShareActive = isScreenShareActive,
                            onTapAvatarSphere = vm::toggleThoughtCloudOnDemand,
                            onLongPressAvatarSphere = vm::triggerSafeMicShortcut,
                            onDismissThoughtCloud = vm::dismissThoughtCloud,
                            onSelectBubbleStyle = vm::setAvatarBubbleStyle,
                            onToggleBubbleEnabled = { enabled ->
                                vm.setBubbleEnabled(enabled)
                                if (enabled) visionLaunchers.requestOverlayPermissionIfMissing()
                            },
                            onAnalyzeScreen = {
                                vm.beginScreenShareConsent()
                                visionLaunchers.launchScreenCapture()
                            },
                            onPickPhoto = visionLaunchers.launchPhotoPicker,
                            onPickVideo = visionLaunchers.launchVideoPicker,
                            onRefreshScreen = vm::requestScreenRefresh,
                            onStopScreenShare = vm::stopScreenShare,
                            onCancelVision = vm::cancelVisionWork,
                            onClearVisionResult = vm::clearVisionResult,
                            onAddTask = vm::addTask,
                            onToggleTask = vm::toggleTaskDone,
                            onDeferTask = vm::deferTaskToTomorrow,
                            onAddQuickReminder = { text -> vm.addReminder(text, 60L) },
                            onNavigate = { activeDestination = it },
                        )
                        AdrienDestination.REMINDERS -> RemindersScreen(
                            reminders = businessState.reminders,
                            themeProfile = themeProfile,
                            onAddReminder = vm::addReminder,
                            onSnooze = vm::snoozeReminder,
                            onToggleDone = vm::toggleReminderDone,
                            onToggleQuietHours = vm::setQuietHoursEnabled,
                        )
                        AdrienDestination.JOURNAL -> JournalScreen(
                            todayIso = businessState.todayIso,
                            history7Days = businessState.journalLast7Days,
                            onSaveEntry = vm::saveEveningJournal,
                            onDeferToTomorrow = vm::deferNoteToTomorrow,
                        )
                        AdrienDestination.LABO -> LaboScreen(
                            hapticSettings = experienceSnapshot.haptic,
                            humanSettings = experienceSnapshot.human,
                            hasVibrator = vm.hasVibrator,
                            hasAmplitudeControl = vm.hasAmplitudeControl,
                            isQuietHoursActive = QuietHoursPolicy.isWithinQuietHours(
                                System.currentTimeMillis(),
                                themeProfile,
                            ),
                            lastHapticResult = lastHapticResult,
                            humanReply = humanReply,
                            isHumanBusy = isHumanBusy,
                            searchQuery = searchQuery,
                            searchFilter = searchFilter,
                            searchResults = searchResults,
                            onUpdateHapticSettings = vm::updateHapticSettings,
                            onTestHapticPattern = vm::testHapticPattern,
                            onStopHaptic = vm::stopHaptic,
                            onSaveCustomHapticPattern = vm::saveCustomHapticPattern,
                            onDeleteCustomHapticPattern = vm::deleteCustomHapticPattern,
                            onBindHapticAction = vm::bindHapticAction,
                            onUpdateHumanSettings = vm::updateHumanSettings,
                            onSendHumanTest = vm::sendHumanTest,
                            onInterruptHuman = vm::interruptHuman,
                            onSearchQueryChange = vm::onSearchQueryChange,
                            onSearchFilterChange = vm::onSearchFilterChange,
                            onSaveMemoryEntry = vm::saveMemoryEntry,
                            onToggleMemoryResolved = vm::toggleMemoryResolved,
                            onDeleteMemoryEntry = vm::deleteMemoryEntry,
                            onRecordHtmlExport = vm::recordHtmlExport,
                        )
                        AdrienDestination.BACKUP -> BackupSettingsScreen(
                            themeProfile = themeProfile,
                            allPresets = themeSnapshot.allPresets,
                            visualPreviewMode = visualPreviewMode,
                            avatarState = avatarState,
                            thoughtCloudText = thoughtCloudText,
                            isThoughtCloudRequestedByUser = isThoughtCloudRequestedByUser,
                            isExplicitListeningActive = isExplicitListeningActive,
                            onSelectVisualPreviewMode = vm::setVisualPreviewMode,
                            onTapAvatarSphere = vm::toggleThoughtCloudOnDemand,
                            onLongPressAvatarSphere = vm::triggerSafeMicShortcut,
                            onDismissThoughtCloud = vm::dismissThoughtCloud,
                            onUpdateThemeProfile = vm::updateThemeProfile,
                            onSetThemeMode = vm::setThemeMode,
                            onSetAccentPreset = vm::setAccentPreset,
                            onSelectBubbleStyle = vm::setAvatarBubbleStyle,
                            onToggleBubbleEnabled = { enabled ->
                                vm.setBubbleEnabled(enabled)
                                if (enabled) visionLaunchers.requestOverlayPermissionIfMissing()
                            },
                            onExtractColorsFromImage = vm::extractColorsFromImage,
                            onReplayGreeting = vm::replayGreeting,
                            onSavePreset = vm::saveCurrentAsPreset,
                            onApplyPreset = vm::applyPreset,
                            onDeletePreset = vm::deletePreset,
                            onExportThemeJson = vm::exportThemeBundleJson,
                            onImportThemeJson = vm::importThemeBundleJson,
                            onExportJson = vm::exportBackupJson,
                            onExportText = vm::exportBackupText,
                            onImportJson = vm::importBackupJson,
                        )
                    }
                }
            }

            if (showGreeting) {
                BonjourSplashOverlay(
                    speedMultiplier = themeProfile.greetingSpeed,
                    isNightOrQuiet = isNightOrQuiet,
                    primaryColor = tokens.wavePrimary,
                    secondaryColor = tokens.waveSecondary,
                    accentColor = tokens.waveAccent,
                    onFinish = vm::finishGreeting,
                )
            }
        }
    }
}
