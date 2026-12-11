package ru.arzimurotov.hotel.aura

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

@Serializable data class AuraProfile(val id: Long, val fullName: String, val email: String, val role: String)
@Serializable data class AuraHealth(val status: String, val today: String)
@Serializable data class AuraRoom(
    val id: Long, val number: String, val typeCode: String, val typeName: String, val capacity: Int,
    val nightlyPrice: Double, val description: String, val wifi: Boolean,
)
@Serializable data class AuraExtra(
    val code: String, val title: String, val description: String, val days: String, val startsAt: String?,
    val endsAt: String?, val location: String, val price: Double, val included: Boolean, val enabled: Boolean,
)
@Serializable data class AuraBooking(
    val id: Long, val reference: String, val roomNumber: String, val roomType: String,
    val checkIn: String, val checkOut: String, val guestCount: Int, val status: String,
    val currency: String, val nightlyPrice: Double, val plannedAmount: Double,
)
@Serializable data class AuraBookedExtra(val code: String, val title: String, val quantity: Int, val amount: Double)
@Serializable data class AuraBookingInfo(val booking: AuraBooking, val paymentMethod: String, val services: List<AuraBookedExtra>)
@Serializable data class AuraStay(val id: Long, val reference: String, val roomNumber: String, val checkInDate: String, val checkOutDate: String?)
@Serializable data class AuraSummary(val bookings: Int, val rooms: Int, val services: List<AuraExtra>)
@Serializable data class AuraTransfer(val airport: String, val flight: String, val pickupAt: String)
@Serializable data class AuraOrder(
    val roomNumber: String, val checkIn: String, val checkOut: String, val guestCount: Int,
    val requestKey: String, val breakfast: Boolean, val transfer: AuraTransfer?, val paymentMethod: String,
    val expectedTotal: Double,
    val extraCodes: List<String> = emptyList(),
)

@Serializable private data class Credentials(val login: String, val password: String)
@Serializable private data class Identity(val fullName: String, val username: String)
@Serializable private data class Registration(val fullName: String, val username: String, val email: String, val password: String)
@Serializable private data class Confirmation(val challengeId: String, val code: String)
@Serializable private data class Token(val token: String)
@Serializable private data class Pending(val challengeId: String)
@Serializable private data class ApiError(val message: String)
private class AuraFailure(val status: Int, message: String) : RuntimeException(message)

data class AuraSearch(
    val from: LocalDate = LocalDate.now(),
    val to: LocalDate = from.plusDays(2),
    val guests: Int = 2,
    val wifi: Boolean = false,
    val type: String = "",
    val maxPrice: String = "",
) {
    val nights: Long get() = java.time.temporal.ChronoUnit.DAYS.between(from, to)
}

private class AuraClient {
    private val http = HttpClient(OkHttp) {
        install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true; explicitNulls = false }) }
        install(HttpTimeout) { requestTimeoutMillis = 12_000; connectTimeoutMillis = 4_000 }
    }

    var usb = true
    private fun url(path: String): String {
        val base = if (BuildConfig.AURA_LOCAL && usb) "http://127.0.0.1:8081/" else BuildConfig.AURA_API_BASE
        return base + "api/mobile/v1/" + path
    }

    private suspend fun checked(response: HttpResponse): HttpResponse {
        if (response.status.value !in 200..299) {
            val message = runCatching { response.body<ApiError>().message }.getOrNull()
            throw AuraFailure(response.status.value, message ?: "Сервер временно недоступен.")
        }
        return response
    }

    private suspend inline fun <reified T> get(path: String, token: String? = null,
                                               crossinline params: HttpRequestBuilder.() -> Unit = {}): T =
        checked(http.get(url(path)) {
            if (token != null) bearerAuth(token)
            params()
        }).body()

    private suspend inline fun <reified T> post(path: String, value: T, token: String? = null): HttpResponse =
        checked(http.post(url(path)) {
            if (token != null) bearerAuth(token)
            contentType(ContentType.Application.Json)
            setBody(value)
        })

    suspend fun health(): AuraHealth = get("health")
    suspend fun extras(): List<AuraExtra> = get("services")
    suspend fun rooms(search: AuraSearch): List<AuraRoom> = get("rooms") {
        parameter("checkIn", search.from)
        parameter("checkOut", search.to)
        parameter("guestCount", search.guests)
        parameter("wifi", search.wifi)
        if (search.type.isNotBlank()) parameter("type", search.type)
        if (search.maxPrice.isNotBlank()) parameter("maxPrice", search.maxPrice)
    }
    suspend fun login(login: String, password: String): String =
        post("auth/login", Credentials(login, password)).body<Token>().token
    suspend fun identity(fullName: String, username: String) {
        post("auth/identity", Identity(fullName, username))
    }
    suspend fun register(fullName: String, username: String, email: String, password: String): String =
        post("auth/registration", Registration(fullName, username, email, password)).body<Pending>().challengeId
    suspend fun confirm(id: String, code: String) { post("auth/confirmation", Confirmation(id, code)) }
    suspend fun profile(token: String): AuraProfile = get("profile", token)
    suspend fun bookings(token: String): List<AuraBooking> = get("bookings", token)
    suspend fun stays(token: String): List<AuraStay> = get("stays", token)
    suspend fun summary(token: String): AuraSummary = get("admin/summary", token)
    suspend fun rows(section: String, token: String) =
        get<List<JsonObject>>("admin/$section", token).map { row ->
            row.mapValues { it.value.jsonPrimitive.content }
        }
    suspend fun submit(path: String, form: Map<String,String>, token: String) {
        post(path, form, token)
    }
    suspend fun booking(id: Long, token: String): AuraBookingInfo = get("bookings/$id", token)
    suspend fun order(order: AuraOrder, token: String): AuraBookingInfo = post("bookings", order, token).body()
    suspend fun cancel(id: Long, token: String): AuraBooking = post("bookings/$id/cancel", emptyMap<String, String>(), token).body()
    suspend fun logout(token: String) { post("auth/logout", emptyMap<String, String>(), token) }
    fun close() { http.close() }
}

