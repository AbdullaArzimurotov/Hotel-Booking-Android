package ru.arzimurotov.hotel.aura

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.UUID

/** Общие правила поиска, расчёта стоимости и доступа к заказам. Сервер повторно проверяет заказ. */
object BookingRules {
    /** Заезд возможен с сегодняшнего дня гостиницы. Цена задаётся в рублях и копейках. */
    fun valid(query: AuraSearch, today: LocalDate): Boolean =
        query.from >= today && query.to > query.from && query.guests in 1..32767 &&
            (query.maxPrice.isBlank() || query.maxPrice.matches(Regex("[0-9]{1,10}([.][0-9]{1,2})?")))

    /** Проверяет параметры ответа по фильтрам гостя. Свободные даты проверяет PostgreSQL. */
    fun matches(room: AuraRoom, query: AuraSearch): Boolean =
        room.capacity >= query.guests && (!query.wifi || room.wifi) &&
            (query.type.isBlank() || room.typeCode.equals(query.type, true)) &&
            (query.maxPrice.isBlank() || room.nightlyPrice <= (query.maxPrice.toDoubleOrNull() ?: Double.NEGATIVE_INFINITY))

    /** Завтрак оплачивается за каждую ночь, трансфер и прочие услуги один раз за весь заказ. */
    fun total(rate: Double, nights: Long, extras: List<AuraExtra>): Double {
        require(rate >= 0 && nights > 0)
        val base = BigDecimal.valueOf(rate).multiply(BigDecimal.valueOf(nights))
        return extras.filter { it.enabled && !it.included }.distinctBy { it.code }
            .fold(base) { sum, service ->
                require(service.price >= 0)
                val count = if (service.code == "BREAKFAST") nights else 1L
                sum + BigDecimal.valueOf(service.price).multiply(BigDecimal.valueOf(count))
            }.setScale(2, RoundingMode.HALF_UP).toDouble()
    }

    /** Проверяет время встречи по тому же диапазону дат, что и Spring API. */
    fun pickupAllowed(value: String, query: AuraSearch): Boolean =
        runCatching { LocalDateTime.parse(value).toLocalDate() in query.from.minusDays(1)..query.to }.getOrDefault(false)

    /** Сохраняет ключ при повторе того же заказа после обрыва связи. */
    fun requestKey(previous: String, current: String, key: String): String =
        if (previous == current && key.isNotBlank()) key else UUID.randomUUID().toString()

    /** Условия отображения административной панели. */
    fun admin(profile: AuraProfile?) = profile?.role == "ADMIN"

    /** После заселения отмена недоступна. */
    fun cancellable(status: String) = status == "CONFIRMED"

    /** Завершённые и отменённые брони отображаются во вкладке истории. */
    fun historical(status: String) = status == "COMPLETED" || status == "CANCELLED"

    /** Сетевая ошибка сохраняет текущий профиль. Только 401 сбрасывает сеанс. */
    fun afterError(state: AuraState, status: Int?, message: String): AuraState {
        val safe = if (status == 401) state.copy(profile = null, bookings = emptyList(), stays = emptyList(),
            summary = null, adminRows = emptyList(), roomCategories = emptyList(), section = "rooms") else state
        return safe.copy(message = message, connected = status != null)
    }
}
