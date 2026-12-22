package com.adrien.assistant.ui

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.adrien.assistant.data.business.ActiveContextEntity
import com.adrien.assistant.data.business.AdrienDatabase
import com.adrien.assistant.data.business.BackupManager
import com.adrien.assistant.data.business.JournalEntryEntity
import com.adrien.assistant.data.business.ReminderEntity
import com.adrien.assistant.data.business.TaskEntity
import com.adrien.assistant.data.business.BackupMetadataEntity
import com.adrien.assistant.data.business.MemoryEntryEntity
import com.adrien.assistant.data.business.MemoryEntryKind
import com.adrien.assistant.data.experience.ExperiencePreferencesRepository
import com.adrien.assistant.data.experience.ExperienceSnapshot
import com.adrien.assistant.data.experience.HapticActionKey
import com.adrien.assistant.data.experience.HapticPattern
import com.adrien.assistant.data.experience.HapticSegment
import com.adrien.assistant.data.experience.HapticSettings
import com.adrien.assistant.data.experience.HumanReactivitySettings
import com.adrien.assistant.data.preferences.AccentPreset
import com.adrien.assistant.data.preferences.AvatarBubbleStyle
import com.adrien.assistant.data.preferences.AvatarVisualState
import com.adrien.assistant.data.preferences.ImageColorExtractor
import com.adrien.assistant.data.preferences.ThemeMode
import com.adrien.assistant.data.preferences.ThemePreferencesRepository
import com.adrien.assistant.data.preferences.ThemePreferencesSnapshot
import com.adrien.assistant.data.preferences.ThemePreset
import com.adrien.assistant.data.preferences.ThemeProfile
import com.adrien.assistant.data.preferences.ThemeProfileCodec
import com.adrien.assistant.domain.DailyRemindersScheduler
import com.adrien.assistant.domain.FloatingBubbleService
import com.adrien.assistant.domain.HapticPlayResult
import com.adrien.assistant.domain.HumanReactivityEngine
import com.adrien.assistant.domain.HumanReply
import com.adrien.assistant.domain.LocalOfflineVisionPipeline
import com.adrien.assistant.domain.NativeHapticEngine
import com.adrien.assistant.domain.QuietHoursPolicy
import com.adrien.assistant.domain.ScreenCaptureEvent
import com.adrien.assistant.domain.ScreenCaptureService
import com.adrien.assistant.domain.SearchFilterCategory
import com.adrien.assistant.domain.UnifiedSearchEngine
import com.adrien.assistant.domain.UnifiedSearchHit
import com.adrien.assistant.domain.VisionAnalyzer
import com.adrien.assistant.domain.VisionSource
import com.adrien.assistant.domain.VisionState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

enum class AdrienDestination(val label: String) {
    HOME("Accueil"),
    REMINDERS("Rappels"),
    JOURNAL("Journal"),
    LABO("Labo"),
    BACKUP("Profil"),
}

/**
 * Mode d'aperçu visuel purement en mémoire (non persisté — toujours HIDDEN au démarrage).
 * N'active jamais le vrai micro ni aucune permission système.
 */
enum class VisualPreviewMode(val label: String) {
    HIDDEN("Masqué"),
    LISTENING("Écoute"),
    THINKING("Réflexion"),
}

data class BusinessUiState(
    val todayIso: String = LocalDate.now().toString(),
    val todayTasks: List<TaskEntity> = emptyList(),
    val reminders: List<ReminderEntity> = emptyList(),
    val journalLast7Days: List<JournalEntryEntity> = emptyList(),
    val activeContext: ActiveContextEntity? = null,
    val statusMessage: String? = null,
) {
    val completedCount: Int get() = todayTasks.count { it.isDone }
    val totalCount: Int get() = todayTasks.size
    val progressRatio: Float
        get() = if (totalCount == 0) 0f else completedCount.toFloat() / totalCount.toFloat()
}

class AdrienViewModel(application: Application) : AndroidViewModel(application) {
    private val database = AdrienDatabase.getInstance(application)
    private val backupManager = BackupManager(database)
    private val themeRepository = ThemePreferencesRepository(application)
    private val experienceRepository = ExperiencePreferencesRepository(application)
    private val hapticEngine = NativeHapticEngine(application)
    private val remindersScheduler = DailyRemindersScheduler(application)

    private val todayIso: String = LocalDate.now().toString()
    private val statusFlow = MutableStateFlow<String?>(null)
    private var humanJob: Job? = null

    private val _avatarState = MutableStateFlow(AvatarVisualState.IDLE)
    val avatarState: StateFlow<AvatarVisualState> = _avatarState.asStateFlow()

    private val _thoughtCloudText = MutableStateFlow<String?>(null)
    val thoughtCloudText: StateFlow<String?> = _thoughtCloudText.asStateFlow()

    private val _thoughtCloudRequestedByUser = MutableStateFlow(false)
    val thoughtCloudRequestedByUser: StateFlow<Boolean> = _thoughtCloudRequestedByUser.asStateFlow()

