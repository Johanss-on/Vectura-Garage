package com.fearmikey.garage.ui.util

import org.junit.Assert.assertEquals
import org.junit.Test

/** Editing a translated built-in task name must not store the translation unless it was changed. */
class KeepStoredIfUnchangedTest {

    @Test
    fun `unchanged translation keeps the stored English name`() {
        assertEquals(
            "Rotation and Balance",
            keepStoredIfUnchanged("Rotacja i wyważanie", "Rotation and Balance", "Rotacja i wyważanie"),
        )
        assertEquals(
            "Rotation and Balance",
            keepStoredIfUnchanged(" Rotacja i wyważanie ", "Rotation and Balance", "Rotacja i wyważanie"),
        )
    }

    @Test
    fun `edited text is saved as typed`() {
        assertEquals(
            "Rotacja opon",
            keepStoredIfUnchanged("Rotacja opon", "Rotation and Balance", "Rotacja i wyważanie"),
        )
    }

    @Test
    fun `new rules and custom names are saved as typed`() {
        assertEquals("My task", keepStoredIfUnchanged("My task", null, null))
        assertEquals("My task", keepStoredIfUnchanged("My task", "My task", "My task"))
        assertEquals("", keepStoredIfUnchanged("", "Some note", "Some note"))
    }
}
