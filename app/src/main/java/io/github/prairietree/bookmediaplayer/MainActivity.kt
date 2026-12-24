package io.github.prairietree.bookmediaplayer

import android.app.Activity
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.compose.ui.res.pluralStringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.prairietree.bookmediaplayer.library.LibraryState
import io.github.prairietree.bookmediaplayer.library.LibraryViewModel
import io.github.prairietree.bookmediaplayer.library.BulkImportCandidate
import io.github.prairietree.bookmediaplayer.library.Book
import io.github.prairietree.bookmediaplayer.library.BookTrack
import io.github.prairietree.bookmediaplayer.library.TRACK_PREVIEW_LIMIT
import io.github.prairietree.bookmediaplayer.library.trackLocation
import io.github.prairietree.bookmediaplayer.library.tracksForDisplay
import io.github.prairietree.bookmediaplayer.library.PlaylistChoice
import io.github.prairietree.bookmediaplayer.library.BookSort
import io.github.prairietree.bookmediaplayer.library.TagsViewModel
import io.github.prairietree.bookmediaplayer.library.Tag
import io.github.prairietree.bookmediaplayer.library.TagWithCount
import io.github.prairietree.bookmediaplayer.library.matchesLibrarySearch
import io.github.prairietree.bookmediaplayer.library.displayTitle
import io.github.prairietree.bookmediaplayer.library.elapsedBookTimeMs
import io.github.prairietree.bookmediaplayer.library.sortBooks
import io.github.prairietree.bookmediaplayer.playback.PlaybackState
import io.github.prairietree.bookmediaplayer.playback.PlaybackViewModel
import io.github.prairietree.bookmediaplayer.ui.theme.BookMediaPlayerTheme
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.launch
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val darkTheme = isSystemInDarkTheme()
            BookMediaPlayerTheme(darkTheme = darkTheme) {
                val statusBarColor = MaterialTheme.colorScheme.surface.toArgb()
                SideEffect {
                    if (Build.VERSION.SDK_INT < 35) {
                        @Suppress("DEPRECATION")
                        window.statusBarColor = statusBarColor
                    }
                    WindowCompat.getInsetsController(window, window.decorView)
                        .isAppearanceLightStatusBars = !darkTheme
                }
                Surface(modifier = Modifier.fillMaxSize()) {
                    LibraryScreen()
                }
            }
        }
    }
}

