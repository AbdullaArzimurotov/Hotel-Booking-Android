package ru.arzimurotov.hotel.aura

import androidx.core.content.edit
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.*
import io.ktor.client.statement.HttpResponse
import io.ktor.http.*
import io.ktor.serialization.kotlinx.json.json
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import ru.arzimurotov.hotel.BuildConfig
import ru.arzimurotov.hotel.data.SessionStore

/** Профиль текущего пользователя. Поле role приходит только от сервера. */
@Serializable data class AuraProfile(val id: Long, val fullName: String, val email: String, val role: String)
/** Дата гостиницы и готовность сервера. Дата используется как нижняя граница заезда. */
@Serializable data class AuraHealth(val status: String, val today: String)
/** Доступный физический номер с категорией, вместимостью и ценой за ночь в рублях. */
@Serializable data class AuraRoom(
    val id: Long, val number: String, val typeCode: String, val typeName: String, val capacity: Int,
    val nightlyPrice: Double, val description: String, val wifi: Boolean,
)
/** Услуга гостиницы. Флаг included означает, что отдельной доплаты нет. */
@Serializable data class AuraExtra(
    val code: String, val title: String, val description: String, val days: String, val startsAt: String?,
    val endsAt: String?, val location: String, val price: Double, val included: Boolean, val enabled: Boolean,
)
/** Запись истории гостя с сохранённой стоимостью на момент бронирования. */
@Serializable data class AuraBooking(
    val id: Long, val reference: String, val roomNumber: String, val roomType: String,
    val checkIn: String, val checkOut: String, val guestCount: Int, val status: String,
    val currency: String, val nightlyPrice: Double, val plannedAmount: Double,
)
/** Стоимость и количество единиц услуги, зафиксированные при создании брони. */
@Serializable data class AuraBookedExtra(val code: String, val title: String, val quantity: Int, val amount: Double)
/** Детали одной брони для просмотра и экспорта в PDF. */
@Serializable data class AuraBookingInfo(val booking: AuraBooking, val paymentMethod: String, val services: List<AuraBookedExtra>)
/** Сведения о фактическом заселении и выезде по данным ресепшена. */
@Serializable data class AuraStay(val id: Long, val reference: String, val roomNumber: String, val checkInDate: String, val checkOutDate: String?)
/** Счётчики объектов и каталог услуг для администратора. */
@Serializable data class AuraSummary(val bookings: Int, val rooms: Int, val services: List<AuraExtra>)
/** Рейс, аэропорт и местное время встречи гостя. */
@Serializable data class AuraTransfer(val airport: String, val flight: String, val pickupAt: String)
/** Заказ номера. requestKey связывает повторы одной операции, expectedTotal защищает гостя от изменения цены.
 * @property requestKey Ключ защиты от повторного создания брони.
 * @property extraCodes Дополнительные услуги без завтрака и трансфера.
 * @property expectedTotal Подтверждённая гостем стоимость в рублях.
 */
@Serializable data class AuraOrder(
    val roomNumber: String, val checkIn: String, val checkOut: String, val guestCount: Int,
    val requestKey: String, val breakfast: Boolean, val transfer: AuraTransfer?, val paymentMethod: String,
    val expectedTotal: Double,
    val extraCodes: List<String> = emptyList(),
)

/** Логин и пароль для одного запроса авторизации. Пароль не записывается в профиль. */
@Serializable private data class Credentials(val login: String, val password: String)
/** Имя и логин для предварительной проверки доступности. */
@Serializable private data class Identity(val fullName: String, val username: String)
/** Данные для запроса письма с кодом подтверждения. */
@Serializable private data class Registration(val fullName: String, val username: String, val email: String, val password: String)
/** Идентификатор регистрации и одноразовый код. */
@Serializable private data class Confirmation(val challengeId: String, val code: String)
/** Сеанс, выданный сервером после проверки пароля. */
@Serializable private data class Token(val token: String)
/** Идентификатор ожидающей подтверждения регистрации. */
@Serializable private data class Pending(val challengeId: String)
/** Понятное пользователю описание ошибки API. */
@Serializable private data class ApiError(val message: String)
/** Ошибка HTTP с кодом ответа для принятия решения о сбросе сеанса. */
private class AuraFailure(val status: Int, message: String) : RuntimeException(message)

