package com.nuvio.app.features.settings

import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import java.util.Locale
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.home_view_details
import org.jetbrains.compose.resources.stringResource
import org.junit.Rule
import org.junit.Test

class LoungePreferencesTest {
    @get:Rule val ui = createComposeRule()

    @Test fun loungeIsVisibleBesideAccount() {
        assertEquals(SettingsCategory.Lounge, settingsCategoryForName("Lounge"))
        assertEquals(listOf(SettingsCategory.You, SettingsCategory.Sources, SettingsCategory.Lounge), menuCategories.take(3))
        assertEquals(1, menuCategories.count { it == SettingsCategory.Lounge })
        assertTrue(AppLanguage.entries.filterNot { it == AppLanguage.DEVICE }.all { it.nativeLabel.isNotBlank() })
    }

    @Test fun switchLanguageWithoutRecreatingContent() {
        val original = Locale.getDefault()
        val language = mutableStateOf(AppLanguage.ENGLISH)
        val localLanguage = staticCompositionLocalOf { AppLanguage.DEVICE }
        var instances = 0
        try {
            Locale.setDefault(Locale.ENGLISH)
            ui.setContent {
                CompositionLocalProvider(localLanguage provides language.value) {
                    remember { ++instances }
                    Text(stringResource(Res.string.home_view_details))
                }
            }
            ui.onNodeWithText("View Details").assertExists()
            ui.runOnIdle {
                Locale.setDefault(resolveDesktopAppLocale("fr", original))
                language.value = AppLanguage.FRENCH
            }
            ui.onNodeWithText("Voir les détails").assertExists()
            ui.runOnIdle {
                Locale.setDefault(resolveDesktopAppLocale("en", original))
                language.value = AppLanguage.ENGLISH
            }
            ui.onNodeWithText("View Details").assertExists()
            assertEquals(1, instances)
        } finally {
            Locale.setDefault(original)
        }
    }
}