@Composable
private fun LibraryScreen(viewModel: LibraryViewModel = viewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val playback: PlaybackViewModel = viewModel()
    val playbackState by playback.state.collectAsStateWithLifecycle()
    val tagsViewModel: TagsViewModel = viewModel()
    val tagsState by tagsViewModel.state.collectAsStateWithLifecycle()
    var showPlayer by rememberSaveable { mutableStateOf(false) }
    var detailsBookId by rememberSaveable { mutableStateOf<Long?>(null) }
    var allTracksBookId by rememberSaveable { mutableStateOf<Long?>(null) }
    // Clear the all-tracks target if the details screen closes (e.g. book removed elsewhere).
    LaunchedEffect(detailsBookId) { if (detailsBookId == null) allTracksBookId = null }
    var bookSort by rememberSaveable { mutableStateOf(BookSort.LAST_PLAYED) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    val listState = rememberLazyListState()
    var bookPendingRemoval by remember { mutableStateOf<Book?>(null) }
    var bookPendingReset by remember { mutableStateOf<Book?>(null) }
    var menuScreen by rememberSaveable { mutableStateOf<MenuScreen?>(null) }
    var pendingManageTags by remember { mutableStateOf(false) }
    var showAddBookSheet by rememberSaveable { mutableStateOf(false) }
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val coroutineScope = rememberCoroutineScope()
    BackHandler(enabled = drawerState.isOpen) {
        coroutineScope.launch { drawerState.close() }
    }
    BackHandler(enabled = showPlayer || allTracksBookId != null || detailsBookId != null || menuScreen != null) {
        when {
            showPlayer -> showPlayer = false
            allTracksBookId != null -> allTracksBookId = null
            detailsBookId != null -> detailsBookId = null
            else -> menuScreen = null
        }
    }

    val audioPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val uri = result.data?.data
            if (uri == null) viewModel.reportPickerError()
            else viewModel.importAudio(uri, result.data?.flags ?: 0)
        }
    }
    val folderPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val uri = result.data?.data
            if (uri == null) viewModel.reportPickerError()
            else viewModel.importFolder(uri, result.data?.flags ?: 0)
        }
    }
    val playlistFolderPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val uri = result.data?.data
            if (uri == null) viewModel.reportPickerError()
            else viewModel.findPlaylists(uri, result.data?.flags ?: 0)
        }
    }
    val bulkFolderPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val uri = result.data?.data
            if (uri == null) viewModel.reportPickerError()
            else viewModel.findBulkImports(uri, result.data?.flags ?: 0)
        }
    }
    val singleFileFolderPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val uri = result.data?.data
            if (uri == null) viewModel.reportPickerError()
            else viewModel.findSingleFileImports(uri, result.data?.flags ?: 0)
        }
    }

    if (state.showPlaylistPicker) {
        PlaylistPickerDialog(
            playlists = state.playlists,
            onSelect = viewModel::importPlaylist,
            onDismiss = viewModel::dismissPlaylistPicker,
        )
    }

    if (state.isBulkPreviewVisible) {
        BulkImportPreviewDialog(
            candidates = state.bulkCandidates,
            useFolderTags = state.useBulkFolderTags,
            sharedTag = state.bulkSharedTag,
            isImporting = state.isImporting,
            onToggleFolderTags = viewModel::setUseBulkFolderTags,
            onSharedTagChange = viewModel::setBulkSharedTag,
            onImport = viewModel::importBulkCandidates,
            onDismiss = viewModel::dismissBulkPreview,
        )
    }

    if (state.isSingleFilePreviewVisible) {
        SingleFileImportPreviewDialog(
            candidates = state.singleFileCandidates,
            sharedTag = state.sharedSingleFileTag,
            isImporting = state.isImporting,
            onSharedTagChange = viewModel::setSharedSingleFileTag,
            onImport = viewModel::importSingleFileCandidates,
            onDismiss = viewModel::dismissSingleFilePreview,
        )
    }

    bookPendingReset?.let { book ->
        AlertDialog(
            onDismissRequest = { bookPendingReset = null },
            icon = { Icon(Icons.Default.Info, contentDescription = null) },
            title = { Text(stringResource(R.string.reset_progress_confirm_title)) },
            text = { Text(stringResource(R.string.reset_progress_confirm_message, book.displayTitle())) },
            confirmButton = {
                TextButton(onClick = {
                    playback.resetProgress(book.id)
                    bookPendingReset = null
                }) { Text(stringResource(R.string.reset_progress)) }
            },
            dismissButton = {
                TextButton(onClick = { bookPendingReset = null }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }

    bookPendingRemoval?.let { book ->
        AlertDialog(
            onDismissRequest = { bookPendingRemoval = null },
            icon = { Icon(Icons.Default.Info, contentDescription = null) },
            title = { Text(stringResource(R.string.remove_book_confirm_title)) },
            text = { Text(stringResource(R.string.remove_book_confirm_message, book.displayTitle())) },
            confirmButton = {
                Button(
                    onClick = {
                        playback.stopBookForRemoval(book.id) {
                            viewModel.removeBook(book.id) {
                                if (detailsBookId == book.id) detailsBookId = null
                            }
                        }
                        bookPendingRemoval = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                ) { Text(stringResource(R.string.remove_book)) }
            },
            dismissButton = {
                TextButton(onClick = { bookPendingRemoval = null }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }

    if (showPlayer) {
        PlayerScreen(playbackState, onBack = { showPlayer = false }, onToggle = playback::togglePlayback)
        return
    }

    detailsBookId?.let { id ->
        val trackCountFlow = remember(id) { viewModel.observeTrackCount(id) }
        val trackCount by trackCountFlow.collectAsStateWithLifecycle(initialValue = 1)
        val tracksFlow = remember(id) { viewModel.observeTracks(id) }
        // Null until the first Room emission so the section does not flash "No tracks found".
        val tracks by tracksFlow.collectAsStateWithLifecycle(initialValue = null)
        val detailsBook = state.books.find { it.id == id }
        val displayTracks = remember(detailsBook, tracks) {
            tracks?.let { stored -> detailsBook?.let { tracksForDisplay(it, stored) } }
        }
        if (allTracksBookId == id && displayTracks != null) {
            AllTracksScreen(
                tracks = displayTracks,
                onBack = { allTracksBookId = null },
                bottomBar = { CurrentMiniPlayer(playbackState, onOpen = { showPlayer = true }, playback = playback) },
            )
            return
        }
        BookDetailsScreen(
            book = detailsBook,
            trackCount = trackCount,
            tracks = displayTracks,
            isLoading = state.isLoading,
            error = state.libraryError,
            actionError = state.error,
            isSavingTitle = state.isSavingTitle,
            playbackState = playbackState,
            tags = tagsState.tags,
            tagsLoading = tagsState.isLoading,
            assignedLabels = state.bookTags[id].orEmpty(),
            onAssignTag = { tagId -> viewModel.assignTagToBook(id, tagId) },
            onUnassignTag = { tagId -> viewModel.unassignTagFromBook(id, tagId) },
            onManageTags = {
                detailsBookId = null
                pendingManageTags = true
            },
            onShowAllTracks = { allTracksBookId = id },
            onBack = { detailsBookId = null },
            onEditTitle = viewModel::clearError,
            onSaveTitle = { title, onSaved -> viewModel.renameBook(id, title, onSaved) },
            onResetProgress = { state.books.find { it.id == id }?.let { bookPendingReset = it } },
            onRequestRemove = {
                state.books.find { it.id == id }?.let { bookPendingRemoval = it }
            },
            onPlay = { playback.activateOrToggle(id) },
            onSeekBy = { playback.seekBookBy(id, it) },
            onPreviousTrack = { playback.previousTrack(id) },
            onNextTrack = { playback.nextTrack(id) },
            onSetSpeed = { playback.setBookSpeed(id, it) },
            onSetSleepTimer = { playback.setSleepTimer(id, it) },
            bottomBar = {
                CurrentMiniPlayer(playbackState, onOpen = { showPlayer = true }, playback = playback)
            },
        )
        return
    }

    if (pendingManageTags) {
        pendingManageTags = false
        menuScreen = MenuScreen.MANAGE_TAGS
    }
    menuScreen?.let { screen ->
        when (screen) {
            MenuScreen.ABOUT -> AboutScreen(onBack = { menuScreen = null })
            MenuScreen.HELP -> HelpScreen(onBack = { menuScreen = null })
            MenuScreen.MANAGE_TAGS -> ManageTagsScreen(onBack = { menuScreen = null })
        }
        return
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            AppDrawerContent(
                canImport = canImport(state),
                onAddBooks = {
                    coroutineScope.launch { drawerState.close() }
                    showAddBookSheet = true
                },
                onAbout = {
                    coroutineScope.launch { drawerState.close() }
                    menuScreen = MenuScreen.ABOUT
                },
                onHelp = {
                    coroutineScope.launch { drawerState.close() }
                    menuScreen = MenuScreen.HELP
                },
                onManageTags = {
                    coroutineScope.launch { drawerState.close() }
                    menuScreen = MenuScreen.MANAGE_TAGS
                },
            )
        },
    ) {
        val sortedBooks = sortBooks(state.books, bookSort)
        val activeBook = if (playbackState.title != null) {
            sortedBooks.find { it.id == playbackState.bookId }?.let { bookForProgress(it, playbackState) }
        } else {
            null
        }
        val remainingBooks = sortedBooks
            .filterNot { it.id == activeBook?.id }
            .filter { matchesLibrarySearch(it, state.bookTags, searchQuery) }
        if (showAddBookSheet) {
            AddBookBottomSheet(
                onDismiss = { showAddBookSheet = false },
                onAddFile = {
                    val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        type = "audio/*"
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
                    }
                    audioPicker.launch(intent)
                },
                onAddFolder = {
                    folderPicker.launch(
                        Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION),
                    )
                },
                onAddPlaylist = {
                    playlistFolderPicker.launch(
                        Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION),
                    )
                },
                onAddBulkFolder = {
                    bulkFolderPicker.launch(
                        Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION),
                    )
                },
                onAddSingleFiles = {
                    singleFileFolderPicker.launch(
                        Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION),
                    )
                },
            )
        }
        Scaffold(
            bottomBar = {
                activeBook?.let { book ->
                    Box(modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 24.dp)) {
                        ActiveBookRow(
                            book = book,
                            state = playbackState,
                            onOpenDetails = { detailsBookId = book.id },
                            onPlay = { playback.activateOrToggle(book.id) },
                            onSeekBy = { playback.seekBookBy(book.id, it) },
                            onPreviousTrack = { playback.previousTrack(book.id) },
                            onNextTrack = { playback.nextTrack(book.id) },
                            onSetSpeed = { playback.setBookSpeed(book.id, it) },
                            onSetSleepTimer = { playback.setSleepTimer(book.id, it) },
                        )
                    }
                }
            },
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(horizontal = 12.dp, vertical = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = { coroutineScope.launch { drawerState.open() } }) {
                        Icon(
                            Icons.Default.Menu,
                            contentDescription = stringResource(R.string.open_menu),
                        )
                    }
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = {
                            searchQuery = it
                            listState.requestScrollToItem(0)
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("book-search"),
                        placeholder = { Text(stringResource(R.string.search_books_hint)) },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(Icons.Default.Close, contentDescription = stringResource(R.string.clear_search))
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(28.dp),
                    )
                }
                BookSortMenu(bookSort, onSelect = {
                    if (bookSort != it) {
                        bookSort = it
                        listState.requestScrollToItem(0)
                    }
                })
                if (state.isImporting || state.isFindingPlaylists || state.isFindingBulkImports) Text(stringResource(R.string.importing))
                playbackState.error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
                state.error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
                state.libraryError?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
                if (state.isLoading) {
                    Text(stringResource(R.string.library_loading))
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(remainingBooks, key = { it.id }) { book ->
                            BookRow(
                                book = book,
                                isActive = false,
                                isPlaying = false,
                                enabled = playbackState.isConnected && !playbackState.isOpening,
                                onActivate = { playback.openBook(book.id) },
                                onOpenDetails = { detailsBookId = book.id },
                            )
                        }
                        if (state.books.isEmpty() && state.error == null && state.libraryError == null) {
                            item {
                                Text(
                                    stringResource(R.string.library_add_book_hint),
                                    modifier = Modifier.padding(top = 16.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun canImport(state: LibraryState): Boolean =
    !state.isImporting && !state.isFindingPlaylists && !state.isLoading && state.libraryError == null && !state.isFindingBulkImports && !state.isFindingSingleFiles

private enum class MenuScreen { ABOUT, HELP, MANAGE_TAGS }

@Composable
private fun AppDrawerContent(
    canImport: Boolean,
    onAddBooks: () -> Unit,
    onAbout: () -> Unit,
    onHelp: () -> Unit,
    onManageTags: () -> Unit,
) {
    ModalDrawerSheet {
        Text(
            stringResource(R.string.app_name),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(16.dp),
        )
        HorizontalDivider()
        NavigationDrawerItem(
            label = {
                Text(
                    stringResource(R.string.add_books_title),
                    color = if (canImport) Color.Unspecified else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
                )
            },
            icon = { Icon(Icons.Default.Add, contentDescription = null) },
            selected = false,
            onClick = { if (canImport) onAddBooks() },
            modifier = Modifier
                .padding(horizontal = 12.dp, vertical = 4.dp)
                .semantics { if (!canImport) disabled() },
        )
        NavigationDrawerItem(
            label = { Text(stringResource(R.string.about_title)) },
            icon = { Icon(Icons.Default.Info, contentDescription = null) },
            selected = false,
            onClick = onAbout,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
        )
        NavigationDrawerItem(
            label = { Text(stringResource(R.string.help_title)) },
            icon = { Icon(Icons.AutoMirrored.Filled.HelpOutline, contentDescription = null) },
            selected = false,
            onClick = onHelp,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
        )
        NavigationDrawerItem(
            label = { Text(stringResource(R.string.manage_tags_title)) },
            icon = { Icon(Icons.Default.AccountTree, contentDescription = null) },
            selected = false,
            onClick = onManageTags,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun AboutScreen(onBack: () -> Unit) {
    val uriHandler = LocalUriHandler.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.back_to_library),
                )
            }
            Text(stringResource(R.string.about_title), style = MaterialTheme.typography.headlineMedium)
        }
        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleLarge)
        Text(stringResource(R.string.about_description))
        Text(stringResource(R.string.about_version, BuildConfig.VERSION_NAME))
        val githubUrl = stringResource(R.string.about_github_url)
        TextButton(onClick = { uriHandler.openUri(githubUrl) }) {
            Text(stringResource(R.string.about_github_link))
        }
    }
}

@Composable
private fun HelpScreen(onBack: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.back_to_library),
                )
            }
            Text(stringResource(R.string.help_title), style = MaterialTheme.typography.headlineMedium)
        }
        Text(stringResource(R.string.help_intro))
        HelpTopic(
            title = stringResource(R.string.add_audio_file),
            description = stringResource(R.string.help_add_audio_file_description),
        )
        HelpTopic(
            title = stringResource(R.string.add_audio_folder),
            description = stringResource(R.string.help_add_audio_folder_description),
        )
        HelpTopic(
            title = stringResource(R.string.add_m3u_playlist),
            description = stringResource(R.string.help_add_m3u_playlist_description),
        )
        HelpTopic(
            title = stringResource(R.string.add_single_files),
            description = stringResource(R.string.help_single_files_description),
        )
        HelpTopic(
            title = stringResource(R.string.help_bulk_import_title),
            description = stringResource(R.string.help_bulk_import_description),
        )
    }

}
@Composable
private fun HelpTopic(title: String, description: String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(description)
    }
}

