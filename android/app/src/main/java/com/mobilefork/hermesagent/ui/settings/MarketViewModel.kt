package com.mobilefork.hermesagent.ui.settings

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.mobilefork.hermesagent.data.CapabilitiesSnapshot
import com.mobilefork.hermesagent.data.CheckedSkill
import com.mobilefork.hermesagent.data.Connector
import com.mobilefork.hermesagent.data.FoundSkill
import com.mobilefork.hermesagent.data.MarketBridge
import com.mobilefork.hermesagent.data.McpRuntimeBridge
import com.mobilefork.hermesagent.data.McpSettingsStore
import com.mobilefork.hermesagent.island.IslandNotice
import com.mobilefork.hermesagent.ui.i18n.MarketWords
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class SignInPhase { Preparing, Browser, Finishing }

data class SigningIn(val id: String, val phase: SignInPhase = SignInPhase.Preparing, val flow: String = "", val address: String = "")

data class MarketUiState(
    val connectors: List<Connector> = emptyList(),
    val signingIn: SigningIn? = null,
    /** The connector being switched, and what went wrong with one, by its id. */
    val busy: String = "",
    val problems: Map<String, String> = emptyMap(),
    val found: List<FoundSkill> = emptyList(),
    val searching: Boolean = false,
    val searchProblem: String = "",
    val checking: String = "",
    val checked: Pair<String, CheckedSkill>? = null,
    val installing: Boolean = false,
)

/** Connects services and installs other people's skills. A sign-in goes on while the browser is in front. */
class MarketViewModel(application: Application) : AndroidViewModel(application) {
    private val _state = MutableStateFlow(MarketUiState())
    val state: StateFlow<MarketUiState> = _state.asStateFlow()
    private val app: Application get() = getApplication()
    private var signIn: Job? = null
    private var search: Job? = null
    private var searched = ""

    fun refresh() {
        if (!MarketBridge.available) return
        viewModelScope.launch {
            repeat(200) {
                if (load()) return@launch
                delay(1_500)
            }
        }
    }

    private suspend fun load(): Boolean {
        val list = withContext(Dispatchers.IO) { MarketBridge.connectors(app) } ?: return false
        _state.update { it.copy(connectors = list) }
        return true
    }

    fun connect(connector: Connector, words: MarketWords) {
        signIn?.cancel()
        _state.update { it.copy(signingIn = SigningIn(connector.id), problems = it.problems - connector.id) }
        signIn = viewModelScope.launch {
            var flow = ""
            var over = false
            try {
                // The browser is about to cover the app, and its answer comes back to this process.
                IslandNotice.holding.value = true
                withContext(Dispatchers.IO) { McpSettingsStore(app).allowConnectors() }
                var step = withContext(Dispatchers.IO) { MarketBridge.startSignIn(app, connector.id, "${connector.label}: ${words.connected}", words.back) }
                flow = step.flow
                var opened = false
                while (step.state != "done" && step.state != "failed") {
                    val phase = when (step.state) {
                        "browser" -> SignInPhase.Browser
                        "finishing" -> SignInPhase.Finishing
                        else -> SignInPhase.Preparing
                    }
                    _state.update { it.copy(signingIn = SigningIn(connector.id, phase, flow, step.address.ifBlank { it.signingIn?.address.orEmpty() })) }
                    if (!opened && step.address.isNotBlank()) {
                        opened = true
                        if (!open(step.address)) {
                            fail(connector.id, "no_browser")
                            return@launch
                        }
                    }
                    delay(350)
                    step = withContext(Dispatchers.IO) { MarketBridge.signInState(flow) }
                }
                over = true
                if (step.state == "failed") {
                    fail(connector.id, step.problem)
                    return@launch
                }
                _state.update { it.copy(signingIn = SigningIn(connector.id, SignInPhase.Finishing)) }
                put(connector, on = true)
            } finally {
                IslandNotice.holding.value = false
                if (!over && flow.isNotBlank()) Thread { MarketBridge.cancelSignIn(flow) }.start()
                _state.update { if (it.signingIn?.id == connector.id) it.copy(signingIn = null) else it }
            }
        }
    }

    private fun fail(id: String, problem: String) = _state.update { it.copy(problems = it.problems + (id to problem)) }

