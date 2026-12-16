@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package ru.lessonflow.schedule

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import ru.lessonflow.schedule.data.*
import ru.lessonflow.schedule.vision.VisionParser

private enum class Page(val label: String) { HOME("Главная"), SCHEDULE("Расписание"), STYLE("Оформление"), SETTINGS("Настройки") }
private data class Palette(val name: String, val bg: Color, val surface: Color, val text: Color, val muted: Color, val accent: Color, val radius: Int = 18)
private val palettes = listOf(
    Palette("MONO", Color(0xFF090909), Color(0xFF191919), Color(0xFFF4F4F4), Color(0xFFAAAAAA), Color(0xFFE0E0E0)),
    Palette("AMOLED", Color.Black, Color(0xFF101010), Color.White, Color(0xFF9A9A9A), Color.White),
    Palette("MIDNIGHT", Color(0xFF101019), Color(0xFF20202B), Color(0xFFF1F0FF), Color(0xFFAAA8C4), Color(0xFFBDB7FF)),
    Palette("PAPER", Color(0xFFE9E9E9), Color(0xFFFFFFFF), Color(0xFF171717), Color(0xFF666666), Color(0xFF333333)),
    Palette("PIXEL", Color(0xFF111111), Color(0xFF242424), Color(0xFFF5F5F5), Color(0xFFB0B0B0), Color(0xFFD8D8D8)),
    Palette("CUSTOM", Color(0xFF101010), Color(0xFF202020), Color.White, Color(0xFFAAAAAA), Color(0xFFBDBDBD))
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { TimetableApp() }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimetableApp() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val db = remember { AppDb.get(context) }
    val settings = remember { Settings(context) }
    val scope = rememberCoroutineScope()
    val lessons by db.lessons().observe().collectAsStateWithLifecycle(emptyList())
    var config by remember { mutableStateOf(Settings.Values("", "https://openrouter.ai/api/v1/chat/completions", "openai/gpt-4o-mini", true)) }
    var page by remember { mutableStateOf(Page.HOME) }
    var selectedDay by remember { mutableIntStateOf(java.time.LocalDate.now().dayOfWeek.value.coerceIn(1, 5)) }
    var editing by remember { mutableStateOf<Lesson?>(null) }
    var editorOpen by remember { mutableStateOf(false) }
    var settingsOpen by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val paletteBase = palettes.firstOrNull { it.name == config.theme } ?: palettes.first()
    val savedAccent = runCatching { Color(android.graphics.Color.parseColor(config.accent)) }.getOrDefault(paletteBase.accent)
    val palette = paletteBase.copy(radius = config.radius, accent = savedAccent)
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) scope.launch {
            busy = true
            try {
                val parsed = VisionParser(context, settings).parse(uri)
                db.lessons().replaceAll(parsed)
                message = "Распознано уроков: ${parsed.size}. Проверь предметы и кабинеты перед использованием."
            } catch (e: Exception) { message = e.message ?: "Не удалось распознать фотографию." }
            finally { busy = false }
        }
    }
    LaunchedEffect(Unit) { config = settings.get() }
    LaunchedEffect(lessons, config.notice) {
        val status = ScheduleEngine.calculate(lessons)
        if (config.notice) NotificationHelper.show(context, status.title, status.detail) else NotificationHelper.cancel(context)
        val manager = android.appwidget.AppWidgetManager.getInstance(context)
        manager.getAppWidgetIds(android.content.ComponentName(context, ScheduleWidgetProvider::class.java)).forEach {
            ScheduleWidgetProvider.update(context, manager, it, status, config.theme, config.widgetAlpha)
        }
        AlarmScheduler.schedule(context)
    }
    MaterialTheme(colorScheme = if (palette.name == "PAPER") lightColorScheme(
        primary = palette.accent, background = palette.bg, surface = palette.surface, onSurface = palette.text,
        onBackground = palette.text, onPrimary = Color.White
    ) else darkColorScheme(
        primary = palette.accent, background = palette.bg, surface = palette.surface,
        onSurface = palette.text, onBackground = palette.text, onPrimary = Color.Black
    )) {
        Scaffold(
            containerColor = palette.bg,
            topBar = {
                TopAppBar(
                    title = { Column { Text("МОЁ РАСПИСАНИЕ", fontSize = 12.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Bold); Text(when(page) { Page.HOME -> "6-В • Сегодня"; Page.SCHEDULE -> "Расписание"; Page.STYLE -> "Оформление"; Page.SETTINGS -> "Настройки" }, fontWeight = FontWeight.SemiBold) } },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = palette.bg, titleContentColor = palette.text)
                )
            },
            bottomBar = {
                NavigationBar(containerColor = palette.surface, contentColor = palette.text) {
                    listOf(Page.HOME, Page.SCHEDULE, Page.STYLE, Page.SETTINGS).forEach { p ->
                        NavigationBarItem(selected = page == p, onClick = { page = p },
                            icon = { Icon(when(p) { Page.HOME -> Icons.Default.Home; Page.SCHEDULE -> Icons.Default.CalendarMonth; Page.STYLE -> Icons.Default.Palette; Page.SETTINGS -> Icons.Default.Settings }, p.label) },
                            label = { Text(p.label, fontSize = 10.sp) }, colors = NavigationBarItemDefaults.colors(selectedIconColor = palette.accent, selectedTextColor = palette.text, indicatorColor = palette.accent.copy(alpha = .14f), unselectedIconColor = palette.muted, unselectedTextColor = palette.muted))
                    }
                }
            },
            floatingActionButton = {
                if (page == Page.HOME || page == Page.SCHEDULE) ExtendedFloatingActionButton(
                    onClick = { photoPicker.launch("image/*") }, icon = { Icon(Icons.Default.PhotoCamera, null) },
                    text = { Text("Обновить по фото") }, containerColor = palette.accent, contentColor = if (palette.name == "PAPER") Color.White else Color.Black
                )
            }
        ) { padding ->
            AnimatedContent(targetState = page, transitionSpec = { androidx.compose.animation.fadeIn(tween(if (config.animations) 180 else 0)) togetherWith androidx.compose.animation.fadeOut(tween(if (config.animations) 120 else 0)) }, label = "page") { current ->
                when (current) {
                    Page.HOME -> HomePage(Modifier.padding(padding), lessons, palette, config.font, onEdit = { editing = it; editorOpen = true }, onAdd = { editing = null; editorOpen = true })
                    Page.SCHEDULE -> SchedulePage(Modifier.padding(padding), lessons, selectedDay, { selectedDay = it }, palette, onEdit = { editing = it; editorOpen = true }, onAdd = { editing = null; editorOpen = true })
                    Page.STYLE -> StylePage(Modifier.padding(padding), config, palette) { theme, font, accent, radius, anim, alpha ->
                        scope.launch { settings.saveAppearance(theme, font, accent, radius, anim, alpha); config = settings.get() }
                    }
                    Page.SETTINGS -> SettingsPage(Modifier.padding(padding), config, palette, onOpen = { settingsOpen = true }, onExact = { AlarmScheduler.requestExact(context) }, onAppSettings = {
                        runCatching { context.startActivity(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))) }
                    })
                }
            }
        }
    }
    if (editorOpen) LessonEditor(editing, selectedDay, palette, onClose = { editorOpen = false }, onSave = { item ->
        scope.launch { if (item.id == 0L) db.lessons().add(item) else db.lessons().update(item); editorOpen = false }
    }, onDelete = { item -> scope.launch { db.lessons().delete(item); editorOpen = false } })
    if (settingsOpen) ApiSettingsDialog(config, palette, onClose = { settingsOpen = false }, onSave = { key, url, model, notice ->
        scope.launch { settings.save(key, url, model, notice); config = settings.get(); settingsOpen = false }
    })
    message?.let { AlertDialog(onDismissRequest = { message = null }, title = { Text("Результат распознавания") }, text = { Text(it) }, confirmButton = { TextButton(onClick = { message = null }) { Text("Понятно") } }) }
    if (busy) AlertDialog(onDismissRequest = {}, title = { Text("Распознавание фотографии") }, text = { Row(verticalAlignment = Alignment.CenterVertically) { CircularProgressIndicator(Modifier.size(24.dp)); Spacer(Modifier.width(14.dp)); Text("Читаем предметы, дни и кабинеты…") } }, confirmButton = {})
}