@Composable
private fun ManageTagsScreen(onBack: () -> Unit) {
    val tagsViewModel: TagsViewModel = viewModel()
    val state by tagsViewModel.state.collectAsStateWithLifecycle()
    var newTagLabel by rememberSaveable { mutableStateOf("") }
    var tagPendingRename by remember { mutableStateOf<TagWithCount?>(null) }
    var tagPendingRemoval by remember { mutableStateOf<Tag?>(null) }

    Column(modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(24.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.back_to_library),
                )
            }
            Text(
                stringResource(R.string.manage_tags_title),
                style = MaterialTheme.typography.headlineMedium,
            )
        }
        state.error?.let { errorRes ->
            Text(
                stringResource(errorRes),
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(bottom = 8.dp),
            )
        }
        state.successMessage?.let { successRes ->
            Text(
                stringResource(successRes),
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(bottom = 4.dp),
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
        ) {
            OutlinedTextField(
                value = newTagLabel,
                onValueChange = { newTagLabel = it },
                label = { Text(stringResource(R.string.tag_label_hint)) },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            Button(
                onClick = {
                    tagsViewModel.clearError()
                    tagsViewModel.addTag(newTagLabel)
                    newTagLabel = ""
                },
                enabled = newTagLabel.isNotBlank(),
            ) {
                Text(stringResource(R.string.add_tag_button))
            }
        }
        if (state.isLoading) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        } else if (state.tags.isEmpty()) {
            Text(stringResource(R.string.no_tags_yet))
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(state.tags, key = { it.id }) { tag ->
                    ListItem(
                        headlineContent = { Text(tag.label) },
                        supportingContent = {
                            Text(
                                pluralStringResource(R.plurals.tag_count, tag.bookCount, tag.bookCount)
                            )
                        },
                        trailingContent = {
                            Row {
                                IconButton(onClick = { tagPendingRename = tag }) {
                                    Icon(
                                        Icons.Default.Edit,
                                        contentDescription = stringResource(R.string.rename_tag_title),
                                    )
                                }
                                IconButton(onClick = {
                                    tagPendingRemoval = Tag(id = tag.id, label = tag.label)
                                }) {
                                    Icon(
                                        Icons.Default.Delete,
                                        contentDescription = stringResource(R.string.delete_tag),
                                    )
                                }
                            }
                        },
                    )
                }
            }
        }
    }

    tagPendingRename?.let { tag ->
        RenameTagDialog(
            tag = tag,
            error = state.error,
            onSave = { label ->
                tagsViewModel.clearError()
                tagsViewModel.renameTag(tag.id, label)
                tagPendingRename = null
            },
            onDismiss = {
                tagsViewModel.clearError()
                tagPendingRename = null
            },
        )
    }

    tagPendingRemoval?.let { tag ->
        AlertDialog(
            onDismissRequest = { tagPendingRemoval = null },
            title = { Text(stringResource(R.string.delete_tag_confirm_title)) },
            text = { Text(stringResource(R.string.delete_tag_confirm_message)) },
            confirmButton = {
                TextButton(onClick = {
                    tagsViewModel.removeTag(tag.id)
                    tagPendingRemoval = null
                }) { Text(stringResource(R.string.delete_tag)) }
            },
            dismissButton = {
                TextButton(onClick = { tagPendingRemoval = null }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }
}

@Composable
private fun RenameTagDialog(
    tag: TagWithCount,
    error: Int?,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var label by rememberSaveable(tag.id) { mutableStateOf(tag.label) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.rename_tag_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text(stringResource(R.string.tag_label_hint)) },
                    singleLine = true,
                    isError = label.isBlank(),
                    supportingText = if (label.isBlank()) {
                        { Text(stringResource(R.string.invalid_tag_label)) }
                    } else {
                        null
                    },
                )
                error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(label) }, enabled = label.isNotBlank()) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

