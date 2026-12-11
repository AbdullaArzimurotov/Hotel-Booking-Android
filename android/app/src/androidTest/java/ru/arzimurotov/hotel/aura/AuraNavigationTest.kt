package ru.arzimurotov.hotel.aura

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Rule
import org.junit.Test

/** Проверяет быстрые действия реального Aura-клиента с запущенным локальным Spring. */
class AuraNavigationTest {
    @get:Rule val compose = createAndroidComposeRule<AuraActivity>()

    @Test fun breakfastShowsServerSchedule() {
        compose.onNodeWithTag("shortcut_Завтрак").performClick()
        compose.waitUntil(20_000) {
            compose.onAllNodesWithText("07:00–10:00").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Ресторан гостиницы").assertIsDisplayed()
    }

    @Test fun wifiShortcutSelectsTheRoomFilter() {
        compose.onNodeWithTag("shortcut_Wi-Fi").performClick()
        compose.onNodeWithText("Поиск номера").assertExists()
        compose.onNodeWithTag("aura_search").assertIsDisplayed()
        compose.waitUntil(20_000) {
            compose.onAllNodesWithText("Выбрать номер").fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test fun signupStartsWithIdentity() {
        compose.onNodeWithTag("aura_nav_Профиль").performClick()
        compose.onNodeWithText("Войти или зарегистрироваться").performClick()
        compose.onNodeWithText("Зарегистрироваться").performClick()
        compose.onNodeWithText("Имя и фамилия").assertExists()
        compose.onNodeWithText("Придумайте логин").assertExists()
    }
}