/** Интервал проживания без дня выезда и фильтры для запроса доступных номеров.
 * @property from Дата заезда.
 * @property to Дата выезда, не входит в оплачиваемый интервал.
 * @property guests Число проживающих.
 * @property wifi Оставить только номера с Wi-Fi.
 * @property type Код категории или пустая строка.
 * @property maxPrice Верхний предел цены за ночь.
 */
data class AuraSearch(
    val from: LocalDate = LocalDate.now(),
    val to: LocalDate = from.plusDays(2),
    val guests: Int = 2,
    val wifi: Boolean = false,
    val type: String = "",
    val maxPrice: String = "",
) {
    /** Количество календарных ночей без поправки на часовой пояс устройства. */
    val nights: Long get() = java.time.temporal.ChronoUnit.DAYS.between(from, to)
}

/** Клиент Spring REST API. Передаёт токен только для защищённых запросов. */
private class AuraClient {
    private val http = HttpClient(OkHttp) {
        install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true; explicitNulls = false }) }
        install(HttpTimeout) { requestTimeoutMillis = 12_000; connectTimeoutMillis = 4_000 }
    }

    var usb = true
    /** Строит адрес API для USB, эмулятора или заданного при сборке HTTPS-сервера. */
    private fun url(path: String): String {
        val base = if (BuildConfig.AURA_LOCAL && usb) "http://127.0.0.1:8081/" else BuildConfig.AURA_API_BASE
        return base + "api/mobile/v1/" + path
    }

    /** Преобразует ответ с ошибкой в исключение с кодом HTTP. */
    private suspend fun checked(response: HttpResponse): HttpResponse {
        if (response.status.value !in 200..299) {
            val message = runCatching { response.body<ApiError>().message }.getOrNull()
            throw AuraFailure(response.status.value, message ?: "Сервер временно недоступен.")
        }
        return response
    }

    /** Загружает JSON указанного типа с параметрами запроса. */
    private suspend inline fun <reified T> get(path: String, token: String? = null,
                                               crossinline params: HttpRequestBuilder.() -> Unit = {}): T =
        checked(http.get(url(path)) {
            if (token != null) bearerAuth(token)
            params()
        }).body()

    /** Отправляет сериализованную форму и проверяет результат операции. */
    private suspend inline fun <reified T> post(path: String, value: T, token: String? = null): HttpResponse =
        checked(http.post(url(path)) {
            if (token != null) bearerAuth(token)
            contentType(ContentType.Application.Json)
            setBody(value)
        })

    /** Получает текущую дату от сервера гостиницы. */
    suspend fun health(): AuraHealth = get("health")
    /** Читает доступные для заказа услуги и тарифы. */
    suspend fun extras(): List<AuraExtra> = get("services")
    /** Передаёт даты и ограничения в поиск по свободным номерам. */
    suspend fun rooms(search: AuraSearch): List<AuraRoom> = get("rooms") {
        parameter("checkIn", search.from)
        parameter("checkOut", search.to)
        parameter("guestCount", search.guests)
        parameter("wifi", search.wifi)
        if (search.type.isNotBlank()) parameter("type", search.type)
        if (search.maxPrice.isNotBlank()) parameter("maxPrice", search.maxPrice)
    }
    /** Проверяет учётные данные и открывает сеанс пользователя. */
    suspend fun login(login: String, password: String): String =
        post("auth/login", Credentials(login, password)).body<Token>().token
    /** Проверяет доступность логина до отправки почтового кода. */
    suspend fun identity(fullName: String, username: String) {
        post("auth/identity", Identity(fullName, username))
    }
    /** Запрашивает код подтверждения для нового аккаунта. */
    suspend fun register(fullName: String, username: String, email: String, password: String): String =
        post("auth/registration", Registration(fullName, username, email, password)).body<Pending>().challengeId
    /** Подтверждает регистрацию одноразовым кодом. */
    suspend fun confirm(id: String, code: String) { post("auth/confirmation", Confirmation(id, code)) }
    /** Возвращает владельца текущего сеанса и его роль. */
    suspend fun profile(token: String): AuraProfile = get("profile", token)
    /** Загружает только бронирования текущего гостя. */
    suspend fun bookings(token: String): List<AuraBooking> = get("bookings", token)
    /** Получает историю фактического проживания гостя. */
    suspend fun stays(token: String): List<AuraStay> = get("stays", token)
    /** Загружает сводку администратора. */
    suspend fun summary(token: String): AuraSummary = get("admin/summary", token)
    /** Переводит записи выбранного справочника в значения полей формы. */
    suspend fun rows(section: String, token: String) =
        get<List<JsonObject>>("admin/$section", token).map { row ->
            row.mapValues { it.value.jsonPrimitive.content }
        }
    /** Отправляет изменения профиля или справочника на проверку серверу. */
    suspend fun submit(path: String, form: Map<String,String>, token: String) {
        post(path, form, token)
    }
    /** Читает состав заказа по идентификатору брони. */
    suspend fun booking(id: Long, token: String): AuraBookingInfo = get("bookings/$id", token)
    /** Создаёт бронь с ключом повторной отправки и ожидаемой суммой. */
    suspend fun order(order: AuraOrder, token: String): AuraBookingInfo = post("bookings", order, token).body()
    /** Отменяет подтверждённую бронь до заселения. */
    suspend fun cancel(id: Long, token: String): AuraBooking = post("bookings/$id/cancel", emptyMap<String, String>(), token).body()
    /** Завершает сеанс на сервере и исключает повторное использование токена. */
    suspend fun logout(token: String) { post("auth/logout", emptyMap<String, String>(), token) }
    /** Освобождает соединения HTTP-клиента. */
    fun close() { http.close() }
}

