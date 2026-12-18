package fr.bifurk

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import fr.bifurk.data.settings.NetworkConsents
import fr.bifurk.data.settings.SettingsRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface MainUiState {
    data object Loading : MainUiState
    data class AskConsent(val current: NetworkConsents) : MainUiState
    data class Ready(val consents: NetworkConsents) : MainUiState
}

@HiltViewModel
class MainViewModel @Inject constructor(
    private val settings: SettingsRepository,
) : ViewModel() {

    val uiState: StateFlow<MainUiState> = settings.consents
        .map { if (it.answered) MainUiState.Ready(it) else MainUiState.AskConsent(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MainUiState.Loading)

    fun saveConsents(consents: NetworkConsents) {
        viewModelScope.launch { settings.saveConsents(consents) }
    }
}
