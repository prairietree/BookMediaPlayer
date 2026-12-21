package io.github.prairietree.bookmediaplayer.library

import android.app.Application
import android.database.sqlite.SQLiteException
import android.util.Log
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.prairietree.bookmediaplayer.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class TagsState(
    val tags: List<TagWithCount> = emptyList(),
    val isLoading: Boolean = true,
    @StringRes val error: Int? = null,
    @StringRes val successMessage: Int? = null
)

class TagsViewModel(application: Application) : AndroidViewModel(application) {
    private val tagDao = BookDatabase.getInstance(application).tagDao()

    private val _state = MutableStateFlow(TagsState())
    val state: StateFlow<TagsState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            tagDao.observeTagsWithCounts()
                .catch { e ->
                    Log.e(TAG, "Failed to observe tags", e)
                    _state.update { it.copy(isLoading = false, error = R.string.library_load_error) }
                }
                .collect { tags ->
                    _state.update { it.copy(tags = tags, isLoading = false) }
                }
        }
    }

    fun addTag(label: String, onAdded: () -> Unit = {}) {
        val trimmed = label.trim()
        if (trimmed.isEmpty()) {
            _state.update { it.copy(error = R.string.invalid_tag_label) }
            return
        }
        viewModelScope.launch {
            try {
                val existing = withContext(Dispatchers.IO) { tagDao.findByLabel(trimmed) }
                if (existing != null) {
                    _state.update { it.copy(error = R.string.tag_already_exists) }
                    return@launch
                }
                val id = withContext(Dispatchers.IO) { tagDao.insert(Tag(label = trimmed)) }
                if (id == -1L) {
                    // Unique index rejected the insert (e.g., a concurrent add); stop the success path.
                    _state.update { it.copy(error = R.string.tag_already_exists) }
                    return@launch
                }
                _state.update { it.copy(successMessage = R.string.tag_added_successfully) }
                onAdded()
            } catch (e: SQLiteException) {
                Log.e(TAG, "Failed to add tag", e)
                _state.update { it.copy(error = R.string.library_save_error) }
            }
        }
    }

    fun renameTag(id: Long, label: String, onRenamed: () -> Unit = {}) {
        val trimmed = label.trim()
        if (trimmed.isEmpty()) {
            _state.update { it.copy(error = R.string.invalid_tag_label) }
            return
        }
        viewModelScope.launch {
            try {
                val updated = withContext(Dispatchers.IO) { tagDao.rename(id, trimmed) }
                if (updated == 0) {
                    _state.update { it.copy(error = R.string.tag_not_found) }
                } else {
                    onRenamed()
                }
            } catch (e: SQLiteException) {
                Log.e(TAG, "Failed to rename tag", e)
                _state.update { it.copy(error = R.string.library_save_error) }
            }
        }
    }

    fun removeTag(id: Long) {
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { tagDao.deleteWithAssociations(id) }
            } catch (e: SQLiteException) {
                Log.e(TAG, "Failed to delete tag", e)
                _state.update { it.copy(error = R.string.library_save_error) }
            }
        }
    }

    fun clearError() {
        _state.update { it.copy(error = null) }
    }

    fun clearSuccessMessage() {
        _state.update { it.copy(successMessage = null) }
    }

    companion object {
        private const val TAG = "TagsViewModel"
    }
}