@Composable
private fun BookSortMenu(sort: BookSort, onSelect: (BookSort) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { expanded = true }) {
            Text(stringResource(R.string.sort_by, stringResource(sort.labelRes)))
            Icon(Icons.Default.ArrowDropDown, contentDescription = null)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            BookSort.entries.forEach { option ->
                DropdownMenuItem(
                    text = { Text(stringResource(option.labelRes)) },
                    onClick = {
                        onSelect(option)
                        expanded = false
                    },
                )
            }
        }
    }
}

private val BookSort.labelRes: Int
    get() = when (this) {
        BookSort.LAST_PLAYED -> R.string.sort_last_played
        BookSort.LAST_ADDED -> R.string.sort_last_added
        BookSort.TITLE -> R.string.sort_title
    }

private fun bookForProgress(book: Book, state: PlaybackState): Book =
    if (book.sourceType == "FILE" && book.id == state.bookId &&
        !state.isOpening && (!book.isFinished || state.isPlaying)
    ) {
        book.copy(
            positionMs = state.positionMs,
            elapsedBeforeCurrentTrackMs = 0,
            durationMs = book.durationMs?.takeIf { it > 0 } ?: state.durationMs,
        )
    } else {
        book
    }

@Composable
private fun bookCardColors(isActive: Boolean) = if (isActive) {
    CardDefaults.elevatedCardColors(
        containerColor = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    )
} else {
    CardDefaults.elevatedCardColors()
}

@Composable
internal fun BookRow(
    book: Book,
    isActive: Boolean,
    isPlaying: Boolean,
    enabled: Boolean,
    onActivate: () -> Unit,
    onOpenDetails: () -> Unit,
) {
    val colors = if (!isActive && isSystemInDarkTheme()) {
        CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            contentColor = MaterialTheme.colorScheme.onSurface,
        )
    } else {
        bookCardColors(isActive)
    }
    ElevatedCard(onClick = onActivate, enabled = enabled, colors = colors, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (isActive) {
                PlayPauseGlyph(
                    isPlaying = isPlaying,
                    contentDescription = stringResource(
                        if (isPlaying) R.string.active_book_playing else R.string.active_book_paused,
                    ),
                    modifier = Modifier.padding(end = 8.dp),
                )
            }
            Text(
                text = book.displayTitle(),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(vertical = 8.dp),
            )
            IconButton(onClick = onOpenDetails) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = stringResource(R.string.book_details_description))
            }
        }
        BookProgress(book)
    }
}

@Composable
private fun BookProgress(book: Book, trackIndex: Int? = null, trackCount: Int? = null) {
    val durationMs = book.durationMs
    val elapsedMs = book.elapsedBookTimeMs()
    if (durationMs != null && elapsedMs != null) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = formatTimeRemaining(durationMs - elapsedMs),
                style = MaterialTheme.typography.labelSmall,
            )
            if (trackCount != null && trackCount > 1 && trackIndex != null) {
                Text(
                    text = stringResource(R.string.track_count_label, trackIndex + 1, trackCount),
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }
        LinearProgressIndicator(
            progress = { elapsedMs.toFloat() / durationMs.toFloat() },
            modifier = Modifier.fillMaxWidth().height(4.dp),
            color = MaterialTheme.colorScheme.primary,
            trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
        )
    } else {
        val description = stringResource(R.string.book_progress_unavailable)
        Box(
            modifier = Modifier.fillMaxWidth().height(4.dp)
                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f))
                .semantics { contentDescription = description },
        )
    }
}

private val MiniPlayerHeight = 72.dp
private const val SeekIntervalMs = 15_000L

@Composable
private fun CurrentMiniPlayer(state: PlaybackState, onOpen: () -> Unit, playback: PlaybackViewModel) {
    if (state.title != null) {
        MiniPlayerBar(
            state = state,
            onClick = onOpen,
            onTogglePlay = playback::togglePlayback,
            onSeekBy = playback::seekBy,
        )
    }
}

