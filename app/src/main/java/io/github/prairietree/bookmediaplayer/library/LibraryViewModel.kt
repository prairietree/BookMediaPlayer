package io.github.prairietree.bookmediaplayer.library

import android.app.Application
import android.content.Intent
import android.database.sqlite.SQLiteException
import android.net.Uri
import android.util.Log
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.prairietree.bookmediaplayer.R
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class LibraryState(
    val books: List<Book> = emptyList(),
    val playlists: List<PlaylistChoice> = emptyList(),
    val isLoading: Boolean = true,
    val isImporting: Boolean = false,
    val isFindingPlaylists: Boolean = false,
    val isSavingTitle: Boolean = false,
    val showPlaylistPicker: Boolean = false,
    val bulkCandidates: List<BulkImportCandidate> = emptyList(),
    val isFindingBulkImports: Boolean = false,
    val isBulkPreviewVisible: Boolean = false,
    val useBulkFolderTags: Boolean = false,
    val bulkSharedTag: String = "",
    val singleFileCandidates: List<BulkImportCandidate> = emptyList(),
    val isFindingSingleFiles: Boolean = false,
    val isSingleFilePreviewVisible: Boolean = false,
    val sharedSingleFileTag: String = "",
    val bookTags: Map<Long, List<String>> = emptyMap(),
    @StringRes val error: Int? = null,
    @StringRes val libraryError: Int? = null,
) {
    /** True while any import or discovery operation is running; used to block overlapping operations. */
    val isBusy: Boolean
        get() = isImporting || isFindingPlaylists || isFindingBulkImports || isFindingSingleFiles
}

class LibraryViewModel(application: Application) : AndroidViewModel(application) {
    private val database = BookDatabase.getInstance(application)
    private val dao = database.bookDao()
    private val tagDao = database.tagDao()
    private val _state = MutableStateFlow(LibraryState())
    private val durationBackfill = Channel<Long>(Channel.UNLIMITED)
    private val attemptedDurationBookIds = mutableSetOf<Long>()
    val state = _state.asStateFlow()

    fun observeTrackCount(bookId: Long): Flow<Int> = dao.observeTrackCount(bookId)

    fun observeTracks(bookId: Long): Flow<List<BookTrack>> = dao.observeTracks(bookId)

    init {
        viewModelScope.launch {
            dao.observeBooks()
                .catch { error ->
                    if (error !is SQLiteException) throw error
                    Log.e(TAG, "Failed to load library", error)
                    _state.update { it.copy(isLoading = false, libraryError = R.string.library_load_error) }
                }
                .collect { books ->
                    _state.update { it.copy(books = books, isLoading = false) }
                    books.filter { (it.durationMs == null || it.durationMs <= 0) && attemptedDurationBookIds.add(it.id) }
                        .forEach { durationBackfill.send(it.id) }
                }
        }
        viewModelScope.launch {
            tagDao.observeBookTagLabels()
                .catch { error ->
                    if (error !is SQLiteException) throw error
                    Log.e(TAG, "Failed to load book tags", error)
                    emit(emptyList())
                }
                .collect { rows ->
                    val grouped = rows
                        .map { it.bookId to it.label.trim() }
                        .filter { (_, label) -> label.isNotEmpty() }
                        .groupBy({ it.first }, { it.second })
                        .mapValues { (_, labels) -> labels.distinctBy { it.lowercase() } }
                    _state.update { it.copy(bookTags = grouped) }
                }
        }
        viewModelScope.launch(Dispatchers.IO) {
            for (id in durationBackfill) {
                try {
                    backfillBookDuration(dao, id) { uri ->
                        probeDurationMs(application.contentResolver, Uri.parse(uri))
                    }
                } catch (error: SQLiteException) {
                    Log.e(TAG, "Failed to save book duration", error)
                    _state.update { it.copy(error = R.string.library_save_error) }
                }
            }
        }
    }

    fun reportPickerError() {
        _state.update { it.copy(error = R.string.import_error) }
    }

    fun importAudio(uri: Uri, flags: Int) {
        importDocument(uri, flags, isFolder = false)
    }

