package com.haudio.feature.dsp

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.haudio.core.model.EqBand
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject

@Immutable
data class DspUiState(
    val enabled: Boolean = false,
    val bands: ImmutableList<EqBand> = persistentListOf(),
)

sealed interface DspUiIntent {
    data class SetEnabled(val enabled: Boolean) : DspUiIntent
}

@HiltViewModel
class DspViewModel @Inject constructor() : ViewModel() {

    private val _uiState = MutableStateFlow(DspUiState())
    val uiState: StateFlow<DspUiState> = _uiState.asStateFlow()

    fun onIntent(intent: DspUiIntent) {
        when (intent) {
            is DspUiIntent.SetEnabled -> _uiState.update { it.copy(enabled = intent.enabled) }
        }
    }
}

@Composable
fun DspRoute(
    modifier: Modifier = Modifier,
    viewModel: DspViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    DspScreen(
        state = state,
        modifier = modifier,
    )
}

@Composable
fun DspScreen(
    state: DspUiState,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = "DSP Engine (${if (state.enabled) "Active" else "Bypass"})",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
