package com.realworldmagic.artoolbox

import android.content.Context
import com.realworldmagic.artoolbox.ui.Tool
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ToolCatalogTest {
    private val context: Context = org.robolectric.RuntimeEnvironment.getApplication()

    @Test fun everyToolHasTitleAndDescription() {
        for (t in Tool.entries) {
            assertTrue("${t.name} title", context.getString(t.title).isNotBlank())
            assertTrue("${t.name} description", context.getString(t.description).isNotBlank())
        }
    }

    @Test fun titlesAreUnique() {
        val titles = Tool.entries.map { context.getString(it.title) }
        assertEquals(titles.size, titles.toSet().size)
    }

    @Test fun nonCameraTools() {
        assertEquals(setOf(Tool.METAL, Tool.HISTORY, Tool.ABOUT), Tool.entries.filterNot { it.needsCamera }.toSet())
    }
}
