package io.github.prairietree.bookmediaplayer.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class PlaylistImporterTest {
    @Test
    fun parsesM3uMetadataAndPreservesEntryOrder() {
        val entries = parseM3u(
            "\uFEFF#EXTM3U\r\n#EXTINF:42,Opening\r\nfolder/Track 10.mp3\r\n" +
                "# a comment\r\n./Track 2.mp3\r\n",
        )

        assertEquals(
            listOf(
                PlaylistEntry("folder/Track 10.mp3", "Opening"),
                PlaylistEntry("./Track 2.mp3", null),
            ),
            entries,
        )
    }

    @Test
    fun normalizesRelativePathsButRejectsEscapingTheGrantedFolder() {
        assertEquals("Disc 1/Track 2.mp3", normalizePlaylistPath("Disc 2/../Disc 1/Track 2.mp3"))
        assertEquals(
            "Disc 1/Track 2.mp3",
            normalizePlaylistPath("Disc 2/../Disc 1/Track 2.mp3"),
        )
        assertEquals(
            "Audiobook/Disc 2/Track 1.mp3",
            resolvePlaylistPath("../Disc 2/Track 1.mp3", "Audiobook/Disc 1"),
        )
        assertThrows(InvalidPlaylistException::class.java) {
            normalizePlaylistPath("../../private/Track.mp3")
        }
        assertThrows(AbsolutePlaylistPathException::class.java) {
            normalizePlaylistPath("/storage/emulated/0/Track.mp3")
        }
        assertThrows(AbsolutePlaylistPathException::class.java) {
            resolvePlaylistPath("/storage/emulated/0/Track.mp3", "Audiobook/Disc 1")
        }
        assertThrows(AbsolutePlaylistPathException::class.java) {
            resolvePlaylistPath("C:\\Music\\Track.mp3", "Audiobook")
        }
        assertThrows(AbsolutePlaylistPathException::class.java) {
            resolvePlaylistPath("file:///storage/emulated/0/Track.mp3", "Audiobook")
        }
    }
}