    private val _visualPreviewMode = MutableStateFlow(VisualPreviewMode.HIDDEN)
    val visualPreviewMode: StateFlow<VisualPreviewMode> = _visualPreviewMode.asStateFlow()

    private val _isExplicitListeningActive = MutableStateFlow(false)
    val isExplicitListeningActive: StateFlow<Boolean> = _isExplicitListeningActive.asStateFlow()

    private val _isAppInForeground = MutableStateFlow(true)
    val isAppInForeground: StateFlow<Boolean> = _isAppInForeground.asStateFlow()

    private val _forceReplayGreeting = MutableStateFlow(false)
    val forceReplayGreeting: StateFlow<Boolean> = _forceReplayGreeting.asStateFlow()

    private val _lastHapticResult = MutableStateFlow<HapticPlayResult?>(null)
    val lastHapticResult: StateFlow<HapticPlayResult?> = _lastHapticResult.asStateFlow()

    private val _humanReply = MutableStateFlow<HumanReply?>(null)
    val humanReply: StateFlow<HumanReply?> = _humanReply.asStateFlow()

    private val _isHumanBusy = MutableStateFlow(false)
    val isHumanBusy: StateFlow<Boolean> = _isHumanBusy.asStateFlow()

    private val visionAnalyzer: VisionAnalyzer = LocalOfflineVisionPipeline()
    private val _visionState = MutableStateFlow<VisionState>(VisionState.Idle)
    val visionState: StateFlow<VisionState> = _visionState.asStateFlow()

    val isScreenShareActive: StateFlow<Boolean> = ScreenCaptureService.isSessionActive

    private var visionJob: Job? = null
    private var consentTimeoutJob: Job? = null
    private var nextSessionId = System.currentTimeMillis()
    private var pendingConsentSessionId: Long? = null

    init {
        viewModelScope.launch {
            ScreenCaptureService.events.collect { event ->
                when (event) {
                    is ScreenCaptureEvent.FrameCaptured -> {
                        if (event.bitmap.isRecycled) {
                            _visionState.value = VisionState.Error(
                                reason = VisionAnalyzer.PROTECTED_SCREEN_MESSAGE
                            )
                            return@collect
                        }
                        _visionState.value = VisionState.Analyzing(
                            source = VisionSource.SCREEN,
                            sampledFrames = 1,
                            budgetFrames = 1,
                        )
                        val result = try {
                            visionAnalyzer.analyzeScreenBitmap(event.bitmap)
                        } finally {
                            if (!event.bitmap.isRecycled) {
                                event.bitmap.recycle()
                            }
                        }
                        result.fold(
                            onSuccess = { analysis ->
                                _visionState.value = VisionState.ResultReady(analysis)
                                setAvatarVisualState(AvatarVisualState.RESPONDING)
                                statusFlow.value = if (analysis.isProtectedScreenLikely) {
                                    VisionAnalyzer.PROTECTED_SCREEN_MESSAGE
                                } else {
                                    "Capture écran analysée."
                                }
                            },
                            onFailure = { err ->
                                _visionState.value = VisionState.Error(
                                    reason = err.message ?: "Analyse écran impossible."
                                )
                            },
                        )
                    }
                    is ScreenCaptureEvent.StoppedByUser -> {
                        if (_visionState.value is VisionState.CapturingScreen ||
                            _visionState.value is VisionState.AwaitingConsent
                        ) {
                            _visionState.value = VisionState.Idle
                        }
                        if (avatarState.value == AvatarVisualState.THINKING) {
                            setAvatarVisualState(AvatarVisualState.IDLE)
                        }
                        statusFlow.value = event.reason
                    }
                    is ScreenCaptureEvent.StoppedBySystem -> {
                        pendingConsentSessionId = null
                        consentTimeoutJob?.cancel()
                        consentTimeoutJob = null
                        _visionState.value = VisionState.StoppedBySystem(event.reason)
                        if (avatarState.value == AvatarVisualState.THINKING) {
                            setAvatarVisualState(AvatarVisualState.IDLE)
                        }
                        statusFlow.value = event.reason
                    }
                    is ScreenCaptureEvent.Error -> {
                        _visionState.value = VisionState.Error(reason = event.reason)
                        triggerHaptic(HapticActionKey.ERROR_ALERT)
                    }
                }
            }
        }
    }

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _searchFilter = MutableStateFlow(SearchFilterCategory.ALL)
    val searchFilter: StateFlow<SearchFilterCategory> = _searchFilter.asStateFlow()

    val hasVibrator: Boolean get() = hapticEngine.hasVibrator
    val hasAmplitudeControl: Boolean get() = hapticEngine.hasAmplitudeControl