@Composable
private fun MiniPlayerBar(
    state: PlaybackState,
    onClick: () -> Unit,
    onTogglePlay: () -> Unit,
    onSeekBy: (Long) -> Unit,
) {
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().height(MiniPlayerHeight).testTag("mini-player"),
        tonalElevation = 3.dp,
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = state.title.orEmpty(),
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SeekButton(
                        forward = false,
                        description = stringResource(R.string.seek_back_15_description),
                        enabled = state.isConnected,
                        onClick = { onSeekBy(-SeekIntervalMs) },
                    )
                    PlayPauseButton(
                        isPlaying = state.isPlaying,
                        isFinished = state.isFinished,
                        enabled = state.isConnected,
                        onClick = onTogglePlay,
                    )
                    SeekButton(
                        forward = true,
                        description = stringResource(R.string.seek_forward_15_description),
                        enabled = state.isConnected,
                        onClick = { onSeekBy(SeekIntervalMs) },
                    )
                }
            }
            val progress = state.durationMs?.takeIf { it > 0 }
                ?.let { (state.positionMs.toFloat() / it.toFloat()).coerceIn(0f, 1f) }
                ?: 0f
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth().height(3.dp),
            )
        }
    }
}

@Composable
private fun SeekButton(forward: Boolean, description: String, enabled: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick, enabled = enabled) {
        Box(
            modifier = Modifier.size(24.dp).semantics { contentDescription = description },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Default.Replay,
                contentDescription = null,
                modifier = Modifier.graphicsLayer { scaleX = if (forward) -1f else 1f },
            )
            Text(
                text = "15",
                fontSize = 8.sp,
                lineHeight = 8.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.clearAndSetSemantics { },
            )
        }
    }
}

@Composable
private fun PlayPauseGlyph(isPlaying: Boolean, contentDescription: String?, modifier: Modifier = Modifier) {
    if (isPlaying) {
        Row(
            modifier = modifier.size(24.dp).semantics {
                contentDescription?.let { this.contentDescription = it }
            },
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Box(Modifier.width(6.dp).fillMaxHeight().background(LocalContentColor.current))
            Box(Modifier.width(6.dp).fillMaxHeight().background(LocalContentColor.current))
        }
    } else {
        Icon(imageVector = Icons.Default.PlayArrow, contentDescription = contentDescription, modifier = modifier.size(24.dp))
    }
}

@Composable
private fun PlayPauseButton(isPlaying: Boolean, isFinished: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val description = stringResource(if (isPlaying) R.string.pause else if (isFinished) R.string.replay else R.string.play)
    IconButton(onClick = onClick, enabled = enabled) {
        PlayPauseGlyph(isPlaying = isPlaying, contentDescription = description)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddBookBottomSheet(
    onDismiss: () -> Unit,
    onAddFile: () -> Unit,
    onAddFolder: () -> Unit,
    onAddPlaylist: () -> Unit,
    onAddBulkFolder: () -> Unit,
    onAddSingleFiles: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(modifier = Modifier.padding(bottom = 16.dp)) {
            AddBookSheetItem(
                label = stringResource(R.string.add_audio_file),
                description = stringResource(R.string.add_audio_file_description),
                onClick = {
                    onDismiss()
                    onAddFile()
                },
            )
            AddBookSheetItem(
                label = stringResource(R.string.add_audio_folder),
                description = stringResource(R.string.add_audio_folder_description),
                onClick = {
                    onDismiss()
                    onAddFolder()
                },
            )
            AddBookSheetItem(
                label = stringResource(R.string.add_m3u_playlist),
                description = stringResource(R.string.add_m3u_playlist_description),
                onClick = {
                    onDismiss()
                    onAddPlaylist()
                },
            )
            AddBookSheetItem(
                label = stringResource(R.string.bulk_import_folders),
                description = stringResource(R.string.bulk_import_folders_description),
                onClick = {
                    onDismiss()
                    onAddBulkFolder()
                },
            )
            AddBookSheetItem(
                label = stringResource(R.string.add_single_files),
                description = stringResource(R.string.add_single_file_description),
                onClick = {
                    onDismiss()
                    onAddSingleFiles()
                },
            )
        }
    }
}

@Composable
private fun AddBookSheetItem(label: String, description: String, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(label) },
        supportingContent = { Text(description) },
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
    )
}

