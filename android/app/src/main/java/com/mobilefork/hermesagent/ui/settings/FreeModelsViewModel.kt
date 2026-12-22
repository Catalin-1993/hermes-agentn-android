package com.mobilefork.hermesagent.ui.settings

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.mobilefork.hermesagent.data.ProviderPresets
import com.mobilefork.hermesagent.device.HermesProviderSetupWebActivity
import com.mobilefork.hermesagent.freemodels.FreeModel
import com.mobilefork.hermesagent.freemodels.FreeModelCatalog
import com.mobilefork.hermesagent.freemodels.FreeModels
import com.mobilefork.hermesagent.freemodels.FreeService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class FreeSetupState(
    val busy: FreeService? = null,
    val problems: Map<FreeService, String> = emptyMap(),
    val models: List<FreeModel> = emptyList(),
)

/** Connecting the free services, from the setup guide and from Settings. */
class FreeModelsViewModel(application: Application) : AndroidViewModel(application) {
    private val app: Application get() = getApplication()
    internal var catalog = FreeModelCatalog(application)
    private val _state = MutableStateFlow(FreeSetupState())
    val state: StateFlow<FreeSetupState> = _state.asStateFlow()

    fun refresh() {
        viewModelScope.launch {
            val connected = withContext(Dispatchers.IO) {
                FreeModels.refresh(app)
                FreeModels.connected(app)
            }
            val models = withContext(Dispatchers.IO) { connected.map { async { catalog.models(it) } }.awaitAll().flatten() }
            _state.update { it.copy(models = models) }
        }
    }

    /** With the key already on the phone when [key] is blank; false when there is none to use. */
    fun connect(service: FreeService, key: String = "") {
        if (_state.value.busy != null) return
        _state.update { it.copy(busy = service, problems = it.problems - service) }
        viewModelScope.launch {
            val problem = withContext(Dispatchers.IO) {
                val given = ProviderPresets.parseCredentialInput(service.id, key).apiKey.ifBlank { FreeModels.key(app, service) }
                val check = if (given.isBlank()) null else catalog.check(service, given)
                if (check?.problem == "") {
                    catalog.forget(service)
                    FreeModels.connect(app, service, given, check.dailyLimit)
                }
                check?.problem ?: "key"
            }
            _state.update { it.copy(busy = null, problems = if (problem.isEmpty()) it.problems - service else it.problems + (service to problem)) }
            if (problem.isEmpty()) refresh()
        }
    }

    /** Whether OpenRouter can be connected without signing in again. */
    suspend fun hasKey(service: FreeService): Boolean = withContext(Dispatchers.IO) { FreeModels.key(app, service).isNotBlank() }

    fun disconnect(service: FreeService) = change { FreeModels.disconnect(app, service) }
    fun moveUp(service: FreeService) = change { FreeModels.moveUp(app, service) }

    private fun change(action: () -> Unit) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { action() }
            refresh()
        }
    }

    fun open(service: FreeService, address: String) {
        val opened = HermesProviderSetupWebActivity.open(app, Uri.parse(address), service.label).success
        _state.update { it.copy(problems = if (opened) it.problems - service else it.problems + (service to "no_browser")) }
    }
}
