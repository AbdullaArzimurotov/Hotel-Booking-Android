@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package ru.arzimurotov.hotel.aura

import android.app.DatePickerDialog
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.text.NumberFormat
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID
import ru.arzimurotov.hotel.BuildConfig
import ru.arzimurotov.hotel.R
import ru.arzimurotov.hotel.ui.Glyph
import ru.arzimurotov.hotel.ui.TravelIcon

private val Aubergine = Color(0xFF392A49)
private val Champagne = Color(0xFFF3E8D6)
private val Ink = Color(0xFF24202A)
private val Muted = Color(0xFF62576A)
private val WarmWhite = Color(0xFFFBF8F3)
private val dateFormat = DateTimeFormatter.ofPattern("dd.MM.yyyy")
private fun price(value: Double): String = NumberFormat.getNumberInstance(Locale.forLanguageTag("ru-RU"))
    .apply { maximumFractionDigits = 2 }.format(value) + " ₽"

@Composable
fun AuraApp(model: AuraViewModel) {
    val compact = LocalConfiguration.current.screenWidthDp < 360 || LocalDensity.current.fontScale > 1.15f
    val state by model.state.collectAsStateWithLifecycle()
    var page by rememberSaveable { mutableStateOf("Главная") }
    var selectedRoom by remember { mutableStateOf<AuraRoom?>(null) }
    var selectedExtra by rememberSaveable { mutableStateOf<String?>(null) }
    var requestedPage by rememberSaveable { mutableStateOf("Профиль") }
    var detail by remember { mutableStateOf<AuraBookingInfo?>(null) }
    val sections = listOf("Главная" to Glyph.SEARCH, "Брони" to Glyph.BOOKING,
        "Избранное" to Glyph.HEART, "Профиль" to Glyph.PROFILE)

    fun visit(target: String) {
        model.clearMessage()
        page = target
        if (target == "Брони" && state.profile?.role == "GUEST") model.loadBookings()
        if (target == "Администрирование") model.loadAdmin()
    }

    fun back() {
        when (page) {
            "Оформление", "Поиск номера", "Завтрак", "Трансфер" -> visit("Главная")
            "Бронирование" -> visit("Брони")
            else -> visit("Профиль")
        }
    }

    BackHandler(page !in sections.map { it.first }, ::back)
    val context = LocalContext.current
    var pendingPdf by remember { mutableStateOf<AuraBookingInfo?>(null) }
    val snackbar = remember { SnackbarHostState() }
    var documentNotice by remember { mutableStateOf<String?>(null) }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        val item = pendingPdf
        if (uri != null && item != null) {
            documentNotice = runCatching {
                val stream = context.contentResolver.openOutputStream(uri) ?: error("No document stream")
                stream.use { writeConfirmation(item, it) }
                "Подтверждение сохранено"
            }.getOrElse { "Не удалось сохранить подтверждение" }
        }
        pendingPdf = null
    }
    LaunchedEffect(documentNotice) {
        documentNotice?.let { snackbar.showSnackbar(it); documentNotice = null }
    }

    MaterialTheme(
        colorScheme = lightColorScheme(primary = Aubergine, onPrimary = Color.White, primaryContainer = Champagne,
            onPrimaryContainer = Ink, secondary = Color(0xFF86592D), secondaryContainer = Champagne,
            background = WarmWhite, surface = Color.White, onSurface = Ink, onSurfaceVariant = Muted,
            outlineVariant = Color(0xFFE5DCD4)),
        shapes = Shapes(small = RoundedCornerShape(12.dp), medium = RoundedCornerShape(16.dp),
            large = RoundedCornerShape(24.dp), extraLarge = RoundedCornerShape(30.dp)),
    ) {
        Scaffold(
            modifier = Modifier.fillMaxSize().imePadding(),
            snackbarHost = { SnackbarHost(snackbar) },
            bottomBar = {
                if (page in sections.map { it.first }) {
                    NavigationBar(containerColor = Color.White) {
                        sections.forEach { (name, glyph) ->
                            NavigationBarItem(page == name, { visit(name) }, { TravelIcon(glyph, description = name) },
                                modifier = Modifier.testTag("aura_nav_$name"),
                                alwaysShowLabel = !compact,
                                label = { Text(name, textAlign = TextAlign.Center, maxLines = 2) })
                        }
                    }
                }
            },
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding), horizontalAlignment = Alignment.CenterHorizontally) {
                if (page != "Главная") {
                    Surface(color = Color.White) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            if (page !in sections.map { it.first }) {
                                IconButton(::back) { TravelIcon(Glyph.BACK, description = "Назад") }
                            }
                            Text(page, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                state.message?.let { message ->
                    Surface(color = MaterialTheme.colorScheme.errorContainer) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(message, Modifier.weight(1f).padding(vertical = 8.dp), color = MaterialTheme.colorScheme.onErrorContainer)
                            IconButton(model::clearMessage) { TravelIcon(Glyph.CLOSE, description = "Закрыть сообщение") }
                        }
                    }
                }
                key(page) {
                    Column(Modifier.widthIn(max = 760.dp).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        when (page) {
                            "Главная" -> {
                                Hero()
                                FlowRow(Modifier.fillMaxWidth(), maxItemsInEachRow = if (compact) 2 else 4,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Shortcut("Номера", Glyph.BOOKING, Modifier.weight(1f)) {
                                        visit("Поиск номера")
                                        model.search(state.query.copy(wifi = false))
                                    }
                                    Shortcut("Завтрак", Glyph.STAR, Modifier.weight(1f)) { selectedExtra = "BREAKFAST"; visit("Завтрак") }
                                    Shortcut("Трансфер", Glyph.LOCATION, Modifier.weight(1f)) { selectedExtra = "TRANSFER"; visit("Трансфер") }
                                    Shortcut("Wi-Fi", Glyph.CHECK, Modifier.weight(1f)) {
                                        visit("Поиск номера")
                                        model.search(state.query.copy(wifi = true))
                                    }
                                }
                                if (!state.connected && !state.busy) {
                                    OutlinedButton(model::reload, Modifier.fillMaxWidth()) { Text("Подключиться к серверу") }
                                }
                                Heading("Популярные номера")
                                state.featured.distinctBy { it.typeCode }.take(3).forEach { room ->
                                    RoomCard(room, state.query, room.id.toString() in state.favorites,
                                        { model.favorite(room) }, { selectedRoom = room; visit("Оформление") })
                                }
                                state.extras.filterNot { it.code in setOf("BREAKFAST","TRANSFER") }.forEach { ServiceCard(it) }
                            }
                            "Поиск номера" -> {
                                SearchPanel(state, model::search)
                                if (!state.busy && state.rooms.isEmpty()) Text("Нет доступных номеров. Попробуйте другие даты или фильтры.")
                                state.rooms.forEach { room ->
                                    RoomCard(room, state.query, room.id.toString() in state.favorites,
                                        { model.favorite(room) }, { selectedRoom = room; visit("Оформление") })
                                }
                            }
                            "Завтрак", "Трансфер" -> {
                                val service = state.extras.find { it.code == selectedExtra }
                                if (service != null) ServiceCard(service) else Text("Услуга сейчас недоступна.")
                                Button({ visit("Поиск номера"); model.search(state.query) }, Modifier.fillMaxWidth()) {
                                    Text("Выбрать номер")
                                }
                            }
                            "Оформление" -> {
                                val room = selectedRoom
                                if (room != null) Checkout(room, state, {
                                    requestedPage = "Оформление"
                                    visit("Войти")
                                }) { order ->
                                    model.book(order) {
                                        detail = it
                                        visit("Бронирование")
                                    }
                                } else Text("Вернитесь в каталог и выберите номер.")
                            }
                            "Брони" -> when (state.profile?.role) {
                                "GUEST" -> Orders(state) {
                                    model.details(it) { result -> detail = result; visit("Бронирование") }
                                }
                                null -> {
                                    Text("Войдите, чтобы просмотреть бронирования и проживания.")
                                    Button({ requestedPage = "Брони"; visit("Войти") }) { Text("Войти") }
                                }
                                else -> Text("Личные брони доступны в аккаунте гостя.")
                            }
                            "Бронирование" -> detail?.let { item ->
                                BookingDetail(item, state.busy, {
                                    pendingPdf = item
                                    save.launch("Aura-${item.booking.reference}.pdf")
                                }) {
                                    model.cancel(item.booking.id) { detail = null; visit("Брони") }
                                }
                            }
                            "Избранное" -> {
                                val saved = (state.featured + state.rooms).distinctBy { it.id }
                                    .filter { it.id.toString() in state.favorites }
                                if (saved.isEmpty()) Text("Сохраните понравившиеся номера в каталоге.")
                                saved.forEach { room ->
                                    RoomCard(room, state.query, true, { model.favorite(room) },
                                        { selectedRoom = room; visit("Оформление") })
                                }
                            }
                            "Профиль" -> Profile(state, { requestedPage = "Профиль"; visit("Войти") },
                                model::logout, { visit("Администрирование") }, model::connect, model::rename)
                            "Войти" -> AuthScreen(model, state.busy) { visit(requestedPage) }
                            "Администрирование" -> {
                                if (state.profile?.role == "ADMIN") Management(state, model)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Hero() {
    Box(Modifier.fillMaxWidth().heightIn(min = 210.dp).clip(MaterialTheme.shapes.extraLarge)) {
        Image(painterResource(R.drawable.hotel_exterior), null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(Color.Transparent, Aubergine.copy(alpha = .64f), Aubergine))))
        Column(Modifier.align(Alignment.BottomStart).padding(start = 20.dp, end = 20.dp, top = 84.dp, bottom = 20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Image(painterResource(R.drawable.aura_mark), null, Modifier.size(width = 36.dp, height = 24.dp))
                Text("AURA HOTEL", color = Champagne, style = MaterialTheme.typography.labelLarge)
            }
            Text("Ваш номер в Aura", color = Color.White, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text("Номера и услуги гостиницы", color = Color.White)
        }
    }
}

@Composable
private fun Shortcut(text: String, icon: Glyph, modifier: Modifier, action: () -> Unit) {
    OutlinedCard(onClick = action, modifier = modifier.testTag("shortcut_$text")) {
        Column(Modifier.fillMaxWidth().padding(vertical = 13.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            TravelIcon(icon, Modifier.size(21.dp), color = Aubergine)
            Text(text, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun Heading(text: String) = Text(text, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)

@Composable
private fun RoomCard(room: AuraRoom, query: AuraSearch, favorite: Boolean, toggle: () -> Unit, open: () -> Unit) {
    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
        Box {
            Image(painterResource(if (room.typeCode == "SUITE") R.drawable.hotel_pool else R.drawable.hotel_room),
                null, Modifier.fillMaxWidth().height(142.dp), contentScale = ContentScale.Crop)
            FilledTonalIconButton(toggle, Modifier.align(Alignment.TopEnd).padding(8.dp)) {
                TravelIcon(Glyph.HEART, description = if (favorite) "Убрать из избранного" else "В избранное", filled = favorite)
            }
        }
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Heading("${room.typeName} · № ${room.number}")
            Text("До ${room.capacity} гостей" + if (room.wifi) " · Wi-Fi" else "", color = Muted)
            if (room.description.isNotBlank()) Text(room.description, style = MaterialTheme.typography.bodyMedium)
            HorizontalDivider()
            Text("${price(room.nightlyPrice * query.nights)} за ${query.nights} ноч.", style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold, color = Aubergine)
            Text("${price(room.nightlyPrice)} за ночь", color = Muted)
            Button(open, Modifier.fillMaxWidth().heightIn(min = 50.dp).testTag("choose_room")) { Text("Выбрать номер") }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SearchPanel(state: AuraState, onSearch: (AuraSearch) -> Unit) {
    val current = state.query
    var from by rememberSaveable(current.from) { mutableStateOf(current.from.toString()) }
    var to by rememberSaveable(current.to) { mutableStateOf(current.to.toString()) }
    var guests by rememberSaveable(current.guests) { mutableStateOf(current.guests.toString()) }
    var wifi by rememberSaveable(current.wifi) { mutableStateOf(current.wifi) }
    var filterType by rememberSaveable(current.type) { mutableStateOf(current.type) }
    var maxPrice by rememberSaveable(current.maxPrice) { mutableStateOf(current.maxPrice) }
    val textNumber = KeyboardOptions(keyboardType = KeyboardType.Decimal)
    val start = LocalDate.parse(from)
    val end = LocalDate.parse(to)
    val guestCount = guests.toIntOrNull()
    val types = (state.rooms + state.featured).distinctBy { it.typeCode }
    Heading("Параметры поездки")
    FlowRow(maxItemsInEachRow = if (LocalDensity.current.fontScale > 1.25f) 1 else 2,
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        DateField("Заезд", start, state.today, Modifier.weight(1f)) {
            from = it.toString()
            if (!end.isAfter(it)) to = it.plusDays(1).toString()
        }
        DateField("Выезд", end, start.plusDays(1), Modifier.weight(1f)) { to = it.toString() }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(guests, { guests = it.filter(Char::isDigit).take(4) }, Modifier.weight(1f),
            label = { Text("Гости") }, singleLine = true, keyboardOptions = textNumber)
        OutlinedTextField(maxPrice, { maxPrice = it.filter { c -> c.isDigit() || c in ",." }.take(14) },
            Modifier.weight(1f), label = { Text("Цена до ₽") }, singleLine = true, keyboardOptions = textNumber)
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(wifi, { wifi = !wifi }, { Text("Wi-Fi") })
        FilterChip(filterType.isBlank(), { filterType = "" }, { Text("Все типы") })
        types.forEach { type ->
            FilterChip(filterType == type.typeCode, { filterType = type.typeCode }, { Text(type.typeName) })
        }
    }
    val valid = guestCount != null && guestCount > 0 && end.isAfter(start) && !start.isBefore(state.today) &&
        (maxPrice.isBlank() || maxPrice.replace(',', '.').toBigDecimalOrNull() != null)
    Button({
        onSearch(AuraSearch(start, end, checkNotNull(guestCount), wifi, filterType, maxPrice.replace(',', '.')))
    }, Modifier.fillMaxWidth().heightIn(min = 50.dp).testTag("aura_search"), enabled = valid && !state.busy) {
        Text("Найти свободные номера")
    }
}

@Composable
private fun DateField(label: String, date: LocalDate, minimum: LocalDate, modifier: Modifier, selected: (LocalDate) -> Unit) {
    val context = LocalContext.current
    OutlinedButton({
        DatePickerDialog(context, { _, year, month, day -> selected(LocalDate.of(year, month + 1, day)) },
            date.year, date.monthValue - 1, date.dayOfMonth).apply {
            datePicker.minDate = minimum.atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        }.show()
    }, modifier.heightIn(min = 58.dp), shape = MaterialTheme.shapes.medium, contentPadding = PaddingValues(8.dp)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = Muted)
            Text(date.format(dateFormat), fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun ServiceCard(extra: AuraExtra) {
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Heading(extra.title)
            if (extra.days.isNotBlank()) Text(extra.days, fontWeight = FontWeight.SemiBold)
            if (extra.startsAt != null && extra.endsAt != null) Text("${extra.startsAt.take(5)}–${extra.endsAt.take(5)}")
            if (extra.location.isNotBlank()) Text(extra.location)
            Text(extra.description, color = Muted)
            Text(if (!extra.enabled) "Услуга отключена" else if (extra.included) "Включено в тариф" else
                price(extra.price) + if (extra.code == "BREAKFAST") " за ночь за номер" else " за бронирование",
                fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun Checkout(room: AuraRoom, state: AuraState, login: () -> Unit, submit: (AuraOrder) -> Unit) {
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
    val total = room.nightlyPrice * nights +
        (if (breakfastSelected && breakfastService?.included == false) breakfastService.price * nights else 0.0) +
        (if (transferSelected && transferService?.included == false) transferService.price else 0.0) +
        chosen.filterNot { it.included }.sumOf { it.price }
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
            runCatching { LocalDateTime.parse(pickup) }.isSuccess
        Button({
            val trip = if (transferSelected) AuraTransfer(airport.trim(), flight.trim(), pickup) else null
            val order = AuraOrder(room.number, state.query.from.toString(), state.query.to.toString(),
                state.query.guests, "", breakfastSelected, trip, if (demo) "ONLINE_DEMO" else "PAY_AT_HOTEL",
                kotlin.math.round(total * 100) / 100, chosen.map { it.code })
            val signature = order.toString()
            if (signature != lastRequestSignature) {
                lastRequestSignature = signature
                lastRequestKey = UUID.randomUUID().toString()
            }
            submit(order.copy(requestKey = lastRequestKey))
        }, Modifier.fillMaxWidth().testTag("aura_book"), enabled = valid && !state.busy) { Text("Подтвердить бронирование") }
    }
}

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

@Composable
private fun Profile(state: AuraState, login: () -> Unit, logout: () -> Unit, admin: () -> Unit, connect: (Boolean) -> Unit, rename: (String) -> Unit) {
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
        if (profile.role == "ADMIN") Button(admin, Modifier.fillMaxWidth()) { Text("Панель администратора") }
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

@Composable
private fun AuthScreen(model: AuraViewModel, busy: Boolean, authenticated: () -> Unit) {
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
            Button({ model.login(login, password, authenticated) }, Modifier.fillMaxWidth(),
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

@Composable
private fun Field(value: String, changed: (String) -> Unit, label: String, keyboard: KeyboardType = KeyboardType.Text) {
    OutlinedTextField(value, changed, Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard))
}

@Composable
private fun Password(value: String, changed: (String) -> Unit, label: String) {
    OutlinedTextField(value, changed, Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true,
        visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
}

private fun status(value: String) = when (value) {
    "CONFIRMED" -> "Подтверждено"
    "CANCELLED" -> "Отменено"
    "CHECKED_IN" -> "Гость заселён"
    "COMPLETED" -> "Завершено"
    else -> value
}

@Composable
private fun Orders(state: AuraState, open: (Long) -> Unit) {
    var history by rememberSaveable { mutableStateOf(false) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(!history, { history = false }, { Text("Активные") })
        FilterChip(history, { history = true }, { Text("История") })
    }
    val bookings = state.bookings.filter { (it.status in setOf("CANCELLED", "COMPLETED")) == history }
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

@Composable
private fun BookingDetail(detail: AuraBookingInfo, busy: Boolean, pdf: () -> Unit, cancel: () -> Unit) {
    val booking = detail.booking
    var confirm by remember { mutableStateOf(false) }
    Heading(booking.reference)
    Text("${booking.roomType} · № ${booking.roomNumber}")
    Text("${booking.checkIn} — ${booking.checkOut} · ${status(booking.status)}")
    detail.services.forEach { Text("${it.title} · ${price(it.amount)}") }
    Text(if (detail.paymentMethod == "ONLINE_DEMO") "Оплата проведена в демонстрационном режиме" else "Оплата в гостинице")
    Heading(price(booking.plannedAmount))
    Button(pdf, Modifier.fillMaxWidth()) { Text("Сохранить подтверждение PDF") }
    if (booking.status == "CONFIRMED") {
        OutlinedButton({ confirm = true }, Modifier.fillMaxWidth(), enabled = !busy) { Text("Отменить бронирование") }
    }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text("Отменить бронирование?") },
        confirmButton = { TextButton({ confirm = false; cancel() }) { Text("Отменить бронь") } },
        dismissButton = { TextButton({ confirm = false }) { Text("Оставить бронь") } },
    )
}

private fun writeConfirmation(info: AuraBookingInfo, output: java.io.OutputStream) {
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
