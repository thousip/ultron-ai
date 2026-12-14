package com.ultron.app.core

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.BatteryManager
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ultron.app.actions.ActionExecutor
import com.ultron.app.actions.Command
import com.ultron.app.actions.CommandRouter
import com.ultron.app.actions.Confirm
import com.ultron.app.actions.Contact
import com.ultron.app.actions.SafetyGate
import com.ultron.app.anim.ReplyCategory
import com.ultron.app.brain.BrainRouter
import com.ultron.app.brain.CompanionBrain
import com.ultron.app.cloud.CloudClient
import com.ultron.app.cloud.CloudTarget
import com.ultron.app.cloud.ProviderKind
import com.ultron.app.cloud.Providers
import com.ultron.app.diag.DiagLog
import com.ultron.app.cloud.GeminiRequest
import com.ultron.app.cloud.SecretStore
import com.ultron.app.launcher.CrashLog
import com.ultron.app.launcher.LauncherMode
import com.ultron.app.memory.MemoryRules
import com.ultron.app.panels.NotifListener
import com.ultron.app.screen.ScreenReaderService
import com.ultron.app.screen.ScreenRules
import com.ultron.app.panels.PanelSource
import com.ultron.app.panels.TaskItem
import com.ultron.app.panels.TaskStore
import com.ultron.app.wake.WakeBus
import com.ultron.app.wake.WakeModel
import com.ultron.app.wake.WakeService
import com.ultron.app.wake.WakeWord
import com.ultron.app.character.CharacterRepository
import com.ultron.app.character.ToonFilter
import com.ultron.app.conversation.ConversationStore
import com.ultron.app.voice.SpeechInput
import com.ultron.app.voice.SpeechOutput
import com.ultron.app.voice.VoiceCheck
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

