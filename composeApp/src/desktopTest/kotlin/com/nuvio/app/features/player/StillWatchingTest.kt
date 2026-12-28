package com.nuvio.app.features.player

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class StillWatchingTest {
    @Test
    fun `asks only after three episodes in a row and only when chosen`() {
        assertFalse(shouldAskStillWatching(enabled = false, consecutiveAutoPlays = 9))
        assertFalse(shouldAskStillWatching(enabled = true, consecutiveAutoPlays = 2))
        assertTrue(shouldAskStillWatching(enabled = true, consecutiveAutoPlays = 3))
    }
}
