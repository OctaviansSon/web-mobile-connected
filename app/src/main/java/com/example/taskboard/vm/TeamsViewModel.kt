package com.example.taskboard.vm

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.taskboard.TeamBody
import com.example.taskboard.TeamDto
import com.example.taskboard.cache.RemoteCache
import com.example.taskboard.data.Repository
import com.example.taskboard.data.onErr
import com.example.taskboard.data.onOk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class TeamsUiState(
    val teams: List<TeamDto> = emptyList(),
    val loading: Boolean = true,
    val error: String? = null,
    val message: String? = null,
    val offline: Boolean = false   // showing saved teams because the server cannot be reached
)

/** Teams list. The screen always reads the Room cache; the network only refreshes it. */
class TeamsViewModel(
    private val repo: Repository,
    private val cache: RemoteCache
) : ViewModel() {

    private val _state = MutableStateFlow(TeamsUiState())
    val state: StateFlow<TeamsUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            cache.teams().collect { cached ->
                _state.update { it.copy(teams = cached, loading = if (cached.isEmpty()) it.loading else false) }
            }
        }
    }

    fun refresh() {
        viewModelScope.launch {
            _state.update { it.copy(error = null) }
            repo.call { listTeams() }
                .onOk { teams ->
                    cache.saveTeams(teams)   // the flow above updates the list
                    _state.update { it.copy(loading = false, offline = false) }
                }
                .onErr { err ->
                    _state.update { s ->
                        val usingCache = s.teams.isNotEmpty() && err.code == 0
                        s.copy(
                            loading = false,
                            offline = usingCache,
                            error = if (usingCache) null else err.message
                        )
                    }
                }
        }
    }

    fun create(name: String, description: String, onCreated: (Int) -> Unit) {
        viewModelScope.launch {
            repo.call { newTeam(TeamBody(name.trim(), description.trim())) }
                .onOk { team -> onCreated(team.id) }
                .onErr { err -> _state.update { it.copy(message = err.message) } }
        }
    }

    fun consumeMessage() = _state.update { it.copy(message = null) }
}
