package com.haudio.feature.tageditor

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
import com.haudio.core.tags.TagRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject

@Immutable
data class TagEditorUiState(
    val backendInfo: String = "",
    val isSaving: Boolean = false,
)

sealed interface TagEditorUiIntent {
    data object Save : TagEditorUiIntent
}

@HiltViewModel
class TagEditorViewModel @Inject constructor(
    tagRepository: TagRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        TagEditorUiState(
            backendInfo = tagRepository.backendInfo(),
        ),
    )
    val uiState: StateFlow<TagEditorUiState> = _uiState.asStateFlow()

    fun onIntent(intent: TagEditorUiIntent) {
        when (intent) {
            TagEditorUiIntent.Save -> Unit
        }
    }
}

@Composable
fun TagEditorRoute(
    modifier: Modifier = Modifier,
    viewModel: TagEditorViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    TagEditorScreen(
        state = state,
        modifier = modifier,
    )
}

@Composable
fun TagEditorScreen(
    state: TagEditorUiState,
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
            text = "Tag Editor",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = state.backendInfo,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}