/** Снимок данных экрана. Включает состояние сети, фильтры, профиль и списки выбранной роли.
 * @property profile Текущий пользователь или null до авторизации.
 * @property query Применённые параметры поиска.
 * @property rooms Последняя выдача с учётом фильтров.
 * @property busy Признак выполняющегося запроса.
 * @property usb Признак подключения через ADB reverse.
 * @property adminRows Строки открытого раздела администратора.
 */
data class AuraState(
    val today: LocalDate = LocalDate.now(),
    /** Передаёт даты и ограничения в поиск по свободным номерам. */
    val rooms: List<AuraRoom> = emptyList(),
    val featured: List<AuraRoom> = emptyList(),
    /** Читает доступные для заказа услуги и тарифы. */
    val extras: List<AuraExtra> = emptyList(),
    val query: AuraSearch = AuraSearch(),
    /** Возвращает владельца текущего сеанса и его роль. */
    val profile: AuraProfile? = null,
    /** Загружает только бронирования текущего гостя. */
    val bookings: List<AuraBooking> = emptyList(),
    /** Получает историю фактического проживания гостя. */
    val stays: List<AuraStay> = emptyList(),
    /** Загружает сводку администратора. */
    val summary: AuraSummary? = null,
    val adminRows: List<Map<String,String>> = emptyList(),
    val roomCategories: List<Map<String,String>> = emptyList(),
    val section: String = "rooms",
    val favorites: Set<String> = emptySet(),
    val busy: Boolean = false,
    val message: String? = null,
    val connected: Boolean = false,
    val usb: Boolean = true,
)