@Composable
private fun PlaylistPickerDialog(
    playlists: List<PlaylistChoice>,
    onSelect: (PlaylistChoice) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.select_playlist)) },
        text = {
            LazyColumn(modifier = Modifier.heightIn(max = 320.dp)) {
                items(playlists, key = { it.documentUri }) { playlist ->
                    TextButton(onClick = { onSelect(playlist) }) { Text(playlist.title) }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

@Composable
private fun BulkImportPreviewDialog(
    candidates: List<BulkImportCandidate>,
    useFolderTags: Boolean,
    sharedTag: String,
    isImporting: Boolean,
    onToggleFolderTags: (Boolean) -> Unit,
    onSharedTagChange: (String) -> Unit,
    onImport: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = { if (!isImporting) onDismiss() },
        title = { Text(stringResource(R.string.bulk_import_preview_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LazyColumn(modifier = Modifier.heightIn(max = 320.dp)) {
                    items(candidates, key = { it.sourceUri }) { candidate ->
                        val trackCount = pluralStringResource(
                            R.plurals.bulk_import_track_count,
                            candidate.tracks.size,
                            candidate.tracks.size,
                        )
                        val sourceLabel = if (candidate.sourceType == "PLAYLIST") {
                            stringResource(R.string.bulk_import_candidate_playlist, trackCount)
                        } else {
                            stringResource(R.string.bulk_import_candidate_folder, trackCount)
                        }
                        Column {
                            Text(text = candidate.title, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                text = sourceLabel,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = !isImporting) { onToggleFolderTags(!useFolderTags) },
                ) {
                    Checkbox(checked = useFolderTags, onCheckedChange = null, enabled = !isImporting)
                    Text(stringResource(R.string.bulk_import_use_folder_tags))
                }
                OutlinedTextField(
                    value = sharedTag,
                    onValueChange = onSharedTagChange,
                    label = { Text(stringResource(R.string.bulk_import_shared_tag_label)) },
                    singleLine = true,
                    enabled = !isImporting,
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onImport,
                enabled = !isImporting && candidates.isNotEmpty(),
            ) {
                Text(stringResource(R.string.bulk_import_continue, candidates.size))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isImporting) {
                Text(stringResource(R.string.cancel))
            }
        },
    )
}

@Composable
private fun SingleFileImportPreviewDialog(
    candidates: List<BulkImportCandidate>,
    sharedTag: String,
    isImporting: Boolean,
    onSharedTagChange: (String) -> Unit,
    onImport: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = { if (!isImporting) onDismiss() },
        title = { Text(stringResource(R.string.single_file_import_preview_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LazyColumn(modifier = Modifier.heightIn(max = 320.dp)) {
                    items(candidates, key = { it.sourceUri }) { candidate ->
                        Text(
                            text = candidate.title,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
                OutlinedTextField(
                    value = sharedTag,
                    onValueChange = onSharedTagChange,
                    label = { Text(stringResource(R.string.bulk_import_shared_tag_label)) },
                    singleLine = true,
                    enabled = !isImporting,
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onImport,
                enabled = !isImporting && candidates.isNotEmpty(),
            ) {
                Text(stringResource(R.string.bulk_import_continue, candidates.size))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isImporting) {
                Text(stringResource(R.string.cancel))
            }
        },
    )
}

@Composable
private fun BookDetailsScreen(
    book: Book?,
    trackCount: Int,
    tracks: List<BookTrack>?,
    isLoading: Boolean,
    error: Int?,
    actionError: Int?,
    isSavingTitle: Boolean,
    playbackState: PlaybackState,
    tags: List<TagWithCount>,
    tagsLoading: Boolean,
    assignedLabels: List<String>,
    onAssignTag: (Long) -> Unit,
    onUnassignTag: (Long) -> Unit,
    onManageTags: () -> Unit,
    onShowAllTracks: () -> Unit,
    onBack: () -> Unit,
    onEditTitle: () -> Unit,
    onSaveTitle: (String, () -> Unit) -> Unit,
    onResetProgress: () -> Unit,
    onRequestRemove: () -> Unit,
    onPlay: () -> Unit,
    onSeekBy: (Long) -> Unit,
    onPreviousTrack: () -> Unit,
    onNextTrack: () -> Unit,
    onSetSpeed: (Float) -> Unit,
    onSetSleepTimer: (Long) -> Unit,
    bottomBar: @Composable () -> Unit,
) {
    var editingTitle by rememberSaveable(book?.id) { mutableStateOf(false) }
    if (editingTitle && book != null) {
        RenameBookDialog(
            book = book,
            error = actionError,
            isSaving = isSavingTitle,
            onSave = { title -> onSaveTitle(title) { editingTitle = false } },
            onDismiss = { editingTitle = false },
        )
    }
    Scaffold(bottomBar = bottomBar) { innerPadding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(innerPadding)
                .verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.back_to_library),
                    )
                }
                Text(stringResource(R.string.details), style = MaterialTheme.typography.headlineMedium)
            }
            actionError?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
            playbackState.error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
            when {
                error != null -> Text(stringResource(error), color = MaterialTheme.colorScheme.error)
                isLoading -> Text(stringResource(R.string.library_loading))
                book == null -> Text(stringResource(R.string.book_not_found))
                else -> {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            book.displayTitle(),
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.titleLarge,
                        )
                        IconButton(onClick = {
                            onEditTitle()
                            editingTitle = true
                        }) {
                            Icon(Icons.Default.Edit, contentDescription = stringResource(R.string.edit_title))
                        }
                    }
                    BookPlaybackControls(
                        book = book,
                        state = playbackState,
                        onPlay = onPlay,
                        onSeekBy = onSeekBy,
                        onPreviousTrack = onPreviousTrack,
                        onNextTrack = onNextTrack,
                        onSetSpeed = onSetSpeed,
                        onSetSleepTimer = onSetSleepTimer,
                    )
                    BookTagsSection(
                        tags = tags,
                        tagsLoading = tagsLoading,
                        assignedLabels = assignedLabels,
                        onAssignTag = onAssignTag,
                        onUnassignTag = onUnassignTag,
                        onManageTags = onManageTags,
                    )
                    if (tracks != null) {
                        BookTracksSection(tracks = tracks, onShowAll = onShowAllTracks)
                    }
                    BookInformationSection(book = book, trackCount = trackCount)
                    DangerZoneSection(
                        onResetProgress = onResetProgress,
                        onRequestRemove = onRequestRemove,
                    )
                }
            }
        }
    }
}

@Composable
private fun BookInformationSection(book: Book, trackCount: Int) {
    val unknown = stringResource(R.string.book_information_unknown)
    Column(
        modifier = Modifier.testTag("book-information-section"),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(stringResource(R.string.book_information_title), style = MaterialTheme.typography.titleMedium)
        BookInformationRow(stringResource(R.string.book_information_added), formatDate(book.createdAt))
        BookInformationRow(
            stringResource(R.string.book_information_started),
            when {
                !book.dateHistoryKnown -> unknown
                book.startedAt != null -> formatDate(book.startedAt)
                else -> stringResource(R.string.book_information_not_started)
            },
        )
        when {
            !book.dateHistoryKnown -> BookInformationRow(stringResource(R.string.book_information_completed), unknown)
            book.completedAt != null -> BookInformationRow(
                stringResource(R.string.book_information_completed),
                formatDate(book.completedAt),
            )
        }
        BookInformationRow(
            stringResource(R.string.saved_progress_label),
            stringResource(
                R.string.playback_progress,
                formatTime(book.elapsedBeforeCurrentTrackMs + book.positionMs),
                book.durationMs?.let(::formatTime) ?: stringResource(R.string.unknown_duration),
            ),
        )
        BookInformationRow(
            stringResource(R.string.book_information_duration),
            book.durationMs?.takeIf { it > 0 }?.let(::formatTime) ?: stringResource(R.string.unknown_duration),
        )
        BookInformationRow(
            stringResource(R.string.book_information_tracks),
            pluralStringResource(R.plurals.book_information_track_count, trackCount, trackCount),
        )
    }
}

@Composable
private fun BookInformationRow(label: String, value: String) {
    Text(stringResource(R.string.book_information_row, label, value))
}

@Composable
private fun BookTracksSection(tracks: List<BookTrack>, onShowAll: () -> Unit) {
    Column(
        modifier = Modifier.testTag("book-tracks-section"),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(stringResource(R.string.book_tracks_title), style = MaterialTheme.typography.titleMedium)
        if (tracks.isEmpty()) {
            Text(stringResource(R.string.no_tracks_found))
        } else {
            tracks.take(TRACK_PREVIEW_LIMIT).forEach { track ->
                key(track.trackIndex) { TrackRow(track) }
            }
            if (tracks.size > TRACK_PREVIEW_LIMIT) {
                TextButton(onClick = onShowAll, modifier = Modifier.testTag("show-all-tracks")) {
                    Text(stringResource(R.string.book_tracks_show_all, tracks.size))
                }
            }
        }
    }
}

@Composable
private fun TrackRow(track: BookTrack, showLocation: Boolean = false) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.track_row_title, track.trackIndex + 1, track.title),
                modifier = Modifier.weight(1f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.width(12.dp))
            Text(
                track.durationMs?.takeIf { it > 0 }?.let(::formatTime) ?: stringResource(R.string.unknown_duration),
                style = MaterialTheme.typography.bodySmall,
            )
        }
        if (showLocation) {
            val location = remember(track.uri, track.title) { trackLocation(track.uri, track.title) }
            Text(stringResource(R.string.track_file_name, location.fileName), style = MaterialTheme.typography.bodySmall)
            Text(
                if (location.folderPath.isEmpty()) stringResource(R.string.track_folder_root)
                else stringResource(R.string.track_folder_path, location.folderPath),
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun AllTracksScreen(tracks: List<BookTrack>, onBack: () -> Unit, bottomBar: @Composable () -> Unit) {
    Scaffold(bottomBar = bottomBar) { innerPadding ->
        Column(modifier = Modifier.fillMaxSize().padding(innerPadding).padding(horizontal = 24.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back_to_library))
                }
                Text(stringResource(R.string.all_tracks_title), style = MaterialTheme.typography.headlineMedium)
            }
            LazyColumn(modifier = Modifier.fillMaxSize().testTag("all-tracks-list")) {
                items(tracks, key = { it.trackIndex }) { track ->
                    TrackRow(track, showLocation = true)
                    HorizontalDivider()
                }
            }
        }
    }
}

