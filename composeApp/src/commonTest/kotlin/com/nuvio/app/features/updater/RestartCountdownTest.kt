package com.nuvio.app.features.updater

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class RestartCountdownTest {
    @Test
    fun `a free Lounge restarts after the countdown`() = runTest {
        awaitRestartCountdown(MutableStateFlow(false)) {}
        assertEquals(RestartCountdownSeconds * 1000L, currentTime)
    }

    @Test
    fun `a film started during the countdown stops it and a full one follows`() = runTest {
        val busy = MutableStateFlow(false)
        var shown: Int? = -1
        val job = launch { awaitRestartCountdown(busy) { shown = it } }
        advanceTimeBy(10_500L)
        assertEquals(20, shown)
        busy.value = true
        advanceTimeBy(3_600_000L)
        assertNull(shown)
        assertFalse(job.isCompleted)
        busy.value = false
        advanceTimeBy(29_000L)
        assertFalse(job.isCompleted)
        advanceTimeBy(1_500L)
        assertTrue(job.isCompleted)
    }
}