/** Координирует загрузку данных, смену аккаунта и публикацию состояния для Compose. */
class AuraViewModel(application: Application) : AndroidViewModel(application) {
    private val client = AuraClient()
    private val store = SessionStore(application)
    private val preferences = application.getSharedPreferences("aura", Context.MODE_PRIVATE)
    private val mutable = MutableStateFlow(AuraState(
        favorites = preferences.getStringSet("favorites", emptySet()).orEmpty(),
        usb = preferences.getBoolean("usb", !android.os.Build.FINGERPRINT.contains("generic")
            && !android.os.Build.MODEL.contains("sdk", ignoreCase = true)),
    ))
    val state = mutable.asStateFlow()
    private var cachedToken: String? = null

    init {
        client.usb = mutable.value.usb
        reload()
    }

    /** Проверяет доступность сервера, обновляет каталог и восстанавливает сохранённый сеанс. */
    fun reload() = run {
        val date = LocalDate.parse(client.health().today)
        val query = mutable.value.query.let { if (it.from < date) it.copy(from = date, to = date.plusDays(2)) else it }
        val extras = client.extras()
        val featured = client.rooms(AuraSearch(date, date.plusDays(2)))
        mutable.update { it.copy(today = date, query = query, extras = extras, rooms = featured, featured = featured, connected = true) }
        val restored = withContext(Dispatchers.IO) { store.read() }
        if (restored != null) {
            val profile = client.profile(restored)
            cachedToken = restored
            mutable.update { it.copy(profile = profile) }
        }
    }

    /** Меняет маршрут подключения и заново загружает каталог. */
    fun connect(usb: Boolean) {
        if (mutable.value.busy || usb == mutable.value.usb) return
        preferences.edit { putBoolean("usb", usb) }
        client.usb = usb
        mutable.update { it.copy(usb = usb, connected = false) }
        reload()
    }

    /** Проверяет параметры и публикует подходящие свободные номера. */
    fun search(query: AuraSearch) = run {
        mutable.update { it.copy(query = query) }
        require(BookingRules.valid(query, mutable.value.today))
        val found = client.rooms(query).filter { BookingRules.matches(it, query) }
        mutable.update { it.copy(rooms = found, connected = true) }
    }

    /** Переключает локальную отметку избранного по идентификатору номера. */
    fun favorite(room: AuraRoom) {
        val key = room.id.toString()
        val previous = mutable.value.favorites
        val updated = if (key in previous) previous - key else previous + key
        preferences.edit { putStringSet("favorites", updated) }
        mutable.update { it.copy(favorites = updated) }
    }

    /** Проверяет учётные данные и открывает сеанс пользователя. */
    fun login(login: String, password: String, done: () -> Unit) = run {
        val token = client.login(login.trim(), password)
        val profile = client.profile(token)
        withContext(Dispatchers.IO) { store.save(token) }
        cachedToken = token
        mutable.update { it.copy(profile = profile, bookings = emptyList(), stays = emptyList(), summary = null) }
        done()
    }

    /** Проверяет доступность логина до отправки почтового кода. */
    fun identity(name: String, username: String, done: () -> Unit) = run {
        client.identity(name.trim(), username.trim())
        done()
    }

    /** Запрашивает код подтверждения для нового аккаунта. */
    fun register(name: String, username: String, email: String, password: String, done: (String) -> Unit) = run {
        done(client.register(name.trim(), username.trim(), email.trim(), password))
    }

    /** Подтверждает регистрацию одноразовым кодом. */
    fun confirm(id: String, code: String, done: () -> Unit) = run { client.confirm(id, code); done() }

    /** Завершает сеанс на сервере и исключает повторное использование токена. */
    fun logout() = run {
        client.logout(token())
        clearAccount()
    }

    /** Обновляет список заказов и историю проживания одним изменением состояния. */
    fun loadBookings() = run {
        val token = token()
        val bookings = client.bookings(token)
        val stays = client.stays(token)
        mutable.update { it.copy(bookings = bookings, stays = stays) }
    }

