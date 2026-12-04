package com.ultron.app.core

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.BatteryManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ultron.app.character.CharacterRepository
import com.ultron.app.character.Layer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

/** Holds everything the home screen shows. The UI only reads [ui] and calls these functions. */
class UltronViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = CharacterRepository(app)
    private val _ui = MutableStateFlow(UiState())
    val ui: StateFlow<UiState> = _ui.asStateFlow()

    init {
        viewModelScope.launch { reloadCharacter() }
        viewModelScope.launch {
            while (true) {
                val info = withContext(Dispatchers.IO) { readDevice(getApplication()) }
                _ui.update { it.copy(device = info) }
                delay(30_000)
            }
        }
    }

    fun setState(s: CharacterState) = _ui.update { it.copy(state = s) }
    fun togglePanels() = _ui.update { it.copy(panelsOpen = !it.panelsOpen) }
    fun expandPanel(p: PanelId?) = _ui.update { it.copy(expandedPanel = p) }
    fun openSettings(open: Boolean) = _ui.update { it.copy(settingsOpen = open) }
    fun showMessage(m: String?) = _ui.update { it.copy(message = m) }

    fun importLayer(layer: Layer, uri: Uri) = viewModelScope.launch {
        val result = repo.import(layer, uri)
        reloadCharacter()
        showMessage(result)
    }

    fun removeLayer(layer: Layer) = viewModelScope.launch {
        val result = withContext(Dispatchers.IO) { repo.remove(layer) }
        reloadCharacter()
        showMessage(result)
    }

    private suspend fun reloadCharacter() {
        val layers = repo.load()
        _ui.update { it.copy(layers = layers, loaded = true) }
    }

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
}