data class AuraState(
    val today: LocalDate = LocalDate.now(),
    val rooms: List<AuraRoom> = emptyList(),
    val featured: List<AuraRoom> = emptyList(),
    val extras: List<AuraExtra> = emptyList(),
    val query: AuraSearch = AuraSearch(),
    val profile: AuraProfile? = null,
    val bookings: List<AuraBooking> = emptyList(),
    val stays: List<AuraStay> = emptyList(),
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

    fun connect(usb: Boolean) {
        if (mutable.value.busy || usb == mutable.value.usb) return
        preferences.edit().putBoolean("usb", usb).apply()
        client.usb = usb
        mutable.update { it.copy(usb = usb, connected = false) }
        reload()
    }

    fun search(query: AuraSearch) = run {
        mutable.update { it.copy(query = query) }
        val found = client.rooms(query)
        mutable.update { it.copy(rooms = found, connected = true) }
    }

    fun favorite(room: AuraRoom) {
        val key = room.id.toString()
        val previous = mutable.value.favorites
        val updated = if (key in previous) previous - key else previous + key
        preferences.edit().putStringSet("favorites", updated).apply()
        mutable.update { it.copy(favorites = updated) }
    }

    fun login(login: String, password: String, done: () -> Unit) = run {
        val token = client.login(login.trim(), password)
        val profile = client.profile(token)
        withContext(Dispatchers.IO) { store.save(token) }
        cachedToken = token
        mutable.update { it.copy(profile = profile, bookings = emptyList(), stays = emptyList(), summary = null) }
        done()
    }

    fun identity(name: String, username: String, done: () -> Unit) = run {
        client.identity(name.trim(), username.trim())
        done()
    }

    fun register(name: String, username: String, email: String, password: String, done: (String) -> Unit) = run {
        done(client.register(name.trim(), username.trim(), email.trim(), password))
    }

    fun confirm(id: String, code: String, done: () -> Unit) = run { client.confirm(id, code); done() }

    fun logout() = run {
        client.logout(token())
        clearAccount()
    }

    fun loadBookings() = run {
        val token = token()
        val bookings = client.bookings(token)
        val stays = client.stays(token)
        mutable.update { it.copy(bookings = bookings, stays = stays) }
    }

    private suspend fun refreshAdmin(section: String) {
        val summary = client.summary(token())
        val rows = client.rows(section, token())
        val categories = if (section == "rooms") client.rows("types", token()) else emptyList()
        mutable.update { it.copy(summary = summary, section = section, adminRows = rows, roomCategories = categories) }
    }

    fun loadAdmin(section: String = "rooms") = run { refreshAdmin(section) }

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

    fun rename(name: String) = run {
        client.submit("profile", mapOf("name" to name.trim()), token())
        val profile = client.profile(token())
        mutable.update { it.copy(profile = profile) }
    }

    fun book(order: AuraOrder, done: (AuraBookingInfo) -> Unit) = run {
        val result = client.order(order, token())
        mutable.update { it.copy(bookings = listOf(result.booking) + it.bookings.filterNot { b -> b.id == result.booking.id }) }
        done(result)
    }

    fun details(id: Long, done: (AuraBookingInfo) -> Unit) = run { done(client.booking(id, token())) }

    fun cancel(id: Long, done: () -> Unit) = run {
        val result = client.cancel(id, token())
        mutable.update { it.copy(bookings = it.bookings.map { b -> if (b.id == id) result else b }) }
        done()
    }

    fun clearMessage() { mutable.update { it.copy(message = null) } }

    private fun token(): String = cachedToken ?: throw AuraFailure(401, "Войдите в аккаунт.")

    private suspend fun clearAccount() {
        cachedToken = null
        withContext(Dispatchers.IO) { store.clear() }
        mutable.update { it.copy(profile = null, bookings = emptyList(), stays = emptyList(), summary = null, adminRows = emptyList(), roomCategories = emptyList(), section = "rooms") }
    }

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
                mutable.update { it.copy(message = e.message) }
            } catch (e: Exception) {
                mutable.update { it.copy(connected = false, message = "Нет связи с Aura Hotel. Проверьте сервер и подключение.") }
            } finally {
                mutable.update { it.copy(busy = false) }
            }
        }
    }

    override fun onCleared() {
        client.close()
        super.onCleared()
    }
}
