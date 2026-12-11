@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package ru.arzimurotov.hotel.aura

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import ru.arzimurotov.hotel.BuildConfig

/** Отображает профиль, изменение имени и настройки подключения. */
@Composable
internal fun Profile(state: AuraState, login: () -> Unit, logout: () -> Unit, admin: () -> Unit, connect: (Boolean) -> Unit, rename: (String) -> Unit) {
    val profile = state.profile
    if (profile == null) {
        Heading("Гость Aura Hotel")
        Button(login, Modifier.fillMaxWidth()) { Text("Войти или зарегистрироваться") }
    } else {
        Heading(profile.fullName)
        Text(profile.email, color = Muted)
        var editing by remember(profile) { mutableStateOf(false) }
        var name by remember(profile) { mutableStateOf(profile.fullName) }
        if (editing) {
            OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("Имя и фамилия") }, singleLine = true)
            Button({ rename(name) }, enabled = !state.busy && name.trim().length in 1..160 && name.trim() != profile.fullName) { Text("Сохранить имя") }
        }
        TextButton({ editing = !editing }) { Text(if (editing) "Отмена" else "Изменить имя") }
        if (BookingRules.admin(profile)) Button(admin, Modifier.fillMaxWidth()) { Text("Панель администратора") }
        OutlinedButton(logout, enabled = !state.busy) { Text("Выйти из аккаунта") }
    }
    if (BuildConfig.AURA_LOCAL) {
        HorizontalDivider()
        Heading("Подключение")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(state.usb, { connect(true) }, { Text("Телефон по USB") })
            FilterChip(!state.usb, { connect(false) }, { Text("Эмулятор") })
        }
    }
}

/** Обрабатывает вход, регистрацию и подтверждение адреса почты. */
@Composable
internal fun AuthScreen(model: AuraViewModel, busy: Boolean, authenticated: () -> Unit) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    var login by rememberSaveable { mutableStateOf("") }
    var fullName by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var challenge by rememberSaveable { mutableStateOf("") }
    var code by rememberSaveable { mutableStateOf("") }
    var hint by rememberSaveable { mutableStateOf("") }
    when (step) {
        0 -> {
            Heading("Вход в Aura Hotel")
            Field(login, { login = it }, "Логин или электронная почта")
            Password(password, { password = it }, "Пароль")
            Button({ model.login(login, password, authenticated) }, Modifier.fillMaxWidth().testTag("aura_login"),
                enabled = !busy && login.isNotBlank() && password.isNotBlank()) { Text("Войти") }
            TextButton({ password = ""; step = 1; hint = "" }) { Text("Зарегистрироваться") }
        }
        1 -> {
            Heading("1 из 3 · Имя и логин")
            Field(fullName, { fullName = it }, "Имя и фамилия")
            Field(login, { login = it }, "Придумайте логин")
            Text("От 3 до 32 символов. Латинские буквы, цифры, точка, дефис или подчеркивание.", color = Muted)
            Button({ model.identity(fullName, login) { step = 2 } }, Modifier.fillMaxWidth(),
                enabled = !busy && fullName.isNotBlank() && Regex("[A-Za-z0-9][A-Za-z0-9_.-]{2,31}").matches(login)) { Text("Продолжить") }
        }
        2 -> {
            Heading("2 из 3 · Почта и пароль")
            Field(email, { email = it }, "Электронная почта", KeyboardType.Email)
            Password(password, { password = it }, "Пароль")
            Password(confirmPassword, { confirmPassword = it }, "Повторите пароль")
            Text("Пароль должен содержать не менее 8 символов.", color = Muted)
            Button({ model.register(fullName, login, email, password) {
                challenge = it
                code = ""
                step = 3
            } }, Modifier.fillMaxWidth(), enabled = !busy && email.contains('@') && password.length >= 8 && password == confirmPassword) {
                Text("Получить код")
            }
            TextButton({ step = 1 }) { Text("Изменить имя или логин") }
        }
        else -> {
            Heading("3 из 3 · Подтверждение")
            Text("Введите шесть цифр из письма. Код действует 10 минут.")
            Field(code, { code = it.filter(Char::isDigit).take(6) }, "Код из письма", KeyboardType.Number)
            Button({ model.confirm(challenge, code) {
                step = 0
                password = ""
                confirmPassword = ""
                hint = "Почта подтверждена. Войдите в аккаунт."
            } }, Modifier.fillMaxWidth(), enabled = !busy && code.length == 6) { Text("Подтвердить почту") }
            TextButton({ step = 2 }) { Text("Вернуться и запросить новый код") }
        }
    }
    if (hint.isNotEmpty()) Text(hint, color = Aubergine)
    if (step != 0) TextButton({ password = ""; confirmPassword = ""; step = 0 }) { Text("Уже есть аккаунт? Войти") }
}

/** Поле ввода одной строки с заданным типом клавиатуры. */
@Composable
internal fun Field(value: String, changed: (String) -> Unit, label: String, keyboard: KeyboardType = KeyboardType.Text) {
    OutlinedTextField(value, changed, Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard))
}

/** Скрывает символы введённого пароля. */
@Composable
private fun Password(value: String, changed: (String) -> Unit, label: String) {
    OutlinedTextField(value, changed, Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true,
        visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
}
