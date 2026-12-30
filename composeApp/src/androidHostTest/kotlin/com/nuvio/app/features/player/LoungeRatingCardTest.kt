package com.nuvio.app.features.player

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LoungeRatingCardTest {
    @get:Rule
    val compose = createComposeRule()

    @AfterTest
    fun clear() {
        LoungeRating.answer = null
        LoungeRating.state.value = null
    }

    @Test
    fun starsAnswerTheFilmOnScreenAndLeaveOnceSaved() {
        val answers = mutableListOf<Pair<String, Int>>()
        LoungeRating.answer = { token, stars -> answers += token to stars }
        compose.setContent { LoungeRatingCard() }
        compose.onAllNodesWithContentDescription("Note 4 sur 5").assertCountEquals(0)
        compose.runOnIdle { LoungeRating.state.value = LoungeRatingUi("film", "Un film") }
        compose.onNodeWithText("Un film").assertIsDisplayed()
        compose.onNodeWithContentDescription("Note 4 sur 5").performClick()
        compose.onNodeWithContentDescription("Fermer la notation").performClick()
        assertEquals(listOf("film" to 4, "film" to 0), answers)
        compose.runOnIdle { LoungeRating.state.value = LoungeRatingUi("film", "Un film", "sent", 4) }
        compose.onNodeWithText("Note enregistrée · 4/5").assertIsDisplayed()
        compose.onAllNodesWithContentDescription("Note 4 sur 5").assertCountEquals(0)
    }
}
