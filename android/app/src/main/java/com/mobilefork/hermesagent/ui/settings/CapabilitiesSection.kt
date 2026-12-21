package com.mobilefork.hermesagent.ui.settings

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.mobilefork.hermesagent.data.CapabilitiesBridge
import com.mobilefork.hermesagent.data.MarketBridge
import com.mobilefork.hermesagent.data.CapabilitiesSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class CapabilitiesUiState(
    val loading: Boolean = true,
    val waitingForAgent: Boolean = false,
    val snapshot: CapabilitiesSnapshot = CapabilitiesSnapshot(ok = false),
    /** The item being changed, so only its row shows progress. */
    val busyKey: String = "",
    val error: String = "",
)

class CapabilitiesViewModel(application: Application) : AndroidViewModel(application) {
    private val _uiState = MutableStateFlow(CapabilitiesUiState())
    val uiState: StateFlow<CapabilitiesUiState> = _uiState.asStateFlow()

    fun refresh() {
        viewModelScope.launch {
            _uiState.update { it.copy(loading = true, error = "") }
            // The agent's runtime starts with the app; wait for it rather than showing an error.
            repeat(20) { attempt ->
                val snapshot = withContext(Dispatchers.IO) { CapabilitiesBridge.list(getApplication()) }
                if (snapshot.error != CapabilitiesBridge.PYTHON_NOT_READY || attempt == 19) {
                    apply(snapshot, busyKey = "")
                    return@launch
                }
                _uiState.update { it.copy(waitingForAgent = true) }
                delay(1_500)
            }
        }
    }

    fun setSkill(name: String, enabled: Boolean) = change(name) { CapabilitiesBridge.setSkillEnabled(it, name, enabled) }
    fun installSkill(identifier: String) = change(identifier) { CapabilitiesBridge.installSkill(it, identifier) }
    fun setPlugin(key: String, enabled: Boolean) = change(key) { CapabilitiesBridge.setPluginEnabled(it, key, enabled) }
    fun setToolset(key: String, enabled: Boolean) = change(key) { CapabilitiesBridge.setToolsetEnabled(it, key, enabled) }

    private fun change(key: String, action: (Application) -> CapabilitiesSnapshot) {
        if (_uiState.value.busyKey.isNotEmpty()) return
        viewModelScope.launch {
            _uiState.update { it.copy(busyKey = key, error = "") }
            val snapshot = withContext(Dispatchers.IO) { action(getApplication()) }
            apply(snapshot, busyKey = "")
        }
    }

    /** Read elsewhere: after a skill from the community was installed. */
    fun show(snapshot: CapabilitiesSnapshot) = apply(snapshot, busyKey = "")

    fun removeSkill(name: String) = change(name) { app ->
        MarketBridge.removeSkill(app, name).getOrElse { CapabilitiesSnapshot(ok = false, error = it.message.orEmpty()) }
    }

    private fun apply(snapshot: CapabilitiesSnapshot, busyKey: String) {
        _uiState.update { state ->
            if (snapshot.ok) {
                CapabilitiesUiState(loading = false, snapshot = snapshot, busyKey = busyKey)
            } else {
                // A failed change keeps the last good lists and says what went wrong.
                state.copy(loading = false, waitingForAgent = false, busyKey = busyKey, error = snapshot.error)
            }
        }
    }
}
