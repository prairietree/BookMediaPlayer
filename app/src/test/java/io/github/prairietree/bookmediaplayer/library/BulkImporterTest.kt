package io.github.prairietree.bookmediaplayer.library

import org.junit.Assert.assertEquals
import org.junit.Test

class BulkImporterTest {
    @Test
    fun filtersCandidatesWhoseSourceUriIsAlreadyImported() {
        val candidate = candidate(sourceUri = "content://books/1")
        val result = filterImportedBulkCandidates(
            candidates = listOf(candidate),
            importedSourceUris = setOf("content://books/1"),
            importedTrackUris = emptySet(),
        )
        assertEquals(emptyList<BulkImportCandidate>(), result)
    }

    @Test
    fun filtersCandidatesWithAnyOverlappingTrackUri() {
        val candidate = candidate(sourceUri = "content://books/2", trackUris = listOf("track-a", "track-b"))
        val result = filterImportedBulkCandidates(
            candidates = listOf(candidate),
            importedSourceUris = emptySet(),
            importedTrackUris = setOf("track-b"),
        )
        assertEquals(emptyList<BulkImportCandidate>(), result)
    }

    @Test
    fun retainsNonoverlappingCandidatesAndDropsLaterBatchDuplicates() {
        val first = candidate(sourceUri = "content://books/3", trackUris = listOf("track-c"))
        val duplicate = candidate(sourceUri = "content://books/3", trackUris = listOf("track-c"))
        val overlappingTracks = candidate(sourceUri = "content://books/4", trackUris = listOf("track-c"))
        val fresh = candidate(sourceUri = "content://books/5", trackUris = listOf("track-d"))

        val result = filterImportedBulkCandidates(
            candidates = listOf(first, duplicate, overlappingTracks, fresh),
            importedSourceUris = emptySet(),
            importedTrackUris = emptySet(),
        )
        assertEquals(listOf(first, fresh), result)
    }

    @Test
    fun derivesFolderTagsFromRelativePathExcludingTheCandidateTitle() {
        assertEquals(
            listOf("Author", "Series"),
            findBulkCandidateTagNames("Author/Series/Book", "Book"),
        )
    }

    @Test
    fun excludesTitleMatchingSegmentsCaseInsensitivelyAndKeepsPathOrder() {
        assertEquals(
            listOf("Music", "Disc 1"),
            findBulkCandidateTagNames("AUTHOR/Music/Disc 1", "author"),
        )
    }

    @Test
    fun ignoresDirectFilesInFoldersThatHaveSubdirectories() {
        val documents = listOf(
            directory("Root", ""),
            directory("Root/Child", "Root/Child"),
            file("Root/Loose.mp3", "Root/Loose.mp3"),
        )
        val candidates = planBulkCandidates(documents) { emptyPlaylist(it) }
        assertEquals(emptyList<BulkImportCandidate>(), candidates)
    }

    @Test
    fun leafWithPlaylistChoosesPlaylistInsteadOfFolder() {
        val documents = listOf(
            directory("Root", ""),
            directory("Root/Album", "Root/Album"),
            file("Root/Album/Album." + "m3u", "Root/Album/Album." + "m3u"),
            file("Root/Album/Track 1.mp3", "Root/Album/Track 1.m4a"),
        )
        val candidates = planBulkCandidates(documents) { playlist ->
            if (playlist.name.endsWith(".m" + "3u")) {
                PlaylistContents(
                    title = "Album",
                    tracks = listOf(track(0, "content://playlist/1")),
                )
            } else {
                PlaylistContents(title = playlist.name, tracks = emptyList())
            }
        }
        assertEquals(1, candidates.size)
        val candidate = candidates.single()
        assertEquals("PLAYLIST", candidate.sourceType)
        assertEquals("Album", candidate.title)
        assertEquals("content://tree/Root/Album/Album." + "m3u", candidate.sourceUri)
        assertEquals("content://tree/Root/Album", candidate.folderUri)
    }

    @Test
    fun leafWithoutPlaylistsChoosesFolderInNaturalFilenameOrder() {
        val documents = listOf(
            directory("Root", ""),
            directory("Root/Book", "Root/Book"),
            file("Root/Book/Track " + "10.mp3", "Root/Book/Track " + "10.mp3"),
            file("Root/Book/Track " + "9.mp3", "Root/Book/Track " + "9.mp3"),
        )
        val candidates = planBulkCandidates(documents) { emptyPlaylist(it) }
        assertEquals(1, candidates.size)
        val candidate = candidates.single()
        assertEquals("FOLDER", candidate.sourceType)
        assertEquals("Book", candidate.title.substringAfterLast("/"))
        assertEquals("content://tree/Root/Book", candidate.sourceUri)
        assertEquals(listOf("Track " + "9.mp3", "Track " + "10.mp3"), candidate.tracks.map { it.title.substringAfterLast("/") })
        assertEquals(listOf(0, 1), candidate.tracks.map { it.trackIndex })
    }

    @Test
    fun emptyLeafProducesNoCandidate() {
        val documents = listOf(
            directory("Root", ""),
            directory("Root/Empty", "Root/Empty"),
        )
        val candidates = planBulkCandidates(documents) { emptyPlaylist(it) }
        assertEquals(emptyList<BulkImportCandidate>(), candidates)
    }

