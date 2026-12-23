// Copyright 2026, mochi-compose contributors
// SPDX-License-Identifier: Apache-2.0

package ui.feice.mochi.basic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchBarInteractionTest {
    private fun frame(p: Float, icon: Boolean = true, rtl: Boolean = false) = searchFrame(p, 320f, 48f, 8f, icon, rtl)

    @Test
    fun stretchesThenSticksPeelsAndSplitsAtFixedEnd() {
        val closed = frame(0f)
        val stretching = frame(0.25f)
        val stuck = frame(0.52f)
        val peeling = frame(0.75f)
        val open = frame(1f)
        assertEquals(closed.button, closed.field)
        assertTrue(stretching.field.width > closed.field.width)
        assertEquals(0f, stretching.fuse, 0f)
        assertTrue(stuck.fuse > 0f && stuck.field.right > stuck.button.left)
        assertTrue(peeling.fuse > 0f && peeling.end > stuck.end && peeling.closeAlpha > 0f)
        assertEquals(8f, open.button.left - open.field.right, 0.001f)
        assertEquals(0f, open.fuse, 0f)
        assertEquals(1f, open.closeAlpha, 0f)
        assertEquals(320f, frame(0f, icon = false).field.width, 0f)
        assertEquals(open, frame(1f, icon = false))
    }

    @Test
    fun retracesTheSameBoundedFramesInBothDirectionsAndMirrorsOnlyOnce() {
        for (icon in listOf(true, false)) {
            val samples = (0..1000).map { frame(it / 1000f, icon) }
            for (index in 1000 downTo 0) {
                val p = index / 1000f
                val a = samples[index]
                val b = frame(p, icon, rtl = true)
                assertEquals(a, frame(p, icon))
                assertEquals(320f, a.button.right, 0f)
                assertEquals(0f, b.button.left, 0f)
                assertEquals(320f - a.field.left, b.field.right, 0.001f)
                assertEquals(320f - a.field.right, b.field.left, 0.001f)
                assertTrue(a.field.width >= 47.999f && a.field.width <= 320f)
                assertTrue(a.closeAlpha in 0f..1f && a.fuse.isFinite())
                if (index > 0) {
                    val previous = samples[index - 1]
                    assertTrue(previous.start - a.start in 0f..1.1f)
                    assertTrue(a.end - previous.end in 0f..1f)
                }
            }
        }
    }

    @Test
    fun overshootAndInvalidSamplesCannotGenerateBadLayoutBounds() {
        assertEquals(frame(0f), frame(-0.1f))
        assertEquals(frame(1f), frame(1.1f))
        for (p in listOf(Float.NaN, Float.NEGATIVE_INFINITY, Float.POSITIVE_INFINITY)) {
            assertEquals(frame(0f), frame(p))
        }
        for (width in listOf(0f, 20f, 48f, 90f)) {
            val value = searchFrame(1f, width, 48f, 8f, collapseToIcon = true, rtl = false)
            assertTrue(value.field.left >= 0f && value.field.right <= width && value.field.width >= 0f)
        }
    }
}