/** Holds everything the screens show. The UI only reads [ui] and calls these functions. */
class UltronViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = Prefs(app)
    private val repo = CharacterRepository(app)
    private val history = ConversationStore(app)
    private val actions = ActionExecutor(app)
    private val secrets = SecretStore(app)
    private val cloud = CloudClient()
    private val wakeModel = WakeModel(app)
    private val panels = PanelSource(app)
    private val taskStore = TaskStore(app)
    private val launcher = LauncherMode(app)
    private val _ui = MutableStateFlow(
        UiState(
            muted = prefs.muted, lang = prefs.lang, onlineSpeech = prefs.onlineSpeech,
            cloudAi = prefs.cloudAi && secrets.hasKey(), hasGeminiKey = secrets.hasKey(), geminiModel = prefs.geminiModel,
            geminiFallback = prefs.geminiFallback, backupKind = ProviderKind.entries.firstOrNull { it.name == prefs.backupProvider },
            backupModel = prefs.backupModel,
            filesFolder = prefs.filesFolder.takeIf { it.isNotBlank() }?.let { Uri.decode(it).substringAfterLast(':').substringAfterLast('/').ifBlank { "chosen folder" } },
            devRepo = prefs.devRepo,
            onlineResearch = prefs.onlineResearch,
            announce = com.ultron.app.notify.Announcer.settings(prefs), announceLang = prefs.announceLang, announceRepeatSec = prefs.announceRepeatSec,
            phoneControl = prefs.phoneControl, handsFree = prefs.handsFree, wakeAck = prefs.wakeAck, onlineFirst = prefs.onlineFirst,
            wakeSensitivity = WakeWord.Sensitivity.entries.firstOrNull { it.name == prefs.wakeSensitivity } ?: WakeWord.Sensitivity.NORMAL,
            wakeEnabled = prefs.wakeEnabled, wakeScreenOnly = prefs.wakeScreenOnly, wakeModelReady = wakeModel.ready(), selectedId = prefs.selectedCharacter,
            animIntensity = prefs.animIntensity, animSpeed = prefs.animSpeed,
        ),
    )
    val ui: StateFlow<UiState> = _ui.asStateFlow()

    private var moodJob: Job? = null
    /** Increases with every message you send, "new conversation" and "clear": a slower, older answer is then dropped. */
    @Volatile private var turnSeq = 0L
    @Volatile private var busyTurn = -1L
    private var lastInput = ""
    private var lastInputAt = 0L
    private var screenForgetJob: Job? = null
    private var toonResult: android.graphics.Bitmap? = null

    /** Set when ULTRON should start listening as soon as it stops speaking (wake "Yes?", hands-free). */
    @Volatile private var listenAfterSpeech = false
    private var chainJob: Job? = null

    private val speechOut = SpeechOutput(app) { speaking ->
        com.ultron.app.notify.Announcer.appSpeaking = speaking   // announcements wait while ULTRON talks
        _ui.update { it.copy(speaking = speaking) }
        // The "Sonu" listener lets go of the mic while ULTRON talks, so it never hears ULTRON's own voice.
        if (speaking && _ui.value.wakeRunning) WakeBus.requestPause()
        if (!speaking) {
            if (listenAfterSpeech) {
                listenAfterSpeech = false   // the mic button's own handshake takes the mic next (no resume here)
                viewModelScope.launch { delay(200); if (!_ui.value.listening && WakeBus.appVisible) micTap() }
            } else {
                if (_ui.value.wakeRunning && !_ui.value.listening) WakeBus.requestResume()
                settleToIdle(2500)
            }
        }
    }

    private val speechIn = SpeechInput(app, object : SpeechInput.Listener {
        override fun onListening() = _ui.update { it.copy(listening = true, state = CharacterState.LISTENING) }
        override fun onLevel(level: Float) = _ui.update { it.copy(level = level) }
        override fun onPartial(text: String) = _ui.update { it.copy(partial = text) }
        override fun onFinal(text: String) {
            _ui.update { it.copy(listening = false, partial = "", level = 0f) }
            WakeBus.requestResume()
            handleUserText(text)
        }
        override fun onError(message: String, code: Int) {
            _ui.update { it.copy(listening = false, partial = "", level = 0f) }
            WakeBus.requestResume()
            showMood(CharacterState.ERROR, 2500)
            showMessage(message)
        }
        override fun onStatus(message: String) = showMessage(message)
    })

    // Feature 20 (declared before init: Kotlin runs initializers in order)
    private val agents = com.ultron.app.agents.AgentScheduler()
    private var agentLoop: Job? = null

    // SONU Core bridge (declared before init: Kotlin runs initializers in order)
    private val coreStore = com.ultron.app.sonucore.CoreStore(app)
    private var coreLoop: Job? = null

    init {
        actions.onLaunched = { pkg -> viewModelScope.launch { saveLibrary(com.ultron.app.apps.AppLibraryRules.opened(_ui.value.library, pkg)) } }
        loadApps()
        // Feature 20: agents that were running when ULTRON was last closed start again (fresh run counts).
        prefs.agentKeys.mapNotNull { k -> com.ultron.app.agents.AgentScheduler.CATALOGUE.firstOrNull { it.key == k } }
            .forEach { agents.start(it, System.currentTimeMillis() + 60_000) }
        if (agents.active().isNotEmpty()) ensureAgentLoop()
        viewModelScope.launch { WakeBus.status.collect { st -> _ui.update { it.copy(wakeStatus = st) } } }
        viewModelScope.launch { WakeBus.running.collect { r -> _ui.update { it.copy(wakeRunning = r) } } }
        // "Sonu" heard: start normal listening (the service has already freed the microphone).
        viewModelScope.launch {
            WakeBus.wakes.collect {
                val s = _ui.value
                if (s.listening || !hasMic()) { WakeBus.requestResume(); return@collect }
                // Feature 01: a short spoken "Yes?", then listen (the mic opens after it finished speaking).
                if (prefs.wakeAck && !s.muted) {
                    listenAfterSpeech = true
                    val err = speechOut.speak(if (s.lang == VoiceLang.TELUGU) "చెప్పు?" else "Yes?", s.lang == VoiceLang.TELUGU)
                    if (err != null) { listenAfterSpeech = false; delay(300); micTap() }
                } else { delay(300); micTap() }
            }
        }
        refreshMemories()
        // SONU Core: load the task history and resume following unfinished tasks (restart recovery).
        _ui.update { it.copy(coreUrl = prefs.coreUrl, coreHasToken = coreStore.hasToken(), coreTasks = coreStore.load()) }
        ensureCoreLoop()
        _ui.update { it.copy(backupHasKey = it.backupKind?.let { k -> secrets.hasKey(k.secretName) } ?: false) }
        // Diagnostics: refresh the in-memory log on screen while Settings is open.
        viewModelScope.launch {
            var seen = -1
            while (true) {
                if (_ui.value.settingsOpen && DiagLog.version != seen) { seen = DiagLog.version; refreshDiag() }
                delay(1000)
            }
        }
        logExitReasons()
        val missing = wakeModel.missing()
        if (missing.size in 1 until WakeWord.REQUIRED_FILES.size) DiagLog.add(DiagLog.Cat.WAKE, "Model incomplete: ${missing.size} file(s) missing")
        // Home button while ULTRON is the launcher: close everything and show the character.
        viewModelScope.launch {
            AppEvents.home.collect {
                _ui.update {
                    it.copy(settingsOpen = false, studioOpen = false, chatOpen = false, expandedPanel = null, drawerOpen = false, homeSeq = it.homeSeq + 1)
                }
            }
        }
        viewModelScope.launch { ScreenReaderService.enabled.collect { e -> _ui.update { it.copy(screenEnabled = e) } } }
        // You pressed the accessibility shortcut in another app: say what was read (offline), and forget it after 5 minutes.
        viewModelScope.launch {
            ScreenReaderService.snapshot.collect { snap ->
                _ui.update { it.copy(screenReadAt = snap?.time ?: 0) }
                screenForgetJob?.cancel()
                if (snap != null && System.currentTimeMillis() - snap.time < 10_000) {
                    val te = _ui.value.lang == VoiceLang.TELUGU
                    respond(ScreenRules.describe(snap, te), te, CharacterState.EXPLAINING, ReplyCategory.INFO)
                }
                if (snap != null) screenForgetJob = viewModelScope.launch { delay(ScreenRules.FRESH_MS); ScreenReaderService.snapshot.value = null }
            }
        }
        viewModelScope.launch { NotifListener.items.collect { n -> _ui.update { it.copy(notifs = n) } } }
        viewModelScope.launch { NotifListener.connected.collect { refreshPanels() } }
        // Restart the wake word at app start if you left it on (allowed: ULTRON is on screen now).
        if (prefs.wakeEnabled && wakeModel.ready() && hasMic()) startWakeService()
        viewModelScope.launch {
            val msgs = withContext(Dispatchers.IO) { history.load() }
            _ui.update { it.copy(messages = msgs) }
            refreshCharacters()
            selectCharacter(prefs.selectedCharacter, announce = false)
        }
        viewModelScope.launch {
            while (true) {
                val info = withContext(Dispatchers.IO) { readDevice(getApplication()) }
                _ui.update { it.copy(device = info) }
                refreshPanels()
                delay(30_000)
            }
        }
    }

    // ---------- screens ----------
    fun setState(s: CharacterState) { moodJob?.cancel(); _ui.update { it.copy(state = s, cue = AnimCue(it.cue.seq + 1)) } }
    fun togglePanels() { _ui.update { it.copy(panelsOpen = !it.panelsOpen) }; refreshPanels() }
    fun expandPanel(p: PanelId?) { _ui.update { it.copy(expandedPanel = p) }; if (p != null) refreshPanels() }
    fun openSettings(open: Boolean) = _ui.update { it.copy(settingsOpen = open) }
    fun openStudio(open: Boolean) = _ui.update {
        it.copy(studioOpen = open, settingsOpen = false, studioPreview = if (open) it.layers else null)
    }
    fun openChat(open: Boolean) = _ui.update { it.copy(chatOpen = open) }
    fun showMessage(m: String?) = _ui.update { it.copy(message = m) }

    // ---------- voice ----------
    /** Mic button. Speaking → stop and listen (interrupt). Listening → stop. Otherwise start listening. */
    fun micTap() {
        val s = _ui.value
        when {
            s.listening -> {
                speechIn.stop()
                _ui.update { it.copy(listening = false, partial = "", level = 0f, state = CharacterState.IDLE) }
                WakeBus.requestResume()
            }
            else -> {
                if (s.speaking) speechOut.stop()
                moodJob?.cancel()
                _ui.update { it.copy(listening = true, partial = "", state = CharacterState.LISTENING) }
                if (s.wakeRunning) {
                    // Handshake: ask the wake-word listener to let go of the microphone and WAIT until it has
                    // (instead of guessing with a fixed delay). It resumes when listening ends.
                    WakeBus.requestPause()
                    viewModelScope.launch {
                        val freed = withTimeoutOrNull(1500) { WakeBus.micFree.first { it } } != null
                        if (!freed) DiagLog.add(DiagLog.Cat.VOICE, "Wake service didn't release the mic within 1.5 s")
                        if (_ui.value.listening) speechIn.start(s.lang.tag, s.onlineSpeech)
                    }
                } else {
                    speechIn.start(s.lang.tag, s.onlineSpeech)
                }
            }
        }
    }

    fun micPermissionDenied(permanently: Boolean) {
        showMood(CharacterState.ERROR, 2500)
        showMessage(
            if (permanently) "Microphone is blocked. Open App info → Permissions → Microphone → Allow."
            else "Without the microphone, I can't hear you. You can still type to me in 💬.",
        )
    }

    fun micExplained(): Boolean = prefs.micExplained
    fun setMicExplained() { prefs.micExplained = true }

    fun setLang(l: VoiceLang) { prefs.lang = l; _ui.update { it.copy(lang = l) } }
    fun toggleLang() = setLang(if (_ui.value.lang == VoiceLang.ENGLISH) VoiceLang.TELUGU else VoiceLang.ENGLISH)

    fun toggleMute() {
        val m = !_ui.value.muted
        prefs.muted = m
        if (m) speechOut.stop()
        _ui.update { it.copy(muted = m) }
    }

    fun setOnlineSpeech(on: Boolean) {
        prefs.onlineSpeech = on
        _ui.update { it.copy(onlineSpeech = on) }
        showMessage(if (on) "Online speech ON: your voice may be sent to Google for recognition." else "Online speech OFF: recognition stays on this phone.")
    }

    fun stopSpeech() = speechOut.stop()

    fun replay() {
        val last = _ui.value.lastReply ?: return showMessage("Nothing to replay yet.")
        if (_ui.value.muted) return showMessage("ULTRON is muted. Tap 🔇 to unmute.")
        speechOut.speak(last.text, last.telugu)?.let { showMessage(it) }
    }

    fun runVoiceCheck() {
        val ctx = getApplication<Application>()
        _ui.update { it.copy(voiceCheck = VoiceCheck.basics(ctx) + speechOut.report()) }
        VoiceCheck.onDeviceLanguages(ctx) { line -> _ui.update { it.copy(voiceCheck = it.voiceCheck + line) } }
    }

    fun downloadSpeechModel() = showMessage(speechIn.downloadOnDeviceModel(_ui.value.lang.tag))

    // ---------- conversation ----------
    /**
     * The ONE entry point for everything you say or type: chat box, mic button, "Sonu" wake word, hands-free.
     * Phone commands run locally (CommandRouter → SafetyGate → ActionExecutor). Everything else goes through
     * BrainRouter: a real offline answer, Gemini (with this conversation's context), or an honest explanation.
     */
    fun handleUserText(raw: String) {
        // "Sonu, explain …" typed or heard: the wake word is not part of the question.
        if (raw.isBlank()) return
        val text = BrainRouter.stripWake(raw)
        if (text.isEmpty()) {   // only "Sonu": answer instead of asking anyone
            val te = _ui.value.lang == VoiceLang.TELUGU
            addMessage(ChatMessage(Role.USER, raw.trim(), System.currentTimeMillis(), te))
            return respond(if (te) "చెప్పు, వింటున్నాను." else "Yes? I'm here.", te, CharacterState.GREETING, ReplyCategory.GREETING)
        }
        val now = System.currentTimeMillis()
        // A double tap on Send (or the same words recognised twice) is ignored instead of asked twice.
        if (text == lastInput && now - lastInputAt < 2000) return
        lastInput = text; lastInputAt = now
        val turn = ++turnSeq
        val userTe = CompanionBrain.isTelugu(text)
        val question = CompanionBrain.isQuestion(text)
        val lastAnswer = _ui.value.lastReply?.text
        addMessage(ChatMessage(Role.USER, text, now, userTe))
        // A yes/no answer to a waiting confirmation.
        if (_ui.value.pendingAction != null) {
            when {
                Confirm.isYes(text) -> return confirmAction()
                Confirm.isNo(text) -> return cancelAction()
            }
        }
        moodJob?.cancel()
        _ui.update { it.copy(state = CharacterState.THINKING, cue = AnimCue(it.cue.seq + 1, null, question)) }
        com.ultron.app.diag.LaunchDiag.command(text)
        setPhase(com.ultron.app.actions.AgentPhase.UNDERSTANDING)
        val cmd = CommandRouter.parse(text)
        viewModelScope.launch {
            if (cmd != null) {
                delay(250)
                dispatch(cmd, userTe, question, lastAnswer)
            } else if (!translateIntent(text, userTe, question, lastAnswer, turn)) {
                setPhase(com.ultron.app.actions.AgentPhase.IDLE)
                converse(text, userTe, question, turn)
            }
        }
    }

    /** Runs a parsed command (spoken, typed, or translated by D21). */
    private suspend fun dispatch(cmd: Command, userTe: Boolean, question: Boolean, lastAnswer: String?) {
        when (cmd) {
            Command.StopAll -> stopAll(userTe)
            Command.EmergencyStop -> emergencyStop()
            is Command.HandsFree -> { setHandsFree(cmd.on); respond(
                if (cmd.on) (if (userTe) "హ్యాండ్స్-ఫ్రీ ఆన్. ప్రతి జవాబు తర్వాత వింటాను. ఆపడానికి \"ఆపు\" అను." else "Hands-free is on. I'll listen again after each reply. Say \"stop\" to end.")
                else (if (userTe) "హ్యాండ్స్-ఫ్రీ ఆఫ్." else "Hands-free is off."), userTe, CharacterState.SUCCESS, ReplyCategory.ACTION_DONE) }
            is Command.RoutineRun -> {
                val steps = actions.features.routines.get(cmd.name)
                val parsed = steps?.let { CommandRouter.parse(it) }
                if (parsed == null) respond(if (userTe) "\"${cmd.name}\" అనే రొటీన్ లేదు." else "There's no routine called \"${cmd.name}\". Say \"list my routines\".",
                    userTe, CharacterState.ERROR, ReplyCategory.ACTION_FAILED)
                else runCommand(parsed, userTe, question, lastAnswer)
            }
            is Command.SuggestReply -> suggestReply(cmd.who, userTe)
            is Command.CameraLook -> cameraLook(cmd.question, userTe)
            is Command.AgentStart -> agentStart(cmd.name, userTe)
            is Command.AgentStop -> agentStop(cmd.name, userTe)
            Command.AgentStopAll -> { val n = agents.cancelAll(System.currentTimeMillis()); saveAgents()
                respond(if (userTe) "$n ఏజెంట్లు ఆపేశాను." else "Stopped $n agent${if (n == 1) "" else "s"}.", userTe, CharacterState.SUCCESS, ReplyCategory.ACTION_DONE) }
            Command.AgentStatus -> agentStatus(userTe)
            Command.AgentLog -> respond(agents.log().take(6).joinToString(". ") { "${it.agent}: ${it.text}" }.ifEmpty { "The agent log is empty." },
                false, CharacterState.EXPLAINING, ReplyCategory.INFO)
            is Command.Compose -> compose(cmd, userTe)
            is Command.Translate -> translate(cmd, userTe)
            is Command.DevAsk -> devAsk(cmd.text, userTe)
            is Command.DevTask -> devTask(cmd.text, userTe)
            is Command.CoreRun -> coreRun(cmd.objective, userTe)
            Command.CoreStatus -> coreStatus(userTe)
            Command.CoreCancel -> coreCancel(userTe)
            Command.CoreHistory -> respond(com.ultron.app.sonucore.CoreRules.historyText(_ui.value.coreTasks, userTe), userTe, CharacterState.EXPLAINING, ReplyCategory.INFO)
            Command.CoreCheck -> coreCheck(userTe)
            Command.DevWatchBuild -> watchBuild(userTe)
            is Command.PickReply -> {
                val d = replyDraft
                val text = d?.options?.getOrNull(cmd.n - 1)
                if (d == null || text == null) respond(if (userTe) "ముందు \"reply to <పేరు>\" అని అడుగు." else "Ask me \"reply to <name>\" first, then pick 1, 2 or 3.",
                    userTe, CharacterState.EXPLAINING, ReplyCategory.INFO)
                else runCommand(Command.Message(d.who, text, d.whatsapp), userTe, question, lastAnswer)
            }
            is Command.ReminderAdd -> if (needsNotificationPermission()) {
                retryAfterPermission = { viewModelScope.launch { runCommand(cmd, userTe, question, lastAnswer) } }
                _ui.update { it.copy(permissionRequest = android.Manifest.permission.POST_NOTIFICATIONS) }
                respond(if (userTe) "రిమైండర్ చూపించడానికి నోటిఫికేషన్ అనుమతి కావాలి." else "To show reminders I need permission to post notifications.",
                    userTe, CharacterState.EXPLAINING, ReplyCategory.CONFIRM)
            } else runCommand(cmd, userTe, question, lastAnswer)
            Command.CallLastMissed -> {
                val n = com.ultron.app.panels.NotifListener.items.value.filter { com.ultron.app.features.NotifRules.isCall(it) }.maxByOrNull { it.time }
                val who = n?.let { com.ultron.app.notify.AnnounceRules.caller(it) }
                when {
                    !com.ultron.app.panels.NotifListener.connected.value -> respond(if (userTe) "మిస్డ్ కాల్స్ చూడటానికి నోటిఫికేషన్ యాక్సెస్ కావాలి." else
                        "I need Notification access to see missed calls (Alerts panel → Allow).", userTe, CharacterState.EXPLAINING, ReplyCategory.ACTION_FAILED)
                    who == null -> respond(if (userTe) "మిస్డ్ కాల్ నోటిఫికేషన్ ఏదీ లేదు." else "I don't see a missed-call notification with a name or number.",
                        userTe, CharacterState.EXPLAINING, ReplyCategory.ACTION_FAILED)
                    else -> runCommand(Command.Call(who), userTe, question, lastAnswer)   // the normal confirmed call flow
                }
            }
            is Command.ContactLookup -> if (!actions.hasContactsPermission()) {
                retryAfterPermission = { viewModelScope.launch { runCommand(cmd, userTe, question, lastAnswer) } }
                _ui.update { it.copy(permissionRequest = android.Manifest.permission.READ_CONTACTS) }
                respond(if (userTe) "కాంటాక్ట్స్ చదవడానికి అనుమతి కావాలి." else "To look up ${cmd.who}, I need permission to read your contacts. They stay on this phone.",
                    userTe, CharacterState.EXPLAINING, ReplyCategory.CONFIRM)
            } else runCommand(cmd, userTe, question, lastAnswer)
            else -> runCommand(cmd, userTe, question, lastAnswer)
        }
    }

    /**
     * D21 intent translator: a request that LOOKS like a phone action but the offline parser didn't understand is
     * rephrased by Cloud AI into ULTRON's fixed command language, then parsed and safety-checked like anything you say.
     * Only your own words are sent (same rules as Cloud AI chat). False = not translated: answer as chat.
     */
    private suspend fun translateIntent(text: String, userTe: Boolean, question: Boolean, lastAnswer: String?, turn: Long): Boolean {
        if (!_ui.value.cloudAi || !com.ultron.app.actions.IntentTranslator.looksLikeAction(text)) return false
        if (GeminiRequest.refuseReason(text) != null || !isOnline()) return false
        val r = route()
        if (r.isEmpty()) return false
        _ui.update { it.copy(progress = if (userTe) "అర్థం చేసుకుంటున్నాను…" else "Understanding your request…") }
        val res = try {
            withContext(Dispatchers.IO) { cloud.ask(text, r, deadlineMs = 8_000, system = com.ultron.app.actions.IntentTranslator.systemPrompt()) }
        } finally { _ui.update { it.copy(progress = null) } }
        if (turn != turnSeq) return true   // you said something newer meanwhile
        val acc = com.ultron.app.actions.IntentTranslator.accept((res as? CloudClient.Result.Ok)?.text) { CommandRouter.parse(it) }
        DiagLog.add(DiagLog.Cat.CLOUD, "Intent translator: " + (acc?.second?.javaClass?.simpleName ?: "no command (answered as chat)"))
        if (acc == null) return false
        showMessage(if (userTe) "అర్థం: \"${acc.first}\"" else "Understood as: \"${acc.first}\"")
        dispatch(acc.second, userTe, question, lastAnswer)
        return true
    }

    /** A message that is not a phone command. See BrainRouter for who answers and why. */
    private suspend fun converse(text: String, userTe: Boolean, question: Boolean, turn: Long) {
        val te = userTe
        val reply = CompanionBrain.reply(text, _ui.value.device, preferTelugu = _ui.value.lang == VoiceLang.TELUGU && userTe)
        // Local memory first ("where did I park?" → what you asked me to remember). Memory never goes to the cloud.
        if (reply.category == ReplyCategory.UNKNOWN) {
            MemoryRules.answer(text, actions.memory.all(), userTe)?.let { return respond(it, userTe, CharacterState.HAPPY, ReplyCategory.INFO, question) }
        }
        val online = isOnline()
        val route = BrainRouter.route(reply.category, _ui.value.cloudAi, _ui.value.onlineFirst, online)
        DiagLog.add(DiagLog.Cat.CLOUD, "Brain: ${reply.category} → $route (cloud ${if (_ui.value.cloudAi) "on" else "off"}, ${if (online) "online" else "offline"})")
        when (route) {
            BrainRouter.Route.LOCAL -> {
                if (_ui.value.cloudAi && !online && reply.category != ReplyCategory.INFO) showMessage("No internet: answered offline.")
                respond(reply.text, reply.telugu, reply.mood, reply.category, question)
            }
            BrainRouter.Route.NEEDS_CLOUD -> respond(BrainRouter.needsCloudText(te, _ui.value.hasGeminiKey), te, CharacterState.EXPLAINING, ReplyCategory.ABILITIES, question)
            BrainRouter.Route.OFFLINE -> respond(BrainRouter.offlineText(te), te, CharacterState.ERROR, ReplyCategory.ACTION_FAILED, question)
            BrainRouter.Route.CLOUD -> {
                GeminiRequest.refuseReason(text)?.let {
                    return respond(BrainRouter.notSentText(it, te), te, CharacterState.EXPLAINING, ReplyCategory.BLOCKED, question)
                }
                val r = route()
                if (r.isEmpty()) return respond(BrainRouter.needsCloudText(te, false), te, CharacterState.EXPLAINING, ReplyCategory.ABILITIES, question)
                // Context: earlier Cloud AI turns of this conversation (never command results, memory or notifications).
                val past = BrainRouter.history(_ui.value.messages, prefs.chatResetAt)
                markLastUserCloud()
                busyTurn = turn
                _ui.update { it.copy(cloudBusy = true, state = CharacterState.THINKING, cue = AnimCue(it.cue.seq + 1, null, question)) }
                val res = try {
                    withContext(Dispatchers.IO) { cloud.ask(text, r, history = past) }
                } finally {
                    if (busyTurn == turn) _ui.update { it.copy(cloudBusy = false) }
                }
                // You asked something newer (or cleared the chat) while waiting: this answer is out of date.
                if (turn != turnSeq) return DiagLog.add(DiagLog.Cat.CLOUD, "Dropped an answer to an older message")
                when (res) {
                    is CloudClient.Result.Ok -> respond(res.text, CompanionBrain.isTelugu(res.text), CharacterState.EXPLAINING, ReplyCategory.INFO, question, cloud = true)
                    is CloudClient.Result.Err -> respond(
                        BrainRouter.cloudFailedText(res.message, reply.text.takeIf { reply.category != ReplyCategory.UNKNOWN }, te),
                        te, CharacterState.ERROR, ReplyCategory.ACTION_FAILED, question,
                    )
                }
            }
        }
    }

    /** The question just added is part of a Cloud AI exchange, so it may be used as context for follow-ups. */
    private fun markLastUserCloud() {
        _ui.update { s ->
            val i = s.messages.indexOfLast { it.role == Role.USER }
            if (i < 0) s else s.copy(messages = s.messages.toMutableList().also { it[i] = it[i].copy(cloud = true) })
        }
        val snapshot = _ui.value.messages
        viewModelScope.launch(Dispatchers.IO) { history.save(snapshot) }
    }

    /** True if Android reports a working internet connection (needs only ACCESS_NETWORK_STATE, no prompt). */
    private fun isOnline(): Boolean = try {
        val cm = getApplication<Application>().getSystemService(android.net.ConnectivityManager::class.java)
        val caps = cm?.getNetworkCapabilities(cm.activeNetwork)
        caps != null && caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)
    } catch (e: Exception) {
        true   // can't tell: let the request itself report "no internet" if so
    }

    /** ULTRON says something: added to history, shown with a fitting animation, and spoken unless muted. */
    private fun respond(text: String, te: Boolean, mood: CharacterState, category: ReplyCategory, question: Boolean = false, cloud: Boolean = false) {
        addMessage(ChatMessage(Role.ULTRON, text, System.currentTimeMillis(), te, cloud))
        _ui.update { it.copy(state = mood, cue = AnimCue(it.cue.seq + 1, category, question)) }
        val again = _ui.value.handsFree && WakeBus.appVisible && hasMic()
        if (_ui.value.muted) {
            if (again) viewModelScope.launch { delay(1200); if (!_ui.value.listening) micTap() } else settleToIdle(3500)
        } else {
            listenAfterSpeech = again
            val err = speechOut.speak(text, te)
            if (err != null) { listenAfterSpeech = false; showMessage(err); settleToIdle(3500) }
        }
    }

    // ---------- M4 / S4 cloud AI (free providers, retries, fallback) ----------
    private fun mainTarget(): CloudTarget? = secrets.load(ProviderKind.GEMINI.secretName)?.let { CloudTarget(ProviderKind.GEMINI, _ui.value.geminiModel, it) }

    private fun backupTarget(): CloudTarget? {
        val k = _ui.value.backupKind ?: return null
        val key = secrets.load(k.secretName) ?: return null
        return CloudTarget(k, _ui.value.backupModel, key)
    }

    private fun route(): List<CloudTarget> = Providers.route(mainTarget(), _ui.value.geminiFallback, backupTarget())

    fun setCloudAi(on: Boolean) {
        if (on && route().isEmpty()) return showMessage("Save an API key first.")
        prefs.cloudAi = on
        _ui.update { it.copy(cloudAi = on) }
        showMessage(if (on) "Cloud AI ON: questions and chat go to Gemini (text only, with recent AI turns as context). Phone commands stay on the phone." else "Cloud AI OFF: everything stays on this phone.")
    }

    fun saveGeminiKey(key: String) = saveKey(ProviderKind.GEMINI, key)

    fun saveKey(kind: ProviderKind, key: String) {
        val k = key.trim()
        if (k.length < 20 || k.any { it.isWhitespace() }) return showMessage("That doesn't look like a ${kind.keyHint}.")
        val ok = secrets.save(k, kind.secretName)
        _ui.update {
            it.copy(hasGeminiKey = secrets.hasKey(ProviderKind.GEMINI.secretName), backupHasKey = it.backupKind?.let { b -> secrets.hasKey(b.secretName) } ?: false)
        }
        // Saving your main (Gemini) key is the choice to use Cloud AI, so it switches on (you can turn it off again).
        if (ok && kind == ProviderKind.GEMINI && !prefs.cloudAi) { prefs.cloudAi = true; _ui.update { it.copy(cloudAi = true) } }
        showMessage(if (!ok) "Couldn't save the key securely on this phone."
            else if (kind == ProviderKind.GEMINI) "${kind.label} key saved, encrypted on this phone. Cloud AI is ON — tap \"Test key\" to check it."
            else "${kind.label} key saved, encrypted on this phone.")
    }

    fun deleteGeminiKey() {
        secrets.delete(ProviderKind.GEMINI.secretName)
        prefs.cloudAi = false
        _ui.update { it.copy(hasGeminiKey = false, cloudAi = false) }
        showMessage("Gemini key deleted. Cloud AI is OFF.")
    }

    fun setGeminiModel(m: String) {
        val model = m.trim().ifEmpty { GeminiRequest.DEFAULT_MODEL }
        if (!Providers.validModel(model)) return showMessage("That isn't a valid model name.")
        prefs.geminiModel = model
        _ui.update { it.copy(geminiModel = model) }
        showMessage("Main model set to $model.")
    }

    fun setGeminiFallback(m: String) {
        val model = m.trim()
        if (model.isNotEmpty() && !Providers.validModel(model)) return showMessage("That isn't a valid model name.")
        prefs.geminiFallback = model
        _ui.update { it.copy(geminiFallback = model) }
        showMessage(if (model.isEmpty()) "No fallback model." else "Fallback model set to $model.")
    }

    fun setBackupProvider(kind: ProviderKind?) {
        prefs.backupProvider = kind?.name ?: ""
        if (kind == null) prefs.backupModel = ""
        _ui.update {
            it.copy(backupKind = kind, backupModel = if (kind == null) "" else it.backupModel,
                backupHasKey = kind?.let { k -> secrets.hasKey(k.secretName) } ?: false, modelList = emptyList(), modelListFor = null)
        }
    }

    fun setBackupModel(m: String) {
        val model = m.trim()
        if (model.isNotEmpty() && !Providers.validModel(model)) return showMessage("That isn't a valid model name.")
        prefs.backupModel = model
        _ui.update { it.copy(backupModel = model) }
        showMessage("Backup model set to $model.")
    }

    fun deleteBackupKey() {
        val k = _ui.value.backupKind ?: return
        secrets.delete(k.secretName)
        _ui.update { it.copy(backupHasKey = false) }
        showMessage("${k.label} key deleted.")
    }

    /** Reads the live list of models this key can use (OpenRouter: free models only). Sends no user text. */
    fun findModels(kind: ProviderKind) {
        val key = secrets.load(kind.secretName) ?: return showMessage("Save the ${kind.label} key first.")
        viewModelScope.launch {
            _ui.update { it.copy(cloudBusy = true) }
            val (models, err) = withContext(Dispatchers.IO) { cloud.listModels(kind, key) }
            _ui.update { it.copy(cloudBusy = false, modelList = models, modelListFor = kind) }
            if (err != null) return@launch showMessage("Couldn't list models: $err.")
            if (models.isEmpty()) return@launch showMessage("${kind.label} listed no usable models for this key.")
            if (kind == ProviderKind.GEMINI) {
                val s = _ui.value
                // Avoid moving aliases when a stable model exists (audit A). Only changes the untouched default.
                val stable = Providers.pickStableGemini(models)
                if (stable != null && (s.geminiModel == GeminiRequest.DEFAULT_MODEL || s.geminiModel !in models)) setGeminiModel(stable)
                val lite = Providers.pickStableGemini(models, lite = true)
                if (lite != null && s.geminiFallback.isEmpty()) setGeminiFallback(lite)
                showMessage("Found ${models.size} models. Main: ${_ui.value.geminiModel}; fallback: ${_ui.value.geminiFallback.ifEmpty { "none" }}.")
            } else {
                showMessage("Found ${models.size} models. Tap one to use it.")
            }
        }
    }

    /** Sends a harmless fixed test sentence along the whole route, so you can check keys without sharing anything. */
    fun testGemini() {
        val r = route()
        if (r.isEmpty()) return showMessage("Save an API key first.")
        viewModelScope.launch {
            _ui.update { it.copy(cloudBusy = true) }
            val res = withContext(Dispatchers.IO) { cloud.ask("Say hello in five words.", r) }
            _ui.update { it.copy(cloudBusy = false) }
            refreshDiag()
            showMessage(when (res) {
                is CloudClient.Result.Ok -> "Cloud AI works ✓ (${res.via}) It said: ${res.text.take(80)}"
                is CloudClient.Result.Err -> "Cloud AI test failed: ${res.message}. Details: Settings → Diagnostics."
            })
        }
    }

    // ---------- diagnostics ----------
    /** Why ULTRON's process ended the last times (Android 11+): shows native crashes (e.g. in the wake engine) and kills. */
    private fun logExitReasons() {
        if (android.os.Build.VERSION.SDK_INT < 30) return
        try {
            val am = getApplication<Application>().getSystemService(android.app.ActivityManager::class.java)
            am.getHistoricalProcessExitReasons(null, 0, 3).forEach { e ->
                val why = when (e.reason) {
                    android.app.ApplicationExitInfo.REASON_CRASH -> "crash"
                    android.app.ApplicationExitInfo.REASON_CRASH_NATIVE -> "native crash"
                    android.app.ApplicationExitInfo.REASON_ANR -> "not responding (ANR)"
                    android.app.ApplicationExitInfo.REASON_LOW_MEMORY -> "low memory"
                    android.app.ApplicationExitInfo.REASON_USER_REQUESTED -> "stopped by user"
                    android.app.ApplicationExitInfo.REASON_EXIT_SELF -> "closed normally"
                    android.app.ApplicationExitInfo.REASON_SIGNALED -> "killed by the system"
                    android.app.ApplicationExitInfo.REASON_OTHER -> "other (often the phone's battery manager)"
                    else -> "reason ${e.reason}"
                }
                val at = java.text.SimpleDateFormat("dd MMM HH:mm", java.util.Locale.US).format(java.util.Date(e.timestamp))
                DiagLog.add(DiagLog.Cat.SYSTEM, "Earlier exit $at: $why")
            }
        } catch (_: Exception) {
        }
    }

    fun refreshDiag() = _ui.update { it.copy(diag = DiagLog.Cat.entries.associateWith { c -> DiagLog.entries(c) }, launchDiag = com.ultron.app.diag.LaunchDiag.all()) }
    fun clearDiag() { DiagLog.clear(); com.ultron.app.diag.LaunchDiag.clear(); refreshDiag() }

    // ---------- M5 wake word ----------
    private fun hasMic() = getApplication<Application>().checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) ==
        android.content.pm.PackageManager.PERMISSION_GRANTED

    private fun startWakeService() {
        val app = getApplication<Application>()
        val i = android.content.Intent(app, WakeService::class.java).putExtra(WakeService.EXTRA_SCREEN_ONLY, prefs.wakeScreenOnly)
            .putExtra(WakeService.EXTRA_SENSITIVITY, prefs.wakeSensitivity)
        try {
            androidx.core.content.ContextCompat.startForegroundService(app, i)
        } catch (e: Exception) {
            showMessage("Android didn't allow the wake word to start: ${e.javaClass.simpleName}")
        }
    }

    private fun stopWakeService() {
        val app = getApplication<Application>()
        app.stopService(android.content.Intent(app, WakeService::class.java))
    }

    fun setWake(on: Boolean) {
        if (on) {
            if (!wakeModel.ready()) return showMessage("Download the wake model first.")
            if (!hasMic()) {
                retryAfterPermission = { setWake(true) }
                _ui.update { it.copy(permissionRequest = android.Manifest.permission.RECORD_AUDIO) }
                return
            }
            if (android.os.Build.VERSION.SDK_INT >= 33 &&
                getApplication<Application>().checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED &&
                !askedNotifications
            ) {
                askedNotifications = true
                retryAfterPermission = { setWake(true) }
                _ui.update { it.copy(permissionRequest = android.Manifest.permission.POST_NOTIFICATIONS) }
                return
            }
        }
        prefs.wakeEnabled = on
        _ui.update { it.copy(wakeEnabled = on) }
        if (on) startWakeService() else stopWakeService()
    }
    private var askedNotifications = false

    fun setWakeScreenOnly(only: Boolean) {
        prefs.wakeScreenOnly = only
        _ui.update { it.copy(wakeScreenOnly = only) }
        if (_ui.value.wakeEnabled) { stopWakeService(); viewModelScope.launch { delay(400); startWakeService() } }
    }

    fun setWakeSensitivity(s: WakeWord.Sensitivity) {
        prefs.wakeSensitivity = s.name
        _ui.update { it.copy(wakeSensitivity = s) }
        if (_ui.value.wakeEnabled) startWakeService()   // the running service switches grammar
    }

    /** Deletes a broken/incomplete model and downloads a fresh, checksum-verified copy. */
    fun redownloadWakeModel() {
        val wasOn = _ui.value.wakeEnabled
        if (wasOn) { prefs.wakeEnabled = false; _ui.update { it.copy(wakeEnabled = false) }; stopWakeService() }
        wakeModel.delete()
        _ui.update { it.copy(wakeModelReady = false) }
        downloadWakeModel()
    }

    fun downloadWakeModel() {
        if (_ui.value.wakeDownload >= 0) return
        _ui.update { it.copy(wakeDownload = 0) }
        viewModelScope.launch {
            val err = wakeModel.download { p -> _ui.update { it.copy(wakeDownload = p) } }
            _ui.update { it.copy(wakeDownload = -1, wakeModelReady = wakeModel.ready()) }
            showMessage(err?.let { "Wake model: $it." } ?: "Wake model installed and checked ✓")
        }
    }

    fun deleteWakeModel() {
        setWake(false)
        wakeModel.delete()
        _ui.update { it.copy(wakeModelReady = false) }
        showMessage("Wake model deleted.")
    }

    // ---------- M6 local memory ----------
    private fun refreshMemories() {
        viewModelScope.launch {
            val all = withContext(Dispatchers.IO) { actions.memory.all() }
            _ui.update { it.copy(memories = all.reversed()) }
        }
    }

    fun addMemory(text: String) {
        if (com.ultron.app.actions.SafetyGate.isSensitiveText(text) || com.ultron.app.actions.SafetyGate.isBlockedRequest(text)) {
            return showMessage("Not saved: it looks private (password, OTP, bank or card).")
        }
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) { actions.memory.add(text) } != null
            refreshMemories()
            showMessage(if (ok) "Remembered." else "Couldn't save that.")
        }
    }

    /** Called only after you confirmed in the Memory screen. */
    fun deleteMemory(id: Long) {
        viewModelScope.launch {
            val n = withContext(Dispatchers.IO) { actions.memory.delete(setOf(id)) }
            refreshMemories()
            showMessage(if (n == 1) "Memory deleted." else "Couldn't delete it.")
        }
    }

    /** Called only after you confirmed "Delete all". */
    fun clearMemories() {
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) { actions.memory.clear() }
            refreshMemories()
            showMessage(if (ok) "All memories deleted." else "Couldn't delete memories.")
        }
    }

    // ---------- M7 real panels ----------
    /** Re-reads access state, recent apps, tasks and the next alarm. Cheap; called every 30 s and when panels open. */
    fun refreshPanels() {
        viewModelScope.launch {
            val notif = panels.notificationAccess()
            val usage = panels.usageAccess()
            val (apps, tasks, alarm) = withContext(Dispatchers.IO) {
                Triple(try { panels.recentApps() } catch (_: Exception) { emptyList() }, taskStore.all(), panels.nextAlarm())
            }
            _ui.update {
                it.copy(
                    notifAccess = notif, usageAccess = usage, recentApps = apps, tasks = tasks, nextAlarm = alarm,
                    launcherMode = launcher.available(), isDefaultHome = launcher.isDefaultHome(),
                    batteryUnrestricted = launcher.batteryUnrestricted(), lastCrash = CrashLog.read(getApplication())?.lineSequence()?.take(2)?.joinToString(" · "),
                    phoneSetup = phoneSetup(notif),
                    announce = com.ultron.app.notify.Announcer.settings(prefs), announceLang = prefs.announceLang, announceRepeatSec = prefs.announceRepeatSec,
                )
            }
        }
    }

    private fun recordTask(cmd: Command, r: com.ultron.app.actions.ActionResult) {
        val now = System.currentTimeMillis()
        val t = when (cmd) {
            is Command.Alarm -> TaskItem(now, "alarm", "Alarm ${actions.timeText(cmd.hour, cmd.minute)}", now, verified = r.verified)
            is Command.Timer -> TaskItem(now, "timer", "Timer", now, endsAt = now + cmd.seconds * 1000L)
            is Command.CalendarAdd -> TaskItem(now, "event", "Calendar: ${cmd.title.ifBlank { "new event" }} (check it was saved)", now)
            else -> return
        }
        viewModelScope.launch { withContext(Dispatchers.IO) { taskStore.add(t) }; refreshPanels() }
    }

    fun openAppFromPanel(pkg: String) = launchFromTap(pkg, "panel")
    /**
     * Phone-control setup status, read from Android (nothing is requested here). Only permissions ULTRON really uses are
     * listed; camera and location are shown as "not needed" because ULTRON uses your camera app and never reads location.
     */
    private fun phoneSetup(notifAccess: Boolean): List<Pair<String, String>> {
        val app = getApplication<Application>()
        fun granted(p: String) = app.checkSelfPermission(p) == android.content.pm.PackageManager.PERMISSION_GRANTED
        val a11y = com.ultron.app.screen.AccessStatus.state(actions.features.accessibilityListed(), ScreenReaderService.instance != null)
        val last = com.ultron.app.diag.DiagLog.entries(com.ultron.app.diag.DiagLog.Cat.PHONE).firstOrNull()?.text
        return listOf(
            "Voice phone control switch" to if (prefs.phoneControl) "ON ✓" else "OFF (needed for back, home, scroll, tap)",
            "Accessibility: ULTRON screen reader" to when (a11y) {
                com.ultron.app.screen.AccessStatus.State.CONNECTED -> "ON and connected ✓"
                com.ultron.app.screen.AccessStatus.State.ON_NOT_CONNECTED -> "ON but NOT connected: turn it off and on again"
                com.ultron.app.screen.AccessStatus.State.OFF -> "OFF (needed for back, recents, scroll, tap, and to confirm app launches)"
            },
            "Microphone" to if (granted(android.Manifest.permission.RECORD_AUDIO)) "allowed ✓" else "not allowed (asked when you tap the mic)",
            "Contacts" to if (granted(android.Manifest.permission.READ_CONTACTS)) "allowed ✓" else "not allowed (asked when you say \"call …\")",
            "Notification access" to if (notifAccess) "allowed ✓" else "off (needed to announce and read notifications, reply, and to see, resume and check songs)",
            "Notification announcements" to if (!prefs.announceOn) "off" else if (notifAccess) "on ✓" else "on, but waiting for Notification access",
            "Phone calls" to if (granted(android.Manifest.permission.CALL_PHONE)) "allowed ✓ (calls are placed only after your yes)"
                else if (prefs.callPermAsked) "not allowed: the dialer opens and you press Call" else "asked the first time you confirm a call",
            "Post notifications" to if (android.os.Build.VERSION.SDK_INT < 33 || granted(android.Manifest.permission.POST_NOTIFICATIONS)) "allowed ✓" else "not allowed (needed for reminders and the wake-word notice)",
            "Battery optimization" to if (launcher.batteryUnrestricted()) "off for ULTRON ✓" else "ON: ColorOS may stop announcements and the wake word in the background",
            "Camera" to "not needed: ULTRON opens your camera app",
            "Location" to "not needed: ULTRON never reads your location",
            "Last phone action" to (last ?: "none yet"),
        )
    }

    fun openNotificationAccess() { if (!panels.openNotificationAccess()) showMessage("Couldn't open Android settings.") }
    fun openUsageAccess() { if (!panels.openUsageAccess()) showMessage("Couldn't open Android settings.") }
    fun openAccessibilitySettings() {
        if (!panels.openAccessibility()) showMessage("Couldn't open Accessibility settings.")
    }
    fun forgetScreen() { ScreenReaderService.snapshot.value = null; showMessage("Forgot what was read from the screen.") }
    fun openAppInfo() { if (!panels.openAppInfo()) showMessage("Couldn't open App info.") }

    // ---------- M10 launcher mode, drawer, reliability ----------
    fun setLauncherMode(on: Boolean) {
        launcher.setAvailable(on)
        refreshPanels()
        if (on) {
            showMessage("ULTRON can now be your Home app. Choose it in the next screen (you can switch back anytime).")
            launcher.openHomeSettings()
        } else {
            showMessage("Launcher mode off. If ULTRON was your Home app, Android will ask you to pick another one.")
        }
    }
    fun openHomeSettings() { if (!launcher.openHomeSettings()) showMessage("Couldn't open Default apps settings.") }
    fun openBatterySettings() { if (!launcher.openBatterySettings()) showMessage("Couldn't open battery settings.") }
    fun clearCrashLog() { CrashLog.clear(getApplication()); _ui.update { it.copy(lastCrash = null) } }

    fun openDrawer(open: Boolean) = openLibrary(if (open) com.ultron.app.apps.AppLibraryRules.ALL else null)

    // ---------- App library: category bar, folders, favourites (saved on the phone) ----------
    /** Reads the installed launcher apps from Android (the same list voice commands use). */
    fun loadApps() {
        viewModelScope.launch {
            val apps = withContext(Dispatchers.IO) { try { actions.launcherApps() } catch (_: Exception) { emptyList() } }
                .filter { it.second != getApplication<Application>().packageName }
            val lib = com.ultron.app.apps.AppLibraryRules.prune(com.ultron.app.apps.AppLibraryRules.decode(prefs.appLibrary), apps.map { it.second }.toSet())
            _ui.update { it.copy(allApps = apps, library = lib) }
        }
    }

    fun openLibrary(category: String?) {
        _ui.update { it.copy(libraryCategory = category, drawerOpen = category != null) }
        if (category != null) loadApps()
    }

    private fun saveLibrary(s: com.ultron.app.apps.AppLibraryRules.State) {
        prefs.appLibrary = com.ultron.app.apps.AppLibraryRules.encode(s)
        _ui.update { it.copy(library = s) }
    }

    /**
     * You tapped an app (library, drawer, panels): opened through the same checked launcher as voice commands, so a
     * blocked launch is reported (and a "Tap to open" notification offered) instead of silently doing nothing.
     * Banking apps open too: that's your own choice; SONU never reads or acts inside them.
     */
    fun launchFromTap(pkg: String, source: String) {
        val label = _ui.value.allApps.firstOrNull { it.second == pkg }?.first
            ?: try { getApplication<Application>().packageManager.let { pm -> pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() } } catch (_: Exception) { pkg }
        val te = _ui.value.lang == VoiceLang.TELUGU
        viewModelScope.launch {
            setPhase(com.ultron.app.actions.AgentPhase.OPENING_APP)
            val r = actions.launchApp(label, pkg, te, source)
            setPhase(if (r.success) com.ultron.app.actions.AgentPhase.DONE else com.ultron.app.actions.AgentPhase.FAILED)
            _ui.update { it.copy(lastAction = r) }
            if (!r.success || !r.verified) showMessage(r.message)
        }
    }

    fun openFromDrawer(pkg: String) = launchFromTap(pkg, "app library")
    fun toggleFavourite(pkg: String) = saveLibrary(com.ultron.app.apps.AppLibraryRules.toggleFavourite(_ui.value.library, pkg))
    fun moveApp(pkg: String, category: String) = saveLibrary(com.ultron.app.apps.AppLibraryRules.moveTo(_ui.value.library, pkg, category))
    fun resetAppCategory(pkg: String) = saveLibrary(com.ultron.app.apps.AppLibraryRules.resetCategory(_ui.value.library, pkg))
    fun createFolder(name: String): Boolean {
        val s = com.ultron.app.apps.AppLibraryRules.createFolder(_ui.value.library, name)
            ?: return false.also { showMessage("Use a new, short folder name (not a built-in category). Up to 20 folders.") }
        saveLibrary(s); return true
    }
    fun deleteFolder(name: String) { saveLibrary(com.ultron.app.apps.AppLibraryRules.deleteFolder(_ui.value.library, name)); if (_ui.value.libraryCategory == name) openLibrary(com.ultron.app.apps.AppLibraryRules.ALL) }
    fun addToFolder(folder: String, pkg: String) = saveLibrary(com.ultron.app.apps.AppLibraryRules.addToFolder(_ui.value.library, folder, pkg))
    fun removeFromFolder(folder: String, pkg: String) = saveLibrary(com.ultron.app.apps.AppLibraryRules.removeFromFolder(_ui.value.library, folder, pkg))

    // ---------- agent phase (Mission 5) ----------
    private var phaseJob: Job? = null
    private fun setPhase(p: com.ultron.app.actions.AgentPhase) {
        phaseJob?.cancel()
        _ui.update { it.copy(phase = p) }
        if (p.terminal) phaseJob = viewModelScope.launch { delay(4000); _ui.update { it.copy(phase = com.ultron.app.actions.AgentPhase.IDLE) } }
    }

    // ---------- M3 phone actions ----------
    private var retryAfterPermission: (() -> Unit)? = null

    private suspend fun runCommand(cmd: Command, te: Boolean, question: Boolean, lastAnswer: String?) {
        when (SafetyGate.level(cmd)) {
            SafetyGate.Level.BLOCKED -> respond(actions.blockedMessage(te), te, CharacterState.EXPLAINING, ReplyCategory.BLOCKED)
            SafetyGate.Level.SAFE -> execute(cmd, te, lastAnswer, null, question)
            SafetyGate.Level.CONFIRM -> {
                var contact: Contact? = null
                var choices = emptyList<Contact>()
                val who = (cmd as? Command.Call)?.who ?: (cmd as? Command.Message)?.who
                if (who != null) {
                    choices = actions.findContacts(who)
                    contact = choices.firstOrNull()
                    if (contact == null) {
                        if (!actions.hasContactsPermission() && who.count { it.isDigit() } < 3) {
                            retryAfterPermission = { viewModelScope.launch { runCommand(cmd, te, question, lastAnswer) } }
                            _ui.update { it.copy(permissionRequest = android.Manifest.permission.READ_CONTACTS) }
                            respond(
                                if (te) "$who ని వెతకడానికి కాంటాక్ట్స్ చదవడానికి అనుమతి కావాలి." else
                                    "To find $who, I need permission to read your contacts. They stay on this phone.",
                                te, CharacterState.EXPLAINING, ReplyCategory.CONFIRM,
                            )
                        } else {
                            respond(if (te) "$who కాంటాక్ట్స్‌లో కనిపించలేదు." else "I couldn't find $who in your contacts.",
                                te, CharacterState.ERROR, ReplyCategory.ACTION_FAILED)
                        }
                        return
                    }
                }
                val p = Confirm.describe(cmd, contact, te, actions::timeText)
                _ui.update { it.copy(pendingAction = PendingAction(cmd, p.first, p.second, contact, te, lastAnswer, choices)) }
                respond(
                    when {
                        choices.size > 1 && te -> "${choices.size} కాంటాక్ట్‌లు దొరికాయి. సరైనది ఎంచుకుని Confirm నొక్కు."
                        choices.size > 1 -> "I found ${choices.size} matching contacts. Pick the right one, then tap Confirm."
                        te -> "${p.first}? అవును అని చెప్పు లేదా Confirm నొక్కు."
                        else -> "${p.first}? Say yes or tap Confirm."
                    },
                    te, CharacterState.EXPLAINING, ReplyCategory.CONFIRM,
                )
            }
        }
    }

    private suspend fun execute(cmd: Command, te: Boolean, lastAnswer: String?, contact: Contact?, question: Boolean = false) {
        if (cmd is Command.Chain) { runChain(cmd, te, lastAnswer); return }
        _ui.update { it.copy(state = CharacterState.WORKING, cue = AnimCue(it.cue.seq + 1), progress = Confirm.working(cmd)) }
        setPhase(com.ultron.app.actions.AgentPhase.forCommand(cmd))
        val r = actions.run(cmd, te, lastAnswer, contact)
        setPhase(if (r.success) com.ultron.app.actions.AgentPhase.DONE else com.ultron.app.actions.AgentPhase.FAILED)
        _ui.update { it.copy(progress = null, lastAction = r) }
        if (r.success) recordTask(cmd, r)
        refreshMemories()
        respond(
            r.message, te, if (r.success) CharacterState.SUCCESS else CharacterState.ERROR,
            if (r.success) ReplyCategory.ACTION_DONE else ReplyCategory.ACTION_FAILED, question,
        )
    }

    /** Feature 03: runs steps one by one, waits for opened apps, stops at the first failure and says exactly where. */
    private fun runChain(chain: Command.Chain, te: Boolean, lastAnswer: String?) {
        chainJob?.cancel()
        chainJob = viewModelScope.launch {
            _ui.update { it.copy(chainRunning = true, state = CharacterState.WORKING, cue = AnimCue(it.cue.seq + 1), plan = com.ultron.app.actions.PlanRules.lines(chain.steps, 0)) }
            setPhase(com.ultron.app.actions.AgentPhase.PLANNING)
            actions.planRunning = true
            delay(400)
            val n = chain.steps.size
            var done = 0
            var failure: String? = null
            var lastAnswerText: String? = null
            for ((i, step) in chain.steps.withIndex()) {
                _ui.update { it.copy(progress = "Step ${i + 1} of $n: ${Confirm.working(step)}", plan = com.ultron.app.actions.PlanRules.lines(chain.steps, i)) }
                DiagLog.add(DiagLog.Cat.SYSTEM, "Chain step ${i + 1}/$n: ${step.javaClass.simpleName}")
                setPhase(com.ultron.app.actions.AgentPhase.forCommand(step))
                var r = actions.run(step, te, lastAnswer, null)
                // Recover once, only for steps that are safe to repeat (opening, navigating, searching, media keys).
                if (!r.success && com.ultron.app.actions.PlanRules.retryable(step)) {
                    DiagLog.add(DiagLog.Cat.SYSTEM, "Chain step ${i + 1}: retrying once")
                    setPhase(com.ultron.app.actions.AgentPhase.RECOVERING)
                    delay(900)
                    r = actions.run(step, te, lastAnswer, null)
                }
                if (!r.success) { failure = r.message; _ui.update { it.copy(plan = com.ultron.app.actions.PlanRules.lines(chain.steps, i, failedAt = i)) }; break }
                done++
                // A step that ANSWERS something (read the screen, what's playing, notifications…) is said at the end.
                if (step !is Command.OpenApp && step !is Command.OpenSettings && step !is Command.Nav && step !is Command.Tap && step !is Command.PreviousApp) lastAnswerText = r.message
                // After opening an app, give it time to appear before the next step acts on it.
                if (step is Command.OpenApp || step is Command.OpenSettings || step is Command.PreviousApp) waitForForegroundChange()
                else delay(700)
            }
            actions.planRunning = false
            setPhase(if (failure == null) com.ultron.app.actions.AgentPhase.DONE else com.ultron.app.actions.AgentPhase.FAILED)
            _ui.update { it.copy(chainRunning = false, progress = null, plan = if (failure == null) com.ultron.app.actions.PlanRules.lines(chain.steps, n) else it.plan) }
            DiagLog.add(DiagLog.Cat.SYSTEM, "Chain finished: $done of $n steps" + (failure?.let { " (stopped)" } ?: ""))
            if (failure == null) respond((if (te) "$n పనులూ చేశాను." else "Done: all $n steps.") + (lastAnswerText?.let { " $it" } ?: ""), te, CharacterState.SUCCESS, ReplyCategory.ACTION_DONE)
            else respond(
                if (te) "${done + 1}వ స్టెప్ దగ్గర ఆగిపోయాను: $failure" else "I stopped at step ${done + 1} of $n: $failure",
                te, CharacterState.ERROR, ReplyCategory.ACTION_FAILED,
            )
        }
    }

    private suspend fun waitForForegroundChange() {
        val svc = com.ultron.app.screen.ScreenReaderService.instance
        if (svc == null) { delay(1800); return }
        val start = svc.foreground().first
        val until = System.currentTimeMillis() + 4000
        while (System.currentTimeMillis() < until) {
            delay(250)
            if (svc.foreground().first.let { it.isNotEmpty() && it != start }) { delay(600); return }
        }
    }

    // ---------- Feature 20: agents (fixed, read-only; run while ULTRON's process is alive) ----------

    private fun agentStart(name: String, te: Boolean) {
        val spec = com.ultron.app.agents.AgentScheduler.find(name) ?: return respond(
            "I don't have a \"$name\" agent. Available: " + com.ultron.app.agents.AgentScheduler.CATALOGUE.joinToString(", ") { it.name } + ".",
            false, CharacterState.EXPLAINING, ReplyCategory.ACTION_FAILED)
        val (a, err) = agents.start(spec, System.currentTimeMillis())
        if (a == null) return respond(err ?: "Couldn't start it.", false, CharacterState.ERROR, ReplyCategory.ACTION_FAILED)
        saveAgents(); ensureAgentLoop()
        respond("Started the ${spec.name}: every ${spec.everyMs / 60_000} minutes, at most ${spec.maxRuns} times. It only reads and reports. " +
            "It runs while ULTRON is open or in recent apps; Android may pause it in the background. Say \"stop all agents\" to end it.",
            false, CharacterState.SUCCESS, ReplyCategory.ACTION_DONE)
    }

    private fun agentStop(name: String, te: Boolean) {
        val spec = com.ultron.app.agents.AgentScheduler.find(name)
        val ok = spec != null && agents.cancel(spec.key, System.currentTimeMillis())
        saveAgents()
        respond(if (ok) "Stopped the ${spec!!.name}." else "No running agent called \"$name\".", false,
            if (ok) CharacterState.SUCCESS else CharacterState.EXPLAINING, if (ok) ReplyCategory.ACTION_DONE else ReplyCategory.ACTION_FAILED)
    }

    private fun agentStatus(te: Boolean) {
        val now = System.currentTimeMillis()
        val act = agents.active()
        respond(if (act.isEmpty()) "No agents are running. Available: " + com.ultron.app.agents.AgentScheduler.CATALOGUE.joinToString(", ") { it.name } + "."
        else act.joinToString(". ") { a -> "${a.spec.name}: ${a.runs} of ${a.spec.maxRuns} runs, next in ${((a.nextAt - now).coerceAtLeast(0) / 60_000)} min" +
            (a.lastResult?.let { r -> ", last: ${r.take(60)}" } ?: "") } + ".", false, CharacterState.EXPLAINING, ReplyCategory.INFO)
    }

    private fun saveAgents() { prefs.agentKeys = agents.active().map { it.spec.key }.toSet() }

    private fun ensureAgentLoop() {
        if (agentLoop?.isActive == true) return
        agentLoop = viewModelScope.launch {
            val last = mutableMapOf<Int, String>()
            while (agents.active().isNotEmpty()) {
                for (a in agents.due(System.currentTimeMillis())) {
                    val r = withTimeoutOrNull(30_000) { actions.run(a.spec.command, false, null) }
                    val text = r?.message ?: "timed out"
                    val after = agents.report(a.id, r?.success == true, text, System.currentTimeMillis())
                    DiagLog.add(DiagLog.Cat.SYSTEM, "Agent ${a.spec.key}: ${if (r?.success == true) "ok" else "failed"}")
                    if (r?.success == true && last[a.id] != text) {
                        last[a.id] = text
                        addMessage(ChatMessage(Role.ULTRON, "🤖 ${a.spec.name}: $text", System.currentTimeMillis(), false))
                        if (!WakeBus.appVisible) com.ultron.app.features.Reminders.notifyAgent(getApplication(), a.id, a.spec.name, text)
                    }
                    if (after?.state == com.ultron.app.agents.AgentScheduler.State.FAILED)
                        addMessage(ChatMessage(Role.ULTRON, "🤖 ${a.spec.name} stopped after repeated failures: $text", System.currentTimeMillis(), false))
                }
                saveAgents()
                delay(15_000)
            }
        }
    }

    // ---------- Feature 11: camera vision (per-photo consent) ----------
    private fun photoDir() = java.io.File(getApplication<Application>().cacheDir, "photos").apply { mkdirs() }

    private fun cameraLook(question: String, te: Boolean) {
        if (!_ui.value.cloudAi || route().none { !it.kind.openAi }) return respond(
            if (te) "కెమెరా విజన్‌కి Cloud AI (Gemini కీ) కావాలి." else
                "Camera vision needs Cloud AI with a Gemini key. You'll approve every photo before it is sent.",
            te, CharacterState.EXPLAINING, ReplyCategory.INFO)
        photoDir().listFiles()?.forEach { it.delete() }
        val f = java.io.File(photoDir(), "look-${System.currentTimeMillis()}.jpg")
        val uri = androidx.core.content.FileProvider.getUriForFile(getApplication(), "${getApplication<Application>().packageName}.files", f)
        pendingPhoto = PhotoConsent(f.absolutePath, question, te)
        _ui.update { it.copy(cameraRequest = uri) }
        respond(if (te) "కెమెరా తెరుస్తున్నాను. ఫోటో తీయి." else "Opening the camera. Take the photo; I'll ask before sending it.",
            te, CharacterState.WORKING, ReplyCategory.ACTION_DONE)
    }

    private var pendingPhoto: PhotoConsent? = null

    /** Called by the home screen when the camera app returns. */
    fun onPhotoTaken(ok: Boolean) {
        _ui.update { it.copy(cameraRequest = null) }
        val p = pendingPhoto ?: return
        pendingPhoto = null
        val f = java.io.File(p.file)
        if (!ok || !f.exists() || f.length() == 0L) { f.delete(); return showMessage("No photo taken. Nothing was sent.") }
        _ui.update { it.copy(photoConsent = p) }
    }

    /** Your answer to "Send this photo to Gemini?". The photo file is deleted afterwards either way. */
    fun answerPhoto(send: Boolean) {
        val p = _ui.value.photoConsent ?: return
        _ui.update { it.copy(photoConsent = null) }
        val f = java.io.File(p.file)
        if (!send) { f.delete(); return respond(if (p.te) "సరే, ఫోటో పంపలేదు, తొలగించాను." else "Okay — not sent, and the photo is deleted.", p.te, CharacterState.IDLE, ReplyCategory.INFO) }
        viewModelScope.launch {
            _ui.update { it.copy(cloudBusy = true, state = CharacterState.THINKING) }
            val b64 = withContext(Dispatchers.IO) { com.ultron.app.features.PhotoPrep.jpegBase64(f) }
            f.delete()
            if (b64 == null) { _ui.update { it.copy(cloudBusy = false) }; return@launch respond("I couldn't read the photo.", false, CharacterState.ERROR, ReplyCategory.ACTION_FAILED) }
            val q = p.question + if (p.te) " Answer in Telugu." else ""
            val res = withContext(Dispatchers.IO) { cloud.ask(q, route(), deadlineMs = 25_000, imageJpegB64 = b64) }
            _ui.update { it.copy(cloudBusy = false) }
            when (res) {
                is CloudClient.Result.Ok -> respond(res.text, p.te, CharacterState.EXPLAINING, ReplyCategory.INFO)
                is CloudClient.Result.Err -> respond("Camera vision failed: ${res.message}.", false, CharacterState.ERROR, ReplyCategory.ACTION_FAILED)
            }
        }
    }

    // ---------- Features 15/16: content studio and translator (Cloud AI if on, otherwise offline) ----------
    private suspend fun cloudWith(prompt: String, system: String): String? {
        if (!_ui.value.cloudAi) return null
        val r = route(); if (r.isEmpty()) return null
        _ui.update { it.copy(cloudBusy = true, state = CharacterState.THINKING) }
        val res = withContext(Dispatchers.IO) { cloud.ask(prompt, r, system = system) }
        _ui.update { it.copy(cloudBusy = false) }
        return (res as? CloudClient.Result.Ok)?.text ?: run { showMessage("Cloud AI failed: ${(res as CloudClient.Result.Err).message}. Used the offline version."); null }
    }

    private suspend fun compose(c: Command.Compose, te: Boolean) {
        val S = com.ultron.app.features.StudioRules
        val text = cloudWith(S.contentPrompt(c.kind, c.topic, te), S.CONTENT_PERSONA) ?: S.template(c.kind, c.topic)
        copyToClipboard(text)
        respond(text, CompanionBrain.isTelugu(text), CharacterState.SUCCESS, ReplyCategory.ACTION_DONE)
        showMessage("Copied to the clipboard.")
    }

    private suspend fun translate(c: Command.Translate, te: Boolean) {
        val S = com.ultron.app.features.StudioRules
        val offline = S.offlineTranslate(c.text, c.toTelugu)
        val out = offline ?: cloudWith(S.translatePrompt(c.text, c.toTelugu), S.TRANSLATE_PERSONA)
        if (out == null) return respond(
            if (_ui.value.cloudAi) "I couldn't translate that right now." else
                "Offline I only know common phrases (like \"thank you\" or \"how are you\"). Turn on Cloud AI for anything else.",
            te, CharacterState.EXPLAINING, ReplyCategory.ACTION_FAILED)
        copyToClipboard(out)
        respond(out, c.toTelugu, CharacterState.SUCCESS, ReplyCategory.ACTION_DONE)
    }

    private fun copyToClipboard(text: String) {
        val cm = getApplication<Application>().getSystemService(android.content.ClipboardManager::class.java) ?: return
        cm.setPrimaryClip(android.content.ClipData.newPlainText("ULTRON", text))
    }

    fun setOnlineResearch(on: Boolean) {
        prefs.onlineResearch = on
        _ui.update { it.copy(onlineResearch = on) }
        showMessage(if (on) "Research ON: only the topic you say is sent to Wikipedia." else "Research OFF.")
    }

    // ---------- Feature 07: coding partner ----------
    private var buildWatch: Job? = null

    /** Sends ONLY this text to Cloud AI with a coding-helper instruction. Needs Cloud AI ON. */
    private suspend fun devAsk(text: String, te: Boolean) {
        if (!_ui.value.cloudAi) return respond(
            if (te) "దీనికి Cloud AI ఆన్ చేయాలి." else "The coding helper needs Cloud AI. Turn it on in Settings → Cloud AI (only this question would be sent).",
            te, CharacterState.EXPLAINING, ReplyCategory.INFO)
        val r = route()
        _ui.update { it.copy(cloudBusy = true, state = CharacterState.THINKING) }
        val res = withContext(Dispatchers.IO) { cloud.ask(text, r, system = com.ultron.app.features.DevRules.DEV_PERSONA) }
        _ui.update { it.copy(cloudBusy = false) }
        when (res) {
            is CloudClient.Result.Ok -> respond(res.text, false, CharacterState.EXPLAINING, ReplyCategory.INFO)
            is CloudClient.Result.Err -> respond("The coding helper couldn't answer: ${res.message}.", false, CharacterState.ERROR, ReplyCategory.ACTION_FAILED)
        }
    }

    /** Saves the task in the ULTRON project and opens Android's share sheet so YOU can send it to Claude Code. */
    private fun devTask(text: String, te: Boolean) {
        viewModelScope.launch {
            val saved = withContext(Dispatchers.IO) {
                val store = actions.features.projects
                val p = com.ultron.app.features.ProjectRules.find("ULTRON", store.all()) ?: return@withContext false
                store.put(p.copy(tasks = p.tasks + com.ultron.app.features.ProjectRules.Item("Claude: $text", time = System.currentTimeMillis())))
            }
            val share = Intent(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT, com.ultron.app.features.DevRules.claudeTask(prefs.devRepo, text))
            val opened = try {
                getApplication<Application>().startActivity(Intent.createChooser(share, "Send task to…").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true
            } catch (_: Exception) { false }
            respond(
                (if (saved) "Saved as a task in the ULTRON project. " else "") +
                    (if (opened) "Pick Claude (or any app) in the share sheet to hand it over." else "Couldn't open the share sheet."),
                te, if (opened) CharacterState.SUCCESS else CharacterState.ERROR, if (opened) ReplyCategory.ACTION_DONE else ReplyCategory.ACTION_FAILED,
            )
        }
    }

    /** Checks the latest GitHub build every 30 s (max 20 min) and tells you when it finishes. */
    private fun watchBuild(te: Boolean) {
        buildWatch?.cancel()
        respond("Okay, I'll watch the latest build of ${prefs.devRepo} and tell you when it finishes.", false, CharacterState.WORKING, ReplyCategory.ACTION_DONE)
        buildWatch = viewModelScope.launch {
            val dev = com.ultron.app.features.DevClient()
            val until = System.currentTimeMillis() + 20 * 60_000
            while (System.currentTimeMillis() < until) {
                val (run, err) = withContext(Dispatchers.IO) { dev.latestRun(prefs.devRepo) }
                if (err != null) { respond("Stopped watching: $err", false, CharacterState.ERROR, ReplyCategory.ACTION_FAILED); return@launch }
                if (run != null && run.status == "completed") {
                    respond(com.ultron.app.features.DevRules.runText(run), false,
                        if (run.conclusion == "success") CharacterState.SUCCESS else CharacterState.ERROR,
                        if (run.conclusion == "success") ReplyCategory.ACTION_DONE else ReplyCategory.ACTION_FAILED)
                    return@launch
                }
                delay(30_000)
            }
            respond("I stopped watching after 20 minutes; the build still hasn't finished.", false, CharacterState.EXPLAINING, ReplyCategory.INFO)
        }
    }

    // ---------- SONU Core bridge (Python agent runtime on this phone, localhost API) ----------
    private fun coreClient() = com.ultron.app.sonucore.CoreClient(prefs.coreUrl, { coreStore.token() })

    /** Replaces one history entry (by key) on the main thread and saves the list; history survives restarts. */
    private fun coreUpdate(key: String, f: (com.ultron.app.sonucore.CoreRules.Entry) -> com.ultron.app.sonucore.CoreRules.Entry) {
        val list = _ui.value.coreTasks.map { if (it.key == key) f(it) else it }
        _ui.update { it.copy(coreTasks = list) }
        coreStore.save(list)
    }

    private fun coreLatestActive() = _ui.value.coreTasks.lastOrNull { !it.finished }

    private fun coreRun(objective: String, te: Boolean) {
        val now = System.currentTimeMillis()
        val e = com.ultron.app.sonucore.CoreRules.Entry(com.ultron.app.sonucore.CoreRules.newKey(now), objective, te, now)
        val list = (_ui.value.coreTasks + e).takeLast(com.ultron.app.sonucore.CoreRules.MAX_HISTORY)
        _ui.update { it.copy(coreTasks = list, state = CharacterState.WORKING) }
        coreStore.save(list)
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) { coreSubmit(e) }
            when (r) {
                is com.ultron.app.sonucore.CoreResult.Ok -> {
                    coreUpdate(e.key) { it.copy(taskId = r.value, status = "planning", updatedAt = System.currentTimeMillis()) }
                    respond(if (te) "SONU Core కి పంపాను. పూర్తయ్యాక చెబుతాను." else "Sent to SONU Core. I'll tell you when it's done.",
                        te, CharacterState.WORKING, ReplyCategory.ACTION_DONE)
                }
                is com.ultron.app.sonucore.CoreResult.Err -> when (r.kind) {
                    // Core is off or busy: keep the task and send it when Core is back (same idempotency key, no duplicates).
                    com.ultron.app.sonucore.CoreErr.NOT_RUNNING, com.ultron.app.sonucore.CoreErr.TIMEOUT -> respond(
                        com.ultron.app.sonucore.CoreRules.errText(r.kind, te) + (if (te) " పని దాచాను; Core వచ్చాక పంపుతాను (\"కోర్ పని ఆపు\" తో రద్దు)." else " I kept the task and will send it when Core is back (say \"cancel the core task\" to drop it)."),
                        te, CharacterState.EXPLAINING, ReplyCategory.INFO)
                    else -> {
                        val msg = com.ultron.app.sonucore.CoreRules.errText(r.kind, te, r.detail)
                        coreUpdate(e.key) { it.copy(status = "failed", reply = msg, announced = true, updatedAt = System.currentTimeMillis()) }
                        respond(msg, te, CharacterState.ERROR, ReplyCategory.ACTION_FAILED)
                    }
                }
            }
            ensureCoreLoop()
        }
    }

    /** Blocking. Makes sure the app's project exists, then submits with the entry's key as idempotency key. */
    private fun coreSubmit(e: com.ultron.app.sonucore.CoreRules.Entry): com.ultron.app.sonucore.CoreResult<String> {
        val c = coreClient()
        val p = c.ensureProject(com.ultron.app.sonucore.CoreRules.PROJECT)
        if (p is com.ultron.app.sonucore.CoreResult.Err) { DiagLog.add(DiagLog.Cat.CORE, "project: ${p.kind}"); return p }
        val r = c.submit(com.ultron.app.sonucore.CoreRules.PROJECT, e.objective, e.key)
        DiagLog.add(DiagLog.Cat.CORE, "submit ${e.key}: " + if (r is com.ultron.app.sonucore.CoreResult.Ok) "task ${r.value}" else (r as com.ultron.app.sonucore.CoreResult.Err).kind.name)
        return r
    }

    /**
     * One loop follows every unfinished task: sends tasks kept while Core was off, polls progress (shown on screen),
     * and speaks each verified result once. Started on demand and at app start (restart recovery); ends when all are finished.
     */
    private fun ensureCoreLoop() {
        if (coreLoop?.isActive == true) return
        if (_ui.value.coreTasks.none { !it.finished || !it.announced }) return
        coreLoop = viewModelScope.launch {
            var reachable = true
            while (true) {
                val pending = _ui.value.coreTasks.filter { !it.finished || !it.announced }
                if (pending.isEmpty()) break
                val now = System.currentTimeMillis()
                for (e in pending) {
                    val cur = _ui.value.coreTasks.firstOrNull { it.key == e.key } ?: continue
                    if (cur.finished) { coreAnnounce(cur); continue }
                    val expired = com.ultron.app.sonucore.CoreRules.expire(cur, now)
                    if (expired.finished) { coreUpdate(cur.key) { expired }; coreAnnounce(expired); continue }
                    if (cur.taskId == null) {
                        if (cur.status == "cancelled") continue
                        when (val r = withContext(Dispatchers.IO) { coreSubmit(cur) }) {
                            is com.ultron.app.sonucore.CoreResult.Ok -> { reachable = true; coreUpdate(cur.key) { it.copy(taskId = r.value, status = "planning") }
                                showMessage(if (cur.te) "SONU Core కి దాచిన పని పంపాను." else "SONU Core is back: sent the kept task.") }
                            is com.ultron.app.sonucore.CoreResult.Err -> reachable = r.kind != com.ultron.app.sonucore.CoreErr.NOT_RUNNING && r.kind != com.ultron.app.sonucore.CoreErr.TIMEOUT
                        }
                        continue
                    }
                    when (val r = withContext(Dispatchers.IO) { coreClient().task(cur.taskId) }) {
                        is com.ultron.app.sonucore.CoreResult.Ok -> {
                            reachable = true
                            val next = com.ultron.app.sonucore.CoreRules.merge(cur, r.value, System.currentTimeMillis())
                            if (next.status != cur.status || next.progress != cur.progress) {
                                coreUpdate(cur.key) { next }
                                if (!next.finished) showMessage(next.progress)
                            }
                            if (next.finished) coreAnnounce(next)
                        }
                        is com.ultron.app.sonucore.CoreResult.Err -> when (r.kind) {
                            com.ultron.app.sonucore.CoreErr.NOT_FOUND -> {
                                val msg = if (cur.te) "SONU Core కి ఈ పని ఇక తెలియదు." else "SONU Core no longer knows this task (its database was reset?)."
                                coreUpdate(cur.key) { it.copy(status = "failed", reply = msg, updatedAt = System.currentTimeMillis()) }
                            }
                            com.ultron.app.sonucore.CoreErr.NOT_RUNNING, com.ultron.app.sonucore.CoreErr.TIMEOUT -> reachable = false
                            else -> DiagLog.add(DiagLog.Cat.CORE, "poll ${cur.taskId}: ${r.kind}")
                        }
                    }
                }
                val running = _ui.value.coreTasks.any { !it.finished && it.taskId != null }
                delay(com.ultron.app.sonucore.CoreRules.pollDelayMs(reachable, running))
            }
        }
    }

    /** Speaks a finished task's result exactly once (also after a restart, if it finished while ULTRON was closed). */
    private fun coreAnnounce(e: com.ultron.app.sonucore.CoreRules.Entry) {
        if (e.announced) return
        coreUpdate(e.key) { it.copy(announced = true) }
        val ok = e.status == "succeeded"
        respond(e.reply.ifEmpty { com.ultron.app.sonucore.CoreRules.statusWord(e.status, e.te) }, e.te,
            if (ok) CharacterState.SUCCESS else if (e.status == "cancelled") CharacterState.EXPLAINING else CharacterState.ERROR,
            if (ok) ReplyCategory.ACTION_DONE else ReplyCategory.ACTION_FAILED)
    }

    private fun coreStatus(te: Boolean) {
        val e = coreLatestActive() ?: _ui.value.coreTasks.lastOrNull()
            ?: return respond(com.ultron.app.sonucore.CoreRules.historyText(emptyList(), te), te, CharacterState.EXPLAINING, ReplyCategory.INFO)
        if (e.finished) return respond(e.reply.ifEmpty { com.ultron.app.sonucore.CoreRules.statusWord(e.status, te) }, te, CharacterState.EXPLAINING, ReplyCategory.INFO)
        val id = e.taskId ?: return respond("\"${e.objective.take(60)}\": " + com.ultron.app.sonucore.CoreRules.statusWord(e.status, te), te, CharacterState.EXPLAINING, ReplyCategory.INFO)
        viewModelScope.launch {
            when (val r = withContext(Dispatchers.IO) { coreClient().task(id) }) {
                is com.ultron.app.sonucore.CoreResult.Ok -> respond(com.ultron.app.sonucore.CoreRules.progressText(r.value, te), te, CharacterState.EXPLAINING, ReplyCategory.INFO)
                is com.ultron.app.sonucore.CoreResult.Err -> respond(com.ultron.app.sonucore.CoreRules.errText(r.kind, te, r.detail), te, CharacterState.ERROR, ReplyCategory.ACTION_FAILED)
            }
            ensureCoreLoop()
        }
    }

    /** Cancels the latest unfinished task, or the one with [key] (Settings list). */
    fun coreCancel(te: Boolean = _ui.value.lang == VoiceLang.TELUGU, key: String? = null) {
        val e = (if (key != null) _ui.value.coreTasks.firstOrNull { it.key == key } else coreLatestActive())?.takeIf { !it.finished }
            ?: return respond(if (te) "రద్దు చేయడానికి నడుస్తున్న Core పని లేదు." else "There's no running SONU Core task to cancel.", te, CharacterState.EXPLAINING, ReplyCategory.INFO)
        val done = if (te) "SONU Core పని రద్దు చేశాను." else "Cancelled the SONU Core task."
        val id = e.taskId
        if (id == null) {
            coreUpdate(e.key) { it.copy(status = "cancelled", reply = done, announced = true, updatedAt = System.currentTimeMillis()) }
            return respond(done, te, CharacterState.SUCCESS, ReplyCategory.ACTION_DONE)
        }
        viewModelScope.launch {
            when (val r = withContext(Dispatchers.IO) { coreClient().cancel(id) }) {
                is com.ultron.app.sonucore.CoreResult.Ok -> {
                    if (r.value) coreUpdate(e.key) { it.copy(status = "cancelled", reply = done, announced = true, updatedAt = System.currentTimeMillis()) }
                    respond(if (r.value) done else if (te) "ఆ పని అప్పటికే ముగిసింది." else "That task had already finished.", te,
                        if (r.value) CharacterState.SUCCESS else CharacterState.EXPLAINING, ReplyCategory.ACTION_DONE)
                }
                is com.ultron.app.sonucore.CoreResult.Err -> respond(com.ultron.app.sonucore.CoreRules.errText(r.kind, te, r.detail), te, CharacterState.ERROR, ReplyCategory.ACTION_FAILED)
            }
            ensureCoreLoop()
        }
    }

    /** Connection diagnostics (voice "check core" and the Settings button). Results also go to Diagnostics → SONU Core. */
    fun coreCheck(te: Boolean = _ui.value.lang == VoiceLang.TELUGU, speak: Boolean = true) {
        viewModelScope.launch {
            val checks = withContext(Dispatchers.IO) { coreClient().diagnose() }
            checks.forEach { DiagLog.add(DiagLog.Cat.CORE, (if (it.ok) "✓ " else "✗ ") + it.name + ": " + it.detail) }
            _ui.update { it.copy(coreDiag = checks) }
            val text = com.ultron.app.sonucore.CoreRules.diagText(checks, te)
            if (speak) respond(text, te, if (checks.all { it.ok }) CharacterState.SUCCESS else CharacterState.ERROR,
                if (checks.all { it.ok }) ReplyCategory.ACTION_DONE else ReplyCategory.ACTION_FAILED) else showMessage(text)
            if (checks.all { it.ok }) ensureCoreLoop()
        }
    }

    fun setCoreUrl(u: String) {
        val n = com.ultron.app.sonucore.CoreRules.normalizeUrl(u)
            ?: return showMessage("Only this phone is allowed: http://127.0.0.1:<port> (or localhost).")
        prefs.coreUrl = n
        _ui.update { it.copy(coreUrl = n, coreDiag = emptyList()) }
        showMessage("SONU Core address: $n")
    }

    fun saveCoreToken(t: String) {
        val tok = t.trim()
        if (tok.length < 24) return showMessage("That token is too short. SONU Core tokens have at least 24 characters.")
        val ok = coreStore.saveToken(tok)
        _ui.update { it.copy(coreHasToken = coreStore.hasToken(), coreDiag = emptyList()) }
        showMessage(if (ok) "SONU Core token saved (encrypted on this phone)." else "Couldn't save the token.")
        if (ok) coreCheck(speak = false)
    }

    fun deleteCoreToken() {
        coreStore.deleteToken()
        _ui.update { it.copy(coreHasToken = false, coreDiag = emptyList()) }
        showMessage("SONU Core token deleted.")
    }

    fun clearCoreHistory() {
        val keep = _ui.value.coreTasks.filter { !it.finished }
        _ui.update { it.copy(coreTasks = keep) }
        coreStore.save(keep)
    }

    fun setDevRepo(r: String) {
        val repo = r.trim()
        if (!com.ultron.app.features.DevRules.validRepo(repo)) return showMessage("Use the form owner/repository, e.g. thousip/ultron-ai.")
        prefs.devRepo = repo
        _ui.update { it.copy(devRepo = repo) }
        showMessage("Coding partner repository: $repo.")
    }

    // ---------- Feature 10: the folder you picked ----------
    fun setFilesFolder(uri: Uri) {
        val app = getApplication<Application>()
        try {
            app.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            prefs.filesFolder = uri.toString()
            _ui.update { it.copy(filesFolder = folderLabel(uri.toString())) }
            showMessage("ULTRON will work only inside this folder.")
        } catch (e: Exception) {
            showMessage("Android didn't allow ULTRON to keep access to that folder.")
        }
    }

    fun forgetFilesFolder() {
        val app = getApplication<Application>()
        try { app.contentResolver.releasePersistableUriPermission(Uri.parse(prefs.filesFolder), Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) } catch (_: Exception) {}
        prefs.filesFolder = ""
        _ui.update { it.copy(filesFolder = null) }
        showMessage("ULTRON no longer has access to that folder.")
    }

    private fun folderLabel(saved: String): String? = saved.takeIf { it.isNotBlank() }?.let {
        Uri.decode(it).substringAfterLast(':').substringAfterLast('/').ifBlank { "chosen folder" }
    }

    // ---------- Features 04/13: reply suggestions (you choose, you press Send) ----------
    private data class ReplyDraft(val who: String, val whatsapp: Boolean, val options: List<String>)
    private var replyDraft: ReplyDraft? = null

    private fun suggestReply(who: String?, te: Boolean) {
        if (!NotifListener.connected.value) return respond(
            if (te) "నోటిఫికేషన్ యాక్సెస్ ఇవ్వాలి." else "I can't see your messages. Allow \"Notification access\" for ULTRON first.",
            te, CharacterState.EXPLAINING, ReplyCategory.ACTION_FAILED)
        val items = com.ultron.app.features.NotifRules.visible(NotifListener.items.value, prefs.hiddenNotifApps)
        val m = com.ultron.app.features.NotifRules.latestMessage(items, who) ?: return respond(
            if (te) "రిప్లై ఇవ్వడానికి మెసేజ్ ఏదీ కనిపించలేదు." else if (who != null) "I don't see a message from $who in your notifications." else "I don't see a message to reply to.",
            te, CharacterState.EXPLAINING, ReplyCategory.INFO)
        val opts = com.ultron.app.features.NotifRules.suggestReplies(m.text, te)
        replyDraft = ReplyDraft(m.title.ifBlank { who ?: "" }, m.pkg.startsWith("com.whatsapp"), opts)
        respond(
            if (te) "${m.title}: \"${m.text.take(80)}\". సూచనలు: 1. ${opts[0]} 2. ${opts[1]} 3. ${opts[2]}. \"reply 1\", 2 లేదా 3 అను."
            else "${m.title} wrote: \"${m.text.take(100)}\". Replies: 1, ${opts[0]} 2, ${opts[1]} 3, ${opts[2]} Say \"reply 1\", 2 or 3. You'll still press Send yourself.",
            te, CharacterState.EXPLAINING, ReplyCategory.INFO,
        )
    }

    private fun needsNotificationPermission() = android.os.Build.VERSION.SDK_INT >= 33 &&
        getApplication<Application>().checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED

    // ---------- voice control (Features 01/02/19) ----------
    /** "stop": quiet now. Stops speaking, listening, running steps. Settings stay as they are. */
    fun stopAll(te: Boolean = _ui.value.lang == VoiceLang.TELUGU) {
        listenAfterSpeech = false
        // A Gemini answer still on its way belongs to an older turn now, so it is dropped instead of spoken.
        if (_ui.value.cloudBusy) { turnSeq++; busyTurn = -1L; DiagLog.add(DiagLog.Cat.CLOUD, "Stop: pending answer cancelled") }
        chainJob?.cancel(); chainJob = null
        actions.planRunning = false
        setPhase(com.ultron.app.actions.AgentPhase.CANCELLED)
        buildWatch?.cancel(); buildWatch = null
        if (agents.cancelAll(System.currentTimeMillis()) > 0) { saveAgents(); DiagLog.add(DiagLog.Cat.SYSTEM, "Stop: agents cancelled") }
        speechOut.stop()
        speechIn.stop()
        com.ultron.app.notify.Announcer.stop()
        _ui.update { it.copy(listening = false, partial = "", level = 0f, chainRunning = false, progress = null, cloudBusy = false, state = CharacterState.IDLE) }
        WakeBus.requestResume()
        showMessage(if (te) "ఆపేశాను." else "Stopped.")
    }

    /** Emergency stop: everything above, plus wake word, phone control and hands-free OFF and any waiting action cancelled. */
    fun emergencyStop() {
        stopAll()
        _ui.update { it.copy(pendingAction = null) }
        if (_ui.value.wakeEnabled) setWake(false)
        prefs.phoneControl = false
        setHandsFree(false)
        _ui.update { it.copy(phoneControl = false) }
        DiagLog.add(DiagLog.Cat.SYSTEM, "Emergency stop")
        showMessage("Emergency stop: speaking, listening, steps, wake word, phone control and hands-free are all OFF.")
    }

    fun setHandsFree(on: Boolean) { prefs.handsFree = on; _ui.update { it.copy(handsFree = on) }; if (!on) listenAfterSpeech = false }
    fun setWakeAck(on: Boolean) { prefs.wakeAck = on; _ui.update { it.copy(wakeAck = on) } }
    fun setOnlineFirst(on: Boolean) { prefs.onlineFirst = on; _ui.update { it.copy(onlineFirst = on) } }

    // ---------- notification announcements ----------
    fun setAnnounce(what: String, on: Boolean) {
        when (what) {
            "on" -> prefs.announceOn = on
            "sender" -> prefs.announceSender = on
            "preview" -> prefs.announcePreview = on
            "important" -> prefs.announceImportantOnly = on
            "quiet" -> prefs.quietHours = on
        }
        if (what == "on" && !on) com.ultron.app.notify.Announcer.stop()
        _ui.update { it.copy(announce = com.ultron.app.notify.Announcer.settings(prefs)) }
    }
    fun cycleAnnounceLang() {
        prefs.announceLang = when (prefs.announceLang) { "auto" -> "en"; "en" -> "te"; else -> "auto" }
        _ui.update { it.copy(announceLang = prefs.announceLang) }
    }
    fun cycleQuietHours() {
        val opts = listOf(22 to 7, 23 to 6, 21 to 8, 0 to 6)
        val i = opts.indexOf(prefs.quietFrom to prefs.quietTo)
        val (f, t) = opts[(i + 1) % opts.size]
        prefs.quietFrom = f; prefs.quietTo = t
        _ui.update { it.copy(announce = com.ultron.app.notify.Announcer.settings(prefs)) }
    }
    fun cycleAnnounceRepeat() {
        val opts = listOf(20, 60, 300, 900)
        prefs.announceRepeatSec = opts[(opts.indexOf(prefs.announceRepeatSec) + 1) % opts.size]
        _ui.update { it.copy(announceRepeatSec = prefs.announceRepeatSec) }
    }
    fun testAnnouncement() {
        val n = com.ultron.app.panels.NotifListener.items.value.maxByOrNull { it.time }
        if (n == null) return showMessage("No notification to announce right now. Ask someone to message you.")
        com.ultron.app.notify.Announcer.announceNow(getApplication(), n)
    }

    fun setPhoneControl(on: Boolean) {
        prefs.phoneControl = on
        _ui.update { it.copy(phoneControl = on) }
        showMessage(
            if (!on) "Voice phone control OFF."
            else if (!_ui.value.screenEnabled) "Voice phone control ON. Now turn on \"ULTRON screen reader\" in Accessibility (button below)."
            else "Voice phone control ON. Try \"open settings then scroll down\". Banking apps and password fields are never touched.",
        )
    }

    fun confirmAction() {
        val p = _ui.value.pendingAction ?: return
        _ui.update { it.copy(pendingAction = null) }
        // You said yes to a call: Android's "phone calls" permission is asked once. Without it, the dialer opens instead.
        if (p.command is Command.Call && !prefs.callPermAsked &&
            getApplication<Application>().checkSelfPermission(android.Manifest.permission.CALL_PHONE) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            prefs.callPermAsked = true
            retryAfterPermission = { viewModelScope.launch { execute(p.command, p.te, p.lastAnswer, p.contact) } }
            _ui.update { it.copy(permissionRequest = android.Manifest.permission.CALL_PHONE) }
            return
        }
        viewModelScope.launch { execute(p.command, p.te, p.lastAnswer, p.contact) }
    }

    /** You picked a different matching contact in the confirmation dialog. */
    fun chooseContact(c: Contact) {
        val p = _ui.value.pendingAction ?: return
        val d = Confirm.describe(p.command, c, p.te, actions::timeText)
        _ui.update { it.copy(pendingAction = p.copy(contact = c, title = d.first, detail = d.second)) }
    }

    fun cancelAction() {
        val p = _ui.value.pendingAction ?: return
        _ui.update { it.copy(pendingAction = null) }
        respond(if (p.te) "సరే, రద్దు చేశాను. ఏమీ చేయలేదు." else "Okay, cancelled. Nothing was done.", p.te, CharacterState.SUPPORTIVE, ReplyCategory.INFO)
    }

    /** Result of an Android permission request started by the home screen. */
    fun onPermissionResult(granted: Boolean) {
        val asked = _ui.value.permissionRequest
        _ui.update { it.copy(permissionRequest = null) }
        // Notifications are optional for the wake word: continue without them.
        // Optional permissions: continue without them (no call permission = the dialer opens and you press Call).
        if (!granted && (asked == android.Manifest.permission.POST_NOTIFICATIONS || asked == android.Manifest.permission.CALL_PHONE)) {
            val r = retryAfterPermission; retryAfterPermission = null; r?.invoke(); return
        }
        val retry = retryAfterPermission
        retryAfterPermission = null
        if (granted) retry?.invoke() else showMessage("Permission not given, so that feature stays off. You can allow it later in Android Settings.")
    }

    fun clearConversation() {
        speechOut.stop()
        turnSeq++   // an answer still on its way belongs to the deleted chat
        _ui.update { it.copy(cloudBusy = false) }
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) { history.clear() }
            if (ok) _ui.update { it.copy(messages = emptyList()) }
            showMessage(if (ok) "Conversation history deleted from this phone." else "Couldn't delete the history.")
        }
    }

    /** Start a fresh Cloud AI conversation: older messages stay on screen but are no longer sent as context. */
    fun newConversation() {
        turnSeq++
        prefs.chatResetAt = System.currentTimeMillis()
        _ui.update { it.copy(cloudBusy = false) }
        val te = _ui.value.lang == VoiceLang.TELUGU
        addMessage(ChatMessage(Role.ULTRON, if (te) "కొత్త సంభాషణ. ముందటి మాటలు గుర్తు పెట్టుకోను." else "New conversation. I won't use the earlier messages as context.",
            System.currentTimeMillis(), te))
    }

    private fun addMessage(m: ChatMessage) {
        _ui.update { it.copy(messages = (it.messages + m).takeLast(ConversationStore.MAX)) }
        val snapshot = _ui.value.messages
        viewModelScope.launch(Dispatchers.IO) { history.save(snapshot) }
    }

    // ---------- moods ----------
    private fun showMood(s: CharacterState, ms: Long) {
        moodJob?.cancel()
        _ui.update { it.copy(state = s, cue = AnimCue(it.cue.seq + 1)) }
        settleToIdle(ms)
    }

    private fun settleToIdle(ms: Long) {
        moodJob?.cancel()
        moodJob = viewModelScope.launch {
            delay(ms)
            if (!_ui.value.listening && !_ui.value.speaking) _ui.update { it.copy(state = CharacterState.IDLE) }
        }
    }

    // ---------- characters ----------
    fun selectCharacter(id: String, announce: Boolean = true) = viewModelScope.launch {
        val layers = repo.load(id)
        if (layers == null) {
            // Saved character is missing: fall back to the default instead of showing nothing.
            prefs.selectedCharacter = DEFAULT_CHARACTER
            _ui.update { it.copy(selectedId = DEFAULT_CHARACTER, layers = CharacterLayers(vector = VectorStyle.CORE)) }
            if (announce) showMessage("That character isn't available. Switched to ULTRON Core.")
            return@launch
        }
        prefs.selectedCharacter = id
        _ui.update { it.copy(selectedId = id, layers = layers, studioPreview = if (it.studioOpen) layers else it.studioPreview) }
        if (announce) {
            showMessage("${repo.info(id)?.name ?: "Character"} selected.")
            showMood(CharacterState.GREETING, 2500)
        }
    }

    fun restoreDefault() = selectCharacter(DEFAULT_CHARACTER)

    fun importMine(uri: Uri) = viewModelScope.launch {
        val r = repo.importImage(CharacterRepository.MINE, "My character", uri)
        showMessage(r)
        refreshCharacters()
        if (r.contains("saved")) selectCharacter(CharacterRepository.MINE, announce = false)
    }

    // ---------- animation (Studio) ----------
    fun setAnimIntensity(v: Float) { prefs.animIntensity = v; _ui.update { it.copy(animIntensity = v) } }
    fun setAnimSpeed(v: Float) { prefs.animSpeed = v; _ui.update { it.copy(animSpeed = v) } }

    /** Shows a character in the Studio preview without selecting it. */
    fun previewCharacter(id: String) = viewModelScope.launch {
        val layers = repo.load(id)
        if (layers == null) showMessage("That character isn't available.") else _ui.update { it.copy(studioPreview = layers) }
    }

    /** Saves face points placed in the Studio, then reloads so home and preview use them. */
    fun saveRig(id: String, rig: com.ultron.app.anim.Rig) = viewModelScope.launch {
        showMessage(repo.saveRig(id, rig))
        reloadRig(id)
    }

    fun resetRig(id: String) = viewModelScope.launch {
        val r = repo.resetRig(id)
        showMessage(if (r == null) "Couldn't find face points." else "Face points found again automatically (${r.source}).")
        reloadRig(id)
    }

    private suspend fun reloadRig(id: String) {
        val layers = repo.load(id) ?: return
        _ui.update {
            it.copy(
                layers = if (it.selectedId == id) layers else it.layers,
                studioPreview = if (it.studioPreview?.id == id) layers else it.studioPreview,
            )
        }
    }

    fun deleteCharacter(id: String) = viewModelScope.launch {
        showMessage(repo.delete(id))
        refreshCharacters()
        if (_ui.value.selectedId == id) selectCharacter(DEFAULT_CHARACTER, announce = false).join()
        _ui.update { if (it.studioPreview?.id == id) it.copy(studioPreview = it.layers) else it }
    }

    /** Runs the LOCAL toon filter on a photo and shows a preview. Nothing is saved until you confirm. */
    fun makeToonPreview(uri: Uri) = viewModelScope.launch {
        _ui.update { it.copy(toonBusy = true, toonPreview = null) }
        val photo = repo.readPhoto(uri, 1600)
        if (photo == null) {
            _ui.update { it.copy(toonBusy = false) }
            return@launch showMessage("Couldn't read that photo.")
        }
        val result = withContext(Dispatchers.Default) { ToonFilter.apply(photo) }
        photo.recycle()
        toonResult = result
        _ui.update { it.copy(toonBusy = false, toonPreview = result.asImageBitmap()) }
    }

    fun confirmToon() = viewModelScope.launch {
        val bmp = toonResult ?: return@launch
        val id = "photo_${System.currentTimeMillis()}"
        val r = repo.saveBitmap(id, "Photo toon", bmp)
        discardToon()
        showMessage(r)
        refreshCharacters()
        if (r.endsWith("saved.")) selectCharacter(id, announce = false)
    }

    fun discardToon() {
        toonResult = null
        _ui.update { it.copy(toonPreview = null, toonBusy = false) }
    }

    private suspend fun refreshCharacters() {
        val cards = repo.privateCards()
        _ui.update { it.copy(privateCharacters = cards) }
    }

    // ---------- device ----------
    private fun readDevice(ctx: Context): DeviceInfo {
        val bm = ctx.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        @Suppress("DEPRECATION")
        val apps = ctx.packageManager.queryIntentActivities(launcher, 0).size
        return DeviceInfo(
            batteryPercent = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY),
            charging = bm.isCharging,
            installedApps = apps,
            time = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date()),
        )
    }

    override fun onCleared() {
        speechIn.release()
        speechOut.shutdown()
    }
}