private fun formatDate(timestampMs: Long): String =
    DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(timestampMs))

@Composable
private fun DangerZoneSection(
    onResetProgress: () -> Unit,
    onRequestRemove: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            stringResource(R.string.danger_zone),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.error,
        )
        Text(
            stringResource(R.string.danger_zone_description),
            style = MaterialTheme.typography.bodySmall,
        )
        OutlinedButton(onClick = onResetProgress) {
            Icon(Icons.Default.Replay, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.reset_progress))
        }
        Button(
            onClick = onRequestRemove,
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
        ) {
            Icon(Icons.Default.Delete, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.remove_book))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BookTagsSection(
    tags: List<TagWithCount>,
    tagsLoading: Boolean,
    assignedLabels: List<String>,
    onAssignTag: (Long) -> Unit,
    onUnassignTag: (Long) -> Unit,
    onManageTags: () -> Unit,
) {
    // Exact, case-sensitive matching to align with the unique index on tags.label.
    val assignedSet = assignedLabels.toHashSet()
    val assignedTags = remember(tags, assignedLabels) { tags.filter { it.label in assignedSet } }
    val availableTags = remember(tags, assignedSet) { tags.filterNot { it.label in assignedSet } }
    var menuExpanded by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.book_tags_title), style = MaterialTheme.typography.titleMedium)
        if (tagsLoading) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        } else {
            if (assignedTags.isEmpty() && assignedLabels.isEmpty()) {
                Text(stringResource(R.string.no_tags_assigned))
            } else {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.Center,
                ) {
                    assignedTags.forEach { tag ->
                        key(tag.id) {
                            InputChip(
                                selected = false,
                                onClick = { },
                                border = null,
                                label = { Text(tag.label)},
                                colors = InputChipDefaults.inputChipColors(
                                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                    labelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                    trailingIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                ),
                                trailingIcon = {
                                    Icon(
                                        Icons.Default.Close,
                                        contentDescription = stringResource(
                                            R.string.remove_tag_assignment,
                                            tag.label,
                                        ),
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .clickable { onUnassignTag(tag.id) }
                                            .padding(4.dp),
                                    )
                                },
                                modifier = Modifier.testTag("book-tag-chip-${tag.id}"),
                            )
                        }
                    }
                    // Fallback: if the tag list failed to load, still show assigned labels as removable chips.
                    if (assignedTags.isEmpty()) {
                        assignedLabels.forEach { label ->
                            key(label) {
                                InputChip(
                                    selected = false,
                                    onClick = { },
                                    border = null,
                                    label = { Text(label)},
                                    colors = InputChipDefaults.inputChipColors(
                                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                        labelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                        trailingIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                    ),
                                    trailingIcon = {
                                        Icon(
                                            Icons.Default.Close,
                                            contentDescription = stringResource(R.string.manage_tags_title),
                                            modifier = Modifier.padding(4.dp),
                                        )
                                    },
                                )
                            }
                        }
                    }
                }
            }
            Box {
                TextButton(
                    onClick = { menuExpanded = menuExpanded.not() },
                    enabled = availableTags.isNotEmpty() || tags.isEmpty(),
                ) {
                    Text(stringResource(R.string.add_tag_to_book))
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                ) {
                    if (availableTags.isEmpty()) {
                        Text(
                            text = stringResource(R.string.no_tags_exist_hint),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.manage_tags_title)) },
                            onClick = {
                                menuExpanded = false
                                onManageTags()
                            },
                        )
                    }
                    availableTags.forEach { tag ->
                        DropdownMenuItem(
                            text = { Text(tag.label) },
                            onClick = {
                                menuExpanded = false
                                onAssignTag(tag.id)
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BookPlaybackControls(
    book: Book,
    state: PlaybackState,
    onPlay: () -> Unit,
    onSeekBy: (Long) -> Unit,
    onPreviousTrack: () -> Unit,
    onNextTrack: () -> Unit,
    onSetSpeed: (Float) -> Unit,
    onSetSleepTimer: (Long) -> Unit,
) {
    val isActive = state.bookId == book.id
    ElevatedCard(colors = bookCardColors(isActive), modifier = Modifier.fillMaxWidth().testTag("details-player-card")) {
        BookPlaybackControlsContent(
            book = book,
            state = state,
            onPlay = onPlay,
            onSeekBy = onSeekBy,
            onPreviousTrack = onPreviousTrack,
            onNextTrack = onNextTrack,
            onSetSpeed = onSetSpeed,
            onSetSleepTimer = onSetSleepTimer,
        )
    }
}

@Composable
private fun ColumnScope.BookPlaybackControlsContent(
    book: Book,
    state: PlaybackState,
    onPlay: () -> Unit,
    onSeekBy: (Long) -> Unit,
    onPreviousTrack: () -> Unit,
    onNextTrack: () -> Unit,
    onSetSpeed: (Float) -> Unit,
    onSetSleepTimer: (Long) -> Unit,
    showTrackNavigation: Boolean = true,
) {
    val isActive = state.bookId == book.id
    val isAvailable = state.isConnected && !state.isOpening
    val canControl = isActive && isAvailable
    Row(
        modifier = Modifier.fillMaxWidth().testTag("details-transport"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (showTrackNavigation) {
            IconButton(onClick = onPreviousTrack, enabled = canControl && state.trackCount > 1) {
                Icon(Icons.Default.SkipPrevious, contentDescription = stringResource(R.string.previous_track))
            }
        }
        SeekButton(false, stringResource(R.string.seek_back_15_description), canControl) {
            onSeekBy(-SeekIntervalMs)
        }
        PlayPauseButton(
            isPlaying = isActive && state.isPlaying,
            isFinished = if (isActive) state.isFinished else book.isFinished,
            enabled = isAvailable,
            onClick = onPlay,
        )
        SeekButton(true, stringResource(R.string.seek_forward_15_description), canControl) {
            onSeekBy(SeekIntervalMs)
        }
        if (showTrackNavigation) {
            IconButton(
                onClick = onNextTrack,
                enabled = canControl && state.trackCount > 1 && state.trackIndex < state.trackCount - 1,
            ) {
                Icon(Icons.Default.SkipNext, contentDescription = stringResource(R.string.next_track))
            }
        }
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        var speedMenuExpanded by remember { mutableStateOf(false) }
        Box {
            TextButton(
                onClick = { speedMenuExpanded = true },
                enabled = canControl && !state.isChangingSpeed,
            ) {
                Text(stringResource(R.string.playback_speed_label, formatSpeed(if (isActive) state.playbackSpeed else book.playbackSpeed)))
            }
            DropdownMenu(expanded = speedMenuExpanded, onDismissRequest = { speedMenuExpanded = false }) {
                listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f, 2.5f, 3f).forEach { speed ->
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.playback_speed_option, formatSpeed(speed))) },
                        onClick = {
                            speedMenuExpanded = false
                            onSetSpeed(speed)
                        },
                    )
                }
            }
        }
        var timerMenuExpanded by remember { mutableStateOf(false) }
        Box {
            val remainingMinutes = (state.sleepTimerRemainingMs + 59_999) / 60_000
            TextButton(onClick = { timerMenuExpanded = true }, enabled = canControl) {
                Text(
                    if (isActive && state.sleepTimerDeadline != 0L) {
                        stringResource(R.string.sleep_timer_active, remainingMinutes)
                    } else {
                        stringResource(R.string.sleep_timer)
                    },
                )
            }
            DropdownMenu(expanded = timerMenuExpanded, onDismissRequest = { timerMenuExpanded = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.sleep_timer_off)) },
                    onClick = {
                        timerMenuExpanded = false
                        onSetSleepTimer(0)
                    },
                )
                listOf(15, 30, 45, 60, 90).forEach { minutes ->
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.sleep_timer_minutes, minutes)) },
                        onClick = {
                            timerMenuExpanded = false
                            onSetSleepTimer(minutes * 60_000L)
                        },
                    )
                }
            }
        }
    }
    BookProgress(
        book = bookForProgress(book, state),
        trackIndex = if (isActive) state.trackIndex else null,
        trackCount = if (isActive) state.trackCount else null,
    )
}

