@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package ru.arzimurotov.hotel.aura

import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Переводит статус бронирования в понятный гостю текст. */
private fun status(value: String) = when (value) {
    "CONFIRMED" -> "Подтверждено"
    "CANCELLED" -> "Отменено"
    "CHECKED_IN" -> "Гость заселён"
    "COMPLETED" -> "Завершено"
    else -> value
}

/** Разделяет действующие заказы и архив, показывает историю заселений. */
@Composable
internal fun Orders(state: AuraState, open: (Long) -> Unit) {
    var history by rememberSaveable { mutableStateOf(false) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(!history, { history = false }, { Text("Активные") })
        FilterChip(history, { history = true }, { Text("История") })
    }
    val bookings = state.bookings.filter { BookingRules.historical(it.status) == history }
    if (bookings.isEmpty() && !state.busy) Text("Здесь появятся бронирования.")
    bookings.forEach { booking ->
        OutlinedCard({ open(booking.id) }, Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Heading("${booking.roomType} · № ${booking.roomNumber}")
                Text(booking.reference, color = Muted)
                Text("${status(booking.status)} · ${price(booking.plannedAmount)}")
            }
        }
    }
    if (history && state.stays.isNotEmpty()) {
        Heading("Проживания")
        state.stays.forEach { stay ->
            Text("№ ${stay.roomNumber} · ${stay.checkInDate} — ${stay.checkOutDate ?: "продолжается"}")
        }
    }
}

/** Показывает состав заказа и запрашивает подтверждение перед отменой. */
@Composable
internal fun BookingDetail(detail: AuraBookingInfo, busy: Boolean, pdf: () -> Unit, cancel: () -> Unit) {
    val booking = detail.booking
    var confirm by remember { mutableStateOf(false) }
    Heading(booking.reference)
    Text("${booking.roomType} · № ${booking.roomNumber}")
    Text("${booking.checkIn} — ${booking.checkOut} · ${status(booking.status)}")
    detail.services.forEach { Text("${it.title} · ${price(it.amount)}") }
    Text(if (detail.paymentMethod == "ONLINE_DEMO") "Оплата проведена в демонстрационном режиме" else "Оплата в гостинице")
    Heading(price(booking.plannedAmount))
    Button(pdf, Modifier.fillMaxWidth()) { Text("Сохранить подтверждение PDF") }
    if (BookingRules.cancellable(booking.status)) {
        OutlinedButton({ confirm = true }, Modifier.fillMaxWidth(), enabled = !busy) { Text("Отменить бронирование") }
    }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text("Отменить бронирование?") },
        confirmButton = { TextButton({ confirm = false; cancel() }) { Text("Отменить бронь") } },
        dismissButton = { TextButton({ confirm = false }) { Text("Оставить бронь") } },
    )
}

/** Записывает подтверждение и стоимость услуг в выбранный пользователем поток PDF. */
internal fun writeConfirmation(info: AuraBookingInfo, output: java.io.OutputStream) {
    val booking = info.booking
    val doc = PdfDocument()
    try {
        val page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, 1).create())
        val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 14f }
        val lines = listOf("AURA HOTEL", "Подтверждение бронирования", booking.reference,
            "Номер ${booking.roomNumber} · ${booking.roomType}", "${booking.checkIn} — ${booking.checkOut}",
            "Гостей: ${booking.guestCount}", status(booking.status)) +
            info.services.map { "${it.title} · ${price(it.amount)}" } +
            listOf(if (info.paymentMethod == "ONLINE_DEMO") "Демонстрационная оплата" else "Оплата в гостинице",
                "Итого: ${price(booking.plannedAmount)}")
        lines.forEachIndexed { index, text -> page.canvas.drawText(text, 42f, 64f + index * 27, pen) }
        doc.finishPage(page)
        doc.writeTo(output)
    } finally {
        doc.close()
    }
}