    /** Only a web page over HTTPS: the address comes from the service. */
    internal fun open(address: String): Boolean {
        val uri = Uri.parse(address)
        if (uri.scheme != "https" || uri.host.isNullOrBlank()) return false
        return runCatching { app.startActivity(Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
    }

    fun openAgain() { _state.value.signingIn?.address?.takeIf { it.isNotBlank() }?.let(::open) }

    fun cancelSignIn() { signIn?.cancel() }

    fun setOn(connector: Connector, on: Boolean) = change(connector.id) {
        withContext(Dispatchers.IO) { McpSettingsStore(app).allowConnectors() }
        put(connector, on)
    }

    private suspend fun put(connector: Connector, on: Boolean) {
        withContext(Dispatchers.IO) {
            McpSettingsStore(app).saveConnector(connector, on)
            McpRuntimeBridge.reloadIntoRuntime(app)
        }
        load()
    }

    fun disconnect(connector: Connector) = change(connector.id) {
        withContext(Dispatchers.IO) {
            McpSettingsStore(app).removeConnector(connector.id)
            McpRuntimeBridge.reloadIntoRuntime(app)
            MarketBridge.forget(app, connector.id)
        }
        load()
    }

    private fun change(id: String, action: suspend () -> Unit) {
        if (_state.value.busy.isNotEmpty()) return
        _state.update { it.copy(busy = id, problems = it.problems - id) }
        viewModelScope.launch {
            runCatching { action() }.onFailure { fail(id, "failed") }
            _state.update { it.copy(busy = "") }
        }
    }

    // ------------------------------------------------------------------------------ skills

    /** Looks outside once the person stops typing. */
    fun search(query: String) {
        val wanted = query.trim().takeIf { it.length >= 2 && MarketBridge.available }.orEmpty()
        if (wanted == searched) return
        searched = wanted
        search?.cancel()
        _state.update { it.copy(found = emptyList(), searching = wanted.isNotEmpty(), searchProblem = "") }
        if (wanted.isEmpty()) return
        search = viewModelScope.launch {
            delay(600)
            val result = withContext(Dispatchers.IO) { MarketBridge.searchSkills(app, wanted) }
            if (wanted != searched) return@launch
            _state.update { it.copy(found = result.getOrDefault(emptyList()), searching = false, searchProblem = result.exceptionOrNull()?.message.orEmpty()) }
        }
    }

    fun check(skill: FoundSkill) {
        if (_state.value.checking.isNotEmpty() || _state.value.installing) return
        _state.update { it.copy(checking = skill.id, checked = null, problems = it.problems - skill.id) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { MarketBridge.checkSkill(app, skill.id) }
            // Closed in the meantime: nothing stays behind.
            if (_state.value.checking != skill.id) {
                result.getOrNull()?.let { withContext(Dispatchers.IO) { MarketBridge.discard(it.check) } }
                return@launch
            }
            _state.update {
                it.copy(checking = "", checked = result.getOrNull()?.let { found -> skill.id to found },
                    problems = result.exceptionOrNull()?.let { error -> it.problems + (skill.id to error.message.orEmpty()) } ?: it.problems)
            }
        }
    }

    fun install(skill: FoundSkill, onChanged: (CapabilitiesSnapshot) -> Unit) {
        val checked = _state.value.checked?.takeIf { it.first == skill.id }?.second ?: return
        if (_state.value.installing) return
        _state.update { it.copy(installing = true) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { MarketBridge.installChecked(app, checked.check) }
            _state.update {
                it.copy(
                    installing = false, checked = null,
                    found = if (result.isSuccess) it.found.map { row -> if (row.id == skill.id) row.copy(installed = true) else row } else it.found,
                    problems = result.exceptionOrNull()?.let { error -> it.problems + (skill.id to error.message.orEmpty()) } ?: it.problems,
                )
            }
            result.onSuccess(onChanged)
        }
    }

    /** The sheet closed without installing. */
    fun forgetCheck() {
        val checked = _state.value.checked?.second
        if (_state.value.installing) return
        _state.update { it.copy(checking = "", checked = null) }
        if (checked != null) viewModelScope.launch(Dispatchers.IO) { MarketBridge.discard(checked.check) }
    }
}