    /** Загружает сводку и записи раздела, для номеров также запрашивает категории. */
    private suspend fun refreshAdmin(section: String) {
        val summary = client.summary(token())
        val rows = client.rows(section, token())
        val categories = if (section == "rooms") client.rows("types", token()) else emptyList()
        mutable.update { it.copy(summary = summary, section = section, adminRows = rows, roomCategories = categories) }
    }

    /** Открывает выбранный раздел администратора. */
    fun loadAdmin(section: String = "rooms") = run { refreshAdmin(section) }

    /** Отправляет форму, затем обновляет данные панели и общедоступный каталог. */
    fun saveAdmin(form: Map<String,String>, done: () -> Unit) = run {
        val section = mutable.value.section
        val path = if (section == "bookings") "bookings/${form.getValue("id")}/cancel" else section
        client.submit("admin/$path", form, token())
        done()
        refreshAdmin(section)
        val extras = client.extras()
        val featured = client.rooms(AuraSearch(mutable.value.today, mutable.value.today.plusDays(2)))
        mutable.update { it.copy(extras = extras, featured = featured, rooms = emptyList()) }
    }

    /** Сохраняет новое имя и запрашивает актуальный профиль. */
    fun rename(name: String) = run {
        client.submit("profile", mapOf("name" to name.trim()), token())
        val profile = client.profile(token())
        mutable.update { it.copy(profile = profile) }
    }

    /** Сохраняет ответ сервера и исключает дубликаты заказа по идентификатору. */
    fun book(order: AuraOrder, done: (AuraBookingInfo) -> Unit) = run {
        val result = client.order(order, token())
        mutable.update { it.copy(bookings = listOf(result.booking) + it.bookings.filterNot { b -> b.id == result.booking.id }) }
        done(result)
    }

    /** Загружает детали выбранной брони для просмотра. */
    fun details(id: Long, done: (AuraBookingInfo) -> Unit) = run { done(client.booking(id, token())) }

    /** Отменяет подтверждённую бронь до заселения. */
    fun cancel(id: Long, done: () -> Unit) = run {
        val result = client.cancel(id, token())
        mutable.update { it.copy(bookings = it.bookings.map { b -> if (b.id == id) result else b }) }
        done()
    }

    /** Скрывает уведомление после прочтения. */
    fun clearMessage() { mutable.update { it.copy(message = null) } }

    /** Требует действующий локальный сеанс для защищённого действия. */
    private fun token(): String = cachedToken ?: throw AuraFailure(401, "Войдите в аккаунт.")

    /** Удаляет токен и данные предыдущего пользователя из состояния экрана. */
    private suspend fun clearAccount() {
        cachedToken = null
        withContext(Dispatchers.IO) { store.clear() }
        mutable.update { it.copy(profile = null, bookings = emptyList(), stays = emptyList(), summary = null, adminRows = emptyList(), roomCategories = emptyList(), section = "rooms") }
    }

    /** Ограничивает параллельные действия и различает ошибки HTTP, отмену и потерю сети. */
    private fun run(action: suspend () -> Unit) {
        if (mutable.value.busy) return
        mutable.update { it.copy(busy = true, message = null) }
        viewModelScope.launch {
            try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (e: AuraFailure) {
                if (e.status == 401) clearAccount()
                mutable.update { BookingRules.afterError(it, e.status, e.message.orEmpty()) }
            } catch (e: Exception) {
                mutable.update { BookingRules.afterError(it, null, "Нет связи с Aura Hotel. Проверьте сервер и подключение.") }
            } finally {
                mutable.update { it.copy(busy = false) }
            }
        }
    }

    /** Закрывает сетевой клиент при уничтожении модели. */
    override fun onCleared() {
        client.close()
        super.onCleared()
    }
}