@Composable
private fun HomePage(modifier: Modifier, lessons: List<Lesson>, p: Palette, font: String, onEdit: (Lesson) -> Unit, onAdd: () -> Unit) {
    val status = ScheduleEngine.calculate(lessons)
    val today = java.time.LocalDate.now().dayOfWeek.value.coerceIn(1, 5)
    val todayLessons = lessons.filter { it.day == today }.sortedBy { it.number }
    val current = status.current
    Column(modifier.fillMaxSize().padding(horizontal = 18.dp)) {
        Spacer(Modifier.height(8.dp))
        Text(if (current != null) "СЕЙЧАС ИДЁТ" else "ТЕКУЩИЙ СТАТУС", color = p.muted, fontSize = 11.sp, letterSpacing = 1.8.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(10.dp))
        Surface(shape = RoundedCornerShape(p.radius.dp), color = p.surface, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(20.dp)) {
                Text(if (font == "SMALL_CAPS") status.title.uppercase() else status.title, fontSize = 23.sp, fontWeight = FontWeight.SemiBold, color = p.text, fontFamily = if (font == "PIXEL") FontFamily.Monospace else FontFamily.Default)
                Spacer(Modifier.height(9.dp))
                Text(status.detail, color = p.muted, fontSize = 13.sp, lineHeight = 19.sp)
                if (current != null) {
                    Spacer(Modifier.height(16.dp))
                    val start = runCatching { java.time.LocalTime.parse(current.start) }.getOrNull()
                    val end = runCatching { java.time.LocalTime.parse(current.end) }.getOrNull()
                    val now = java.time.LocalTime.now()
                    val fraction = if (start != null && end != null && end.isAfter(start)) ((java.time.Duration.between(start, now).toMinutes().toFloat() / java.time.Duration.between(start, end).toMinutes()).coerceIn(0f, 1f)) else 0f
                    LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth().height(5.dp).clip(CircleShape), color = p.accent, trackColor = p.muted.copy(alpha = .22f))
                    Spacer(Modifier.height(6.dp)); Text("${(fraction * 100).toInt()}% урока прошло", color = p.muted, fontSize = 11.sp)
                }
            }
        }
        Spacer(Modifier.height(24.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Сегодня", fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = p.text)
            Spacer(Modifier.weight(1f)); TextButton(onClick = onAdd) { Icon(Icons.Default.Add, null); Text("Добавить") }
        }
        Text("${todayLessons.size} ${lessonWord(todayLessons.size)} • 6-В", color = p.muted, fontSize = 12.sp)
        Spacer(Modifier.height(8.dp))
        if (todayLessons.isEmpty()) EmptyState(p, "Здесь пока пусто", "Добавь уроки вручную или распознай фотографию.")
        else LazyColumn(verticalArrangement = Arrangement.spacedBy(9.dp), contentPadding = PaddingValues(bottom = 110.dp)) {
            items(todayLessons, key = { it.id }) { LessonRow(it, p, onEdit) }
        }
    }
}

