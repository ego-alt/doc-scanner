package com.scanner.app.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class ReleaseNotesTest {
    @Test
    fun notesDropTheSizePrefixAndStopAtFour() {
        val notes = "- small/split settings into tabs\n- tiny/tidy imports\n\n- large/record conversations\n- fix a typo\n- medium/fifth"
        assertEquals(
            "- split settings into tabs\n- tidy imports\n- record conversations\n- fix a typo",
            readableNotes(notes)
        )
    }
}