    /** Flux d'expérience dédié (Haptique + Réactivité humaine — séparé de ThemeProfile). */
    val experienceSnapshot: StateFlow<ExperienceSnapshot> = experienceRepository.snapshotFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ExperienceSnapshot(),
    )

    private val memoryEntriesFlow: StateFlow<List<MemoryEntryEntity>> =
        database.memoryDao().observeAll().stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList(),
        )

    private val allTasksFlow: StateFlow<List<TaskEntity>> =
        database.taskDao().observeAllTasks().stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList(),
        )

    private val backupMetadataFlow: StateFlow<List<BackupMetadataEntity>> =
        database.backupMetadataDao().observeRecent().stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList(),
        )

    /** Flux strictement visuel (DataStore : ThemeProfile + presets + Bonjour). */
    val themeSnapshot: StateFlow<ThemePreferencesSnapshot> = themeRepository.snapshotFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ThemePreferencesSnapshot(),
    )

    val themeProfile: StateFlow<ThemeProfile> = themeSnapshot
        .map { it.activeProfile }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = ThemeProfile(),
        )

    /** Flux strictement métier (Room — inchangé). */
    val businessState: StateFlow<BusinessUiState> = combine(
        database.taskDao().observeTasksForDate(todayIso),
        database.reminderDao().observeAllReminders(),
        database.journalDao().observeLastSevenDays(),
        database.activeContextDao().observeContext(),
        statusFlow,
    ) { tasks, reminders, journal, context, status ->
        BusinessUiState(
            todayIso = todayIso,
            todayTasks = tasks,
            reminders = reminders,
            journalLast7Days = journal,
            activeContext = context,
            statusMessage = status,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = BusinessUiState(todayIso = todayIso),
    )

    /** Recherche locale multi-critères (Room v2 + Presets visuels + Sauvegardes). */
    val unifiedSearchResults: StateFlow<List<UnifiedSearchHit>> = combine(
        combine(_searchQuery, _searchFilter) { q, f -> q to f },
        combine(memoryEntriesFlow, backupMetadataFlow, allTasksFlow) { m, b, t -> Triple(m, b, t) },
        businessState,
        themeSnapshot,
    ) { (query, filter), (memory, backups, allTasks), business, theme ->
        UnifiedSearchEngine.search(
            query = query,
            category = filter,
            memoryEntries = memory,
            tasks = allTasks,
            reminders = business.reminders,
            journal = business.journalLast7Days,
            presets = theme.allPresets,
            backups = backups,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList(),
    )

    fun clearStatusMessage() {
        statusFlow.value = null
    }

    // --- Animation d'ouverture « Bonjour » ---

    fun finishGreeting() {
        _forceReplayGreeting.value = false
        viewModelScope.launch {
            themeRepository.markGreetingSeen()
        }
    }

    fun replayGreeting() {
        _forceReplayGreeting.value = true
    }

    // --- Sphère d'ondes lumineuses & nuage manga (0 bulle au démarrage, sans micro auto) ---

    fun setAppInForeground(inForeground: Boolean) {
        _isAppInForeground.value = inForeground
        if (inForeground && _visualPreviewMode.value == VisualPreviewMode.HIDDEN) {
            // Garde anti-doublon : aucune bulle affichée lorsque Adrien revient au premier plan
            _thoughtCloudRequestedByUser.value = false
            _thoughtCloudText.value = null
        }
    }

    fun shouldShowBackgroundOverlay(): Boolean =
        themeProfile.value.bubbleEnabled &&
            !_isAppInForeground.value &&
            _visionState.value !is VisionState.AwaitingConsent

    fun toggleThoughtCloudOnDemand() {
        // Si un aperçu visuel simulé est actif, l'appui court replie proprement
        if (_visualPreviewMode.value != VisualPreviewMode.HIDDEN) {
            setVisualPreviewMode(VisualPreviewMode.HIDDEN)
            return
        }
        if (!themeProfile.value.bubbleEnabled) {
            dismissThoughtCloud()
            statusFlow.value = "Bulle masquée : touche « Activer la bulle » d’abord."
            return
        }
        if (_isAppInForeground.value) {
            // Règle stricte : la bulle flottante ne s'affiche jamais dans HomeScreen au premier plan
            dismissThoughtCloud()
            statusFlow.value = "Bulle prête hors application : quitte Adrien pour l’afficher."
            return
        }
        val isCurrentlyOpen = _thoughtCloudRequestedByUser.value && !_thoughtCloudText.value.isNullOrBlank()
        if (isCurrentlyOpen || _avatarState.value == AvatarVisualState.THINKING) {
            dismissThoughtCloud()
        } else {
            _thoughtCloudRequestedByUser.value = true
            _thoughtCloudText.value = "Je suis là (micro inactif)."
            triggerHaptic(HapticActionKey.AVATAR_CLOUD)
        }
    }

    /**
     * Raccourci gestuel explicite (appui long sur la sphère uniquement).
     * Point d'accroche sûr : n'ajoute ni ne demande jamais la permission RECORD_AUDIO.
     */
    fun triggerSafeMicShortcut() {
        _visualPreviewMode.value = VisualPreviewMode.HIDDEN
        if (_avatarState.value == AvatarVisualState.LISTENING && _isExplicitListeningActive.value) {
            _avatarState.value = AvatarVisualState.IDLE
            _isExplicitListeningActive.value = false
            _thoughtCloudRequestedByUser.value = false
            _thoughtCloudText.value = null
            statusFlow.value = "Mode écoute explicite coupé."
        } else {
            _avatarState.value = AvatarVisualState.LISTENING
            _isExplicitListeningActive.value = true
            _thoughtCloudRequestedByUser.value = themeProfile.value.bubbleEnabled
            _thoughtCloudText.value = if (themeProfile.value.bubbleEnabled) {
                "Écoute demandée (micro réel hors permission)."
            } else null
            triggerHaptic(HapticActionKey.AVATAR_CLOUD)
            statusFlow.value = "Déclencheur micro explicite (aucune permission RECORD_AUDIO)."
        }
    }

    /**
     * Mode « Aperçu visuel » du Studio (simulation pure : masqué / écoute / réflexion).
     */
    fun setVisualPreviewMode(mode: VisualPreviewMode) {
        _visualPreviewMode.value = mode
        _isExplicitListeningActive.value = false
        when (mode) {
            VisualPreviewMode.HIDDEN -> {
                _avatarState.value = AvatarVisualState.IDLE
                _thoughtCloudRequestedByUser.value = false
                _thoughtCloudText.value = null
            }
            VisualPreviewMode.LISTENING -> {
                _avatarState.value = AvatarVisualState.LISTENING
                _thoughtCloudRequestedByUser.value = true
                _thoughtCloudText.value = "Aperçu écoute (micro coupé)."
            }
            VisualPreviewMode.THINKING -> {
                _avatarState.value = AvatarVisualState.THINKING
                _thoughtCloudRequestedByUser.value = true
                _thoughtCloudText.value = "Aperçu réflexion en cours…"
            }
        }
    }

    fun setAvatarVisualState(next: AvatarVisualState) {
        _avatarState.value = next
        when (next) {
            AvatarVisualState.THINKING -> {
                _isExplicitListeningActive.value = false
                _thoughtCloudText.value = "Je prépare l’essentiel…"
            }
            AvatarVisualState.LISTENING -> {
                // Jamais d'ouverture auto du nuage ni de micro sans clic explicite
                if (!_thoughtCloudRequestedByUser.value) {
                    _thoughtCloudText.value = null
                }
            }
            // Repli immédiat et automatique dès le début de la réponse ou retour au repos
            AvatarVisualState.RESPONDING, AvatarVisualState.IDLE -> {
                _isExplicitListeningActive.value = false
                _visualPreviewMode.value = VisualPreviewMode.HIDDEN
                _thoughtCloudRequestedByUser.value = false
                _thoughtCloudText.value = null
            }
        }
    }

    fun dismissThoughtCloud() {
        _isExplicitListeningActive.value = false
        _visualPreviewMode.value = VisualPreviewMode.HIDDEN
        _thoughtCloudRequestedByUser.value = false
        _thoughtCloudText.value = null
        if (_avatarState.value == AvatarVisualState.LISTENING) {
            _avatarState.value = AvatarVisualState.IDLE
        }
    }

    // --- Tâches & progression (Room) ---

    fun addTask(rawTitle: String) {
        val title = rawTitle.trim().take(160)
        if (title.isEmpty()) return
        viewModelScope.launch {
            val id = database.taskDao().upsertTask(
                TaskEntity(title = title, dueDateIso = todayIso)
            )
            database.activeContextDao().saveContext(
                ActiveContextEntity(
                    kind = "task",
                    label = title,
                    detail = "Tâche ajoutée pour aujourd’hui",
                    targetId = id.toString(),
                )
            )
            statusFlow.value = "Tâche ajoutée."
            triggerHaptic(HapticActionKey.TASK_ADDED)
        }
    }

    fun toggleTaskDone(task: TaskEntity) {
        viewModelScope.launch {
            database.taskDao().updateTask(
                task.copy(isDone = !task.isDone, updatedAtEpochMs = System.currentTimeMillis())
            )
        }
    }

    fun deferTaskToTomorrow(task: TaskEntity) {
        viewModelScope.launch {
            val tomorrowIso = LocalDate.now().plusDays(1).toString()
            database.taskDao().updateTask(
                task.copy(
                    dueDateIso = tomorrowIso,
                    deferredCount = task.deferredCount + 1,
                    updatedAtEpochMs = System.currentTimeMillis(),
                )
            )
            statusFlow.value = "Reportée à demain."
        }
    }

    // --- Rappels locaux hors ligne (report 15 min / 1 h + silence auto) ---

    fun addReminder(rawTitle: String, delayMinutes: Long = 60L) {
        val title = rawTitle.trim().take(160)
        if (title.isEmpty()) return
        viewModelScope.launch {
            val requestedMs = System.currentTimeMillis() + delayMinutes * 60_000L
            val profile = themeProfile.value
            val insertedId = database.reminderDao().upsertReminder(
                ReminderEntity(title = title, triggerAtEpochMs = requestedMs)
            )
            val effectiveMs = remindersScheduler.scheduleLocalReminder(
                reminderId = insertedId,
                title = title,
                requestedTriggerEpochMs = requestedMs,
                profile = profile,
            )
            if (effectiveMs != requestedMs) {
                database.reminderDao().snoozeReminder(insertedId, effectiveMs)
            }
            database.activeContextDao().saveContext(
                ActiveContextEntity(
                    kind = "reminder",
                    label = title,
                    detail = if (effectiveMs != requestedMs) {
                        "Silence auto actif · décalé après la nuit"
                    } else {
                        "Rappel local programmé"
                    },
                    targetId = insertedId.toString(),
                )
            )
            statusFlow.value = if (effectiveMs != requestedMs) {
                "Rappel décalé après les heures calmes."
            } else {
                "Rappel local enregistré."
            }
            triggerHaptic(HapticActionKey.REMINDER_SET)
        }
    }

    fun snoozeReminder(reminder: ReminderEntity, deltaMs: Long) {
        viewModelScope.launch {
            val baseMs = maxOf(System.currentTimeMillis(), reminder.triggerAtEpochMs)
            val requestedMs = baseMs + deltaMs
            val effectiveMs = remindersScheduler.scheduleLocalReminder(
                reminderId = reminder.id,
                title = reminder.title,
                requestedTriggerEpochMs = requestedMs,
                profile = themeProfile.value,
            )
            database.reminderDao().snoozeReminder(reminder.id, effectiveMs)
            statusFlow.value = if (deltaMs == DailyRemindersScheduler.SNOOZE_15_MIN_MS) {
                "Rappel reporté de 15 min."
            } else {
                "Rappel reporté d’1 h."
            }
        }
    }

    fun toggleReminderDone(reminder: ReminderEntity) {
        viewModelScope.launch {
            val nextDone = !reminder.isDone
            database.reminderDao().setReminderDone(reminder.id, nextDone)
            if (nextDone) remindersScheduler.cancelReminder(reminder.id)
        }
    }

    // --- Journal du soir (30 s max) & report à demain ---

    fun saveEveningJournal(summary: String, energyLevel: Int, carryOverNote: String) {
        val cleanSummary = summary.trim().take(500)
        val cleanCarryOver = carryOverNote.trim().take(240)
        if (cleanSummary.isEmpty() && cleanCarryOver.isEmpty()) return
        viewModelScope.launch {
            database.journalDao().upsertEntry(
                JournalEntryEntity(
                    dateIso = todayIso,
                    summary = cleanSummary,
                    energyLevel = energyLevel.coerceIn(1, 5),
                    carryOverNote = cleanCarryOver,
                    updatedAtEpochMs = System.currentTimeMillis(),
                )
            )
            database.activeContextDao().saveContext(
                ActiveContextEntity(
                    kind = "journal",
                    label = "Journal du soir",
                    detail = cleanSummary.ifEmpty { cleanCarryOver }.take(80),
                    targetId = todayIso,
                )
            )
            statusFlow.value = "Journal enregistré."
            triggerHaptic(HapticActionKey.JOURNAL_SAVED)
        }
    }

    fun deferNoteToTomorrow(noteText: String) {
        val clean = noteText.trim().take(160)
        if (clean.isEmpty()) return
        viewModelScope.launch {
            val tomorrowIso = LocalDate.now().plusDays(1).toString()
            database.taskDao().upsertTask(
                TaskEntity(title = clean, dueDateIso = tomorrowIso, deferredCount = 1)
            )
            statusFlow.value = "Reporté à demain."
        }
    }

    // --- Sauvegarde manuelle MÉTIER (JSON / texte — inchangé) ---

    suspend fun exportBackupJson(): String = backupManager.exportToJson()
    suspend fun exportBackupText(): String = backupManager.exportToPlainText()

    fun importBackupJson(rawJson: String) {
        viewModelScope.launch {
            val result = backupManager.importFromJson(rawJson)
            statusFlow.value = result.fold(
                onSuccess = {
                    "Sauvegarde restaurée (${it.taskCount} tâches, ${it.reminderCount} rappels, ${it.journalCount} journaux, ${it.memoryCount} mémoires)."
                },
                onFailure = { err ->
                    triggerHaptic(HapticActionKey.ERROR_ALERT)
                    "Import impossible : ${err.message ?: "format invalide"}"
                },
            )
        }
    }

    // --- Studio ThemeProfile (DataStore, isolé du métier) ---

    fun updateThemeProfile(transform: (ThemeProfile) -> ThemeProfile) {
        viewModelScope.launch {
            val next = transform(themeProfile.value).normalized()
            themeRepository.saveProfile(next)
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { themeRepository.setThemeMode(mode) }
    }

    fun setAccentPreset(preset: AccentPreset) {
        viewModelScope.launch { themeRepository.setAccent(preset) }
    }

    fun setQuietHoursEnabled(enabled: Boolean) {
        viewModelScope.launch { themeRepository.setQuietHoursEnabled(enabled) }
    }

    fun setAvatarBubbleStyle(style: AvatarBubbleStyle) {
        viewModelScope.launch { themeRepository.setAvatarBubbleStyle(style) }
    }

    fun setBubbleEnabled(enabled: Boolean) {
        if (!enabled) {
            dismissThoughtCloud()
            FloatingBubbleService.hide(getApplication())
            statusFlow.value = "Bulle désactivée."
        }
        viewModelScope.launch { themeRepository.setBubbleEnabled(enabled) }
    }

    fun extractColorsFromImage(uri: Uri) {
        viewModelScope.launch {
            val result = ImageColorExtractor.extractFromUri(getApplication(), uri)
            result.fold(
                onSuccess = { palette ->
                    themeRepository.setCustomPalette(
                        primaryHex = palette.primaryHex,
                        secondaryHex = palette.secondaryHex,
                        accentHex = palette.accentHex,
                    )
                    statusFlow.value = "Couleurs extraites de l’image."
                },
                onFailure = { err ->
                    statusFlow.value = "Extraction impossible : ${err.message ?: "image invalide"}"
                },
            )
        }
    }

    fun saveCurrentAsPreset(name: String) {
        viewModelScope.launch {
            themeRepository.saveCustomPreset(name, themeProfile.value)
            statusFlow.value = "Profil visuel sauvegardé."
        }
    }

    fun applyPreset(preset: ThemePreset) {
        viewModelScope.launch {
            themeRepository.saveProfile(preset.profile.copy(hasSeenGreeting = true))
            statusFlow.value = "Profil « ${preset.name} » appliqué."
        }
    }

    fun deletePreset(presetId: String) {
        viewModelScope.launch {
            themeRepository.deleteCustomPreset(presetId)
            statusFlow.value = "Profil supprimé."
        }
    }

    fun exportThemeBundleJson(): String {
        val snap = themeSnapshot.value
        return ThemeProfileCodec.exportBundleJson(snap.activeProfile, snap.customPresets)
    }

    fun importThemeBundleJson(rawJson: String) {
        viewModelScope.launch {
            val result = ThemeProfileCodec.importBundleJson(rawJson)
            result.fold(
                onSuccess = { (profile, presets) ->
                    themeRepository.importBundle(profile, presets)
                    statusFlow.value = "ThemeProfile importé (${presets.size} profils)."
                },
                onFailure = { err ->
                    triggerHaptic(HapticActionKey.ERROR_ALERT)
                    statusFlow.value = "Import thème impossible : ${err.message ?: "format invalide"}"
                },
            )
        }
    }

    // --- Studio Haptique (DataStore expérience séparé + VibrationEffect) ---

    private fun isNightOrQuietNow(): Boolean {
        val profile = themeProfile.value
        val quietNow = QuietHoursPolicy.isWithinQuietHours(System.currentTimeMillis(), profile)
        return quietNow
    }

    fun triggerHaptic(action: HapticActionKey) {
        val res = hapticEngine.playForAction(
            action = action,
            settings = experienceSnapshot.value.haptic,
            themeProfile = themeProfile.value,
            isNightUi = isNightOrQuietNow(),
        )
        _lastHapticResult.value = res
    }

    fun testHapticPattern(pattern: HapticPattern) {
        val res = hapticEngine.playPattern(
            pattern = pattern,
            settings = experienceSnapshot.value.haptic,
            themeProfile = themeProfile.value,
            isNightUi = isNightOrQuietNow(),
        )
        _lastHapticResult.value = res
        statusFlow.value = res.reason
    }

    fun stopHaptic() {
        hapticEngine.cancel()
        _lastHapticResult.value = HapticPlayResult(played = false, reason = "Vibration arrêtée.")
    }

    fun updateHapticSettings(transform: (HapticSettings) -> HapticSettings) {
        viewModelScope.launch {
            experienceRepository.saveHapticSettings(transform(experienceSnapshot.value.haptic))
        }
    }

    fun saveCustomHapticPattern(name: String, segments: List<HapticSegment>) {
        viewModelScope.launch {
            val saved = experienceRepository.saveCustomPattern(name, segments)
            statusFlow.value = "Motif « ${saved.name} » sauvegardé."
        }
    }

    fun deleteCustomHapticPattern(patternId: String) {
        viewModelScope.launch {
            experienceRepository.deleteCustomPattern(patternId)
            statusFlow.value = "Motif supprimé."
        }
    }

    fun bindHapticAction(action: HapticActionKey, patternId: String) {
        viewModelScope.launch {
            experienceRepository.bindAction(action, patternId)
        }
    }

    // --- Réactivité humaine locale & interruption immédiate ---

    fun updateHumanSettings(transform: (HumanReactivitySettings) -> HumanReactivitySettings) {
        viewModelScope.launch {
            experienceRepository.saveHumanSettings(transform(experienceSnapshot.value.human))
        }
    }

    fun sendHumanTest(rawInput: String) {
        humanJob?.cancel()
        val settings = experienceSnapshot.value.human
        val reply = HumanReactivityEngine.analyzeAndRespond(rawInput, settings)
        _isHumanBusy.value = true
        setAvatarVisualState(AvatarVisualState.THINKING)
        humanJob = viewModelScope.launch {
            delay(reply.delayMs)
            _humanReply.value = reply
            _isHumanBusy.value = false
            // Repli immédiat du nuage manga dès le début de la réponse
            setAvatarVisualState(AvatarVisualState.RESPONDING)
        }
    }

    fun interruptHuman() {
        humanJob?.cancel()
        humanJob = null
        _isHumanBusy.value = false
        hapticEngine.cancel()
        _isExplicitListeningActive.value = false
        _visualPreviewMode.value = VisualPreviewMode.HIDDEN
        _thoughtCloudRequestedByUser.value = false
        _thoughtCloudText.value = null
        setAvatarVisualState(AvatarVisualState.IDLE)
        triggerHaptic(HapticActionKey.INTERRUPTED)
        statusFlow.value = "Interrompu immédiatement."
    }

    // --- Recherche élargie & Mémoire structurée (Room v2) ---

    fun onSearchQueryChange(query: String) {
        _searchQuery.value = query.take(120)
    }

    fun onSearchFilterChange(filter: SearchFilterCategory) {
        _searchFilter.value = filter
    }

    fun saveMemoryEntry(
        kind: MemoryEntryKind,
        rawTitle: String,
        rawContent: String,
        rawTags: String,
        rawResolution: String,
    ) {
        val title = rawTitle.trim().take(160)
        if (title.isEmpty()) return
        viewModelScope.launch {
            val existing = if (kind == MemoryEntryKind.ERROR_SEEN) {
                database.memoryDao().findByKindAndTitle(kind.name, title)
            } else null

            if (existing != null) {
                database.memoryDao().update(
                    existing.copy(
                        content = rawContent.trim().ifBlank { existing.content }.take(800),
                        tags = rawTags.trim().ifBlank { existing.tags }.take(120),
                        resolution = rawResolution.trim().ifBlank { existing.resolution }.take(400),
                        occurrences = existing.occurrences + 1,
                        updatedAtEpochMs = System.currentTimeMillis(),
                    )
                )
                statusFlow.value = "Erreur déjà vue (${existing.occurrences + 1}×)."
            } else {
                database.memoryDao().upsert(
                    MemoryEntryEntity(
                        kind = kind.name,
                        title = title,
                        content = rawContent.trim().take(800),
                        tags = rawTags.trim().take(120),
                        resolution = rawResolution.trim().take(400),
                        isResolved = rawResolution.isNotBlank() && kind == MemoryEntryKind.DECISION,
                        occurrences = 1,
                    )
                )
                statusFlow.value = "${kind.label} enregistré(e)."
            }
        }
    }

    fun toggleMemoryResolved(entry: MemoryEntryEntity) {
        viewModelScope.launch {
            database.memoryDao().update(
                entry.copy(
                    isResolved = !entry.isResolved,
                    updatedAtEpochMs = System.currentTimeMillis(),
                )
            )
        }
    }

    fun deleteMemoryEntry(id: Long) {
        viewModelScope.launch {
            database.memoryDao().deleteById(id)
            statusFlow.value = "Entrée supprimée."
        }
    }

    fun recordHtmlExport(filename: String) {
        viewModelScope.launch {
            database.backupMetadataDao().insert(
                BackupMetadataEntity(
                    kind = "EXPORT_HTML",
                    label = "Export bac à sable ($filename)",
                    summary = "Aperçu HTML/JS autonome exporté hors ligne",
                )
            )
            statusFlow.value = "Export .html consigné."
        }
    }

    // --- Pipeline Vision unifié (9 états, jetons à usage unique, annulation propre) ---

    fun analyzePhoto(uri: Uri) {
        visionJob?.cancel()
        visionJob = viewModelScope.launch {
            _visionState.value = VisionState.Analyzing(
                source = VisionSource.PHOTO,
                sampledFrames = 1,
                budgetFrames = 1,
            )
            setAvatarVisualState(AvatarVisualState.THINKING)
            try {
                val result = visionAnalyzer.analyzePhoto(getApplication(), uri)
                result.fold(
                    onSuccess = { analysis ->
                        _visionState.value = VisionState.ResultReady(analysis)
                        setAvatarVisualState(AvatarVisualState.RESPONDING)
                    },
                    onFailure = { err ->
                        _visionState.value = if (err is SecurityException) {
                            VisionState.PermissionDenied(
                                err.message ?: "Accès à la photo révoqué ou expiré."
                            )
                        } else {
                            VisionState.Error(reason = err.message ?: "Analyse photo impossible.")
                        }
                        setAvatarVisualState(AvatarVisualState.IDLE)
                        triggerHaptic(HapticActionKey.ERROR_ALERT)
                    },
                )
            } catch (ce: CancellationException) {
                throw ce
            }
        }
    }

    fun analyzeVideo(uri: Uri) {
        visionJob?.cancel()
        visionJob = viewModelScope.launch {
            val budget = VisionAnalyzer.MAX_VIDEO_FRAMES
            _visionState.value = VisionState.SamplingVideo(sampled = 0, budget = budget)
            setAvatarVisualState(AvatarVisualState.THINKING)
            try {
                val result = visionAnalyzer.analyzeVideo(
                    context = getApplication(),
                    uri = uri,
                    maxFrames = budget,
                    onProgress = { sampled, total ->
                        _visionState.value = VisionState.SamplingVideo(sampled = sampled, budget = total)
                    },
                )
                result.fold(
                    onSuccess = { analysis ->
                        _visionState.value = VisionState.ResultReady(analysis)
                        setAvatarVisualState(AvatarVisualState.RESPONDING)
                    },
                    onFailure = { err ->
                        _visionState.value = if (err is SecurityException) {
                            VisionState.PermissionDenied(
                                err.message ?: "Accès à la vidéo révoqué ou expiré."
                            )
                        } else {
                            VisionState.Error(reason = err.message ?: "Analyse vidéo impossible.")
                        }
                        setAvatarVisualState(AvatarVisualState.IDLE)
                        triggerHaptic(HapticActionKey.ERROR_ALERT)
                    },
                )
            } catch (ce: CancellationException) {
                throw ce
            }
        }
    }

    /**
     * Démarre une attente de consentement MediaProjection avec jeton monotone unique
     * et timeout automatique (30 s -> retour silencieux à Idle).
     */
    fun beginScreenShareConsent(): Long {
        consentTimeoutJob?.cancel()
        visionJob?.cancel()
        val sessionId = ++nextSessionId
        pendingConsentSessionId = sessionId
        _visionState.value = VisionState.AwaitingConsent
        consentTimeoutJob = viewModelScope.launch {
            delay(CONSENT_TIMEOUT_MS)
            if (pendingConsentSessionId == sessionId && _visionState.value is VisionState.AwaitingConsent) {
                pendingConsentSessionId = null
                _visionState.value = VisionState.Idle
            }
        }
        return sessionId
    }

    fun onScreenShareConsentResult(resultCode: Int, data: Intent?) {
        consentTimeoutJob?.cancel()
        consentTimeoutJob = null
        val sessionId = pendingConsentSessionId
        pendingConsentSessionId = null

        // Protection contre jeton périmé / double callback / rotation sans session active
        if (sessionId == null) {
            if (_visionState.value is VisionState.AwaitingConsent) {
                _visionState.value = VisionState.Idle
            }
            return
        }

        // Choix confirmé : annulation boîte système -> retour silencieux à Idle (zéro boucle)
        if (resultCode != Activity.RESULT_OK || data == null) {
            _visionState.value = VisionState.Idle
            setAvatarVisualState(AvatarVisualState.IDLE)
            return
        }

        _visionState.value = VisionState.CapturingScreen
        setAvatarVisualState(AvatarVisualState.THINKING)
        ScreenCaptureService.start(getApplication(), resultCode, data, sessionId)
    }

    fun onNotificationPermissionDenied() {
        statusFlow.value = "Notifications désactivées : la bannière de partage peut être masquée."
    }

    fun onScreenShareSecurityError(reason: String) {
        consentTimeoutJob?.cancel()
        consentTimeoutJob = null
        pendingConsentSessionId = null
        _visionState.value = VisionState.PermissionDenied(reason)
        setAvatarVisualState(AvatarVisualState.IDLE)
    }

    fun invalidatePendingConsent() {
        consentTimeoutJob?.cancel()
        consentTimeoutJob = null
        pendingConsentSessionId = null
        if (_visionState.value is VisionState.AwaitingConsent) {
            _visionState.value = VisionState.Idle
        }
    }

    fun cancelVisionWork() {
        visionJob?.cancel()
        visionJob = null
        consentTimeoutJob?.cancel()
        consentTimeoutJob = null
        pendingConsentSessionId = null
        if (!isScreenShareActive.value) {
            _visionState.value = VisionState.Idle
            setAvatarVisualState(AvatarVisualState.IDLE)
            statusFlow.value = "Analyse annulée."
        }
    }

    fun requestScreenRefresh() {
        if (!isScreenShareActive.value) {
            statusFlow.value = "Aucune session de partage active."
            return
        }
        _visionState.value = VisionState.CapturingScreen
        ScreenCaptureService.requestSnapshot(getApplication())
    }

    fun stopScreenShare() {
        visionJob?.cancel()
        visionJob = null
        consentTimeoutJob?.cancel()
        consentTimeoutJob = null
        pendingConsentSessionId = null
        ScreenCaptureService.stop(getApplication())
        if (_visionState.value is VisionState.CapturingScreen ||
            _visionState.value is VisionState.AwaitingConsent ||
            _visionState.value is VisionState.Analyzing
        ) {
            _visionState.value = VisionState.Idle
        }
        setAvatarVisualState(AvatarVisualState.IDLE)
    }

    fun clearVisionResult() {
        cancelVisionWork()
        if (!isScreenShareActive.value) {
            _visionState.value = VisionState.Idle
        }
    }

    override fun onCleared() {
        visionJob?.cancel()
        consentTimeoutJob?.cancel()
        pendingConsentSessionId = null
        super.onCleared()
    }

    companion object {
        private const val CONSENT_TIMEOUT_MS = 30_000L
    }
}
