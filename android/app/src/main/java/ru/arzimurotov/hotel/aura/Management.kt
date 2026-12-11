package ru.arzimurotov.hotel.aura

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

private val sections = mapOf("rooms" to "Номера", "types" to "Категории", "services" to "Услуги",
    "bookings" to "Брони", "customers" to "Клиенты")
private val fields = mapOf("number" to "Номер", "code" to "Код", "status" to "Состояние", "name" to "Категория",
    "capacity" to "Вместимость", "price" to "Цена, ₽", "description" to "Описание", "title" to "Услуга",
    "enabled" to "Доступна", "included" to "Включена в стоимость", "days" to "Дни работы",
    "opening" to "Начало, ЧЧ:ММ", "closing" to "Окончание, ЧЧ:ММ", "location" to "Место",
    "reference" to "Бронь", "guest_name" to "Гость", "room_number" to "Номер", "check_in" to "Заезд",
    "check_out" to "Выезд", "full_name" to "ФИО", "email" to "Электронная почта")
private val statuses = mapOf("AVAILABLE" to "В эксплуатации", "MAINTENANCE" to "На ремонте",
    "CONFIRMED" to "Подтверждена", "CHECKED_IN" to "Гость заселён", "CANCELLED" to "Отменена",
    "COMPLETED" to "Завершена", "true" to "Да", "false" to "Нет")

/** Forms are scoped to a section and discarded when the account leaves the admin panel. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun Management(state: AuraState, model: AuraViewModel) {
    val section = state.section
    val keys = when(section) {
        "rooms" -> listOf("number","code","status")
        "types" -> listOf("code","name","capacity","price","description")
        "services" -> listOf("code","title","price","description","days","opening","closing","location","included","enabled")
        else -> emptyList()
    }
    var draft by remember(section) { mutableStateOf<Map<String,String>?>(null) }
    var query by remember(section) { mutableStateOf("") }
    var cancel by remember(section) { mutableStateOf<Map<String,String>?>(null) }
    state.summary?.let { summary ->
        FlowRow(Modifier.fillMaxWidth(),horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Номеров" to summary.rooms, "Броней" to summary.bookings, "Услуг" to summary.services.size).forEach { (label,count) ->
                Surface(Modifier.weight(1f).widthIn(min = 88.dp), shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.primaryContainer) {
                    Column(Modifier.padding(10.dp)) {
                        Text(label, style = MaterialTheme.typography.labelMedium)
                        Text(count.toString(), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
    FlowRow(Modifier.fillMaxWidth(),horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        sections.forEach { (key,title) ->
            FilterChip(section == key, { model.loadAdmin(key) }, { Text(title) }, enabled = !state.busy && draft == null)
        }
    }
    val form = draft
    if (form != null) {
        Text(if ("id" in form) "Редактирование" else "Новая запись", fontWeight = FontWeight.Bold)
        keys.forEach { k ->
            val value = form[k].orEmpty()
            fun set(v:String) { draft = form + (k to v) }
            when {
                k == "code" && section == "rooms" -> {
                    Text("Категория номера", fontWeight = FontWeight.SemiBold)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        state.roomCategories.forEach { type ->
                            val code = type.getValue("code")
                            FilterChip(value == code, { set(code) }, { Text(type.getValue("name")) })
                        }
                    }
                }
                k == "enabled" || k == "included" -> Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Text(fields.getValue(k),Modifier.weight(1f))
                    Switch(value == "true", { set(it.toString()) })
                }
                k == "status" -> {
                    listOf("AVAILABLE","MAINTENANCE").forEach { status ->
                        FilterChip(value == status, { set(status) }, { Text(statuses.getValue(status)) })
                    }
                }
                else -> OutlinedTextField(value, { set(it) }, Modifier.fillMaxWidth(), singleLine = k != "description",
                    readOnly = k == "code" && section != "rooms" && "id" in form,
                    label = { Text(if (k == "code" && section == "rooms") "Код категории" else fields.getValue(k)) })
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button({ model.saveAdmin(form) { draft = null; query = "" } }, enabled = !state.busy) { Text("Сохранить") }
            TextButton({ draft = null }, enabled = !state.busy) { Text("Отмена") }
        }
        return
    }
    OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
        label = { Text("Поиск · " + sections.getValue(section)) })
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp),verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (keys.isNotEmpty()) Button({
            draft = when (section) {
                "rooms" -> mapOf("status" to "AVAILABLE")
                "services" -> mapOf("enabled" to "true","included" to "false")
                else -> emptyMap()
            }
        }, enabled = !state.busy) { Text("Добавить") }
        OutlinedButton({ model.loadAdmin(section) }, enabled = !state.busy) { Text("Обновить") }
    }
    val rows = state.adminRows.filter { row -> row.values.any { it.contains(query.trim(),true) || statuses[it]?.contains(query.trim(),true) == true } }
    if (!state.busy && rows.isEmpty()) Text("Записей не найдено")
    rows.forEach { row ->
        OutlinedCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp),verticalArrangement = Arrangement.spacedBy(4.dp)) {
                row.filterKeys { it != "id" }.forEach { (key,value) ->
                    if (value.isNotBlank()) {
                        val display = when {
                            key == "code" && section == "rooms" -> state.roomCategories.find { it["code"] == value }?.get("name") ?: value
                            key in listOf("status","enabled","included") -> statuses[value] ?: value
                            else -> value
                        }
                        val label = if (key == "code" && section == "rooms") "Категория" else fields[key] ?: key
                        Text("$label · $display", fontWeight = if (key in listOf("number","name","title","full_name","reference")) FontWeight.Bold else FontWeight.Normal)
                    }
                }
                if (keys.isNotEmpty()) TextButton({
                    draft = if (section == "services") row + ("id" to row.getValue("code")) else row
                }, enabled = !state.busy) { Text("Редактировать") }
                if (section == "bookings" && row["status"] == "CONFIRMED")
                    TextButton({ cancel = row }, enabled = !state.busy) { Text("Отменить бронь") }
            }
        }
    }
    cancel?.let { booking ->
        AlertDialog(onDismissRequest = { cancel = null }, title = { Text("Отменить бронь ${booking["reference"]}?") },
            text = { Text("Номер ${booking["room_number"]} снова станет доступен для бронирования.") },
            confirmButton = { TextButton({ cancel = null; model.saveAdmin(booking) {} }) { Text("Отменить бронь") } },
            dismissButton = { TextButton({ cancel = null }) { Text("Оставить") } })
    }
}
