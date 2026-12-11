@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package ru.arzimurotov.hotel.aura

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

/** Формирует заказ с выбранными услугами и сохраняет ключ повторной отправки. */
@Composable
internal fun Checkout(room: AuraRoom, state: AuraState, login: () -> Unit, submit: (AuraOrder) -> Unit) {
    var breakfast by rememberSaveable { mutableStateOf(false) }
    var transfer by rememberSaveable { mutableStateOf(false) }
    var airport by rememberSaveable { mutableStateOf("") }
    var flight by rememberSaveable { mutableStateOf("") }
    var pickup by rememberSaveable { mutableStateOf("${state.query.from}T12:00") }
    var demo by rememberSaveable { mutableStateOf(false) }
    var lastRequestSignature by rememberSaveable { mutableStateOf("") }
    var lastRequestKey by rememberSaveable { mutableStateOf("") }
    val breakfastService = state.extras.find { it.code == "BREAKFAST" }
    val transferService = state.extras.find { it.code == "TRANSFER" }
    val breakfastSelected = breakfast && breakfastService != null
    val transferSelected = transfer && transferService != null
    val options = state.extras.filterNot { it.code in setOf("BREAKFAST","TRANSFER") }
    var selected by rememberSaveable { mutableStateOf(listOf<String>()) }
    val chosen = options.filter { it.code in selected }
    val nights = state.query.nights
    val total = BookingRules.total(room.nightlyPrice, nights, chosen + listOfNotNull(
        breakfastService?.takeIf { breakfastSelected }, transferService?.takeIf { transferSelected }))
    Heading("${room.typeName} · № ${room.number}")
    Text("${state.query.from.format(dateFormat)} — ${state.query.to.format(dateFormat)} · ${state.query.guests} гост.")
    Text("${price(room.nightlyPrice)} за ночь × $nights")
    breakfastService?.let { Toggle("Завтрак · " + if (it.included) "включен" else price(it.price), breakfast) { breakfast = it } }
    transferService?.let { Toggle("Трансфер · " + if (it.included) "включен" else price(it.price), transfer) { transfer = it } }
    if (transferSelected) {
        Field(airport, { airport = it }, "Аэропорт")
        Field(flight, { flight = it }, "Номер рейса")
        Field(pickup, { pickup = it }, "Время встречи · ГГГГ-ММ-ДДTчч:мм")
    }
    options.forEach { extra ->
        Toggle(extra.title + " · " + if (extra.included) "включено" else price(extra.price), extra.code in selected) {
            selected = if (it) selected + extra.code else selected - extra.code
        }
    }
    Toggle("Демонстрационная оплата", demo) { demo = it }
    Text(if (demo) "Учебная операция без списания средств." else "Оплата в гостинице.", color = Muted)
    Heading("Итого · ${price(total)}")
    if (state.profile == null) {
        Button(login, Modifier.fillMaxWidth()) { Text("Войти для бронирования") }
    } else if (state.profile.role == "GUEST") {
        val valid = !transferSelected || airport.isNotBlank() && flight.isNotBlank() &&
            BookingRules.pickupAllowed(pickup, state.query)
        Button({
            val trip = if (transferSelected) AuraTransfer(airport.trim(), flight.trim(), pickup) else null
            val order = AuraOrder(room.number, state.query.from.toString(), state.query.to.toString(),
                state.query.guests, "", breakfastSelected, trip, if (demo) "ONLINE_DEMO" else "PAY_AT_HOTEL",
                total, chosen.map { it.code })
            val signature = order.toString()
            lastRequestKey = BookingRules.requestKey(lastRequestSignature, signature, lastRequestKey)
            lastRequestSignature = signature
            submit(order.copy(requestKey = lastRequestKey))
        }, Modifier.fillMaxWidth().testTag("aura_book"), enabled = valid && !state.busy) { Text("Подтвердить бронирование") }
    }
}

/** Переключает опцию нажатием на всю карточку. */
@Composable
private fun Toggle(text: String, picked: Boolean, changed: (Boolean) -> Unit) {
    OutlinedCard(onClick = { changed(!picked) }, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Checkbox(picked, null)
            Spacer(Modifier.width(10.dp))
            Text(text)
        }
    }
}
