package com.purecomic.reader.ui.discover

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DiscoverSourceSelectorTest {

    private val sources = listOf(
        DiscoverSourceOption(id = "src_a", name = "Source A", latencyMs = 120L),
        DiscoverSourceOption(id = "src_b", name = "Source B", latencyMs = 240L),
        DiscoverSourceOption(id = "src_c", name = "Source C", latencyMs = 380L),
    )

    @Test
    fun restoresPersistedSourceWhenCurrentSelectionIsNull() {
        val resolved = DiscoverSourceSelector.resolveSelectedSourceId(
            options = sources,
            currentSelectedId = null,
            persistedSourceId = "src_b",
        )
        assertEquals("src_b", resolved)
    }

    @Test
    fun keepsCurrentSelectionWhenStillEnabled() {
        val resolved = DiscoverSourceSelector.resolveSelectedSourceId(
            options = sources,
            currentSelectedId = "src_c",
            persistedSourceId = "src_b",
        )
        assertEquals("src_c", resolved)
    }

    @Test
    fun fallsBackToPersistedWhenCurrentWasRemoved() {
        val resolved = DiscoverSourceSelector.resolveSelectedSourceId(
            options = sources,
            currentSelectedId = "src_removed",
            persistedSourceId = "src_b",
        )
        assertEquals("src_b", resolved)
    }

    @Test
    fun fallsBackToFirstEnabledWhenPersistedIsNullOrDisabled() {
        assertEquals(
            "src_a",
            DiscoverSourceSelector.resolveSelectedSourceId(
                options = sources,
                currentSelectedId = null,
                persistedSourceId = null,
            ),
        )
        assertEquals(
            "src_a",
            DiscoverSourceSelector.resolveSelectedSourceId(
                options = sources,
                currentSelectedId = null,
                persistedSourceId = "src_disabled",
            ),
        )
    }

    @Test
    fun returnsNullWhenNoEnabledSourcesExist() {
        val resolved = DiscoverSourceSelector.resolveSelectedSourceId(
            options = emptyList(),
            currentSelectedId = "src_a",
            persistedSourceId = "src_b",
        )
        assertNull(resolved)
    }
}