    fun importFolder(uri: Uri, flags: Int) {
        importDocument(uri, flags, isFolder = true)
    }

    fun findPlaylists(uri: Uri, flags: Int) {
        if (_state.value.isBusy) return
        _state.update { it.copy(playlists = emptyList(), isFindingPlaylists = true, error = null) }
        viewModelScope.launch {
            try {
                val choices = withContext(Dispatchers.IO) {
                    persistReadPermission(uri, flags)
                    findPlaylists(getApplication<Application>().contentResolver, uri)
                }
                if (choices.isEmpty()) {
                    _state.update { it.copy(error = R.string.no_playlists_error) }
                } else {
                    _state.update { it.copy(playlists = choices, showPlaylistPicker = true) }
                }
            } catch (error: SecurityException) {
                Log.e(TAG, "Failed to persist playlist folder access", error)
                _state.update { it.copy(error = R.string.import_permission_error) }
            } catch (error: IOException) {
                Log.e(TAG, "Failed to scan playlist folder", error)
                _state.update { it.copy(error = R.string.import_error) }
            } catch (error: IllegalArgumentException) {
                Log.e(TAG, "Invalid playlist folder or provider metadata", error)
                _state.update { it.copy(error = R.string.import_error) }
            } finally {
                _state.update { it.copy(isFindingPlaylists = false) }
            }
        }
    }

    fun dismissPlaylistPicker() {
        _state.update { it.copy(playlists = emptyList(), showPlaylistPicker = false) }
    }

    fun findBulkImports(uri: Uri, flags: Int) {
        val current = _state.value
        if (current.isBusy) return
        _state.update {
            it.copy(
                bulkCandidates = emptyList(),
                isFindingBulkImports = true,
                isBulkPreviewVisible = false,
                error = null,
            )
        }
        viewModelScope.launch {
            try {
                val candidates = withContext(Dispatchers.IO) {
                    persistReadPermission(uri, flags)
                    val resolver = getApplication<Application>().contentResolver
                    val discovered = discoverBulkImports(resolver, uri)
                    filterImportedBulkCandidates(
                        discovered,
                        dao.findAllSourceUris().toSet(),
                        dao.findAllTrackUris().toSet(),
                    )
                }
                if (candidates.isEmpty()) {
                    _state.update { it.copy(error = R.string.no_bulk_imports_error) }
                } else {
                    _state.update { it.copy(bulkCandidates = candidates, isBulkPreviewVisible = true) }
                }
            } catch (error: SecurityException) {
                Log.e(TAG, "Failed to persist bulk folder access", error)
                _state.update { it.copy(error = R.string.import_permission_error) }
            } catch (error: IOException) {
                Log.e(TAG, "Failed to scan folder for bulk import", error)
                _state.update { it.copy(error = R.string.import_error) }
            } catch (error: IllegalArgumentException) {
                Log.e(TAG, "Invalid bulk folder or provider metadata", error)
                _state.update { it.copy(error = R.string.import_error) }
            } catch (error: SQLiteException) {
                Log.e(TAG, "Failed to read library for bulk import", error)
                _state.update { it.copy(error = R.string.library_save_error) }
            } finally {
                _state.update { it.copy(isFindingBulkImports = false) }
            }
        }
    }

