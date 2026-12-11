@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package ru.arzimurotov.hotel.aura

import android.app.DatePickerDialog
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
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import ru.arzimurotov.hotel.R
import ru.arzimurotov.hotel.ui.Glyph
import ru.arzimurotov.hotel.ui.TravelIcon

internal val Aubergine = Color(0xFF392A49)
private val Champagne = Color(0xFFF3E8D6)
private val Ink = Color(0xFF24202A)
internal val Muted = Color(0xFF62576A)
private val WarmWhite = Color(0xFFFBF8F3)
internal val dateFormat = DateTimeFormatter.ofPattern("dd.MM.yyyy")
/** Форматирует рубли с точностью до копеек. */
internal fun price(value: Double): String = NumberFormat.getNumberInstance(Locale.forLanguageTag("ru-RU"))
    .apply { maximumFractionDigits = 2 }.format(value) + " ₽"

/** Корневой экран. Связывает навигацию, состояние модели и системное сохранение PDF. */
@Composable
fun AuraApp(model: AuraViewModel) {
    val width = LocalWindowInfo.current.containerSize.width
    val compact = with(LocalDensity.current) { width.toDp() < 360.dp || fontScale > 1.15f }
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
                if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth().testTag("aura_loading"))
                state.message?.let { message ->
                    Surface(color = MaterialTheme.colorScheme.errorContainer) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(message, Modifier.weight(1f).padding(vertical = 8.dp).testTag("aura_error"), color = MaterialTheme.colorScheme.onErrorContainer)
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
                                if (BookingRules.admin(state.profile)) Management(state, model)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Адаптивная обложка главного экрана. */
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

/** Кнопка быстрого перехода к поиску или услуге. */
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

/** Заголовок раздела с единым стилем. */
@Composable
internal fun Heading(text: String) = Text(text, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)

/** Показывает условия проживания и стоимость за весь период. */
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
/** Проверяет даты, цену и число гостей перед запросом свободных номеров. */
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
    val candidate = AuraSearch(start, end, guestCount ?: 0, wifi, filterType, maxPrice.replace(',', '.'))
    val valid = BookingRules.valid(candidate, state.today)
    if (!valid) Text("Проверьте даты, число гостей и цену (до двух знаков после запятой).", color = MaterialTheme.colorScheme.error)
    Button({
        onSearch(candidate)
    }, Modifier.fillMaxWidth().heightIn(min = 50.dp).testTag("aura_search"), enabled = valid && !state.busy) {
        Text("Найти свободные номера")
    }
}

/** Открывает календарь с ограничением самой ранней допустимой даты. */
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

/** Показывает расписание, место и условия оплаты услуги. */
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
