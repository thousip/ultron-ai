package com.ultron.app.core

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.BatteryManager
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ultron.app.brain.CompanionBrain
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
    private val _ui = MutableStateFlow(
        UiState(
            muted = prefs.muted, lang = prefs.lang, onlineSpeech = prefs.onlineSpeech, selectedId = prefs.selectedCharacter,
            animIntensity = prefs.animIntensity, animSpeed = prefs.animSpeed,
        ),
    )
    val ui: StateFlow<UiState> = _ui.asStateFlow()

    private var moodJob: Job? = null
    private var toonResult: android.graphics.Bitmap? = null

    private val speechOut = SpeechOutput(app) { speaking ->
        _ui.update { it.copy(speaking = speaking) }
        if (!speaking) settleToIdle(2500)
    }

    private val speechIn = SpeechInput(app, object : SpeechInput.Listener {
        override fun onListening() = _ui.update { it.copy(listening = true, state = CharacterState.LISTENING) }
        override fun onLevel(level: Float) = _ui.update { it.copy(level = level) }
        override fun onPartial(text: String) = _ui.update { it.copy(partial = text) }
        override fun onFinal(text: String) {
            _ui.update { it.copy(listening = false, partial = "", level = 0f) }
            handleUserText(text)
        }
        override fun onError(message: String, code: Int) {
            _ui.update { it.copy(listening = false, partial = "", level = 0f) }
            showMood(CharacterState.ERROR, 2500)
            showMessage(message)
        }
    })

    init {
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
                delay(30_000)
            }
        }
    }

    // ---------- screens ----------
    fun setState(s: CharacterState) { moodJob?.cancel(); _ui.update { it.copy(state = s, cue = AnimCue(it.cue.seq + 1)) } }
    fun togglePanels() = _ui.update { it.copy(panelsOpen = !it.panelsOpen) }
    fun expandPanel(p: PanelId?) = _ui.update { it.copy(expandedPanel = p) }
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
            }
            else -> {
                if (s.speaking) speechOut.stop()
                moodJob?.cancel()
                _ui.update { it.copy(listening = true, partial = "", state = CharacterState.LISTENING) }
                speechIn.start(s.lang.tag, s.onlineSpeech)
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
    /** Text from the mic or typed in the chat. Replies come from the OFFLINE brain only. */
    fun handleUserText(raw: String) {
        val text = raw.trim()
        if (text.isEmpty()) return
        val userTe = CompanionBrain.isTelugu(text)
        val question = CompanionBrain.isQuestion(text)
        addMessage(ChatMessage(Role.USER, text, System.currentTimeMillis(), userTe))
        moodJob?.cancel()
        _ui.update { it.copy(state = CharacterState.THINKING, cue = AnimCue(it.cue.seq + 1, null, question)) }
        viewModelScope.launch {
            delay(450)
            val reply = CompanionBrain.reply(text, _ui.value.device, preferTelugu = _ui.value.lang == VoiceLang.TELUGU && userTe)
            addMessage(ChatMessage(Role.ULTRON, reply.text, System.currentTimeMillis(), reply.telugu))
            _ui.update { it.copy(state = reply.mood, cue = AnimCue(it.cue.seq + 1, reply.category, question)) }
            if (_ui.value.muted) {
                settleToIdle(3500)
            } else {
                val err = speechOut.speak(reply.text, reply.telugu)
                if (err != null) { showMessage(err); settleToIdle(3500) }
            }
        }
    }

    fun clearConversation() {
        speechOut.stop()
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) { history.clear() }
            if (ok) _ui.update { it.copy(messages = emptyList()) }
            showMessage(if (ok) "Conversation history deleted from this phone." else "Couldn't delete the history.")
        }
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
        speechIn.stop()
        speechOut.shutdown()
    }
}
