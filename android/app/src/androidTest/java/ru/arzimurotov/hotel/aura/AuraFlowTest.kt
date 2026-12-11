package ru.arzimurotov.hotel.aura

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

/** Только для изолированной копии PostgreSQL. Временные учётные записи передаются тестовым запуском. */
class AuraFlowTest {
    @get:Rule val ui = createAndroidComposeRule<AuraActivity>()
    private val args get() = InstrumentationRegistry.getArguments()

    private fun waitFor(matcher: SemanticsMatcher) {
        ui.waitUntil(25000) { ui.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun idle() {
        ui.waitForIdle()
        ui.waitUntil(25000) { ui.onAllNodesWithTag("aura_loading").fetchSemanticsNodes().isEmpty() }
        ui.waitForIdle()
    }

    private fun click(text: String) {
        waitFor(hasText(text))
        ui.onAllNodesWithText(text)[0].performScrollTo().performClick()
        idle()
    }

    private fun tab(title: String) {
        ui.onNodeWithTag("aura_nav_$title").performClick()
        idle()
    }

    private fun login(role: String, rejectFirst: Boolean = false) {
        assumeTrue(args.getString("isolated") == "yes")
        idle()
        tab("Профиль")
        click("Телефон по USB")
        if (ui.onAllNodesWithText("Выйти из аккаунта").fetchSemanticsNodes().isNotEmpty()) click("Выйти из аккаунта")
        click("Войти или зарегистрироваться")
        val fields = ui.onAllNodes(hasSetTextAction())
        fields[0].performTextReplacement(requireNotNull(args.getString(role)))
        fun submit(value: String) {
            fields[1].performTextReplacement(value)
            ui.onNodeWithTag("aura_login").performScrollTo().performClick()
            idle()
        }
        if (rejectFirst) {
            submit(java.util.UUID.randomUUID().toString())
            waitFor(hasTestTag("aura_error"))
        }
        submit(requireNotNull(args.getString("pass")))
        waitFor(hasText("Выйти из аккаунта"))
    }

    @Test fun guestSessionAndProfile() {
        login("guest", true)
        ui.onNodeWithText("Панель администратора").assertDoesNotExist()
        click("Изменить имя")
        val name = "Guest " + System.currentTimeMillis()
        ui.onNode(hasSetTextAction()).performTextReplacement(name)
        click("Сохранить имя")
        waitFor(hasText(name))
        ui.activityRule.scenario.recreate()
        idle()
        if (ui.onAllNodesWithTag("aura_nav_Профиль").fetchSemanticsNodes().isNotEmpty()) tab("Профиль")
        waitFor(hasText(name))
        click("Выйти из аккаунта")
        waitFor(hasText("Войти или зарегистрироваться"))
    }

    @Test fun guestBooksAndCancels() {
        login("guest")
        tab("Главная")
        ui.onNodeWithTag("shortcut_Номера").performClick()
        idle()
        ui.onNodeWithTag("aura_search").performScrollTo().performClick()
        idle()
        ui.onAllNodesWithTag("choose_room")[0].performScrollTo().performClick()
        ui.onNode(hasText("Завтрак ·",substring=true)).performScrollTo().performClick()
        click("Демонстрационная оплата")
        click("Подтвердить бронирование")
        waitFor(hasText("Сохранить подтверждение PDF"))
        val reference = ui.onNode(hasText("B-",substring=true)).fetchSemanticsNode()
            .config[androidx.compose.ui.semantics.SemanticsProperties.Text].first().text
        click("Отменить бронирование")
        ui.onNodeWithText("Отменить бронь").performClick()
        idle()
        click("История")
        waitFor(hasText(reference))
        waitFor(hasText("Отменено",substring=true))
        tab("Профиль")
        click("Выйти из аккаунта")
    }

    @Test fun adminUpdatesRoomAndService() {
        login("admin")
        click("Панель администратора")
        waitFor(hasText("Редактировать"))
        click("Редактировать")
        click("На ремонте")
        click("Сохранить")
        waitFor(hasText("Состояние · На ремонте"))
        click("Редактировать")
        click("В эксплуатации")
        click("Сохранить")
        click("Услуги")
        click("Редактировать")
        val cost = ui.onAllNodes(hasSetTextAction())[2]
        val old = cost.fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.EditableText].text
        cost.performTextReplacement("819.50")
        click("Сохранить")
        waitFor(hasText("819.5",substring=true))
        click("Редактировать")
        ui.onAllNodes(hasSetTextAction())[2].performTextReplacement(old)
        click("Сохранить")
        click("Клиенты")
        waitFor(hasText("ФИО ·",substring=true))
        click("Брони")
        waitFor(hasText("Бронь ·",substring=true))
        ui.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        idle()
        click("Выйти из аккаунта")
    }
}