    fun findSingleFileImports(uri: Uri, flags: Int) {
        val current = _state.value
        if (current.isBusy) return
        _state.update {
            it.copy(
                singleFileCandidates = emptyList(),
                isFindingSingleFiles = true,
                isSingleFilePreviewVisible = false,
                error = null,
            )
        }
        viewModelScope.launch {
            try {
                val candidates = withContext(Dispatchers.IO) {
                    persistReadPermission(uri, flags)
                    val resolver = getApplication<Application>().contentResolver
                    val discovered = discoverSingleFileImports(resolver, uri)
                    filterImportedBulkCandidates(
                        discovered,
                        dao.findAllSourceUris().toSet(),
                        dao.findAllTrackUris().toSet(),
                    )
                }
                if (candidates.isEmpty()) {
                    _state.update { it.copy(error = R.string.no_single_file_imports_error) }
                } else {
                    _state.update { it.copy(singleFileCandidates = candidates, isSingleFilePreviewVisible = true) }
                }
            } catch (error: SecurityException) {
                Log.e(TAG, "Failed to persist single-file folder access", error)
                _state.update { it.copy(error = R.string.import_permission_error) }
            } catch (error: IOException) {
                Log.e(TAG, "Failed to scan folder for single-file imports", error)
                _state.update { it.copy(error = R.string.import_error) }
            } catch (error: IllegalArgumentException) {
                Log.e(TAG, "Invalid single-file folder or provider metadata", error)
                _state.update { it.copy(error = R.string.import_error) }
            } catch (error: SQLiteException) {
                Log.e(TAG, "Failed to read library for single-file import", error)
                _state.update { it.copy(error = R.string.library_save_error) }
            } catch (error: CancellationException) {
                throw error
            } catch (error: RuntimeException) {
                Log.e(TAG, "Unexpected failure while finding single-file imports", error)
                _state.update { it.copy(error = R.string.import_error) }
            } finally {
                _state.update {
                    it.copy(
                        isFindingSingleFiles = false,
                    )
                }
            }
        }
    }

    fun setSharedSingleFileTag(tag: String) {
        _state.update { it.copy(sharedSingleFileTag = tag) }
    }

    fun dismissSingleFilePreview() {
        _state.update {
            it.copy(
                singleFileCandidates = emptyList(),
                isSingleFilePreviewVisible = false,
                sharedSingleFileTag = "",
            )
        }
    }

    fun setUseBulkFolderTags(enabled: Boolean) {
        _state.update { it.copy(useBulkFolderTags = enabled) }
    }

    fun setBulkSharedTag(tag: String) {
        _state.update { it.copy(bulkSharedTag = tag) }
    }

    fun dismissBulkPreview() {
        _state.update {
            it.copy(
                bulkCandidates = emptyList(),
                isBulkPreviewVisible = false,
                bulkSharedTag = "",
                useBulkFolderTags = false,
            )
        }
    }

