// Copyright 2026, mochi-compose contributors
// SPDX-License-Identifier: Apache-2.0

package ui.feice.mochi.navigation

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

/** 交接公式抽样（原稿 NAV-01）：p=clamp(滚距/36dp)，不是渲染验收，只是把公式钉死防回归。 */
class TitleHandoffTest {
    private val handoff = MochiTitleHandoff(distance = 36.dp, smallTitleFadeFrom = 0.52f)

    @Test
    fun progressIsLinearInScrollDistance() {
        assertEquals(0f, handoff.progress(0f, 360f), EPS)
        assertEquals(0.5f, handoff.progress(180f, 360f), EPS)
        assertEquals(1f, handoff.progress(360f, 360f), EPS)
        assertEquals(1f, handoff.progress(720f, 360f), EPS)
        assertEquals(0f, handoff.progress(-10f, 360f), EPS)
    }

    @Test
    fun zeroDistanceCompletesImmediatelyAfterAnyScroll() {
        assertEquals(0f, handoff.progress(0f, 0f), EPS)
        assertEquals(1f, handoff.progress(0.5f, 0f), EPS)
    }

    @Test
    fun largeTitleFadesShrinksAndRisesWithProgress() {
        assertEquals(1f, handoff.largeAlpha(0f), EPS)
        assertEquals(0.375f, handoff.largeAlpha(0.5f), EPS)
        assertEquals(0f, handoff.largeAlpha(0.8f), EPS)
        assertEquals(1f, handoff.largeScale(0f), EPS)
        assertEquals(0.93f, handoff.largeScale(0.5f), EPS)
        assertEquals(0.86f, handoff.largeScale(1f), EPS)
        assertEquals(0f, handoff.largeRise(0f, 2f), EPS)
        assertEquals(-6f, handoff.largeRise(0.5f, 2f), EPS)
        assertEquals(-12f, handoff.largeRise(1f, 2f), EPS)
    }

    @Test
    fun smallTitleStartsFadingInAtFadeFrom() {
        assertEquals(0f, handoff.smallAlpha(0f), EPS)
        assertEquals(0f, handoff.smallAlpha(0.52f), EPS)
        assertEquals(0.41667f, handoff.smallAlpha(0.72f), 1e-4f)
        assertEquals(1f, handoff.smallAlpha(1f), EPS)
    }

    @Test
    fun smallTitleAtFadeFromOneShowsOnlyWhenFullyCollapsed() {
        val edge = MochiTitleHandoff(smallTitleFadeFrom = 1f)
        assertEquals(0f, edge.smallAlpha(0.99f), EPS)
        assertEquals(1f, edge.smallAlpha(1f), EPS)
    }

    @Test
    fun edgeStrengthScalesWithProgress() {
        assertEquals(0f, handoff.edgeStrength(0f), EPS)
        assertEquals(0.575f, handoff.edgeStrength(0.5f), EPS)
        assertEquals(1f, handoff.edgeStrength(1f), EPS)
    }

    @Test
    fun defaultsKeepSnapEnabledAndBarCoupled() {
        val d = MochiTitleHandoff()
        assertEquals(36.dp, d.distance)
        assertEquals(0.52f, d.smallTitleFadeFrom, EPS)
        assertEquals(true, d.snapEnabled)
        assertEquals(null, d.barBackground)
    }

    @Test
    fun invalidArgumentsRejected() {
        assertThrows(IllegalArgumentException::class.java) { MochiTitleHandoff(distance = (-1).dp) }
        assertThrows(IllegalArgumentException::class.java) { MochiTitleHandoff(smallTitleFadeFrom = 1.5f) }
        assertThrows(IllegalArgumentException::class.java) { MochiTitleHandoff(smallTitleFadeFrom = -0.1f) }
    }

    private companion object {
        const val EPS = 1e-4f
    }
}
