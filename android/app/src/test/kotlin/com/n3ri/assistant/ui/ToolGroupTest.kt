package com.n3ri.assistant.ui

import com.n3ri.assistant.tools.TOOLS
import org.junit.Assert.assertEquals
import org.junit.Test

class ToolGroupTest {
    /** REQ-028: the owner can set each tool, so each one must be in a group. */
    @Test
    fun eachToolIsInOneGroup() =
        assertEquals(TOOLS.map { it.name }.sorted(), ToolGroup.entries.flatMap { it.names.toList() }.sorted())
}