    fun importBulkCandidates() {
        val current = _state.value
        if (current.isBusy || current.bulkCandidates.isEmpty()) return
        _state.update { it.copy(isImporting = true, isBulkPreviewVisible = false, error = null) }
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val filtered = filterImportedBulkCandidates(
                        current.bulkCandidates,
                        dao.findAllSourceUris().toSet(),
                        dao.findAllTrackUris().toSet(),
                    )
                    dao.insertBulkImports(
                        candidates = filtered,
                        useFolderTags = current.useBulkFolderTags,
                        sharedTag = current.bulkSharedTag,
                        findTagByLabel = tagDao::findByLabelIgnoreCase,
                        insertTag = { tag -> tagDao.insert(tag) },
                        assignTag = { relationship -> tagDao.assignTagToBook(relationship) },
                    )
                }
            } catch (error: SecurityException) {
                Log.e(TAG, "Bulk import access was revoked", error)
                _state.update { it.copy(error = R.string.import_permission_error) }
            } catch (error: IOException) {
                Log.e(TAG, "Failed to read documents during bulk import", error)
                _state.update { it.copy(error = R.string.import_error) }
            } catch (error: IllegalArgumentException) {
                Log.e(TAG, "Invalid document or provider metadata during bulk import", error)
                _state.update { it.copy(error = R.string.import_error) }
            } catch (error: SQLiteException) {
                Log.e(TAG, "Failed to save bulk imports", error)
                _state.update { it.copy(error = R.string.library_save_error) }
            } finally {
                _state.update {
                    it.copy(
                        isImporting = false,
                        bulkCandidates = emptyList(),
                        bulkSharedTag = "",
                        useBulkFolderTags = false,
                    )
                }
            }
        }
    }

    fun importSingleFileCandidates() {
        val current = _state.value
        if (current.isBusy || current.singleFileCandidates.isEmpty()) return
        _state.update { it.copy(isImporting = true, isSingleFilePreviewVisible = false, error = null) }
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val filtered = filterImportedBulkCandidates(
                        current.singleFileCandidates,
                        dao.findAllSourceUris().toSet(),
                        dao.findAllTrackUris().toSet(),
                    )
                    dao.insertBulkImports(
                        candidates = filtered,
                        useFolderTags = false,
                        sharedTag = current.sharedSingleFileTag,
                        findTagByLabel = tagDao::findByLabelIgnoreCase,
                        insertTag = { tag -> tagDao.insert(tag) },
                        assignTag = { relationship -> tagDao.assignTagToBook(relationship) },
                    )
                }
            } catch (error: SecurityException) {
                Log.e(TAG, "Single-file import access was revoked", error)
                _state.update { it.copy(error = R.string.import_permission_error) }
            } catch (error: IOException) {
                Log.e(TAG, "Failed to read documents during single-file import", error)
                _state.update { it.copy(error = R.string.import_error) }
            } catch (error: IllegalArgumentException) {
                Log.e(TAG, "Invalid document during single-file import", error)
                _state.update { it.copy(error = R.string.import_error) }
            } catch (error: SQLiteException) {
                Log.e(TAG, "Failed to save single-file imports", error)
                _state.update { it.copy(error = R.string.library_save_error) }
            } catch (error: CancellationException) {
                throw error
            } catch (error: RuntimeException) {
                Log.e(TAG, "Unexpected failure during single-file import", error)
                _state.update { it.copy(error = R.string.import_error) }
            } finally {
                _state.update {
                    it.copy(
                        isImporting = false,
                        singleFileCandidates = emptyList(),
                        sharedSingleFileTag = "",
                    )
                }
            }
        }
    }

    fun removeBook(id: Long, onRemoved: () -> Unit) {
        _state.update { it.copy(error = null) }
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { dao.delete(id) }
                onRemoved()
            } catch (error: SQLiteException) {
                Log.e(TAG, "Failed to remove book", error)
                _state.update { it.copy(error = R.string.library_save_error) }
            }
        }
    }

    fun resetProgress(id: Long) {
        _state.update { it.copy(error = null) }
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { dao.resetProgress(id) }
            } catch (error: SQLiteException) {
                Log.e(TAG, "Failed to reset book progress", error)
                _state.update { it.copy(error = R.string.library_save_error) }
            }
        }
    }

    fun assignTagToBook(bookId: Long, tagId: Long) {
        _state.update { it.copy(error = null) }
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { tagDao.assignTagToBook(BookTag(bookId = bookId, tagId = tagId)) }
            } catch (error: SQLiteException) {
                Log.e(TAG, "Failed to assign tag to book", error)
                _state.update { it.copy(error = R.string.library_save_error) }
            }
        }
    }

    fun unassignTagFromBook(bookId: Long, tagId: Long) {
        _state.update { it.copy(error = null) }
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { tagDao.unassignTagFromBook(bookId, tagId) }
            } catch (error: SQLiteException) {
                Log.e(TAG, "Failed to unassign tag from book", error)
                _state.update { it.copy(error = R.string.library_save_error) }
            }
        }
    }

    fun renameBook(id: Long, title: String, onSaved: () -> Unit) {
        if (_state.value.isSavingTitle) return
        val trimmedTitle = title.trim()
        if (trimmedTitle.isEmpty()) {
            _state.update { it.copy(error = R.string.book_title_required) }
            return
        }
        _state.update { it.copy(error = null, isSavingTitle = true) }
        viewModelScope.launch {
            try {
                val updated = withContext(Dispatchers.IO) { dao.renameBook(id, trimmedTitle) }
                if (updated == 0) {
                    Log.w(TAG, "Cannot rename missing book $id")
                    _state.update { it.copy(error = R.string.book_not_found) }
                } else {
                    onSaved()
                }
            } catch (error: SQLiteException) {
                Log.e(TAG, "Failed to rename book", error)
                _state.update { it.copy(error = R.string.library_save_error) }
            } finally {
                _state.update { it.copy(isSavingTitle = false) }
            }
        }
    }

    fun clearError() {
        _state.update { it.copy(error = null) }
    }

    fun importPlaylist(choice: PlaylistChoice) {
        if (_state.value.isBusy) return
        _state.update { it.copy(isImporting = true, showPlaylistPicker = false, error = null) }
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val contents = importM3uPlaylist(getApplication<Application>().contentResolver, choice)
                    val book = Book(
                        sourceUri = choice.documentUri,
                        title = contents.title,
                        createdAt = System.currentTimeMillis(),
                        sourceType = "PLAYLIST",
                        durationMs = totalDurationMs(contents.tracks.map { it.durationMs }),
                    )
                    dao.insertBookWithTracks(book, contents.tracks)
                }
            } catch (error: SecurityException) {
                Log.e(TAG, "Playlist or track access was revoked", error)
                _state.update { it.copy(error = R.string.import_permission_error) }
            } catch (error: IOException) {
                Log.e(TAG, "Failed to read selected playlist", error)
                _state.update {
                    it.copy(
                        error = when (error) {
                            is AbsolutePlaylistPathException -> R.string.absolute_playlist_path_error
                            is InvalidPlaylistException -> R.string.invalid_playlist_error
                            else -> R.string.import_error
                        },
                    )
                }
            } catch (error: IllegalArgumentException) {
                Log.e(TAG, "Invalid playlist or provider metadata", error)
                _state.update { it.copy(error = R.string.invalid_playlist_error) }
            } catch (error: SQLiteException) {
                Log.e(TAG, "Failed to save playlist book", error)
                _state.update { it.copy(error = R.string.library_save_error) }
            } finally {
                _state.update { it.copy(isImporting = false, playlists = emptyList()) }
            }
        }
    }

    private fun importDocument(uri: Uri, flags: Int, isFolder: Boolean) {
        if (_state.value.isBusy) return
        _state.update { it.copy(isImporting = true, error = null) }
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    persistReadPermission(uri, flags)
                    val resolver = getApplication<Application>().contentResolver
                    if (isFolder) {
                        val contents = scanFolder(resolver, uri)
                        val book = Book(
                            sourceUri = uri.toString(),
                            title = contents.title,
                            createdAt = System.currentTimeMillis(),
                            sourceType = "FOLDER",
                            durationMs = totalDurationMs(contents.tracks.map { it.durationMs }),
                        )
                        dao.insertBookWithTracks(book, contents.tracks)
                    } else {
                        val title = documentTitle(resolver, uri)
                        dao.insert(
                            Book(
                                sourceUri = uri.toString(),
                                title = title,
                                createdAt = System.currentTimeMillis(),
                                durationMs = probeDurationMs(resolver, uri),
                            ),
                        )
                    }
                }
            } catch (error: SecurityException) {
                Log.e(TAG, "Failed to persist document access", error)
                _state.update { it.copy(error = R.string.import_permission_error) }
            } catch (error: EmptyFolderException) {
                Log.w(TAG, "Folder contains no supported audio files", error)
                _state.update { it.copy(error = R.string.folder_empty_error) }
            } catch (error: IOException) {
                Log.e(TAG, "Failed to read document metadata", error)
                _state.update { it.copy(error = R.string.import_error) }
            } catch (error: IllegalArgumentException) {
                Log.e(TAG, "Invalid document or provider metadata", error)
                _state.update { it.copy(error = R.string.import_error) }
            } catch (error: SQLiteException) {
                Log.e(TAG, "Failed to save book", error)
                _state.update { it.copy(error = R.string.library_save_error) }
            } finally {
                _state.update { it.copy(isImporting = false) }
            }
        }
    }

    private fun persistReadPermission(uri: Uri, flags: Int) {
        if (flags and Intent.FLAG_GRANT_READ_URI_PERMISSION == 0) {
            throw SecurityException("The selected document has no read grant")
        }
        getApplication<Application>().contentResolver.takePersistableUriPermission(
            uri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION,
        )
    }

    private companion object {
        const val TAG = "LibraryViewModel"
    }
}