    @Test
    fun selectedRootWithOnlyAudioBecomesFolderCandidateWithoutTags() {
        val root = directory("Book", "")
        val documents = listOf(file("a.mp3", "a.mp3"), file("b.mp3", "b.mp3"))
        val candidates = planBulkCandidates(documents, root) { emptyPlaylist(it) }
        assertEquals(1, candidates.size)
        assertEquals("Book", candidates.single().title)
        assertEquals(emptyList<String>(), candidates.single().tags)
        assertEquals(2, candidates.single().tracks.size)
    }

    @Test
    fun malformedPlaylistIsSkippedWithoutBlockingSiblings() {
        val documents = listOf(
            directory("Book", "Book"),
            file("bad.m3u", "Book/bad.m3u"),
            file("good.m3u", "Book/good.m3u"),
        )
        val candidates = planBulkCandidates(documents) { playlist ->
            if (playlist.name == "bad.m3u") null
            else PlaylistContents(title = "good", tracks = listOf(track(0, "content://tree/Book/x.mp3")))
        }
        assertEquals(listOf("good"), candidates.map { it.title })
        assertEquals(listOf("Book"), candidates.single().tags)
    }

    @Test
    fun rejectedCandidateDoesNotPoisonBatchTrackDeduplication() {
        val rejected = candidate(sourceUri = "content://books/6", trackUris = listOf("track-e", "track-c"))
        val fresh = candidate(sourceUri = "content://books/7", trackUris = listOf("track-e"))

        val result = filterImportedBulkCandidates(
            candidates = listOf(rejected, fresh),
            importedSourceUris = emptySet(),
            importedTrackUris = setOf("track-c"),
        )
        assertEquals(listOf(fresh), result)
    }

    @Test
    fun leafWithOnlyInvalidPlaylistsFallsBackToFolderCandidate() {
        val documents = listOf(
            directory("Book", "Book"),
            file("bad.m3u", "Book/bad.m3u"),
            file("Track 1.mp3", "Book/Track 1.mp3"),
        )
        val candidates = planBulkCandidates(documents) { null }
        assertEquals(1, candidates.size)
        assertEquals("FOLDER", candidates.single().sourceType)
        assertEquals(listOf("Track 1.mp3"), candidates.single().tracks.map { it.title })
    }

    @Test
    fun deduplicatesTagNamesCaseInsensitively() {
        assertEquals(
            listOf("Fiction", "Disc 1"),
            findBulkCandidateTagNames("Fiction/fiction/Disc 1", "Book"),
        )
    }

    private fun candidate(
        sourceUri: String,
        trackUris: List<String> = emptyList(),
    ) = BulkImportCandidate(
        sourceUri = sourceUri,
        title = "Title",
        sourceType = "FOLDER",
        folderUri = "content://tree/folder",
        tags = emptyList(),
        tracks = trackUris.mapIndexed { index, uri -> track(index, uri) },
    )

    private fun track(index: Int, uri: String) = BookTrack(
        bookId = 0,
        trackIndex = index,
        uri = uri,
        title = "Track $index",
        durationMs = null,
    )

    private fun directory(name: String, path: String) = TreeDocument(
        uri = "content://tree/$path",
        name = name,
        path = path,
        isDirectory = true,
    )

    private fun file(name: String, path: String) = TreeDocument(
        uri = "content://tree/$path",
        name = name,
        path = path,
        isDirectory = false,
    )

    private fun emptyPlaylist(document: TreeDocument) = PlaylistContents(
        title = document.name,
        tracks = emptyList(),
    )


    @Test
    fun plansOneFileCandidatePerAudioDirectChildInNaturalOrder() {
        val root = directory("Audiobooks", "Audiobooks")
        val documents = listOf(
            file("track10.mp3", "Audiobooks/track10.mp3"),
            file("track2.mp3", "Audiobooks/track2.mp3"),
            file("notes.txt", "Audiobooks/notes.txt"),
            directory("Subfolder", "Audiobooks/Subfolder"),
        )
        val result = planSingleFileCandidates(documents, root)
        assertEquals(listOf("track2", "track10"), result.map { it.title })
        assertEquals(listOf("FILE"), result.map { it.sourceType }.distinct())
        assertEquals(1, result.first().tracks.size)
        assertEquals("track2.mp3", result.first().tracks.single().title)
        assertEquals("content://tree/Audiobooks", result.first().folderUri)
    }

    @Test
    fun skipsNonAudioAndDirectoryEntriesEntirely() {
        val documents = listOf(
            file("cover.jpg", "Root/cover.jpg"),
            file("playlist.m3u", "Root/playlist.m3u"),
            directory("Chapter 01", "Root/Chapter 01"),
        )
        assertEquals(emptyList<BulkImportCandidate>(), planSingleFileCandidates(documents))
    }

    @Test
    fun singleFileCandidatesAreDeduplicatedByTrackUri() {
        val fresh = candidate(sourceUri = "content://tree/a.mp3", trackUris = listOf("content://tree/a.mp3"))
        val alreadyImported = candidate(sourceUri = "content://tree/b.mp3", trackUris = listOf("content://tree/b.mp3"))
        val result = filterImportedBulkCandidates(
            candidates = listOf(fresh, alreadyImported),
            importedSourceUris = emptySet(),
            importedTrackUris = setOf("content://tree/b.mp3"),
        )
        assertEquals(listOf(fresh), result)
    }
}