@Composable
private fun SchedulePage(modifier: Modifier, lessons: List<Lesson>, selectedDay: Int, onDay: (Int) -> Unit, p: Palette, onEdit: (Lesson) -> Unit, onAdd: () -> Unit) {
    val days = listOf("Пн", "Вт", "Ср", "Чт", "Пт")
    Column(modifier.fillMaxSize().padding(horizontal = 18.dp)) {
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            days.forEachIndexed { index, name ->
                val selected = selectedDay == index + 1
                Surface(onClick = { onDay(index + 1) }, color = if (selected) p.accent else p.surface, shape = RoundedCornerShape(14.dp)) {
                    Text(name, Modifier.padding(horizontal = 19.dp, vertical = 11.dp), color = if (selected && p.name != "PAPER") Color.Black else p.text, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        Spacer(Modifier.height(20.dp))
        Row(verticalAlignment = Alignment.CenterVertically) { Text("Уроки", fontSize = 21.sp, fontWeight = FontWeight.SemiBold, color = p.text); Spacer(Modifier.weight(1f)); TextButton(onClick = onAdd) { Icon(Icons.Default.Add, null); Text("Добавить") } }
        val list = lessons.filter { it.day == selectedDay }.sortedBy { it.number }
        if (list.isEmpty()) EmptyState(p, "Нет уроков", "Добавь первый урок для ${days[selectedDay - 1]}.")
        else LazyColumn(verticalArrangement = Arrangement.spacedBy(9.dp), contentPadding = PaddingValues(bottom = 110.dp)) { items(list, key = { it.id }) { LessonRow(it, p, onEdit) } }
    }
}

@Composable
private fun LessonRow(lesson: Lesson, p: Palette, onEdit: (Lesson) -> Unit) {
    Surface(onClick = { onEdit(lesson) }, color = p.surface, shape = RoundedCornerShape(p.radius.dp), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 15.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(36.dp).clip(CircleShape).background(p.muted.copy(alpha = .15f)), contentAlignment = Alignment.Center) { Text(lesson.number.toString(), color = p.text, fontWeight = FontWeight.SemiBold) }
            Column(Modifier.weight(1f).padding(start = 13.dp)) {
                Text(lesson.subject, color = p.text, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(3.dp)); Text("${lesson.start}–${lesson.end}  ·  ${lesson.room.takeIf { it.isNotBlank() }?.let { "каб. $it" } ?: "кабинет не указан"}", color = p.muted, fontSize = 12.sp)
            }
            Icon(Icons.Default.Edit, null, tint = p.muted, modifier = Modifier.size(17.dp))
        }
    }
}

@Composable
private fun StylePage(modifier: Modifier, config: Settings.Values, p: Palette, save: (String, String, String, Int, Boolean, Int) -> Unit) {
    var theme by remember(config.theme) { mutableStateOf(config.theme) }
    var font by remember(config.font) { mutableStateOf(config.font) }
    var accent by remember(config.accent) { mutableStateOf(config.accent) }
    var radius by remember(config.radius) { mutableFloatStateOf(config.radius.toFloat()) }
    var animations by remember(config.animations) { mutableStateOf(config.animations) }
    var alpha by remember(config.widgetAlpha) { mutableFloatStateOf(config.widgetAlpha.toFloat()) }
    val swatches = listOf("#DADADA", "#A7A7A7", "#777777", "#E7E7E7", "#BDB7FF", "#9AB8D8", "#D6A9C0", "#A6C8AE")
    Column(modifier.fillMaxSize().padding(horizontal = 18.dp)) {
        Spacer(Modifier.height(8.dp)); Text("Тема оформления", fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = p.text)
        Text("Выбери основу или собери собственный вариант.", color = p.muted, fontSize = 12.sp)
        Spacer(Modifier.height(13.dp))
        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            palettes.forEach { option ->
                Surface(onClick = { theme = option.name; save(theme, font, accent, radius.toInt(), animations, alpha.toInt()) }, color = option.surface, shape = RoundedCornerShape(16.dp), border = if (theme == option.name) androidx.compose.foundation.BorderStroke(1.dp, option.accent) else null, modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(13.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(35.dp).clip(RoundedCornerShape(10.dp)).background(option.bg), contentAlignment = Alignment.Center) { Box(Modifier.size(15.dp).clip(CircleShape).background(option.accent)) }
                        Text(option.name, Modifier.weight(1f).padding(start = 12.dp), color = option.text, fontWeight = FontWeight.Medium)
                        if (theme == option.name) Icon(Icons.Default.Check, null, tint = option.accent)
                    }
                }
            }
        }
        Spacer(Modifier.height(22.dp)); Text("Акцентный цвет", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = p.text)
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            swatches.forEach { color ->
                val c = runCatching { Color(android.graphics.Color.parseColor(color)) }.getOrDefault(Color.Gray)
                Box(Modifier.size(31.dp).clip(CircleShape).background(c).clickable { accent = color; save(theme, font, accent, radius.toInt(), animations, alpha.toInt()) }, contentAlignment = Alignment.Center) { if (accent == color) Icon(Icons.Default.Check, null, tint = Color.Black, modifier = Modifier.size(16.dp)) }
            }
        }
        Spacer(Modifier.height(22.dp)); Text("Шрифт", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = p.text)
        listOf("SYSTEM" to "Системный", "SMALL_CAPS" to "Small Caps", "PIXEL" to "Пиксельный / моноширинный", "SERIF" to "С засечками").forEach { (id, label) ->
            Row(Modifier.fillMaxWidth().clickable { font = id; save(theme, font, accent, radius.toInt(), animations, alpha.toInt()) }.padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(label, Modifier.weight(1f), color = p.text, fontFamily = when(id) { "PIXEL" -> FontFamily.Monospace; "SERIF" -> FontFamily.Serif; else -> FontFamily.Default })
                RadioButton(selected = font == id, onClick = { font = id; save(theme, font, accent, radius.toInt(), animations, alpha.toInt()) })
            }
        }
        Spacer(Modifier.height(15.dp)); Text("Скругление карточек · ${radius.toInt()} dp", color = p.text, fontWeight = FontWeight.Medium)
        Slider(value = radius, onValueChange = { radius = it }, valueRange = 10f..30f, onValueChangeFinished = { save(theme, font, accent, radius.toInt(), animations, alpha.toInt()) })
        Text("Прозрачность виджета · ${alpha.toInt()}%", color = p.text, fontWeight = FontWeight.Medium)
        Slider(value = alpha, onValueChange = { alpha = it }, valueRange = 20f..100f, onValueChangeFinished = { save(theme, font, accent, radius.toInt(), animations, alpha.toInt()) })
        Row(verticalAlignment = Alignment.CenterVertically) { Text("Плавные анимации", Modifier.weight(1f), color = p.text); Switch(animations, { animations = it; save(theme, font, accent, radius.toInt(), animations, alpha.toInt()) }) }
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun SettingsPage(modifier: Modifier, config: Settings.Values, p: Palette, onOpen: () -> Unit, onExact: () -> Unit, onAppSettings: () -> Unit) {
    Column(modifier.fillMaxSize().padding(horizontal = 18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Spacer(Modifier.height(8.dp))
        SettingRow("OpenRouter и распознавание", "API-ключ, адрес и модель", p, onOpen)
        SettingRow("Точные уведомления", "Разрешение для событий начала и конца урока", p, onExact)
        SettingRow("Настройки HyperOS", "Автозапуск, батарея и разрешения приложения", p, onAppSettings)
        SettingRow("О приложении", "Версия 1.0.0 • Класс 6-В", p) {}
        Surface(color = p.surface, shape = RoundedCornerShape(p.radius.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text("Для POCO / HyperOS", color = p.text, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(5.dp)); Text("Чтобы уведомления и виджет обновлялись надёжно, разреши уведомления, точные будильники и фоновую работу приложения в настройках батареи HyperOS.", color = p.muted, fontSize = 12.sp, lineHeight = 18.sp)
            }
        }
    }
}

@Composable
private fun SettingRow(title: String, subtitle: String, p: Palette, onClick: () -> Unit) {
    Surface(onClick = onClick, color = p.surface, shape = RoundedCornerShape(p.radius.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) { Text(title, color = p.text, fontWeight = FontWeight.SemiBold); Spacer(Modifier.height(3.dp)); Text(subtitle, color = p.muted, fontSize = 12.sp) }
    }
}

@Composable
private fun EmptyState(p: Palette, title: String, subtitle: String) {
    Column(Modifier.fillMaxWidth().padding(top = 32.dp, bottom = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("▦", color = p.muted, fontSize = 34.sp); Spacer(Modifier.height(8.dp)); Text(title, color = p.text, fontWeight = FontWeight.SemiBold); Text(subtitle, color = p.muted, fontSize = 12.sp)
    }
}

@Composable
private fun LessonEditor(old: Lesson?, day: Int, p: Palette, onClose: () -> Unit, onSave: (Lesson) -> Unit, onDelete: (Lesson) -> Unit) {
    var subject by remember { mutableStateOf(old?.subject ?: "") }
    var number by remember { mutableStateOf((old?.number ?: 1).toString()) }
    val bellTimes = listOf("08:15" to "08:55", "09:05" to "09:45", "10:00" to "10:40", "10:50" to "11:30", "11:45" to "12:25", "12:35" to "13:15", "13:25" to "14:05", "14:15" to "14:50", "15:00" to "15:40", "15:50" to "16:30", "16:40" to "17:20")
    val defaultBell = bellTimes.getOrElse((old?.number ?: 1) - 1) { bellTimes.first() }
    var start by remember { mutableStateOf(old?.start ?: defaultBell.first) }
    var end by remember { mutableStateOf(old?.end ?: defaultBell.second) }
    var room by remember { mutableStateOf(old?.room ?: "") }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(onDismissRequest = onClose, title = { Text(if (old == null) "Новый урок" else "Изменить урок") },
        text = { Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            OutlinedTextField(subject, { subject = it }, label = { Text("Предмет") }, singleLine = true)
            OutlinedTextField(number, { number = it.filter(Char::isDigit).take(2) }, label = { Text("Номер урока") }, singleLine = true)
            OutlinedTextField(start, { start = it }, label = { Text("Начало · ЧЧ:ММ") }, singleLine = true)
            OutlinedTextField(end, { end = it }, label = { Text("Конец · ЧЧ:ММ") }, singleLine = true)
            OutlinedTextField(room, { room = it }, label = { Text("Кабинет") }, singleLine = true)
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 12.sp) }
        } }, confirmButton = { TextButton(onClick = {
            val n = number.toIntOrNull(); val s = runCatching { java.time.LocalTime.parse(start) }.getOrNull(); val e = runCatching { java.time.LocalTime.parse(end) }.getOrNull()
            when { subject.isBlank() -> error = "Укажи название предмета."; n == null || n !in 1..20 -> error = "Номер урока должен быть от 1 до 20."; s == null || e == null || !e.isAfter(s) -> error = "Проверь время: конец должен быть позже начала."; else -> onSave(Lesson(old?.id ?: 0L, day, n, subject.trim(), start, end, room.trim())) }
        }) { Text("Сохранить") } }, dismissButton = { Row { if (old != null) TextButton(onClick = { onDelete(old) }) { Icon(Icons.Default.Delete, null); Text("Удалить") }; TextButton(onClick = onClose) { Text("Отмена") } } })
}