@Composable
internal fun ActiveBookRow(
    book: Book,
    state: PlaybackState,
    onOpenDetails: () -> Unit,
    onPlay: () -> Unit,
    onSeekBy: (Long) -> Unit,
    onPreviousTrack: () -> Unit,
    onNextTrack: () -> Unit,
    onSetSpeed: (Float) -> Unit,
    onSetSleepTimer: (Long) -> Unit,
) {
    ElevatedCard(
        colors = bookCardColors(isActive = true),
        modifier = Modifier.fillMaxWidth().testTag("active-book-row"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, top = 8.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = book.displayTitle(),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f).padding(vertical = 8.dp),
            )
            IconButton(onClick = onOpenDetails) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = stringResource(R.string.book_details_description))
            }
        }
        BookPlaybackControlsContent(
            book = book,
            state = state,
            onPlay = onPlay,
            onSeekBy = onSeekBy,
            onPreviousTrack = onPreviousTrack,
            onNextTrack = onNextTrack,
            onSetSpeed = onSetSpeed,
            onSetSleepTimer = onSetSleepTimer,
            showTrackNavigation = false,
        )
    }
}

private fun formatSpeed(speed: Float): String =
    String.format(Locale.ROOT, "%.2f", speed).trimEnd('0').trimEnd('.')

@Composable
private fun RenameBookDialog(
    book: Book,
    error: Int?,
    isSaving: Boolean,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var title by rememberSaveable(book.id) { mutableStateOf(book.displayTitle()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.edit_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(stringResource(R.string.book_title)) },
                    singleLine = true,
                    isError = title.isBlank(),
                    supportingText = if (title.isBlank()) {
                        { Text(stringResource(R.string.book_title_required)) }
                    } else {
                        null
                    },
                )
                error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(title) }, enabled = title.isNotBlank() && !isSaving) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

@Composable
private fun PlayerScreen(state: PlaybackState, onBack: () -> Unit, onToggle: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Button(onClick = onBack) { Text(stringResource(R.string.back_to_library)) }
        Text(stringResource(R.string.player_title), style = MaterialTheme.typography.headlineMedium)
        if (state.isOpening) {
            Text(stringResource(R.string.playback_opening))
        } else {
            state.title?.let { Text(it, style = MaterialTheme.typography.titleLarge) }
            state.trackTitle?.let { track ->
                Text(stringResource(R.string.track_label, state.trackIndex + 1, state.trackCount, track))
            }
            if (state.title != null) {
                Text(
                    stringResource(
                        R.string.playback_progress,
                        formatTime(state.positionMs),
                        state.durationMs?.let(::formatTime) ?: stringResource(R.string.unknown_duration),
                    ),
                )
                Button(onClick = onToggle, enabled = state.isConnected) {
                    Text(stringResource(if (state.isPlaying) R.string.pause else if (state.isFinished) R.string.replay else R.string.play))
                }
            }
        }
        state.error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
    }
}

@Composable
internal fun formatTimeRemaining(timeMs: Long): String {
    val totalMinutes = timeMs / 60_000
    val hours = totalMinutes / 60
    val minutes = totalMinutes % 60
    return if (hours > 0) {
        stringResource(R.string.book_time_remaining_hours, hours, minutes)
    } else {
        stringResource(R.string.book_time_remaining_minutes, minutes)
    }
}

private fun formatTime(timeMs: Long): String {
    val totalSeconds = timeMs / 1000
    return String.format(Locale.ROOT, "%d:%02d:%02d", totalSeconds / 3600, totalSeconds / 60 % 60, totalSeconds % 60)
}