@Composable
private fun ApiSettingsDialog(config: Settings.Values, p: Palette, onClose: () -> Unit, onSave: (String, String, String, Boolean) -> Unit) {
    var key by remember(config.key) { mutableStateOf(config.key) }
    var url by remember(config.url) { mutableStateOf(config.url) }
    var model by remember(config.model) { mutableStateOf(config.model) }
    var notice by remember(config.notice) { mutableStateOf(config.notice) }
    AlertDialog(onDismissRequest = onClose, title = { Text("Распознавание и уведомления") }, text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(key, { key = it }, label = { Text("Ключ OpenRouter") }, singleLine = true)
        OutlinedTextField(url, { url = it }, label = { Text("Адрес API") }, singleLine = true)
        OutlinedTextField(model, { model = it }, label = { Text("Модель с поддержкой изображений") }, singleLine = true)
        Row(verticalAlignment = Alignment.CenterVertically) { Text("Закреплённое уведомление", Modifier.weight(1f)); Switch(notice, { notice = it }) }
        Text("Ключ хранится локально в настройках приложения. Не публикуй его в GitHub.", color = p.muted, fontSize = 11.sp)
    } }, confirmButton = { TextButton(onClick = { onSave(key, url, model, notice) }) { Text("Сохранить") } }, dismissButton = { TextButton(onClick = onClose) { Text("Отмена") } })
}

private fun lessonWord(count: Int): String = when (count % 10) { 1 -> "урок"; 2,3,4 -> "урока"; else -> "уроков" }
