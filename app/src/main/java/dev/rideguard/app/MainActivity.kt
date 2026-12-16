package dev.rideguard.app

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.TimePickerDialog
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.runtime.key
import androidx.compose.ui.viewinterop.AndroidView
import dev.rideguard.core.calculator.OfferCalculator
import dev.rideguard.core.model.RawOffer
import dev.rideguard.core.model.RidePlatform
import dev.rideguard.overlay.OfferCard
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.toArgb
import androidx.core.view.WindowCompat
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import dev.rideguard.core.model.DriverGoals
import dev.rideguard.core.model.AvoidedStreet
import dev.rideguard.core.model.DestinationAlerts
import dev.rideguard.core.model.DurationDisplay
import dev.rideguard.core.model.PickupWaitEstimate
import dev.rideguard.core.model.WeeklySchedule
import dev.rideguard.core.settings.RideGuardSettings
import dev.rideguard.core.settings.RideGuardSettingsStore
import dev.rideguard.core.settings.RateUnitStyle
import dev.rideguard.core.settings.CardSize
import dev.rideguard.core.settings.ThemeMode
import dev.rideguard.detection.accessibility.DetectorSettingsBroadcast
import java.text.NumberFormat
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.util.Locale
import kotlin.math.round

class MainActivity : ComponentActivity() {
    private lateinit var settingsStore: RideGuardSettingsStore
    private var currentSettings by mutableStateOf(RideGuardSettings())
    private var accessibilityEnabled by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settingsStore = RideGuardSettingsStore(this)
        currentSettings = settingsStore.load()
        setContent {
            var theme by rememberSaveable { mutableStateOf(currentSettings.themeMode) }
            val light = theme.isLight(isSystemInDarkTheme())
            RideGuardTheme(light) {
                val background = MaterialTheme.colorScheme.background.toArgb()
                SideEffect {
                    WindowCompat.getInsetsController(window, window.decorView).apply {
                        isAppearanceLightStatusBars = light
                        isAppearanceLightNavigationBars = light
                    }
                    @Suppress("DEPRECATION")
                    if (android.os.Build.VERSION.SDK_INT < 35) {
                        window.statusBarColor = background
                        window.navigationBarColor = background
                    }
                }
                SettingsScreen(
                    initial = currentSettings,
                    theme = theme,
                    onTheme = { theme = it },
                    light = light,
                    accessibilityEnabled = accessibilityEnabled,
                    onOpenAccessibility = { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
                    onOpenAppInfo = {
                        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            "package:$packageName".toUri()))
                    },
                    onOpenBackgroundSettings = { openBackgroundStartSettings(this) },
                    onExit = { finish() },
                    onSave = { settings ->
                        val saved = settingsStore.save(settings)
                        if (saved) {
                            currentSettings = settings
                            sendBroadcast(DetectorSettingsBroadcast.createIntent(this, settings))
                        }
                        saved
                    },
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        accessibilityEnabled = isAccessibilityServiceEnabled(this)
        val latest = settingsStore.load()
        if (latest != currentSettings) currentSettings = latest
    }
}

@Composable
private fun SettingsScreen(
    initial: RideGuardSettings,
    theme: ThemeMode,
    onTheme: (ThemeMode) -> Unit,
    light: Boolean,
    accessibilityEnabled: Boolean,
    onOpenAccessibility: () -> Unit,
    onOpenAppInfo: () -> Unit,
    onOpenBackgroundSettings: () -> Unit,
    onExit: () -> Unit,
    onSave: (RideGuardSettings) -> Boolean,
) {
    var regularHourly by rememberSaveable { mutableStateOf(initial.regularGoals.targetArsPerHour.plain()) }
    var regularKm by rememberSaveable { mutableStateOf(initial.regularGoals.minimumArsPerKm.plain()) }
    var busyHourly by rememberSaveable { mutableStateOf(initial.busyDaysGoals.targetArsPerHour.plain()) }
    var busyKm by rememberSaveable { mutableStateOf(initial.busyDaysGoals.minimumArsPerKm.plain()) }
    var usualHours by rememberSaveable { mutableStateOf(initial.usualWorkHours.plain()) }
    var avoidedZones by rememberSaveable { mutableStateOf(initial.avoidedZones) }
    var avoidedStreets by remember { mutableStateOf(initial.avoidedStreets) }
    var zoneDraft by rememberSaveable { mutableStateOf("") }
    var streetDraft by rememberSaveable { mutableStateOf("") }
    var streetZoneDraft by rememberSaveable { mutableStateOf("") }
    var schedule by remember { mutableStateOf(initial.schedule) }
    var cardSize by rememberSaveable { mutableStateOf(initial.cardSize) }
    var rateUnitStyle by rememberSaveable { mutableStateOf(initial.rateUnitStyle) }
    var alwaysOn by rememberSaveable { mutableStateOf(initial.alwaysOn) }
    var didiOcr by rememberSaveable { mutableStateOf(initial.didiOcr) }
    var dropoff by rememberSaveable { mutableStateOf(initial.dropoffSeconds.toString()) }
    var cash by rememberSaveable { mutableStateOf(initial.cashSeconds.toString()) }
    var confirmExit by remember { mutableStateOf(false) }
    val tabs = listOf("Resumen", "Objetivos", "Destinos", "Horarios")
    val pager = rememberPagerState(pageCount = { tabs.size })
    val scope = rememberCoroutineScope()
    fun selectPage(page: Int) { scope.launch { pager.animateScrollToPage(page) } }

    // A zone may have been saved from the floating card while this screen was in the background.
    var previousZones by remember { mutableStateOf(initial.avoidedZones) }
    LaunchedEffect(initial.avoidedZones) {
        val added = initial.avoidedZones - previousZones.toSet()
        avoidedZones = (avoidedZones + added).distinct()
        previousZones = initial.avoidedZones
    }

    val hours = usualHours.numberOrNull(maxHours = 24)
    val regularEstimate = regularHourly.numberOrNull()?.let { hourly -> hours?.let { hourly * it } }
    val busyEstimate = busyHourly.numberOrNull()?.let { hourly -> hours?.let { hourly * it } }
    val today = LocalDateTime.now()
    val activeNow = initial.goalsFor(today) != null
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val waitSeconds = DurationDisplay.roundedSeconds(PickupWaitEstimate.MINUTES)
    val estimatedWait = "${waitSeconds / 60} min ${waitSeconds % 60} s"

    fun notifyUser(text: String) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()

    val hasDraft = zoneDraft.isNotBlank() || streetDraft.isNotBlank() || streetZoneDraft.isNotBlank()
    val dirty = hasDraft || regularHourly != initial.regularGoals.targetArsPerHour.plain() ||
        regularKm != initial.regularGoals.minimumArsPerKm.plain() ||
        busyHourly != initial.busyDaysGoals.targetArsPerHour.plain() ||
        busyKm != initial.busyDaysGoals.minimumArsPerKm.plain() ||
        usualHours != initial.usualWorkHours.plain() || schedule != initial.schedule ||
        avoidedZones != initial.avoidedZones || avoidedStreets != initial.avoidedStreets ||
        theme != initial.themeMode || cardSize != initial.cardSize || rateUnitStyle != initial.rateUnitStyle || alwaysOn != initial.alwaysOn ||
        didiOcr != initial.didiOcr || dropoff != initial.dropoffSeconds.toString() ||
        cash != initial.cashSeconds.toString()

    fun saveSettings(exit: Boolean) {
        val regularHour = regularHourly.numberOrNull()
        val regularDistance = regularKm.numberOrNull()
        val busyHour = busyHourly.numberOrNull()
        val busyDistance = busyKm.numberOrNull()
        val dropoffSeconds = dropoff.toIntOrNull()
        val cashSeconds = cash.toIntOrNull()
        if (hours == null) {
            selectPage(0)
            return notifyUser("Revisa las horas de tu jornada.")
        }
        if (regularHour == null || regularDistance == null || busyHour == null || busyDistance == null ||
            dropoffSeconds == null || cashSeconds == null) {
            selectPage(1)
            return notifyUser("Revisa los valores marcados en Objetivos.")
        }
        if (streetDraft.isBlank() && streetZoneDraft.isNotBlank()) {
            selectPage(2)
            return notifyUser("Indica la calle o borra la zona opcional.")
        }
        val zones = avoidedZones.toMutableList()
        val streets = avoidedStreets.toMutableList()
        val zone = zoneDraft.trim()
        if (zone.isNotEmpty() && !DestinationAlerts.isZoneAvoided(zone, zones)) zones.add(zone)
        if (streetDraft.isNotBlank()) {
            val rule = AvoidedStreet(streetDraft.trim(), streetZoneDraft.trim().ifEmpty { null })
            if (streets.none { it.name.equals(rule.name, true) && it.onlyInZone.equals(rule.onlyInZone, true) }) {
                streets.add(rule)
            }
        }
        if (zones.size > MAX_DESTINATION_RULES || streets.size > MAX_DESTINATION_RULES) {
            selectPage(2)
            return notifyUser("Puedes guardar hasta 100 zonas y 100 calles.")
        }
        val settings = RideGuardSettings(
            regularGoals = DriverGoals(regularHour, regularDistance),
            busyDaysGoals = DriverGoals(busyHour, busyDistance),
            usualWorkHours = hours, schedule = schedule, alwaysOn = alwaysOn,
            themeMode = theme,
            avoidedZones = zones, avoidedStreets = streets, cardSize = cardSize, rateUnitStyle = rateUnitStyle,
            didiOcr = didiOcr, dropoffSeconds = dropoffSeconds, cashSeconds = cashSeconds,
        )
        if (!onSave(settings)) return notifyUser("No se pudo guardar. Inténtalo de nuevo.")
        avoidedZones = zones
        avoidedStreets = streets
        zoneDraft = ""
        streetDraft = ""
        streetZoneDraft = ""
        regularHourly = regularHour.plain()
        regularKm = regularDistance.plain()
        busyHourly = busyHour.plain()
        busyKm = busyDistance.plain()
        usualHours = hours.plain()
        cash = cashSeconds.toString()
        dropoff = dropoffSeconds.toString()
        notifyUser("Configuración guardada")
        if (exit) onExit()
    }

    BackHandler(enabled = dirty) { confirmExit = true }
    if (confirmExit) {
        AlertDialog(
            onDismissRequest = { confirmExit = false },
            title = { Text("Cambios sin guardar") },
            text = { Text("¿Quieres guardar los cambios antes de salir?") },
            dismissButton = { TextButton(onClick = onExit) { Text("Salir sin guardar") } },
            confirmButton = {
                TextButton(onClick = { confirmExit = false; saveSettings(true) }) { Text("Salir y guardar") }
            },
        )
    }

    Scaffold(containerColor = MaterialTheme.colorScheme.background, bottomBar = {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(horizontal = 20.dp, vertical = 8.dp)) {
            Button(modifier = Modifier.fillMaxWidth(), onClick = { saveSettings(false) }) { Text("Guardar cambios") }
        }
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Text("RideGuard", modifier = Modifier.padding(start = 20.dp, top = 12.dp, bottom = 8.dp),
                style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
            ScrollableTabRow(selectedTabIndex = pager.currentPage, edgePadding = 12.dp) {
                tabs.forEachIndexed { index, title ->
                    Tab(selected = pager.currentPage == index, onClick = { selectPage(index) }, text = { Text(title) })
                }
            }
            HorizontalPager(state = pager, modifier = Modifier.weight(1f)) { selectedTab ->
            Column(
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
            if (selectedTab == 0) {
            ServiceCard(accessibilityEnabled, activeNow, onOpenAccessibility, onOpenAppInfo, onOpenBackgroundSettings)
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Tema", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    CardOptions(ThemeMode.entries, theme, onTheme) {
                        when (it) {
                            ThemeMode.LIGHT -> "Claro"
                            ThemeMode.DARK -> "Oscuro"
                            ThemeMode.SYSTEM -> "Sistema"
                        }
                    }
                    Text(if (theme == ThemeMode.SYSTEM) "Sigue el tema del teléfono."
                        else "Se aplica a la configuración y a las tarjetas de viaje.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            StyleCard(rateUnitStyle, cardSize, light, { rateUnitStyle = it }, { cardSize = it })
            }

            if (selectedTab == 1) {
            Text("Objetivos por día", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text("Cada valor se muestra en verde si alcanza su mínimo y en rojo si queda por debajo.")
            ProfileCard("Lunes a miércoles", regularHourly, regularKm,
                onHourlyChange = { regularHourly = it }, onKmChange = { regularKm = it })
            ProfileCard("Jueves a domingo", busyHourly, busyKm,
                onHourlyChange = { busyHourly = it }, onKmChange = { busyKm = it })
            }

            if (selectedTab == 2) {
            Text("Destinos a evitar", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text("Un borde amarillo y un icono avisan si el destino coincide con una zona o calle de tu lista.")
            Text("Con el auto detenido, puedes tocar el pin a la izquierda de la tarjeta para guardar el barrio. Aquí puedes quitarlo.",
                style = MaterialTheme.typography.bodySmall)
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Zonas", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("Barrios o localidades, por ejemplo Palermo o Avellaneda. Solo se alerta si la zona aparece claramente en el destino.",
                        style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(
                        modifier = Modifier.fillMaxWidth(), value = zoneDraft,
                        onValueChange = { zoneDraft = it.take(MAX_DESTINATION_RULE_LENGTH) },
                        label = { Text("Añadir zona a evitar") }, singleLine = true,
                    )
                    OutlinedButton(onClick = {
                        val zone = zoneDraft.trim()
                        if (zone.isNotEmpty() && avoidedZones.size < MAX_DESTINATION_RULES &&
                            !DestinationAlerts.isZoneAvoided(zone, avoidedZones)) {
                            avoidedZones = avoidedZones + zone
                            zoneDraft = ""
                        }
                    }) { Text("Añadir zona") }
                    avoidedZones.forEach { zone ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(zone, Modifier.weight(1f))
                            TextButton(onClick = { avoidedZones = avoidedZones - zone }) { Text("Quitar") }
                        }
                    }
                }
            }
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Calles", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("Puedes restringir una calle aunque su zona esté permitida. Deja la zona vacía para alertar en cualquier lugar; si la indicas, solo se alerta cuando la oferta confirma esa zona.",
                        style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(
                        modifier = Modifier.fillMaxWidth(), value = streetDraft,
                        onValueChange = { streetDraft = it.take(MAX_DESTINATION_RULE_LENGTH) },
                        label = { Text("Calle a evitar, p. ej. Avenida Rafael Obligado") }, singleLine = true,
                    )
                    OutlinedTextField(
                        modifier = Modifier.fillMaxWidth(), value = streetZoneDraft,
                        onValueChange = { streetZoneDraft = it.take(MAX_DESTINATION_RULE_LENGTH) },
                        label = { Text("Solo en esta zona (opcional), p. ej. Palermo") }, singleLine = true,
                    )
                    OutlinedButton(onClick = {
                        val name = streetDraft.trim()
                        val zone = streetZoneDraft.trim().ifEmpty { null }
                        val rule = AvoidedStreet(name, zone)
                        if (name.isNotEmpty() && avoidedStreets.size < MAX_DESTINATION_RULES &&
                            avoidedStreets.none { it.name.equals(name, ignoreCase = true) &&
                                it.onlyInZone.equals(zone, ignoreCase = true) }) {
                            avoidedStreets = avoidedStreets + rule
                            streetDraft = ""
                            streetZoneDraft = ""
                        }
                    }) { Text("Añadir calle") }
                    avoidedStreets.forEach { rule ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("${rule.name} · ${rule.onlyInZone ?: "cualquier zona"}", Modifier.weight(1f))
                            TextButton(onClick = { avoidedStreets = avoidedStreets - rule }) { Text("Quitar") }
                        }
                    }
                }
            }
            }

            if (selectedTab == 1) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Tiempos por viaje", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    SecondsField("Descenso en todos los viajes (s)", dropoff) { dropoff = it }
                    SecondsField("Extra al cobrar en efectivo (s)", cash) { cash = it }
                    Text("Usa tus propios tiempos. El extra solo se suma si la oferta indica efectivo. Cero desactiva cada ajuste.",
                        style = MaterialTheme.typography.bodySmall)
                    Text("Espera al recoger", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("Sumamos $estimatedWait estimados desde que llegas hasta que el pasajero sube. El tiempo del panel se muestra como min:seg; los ARS/h y el color incluyen esa espera, pero los ARS/km no cambian.")
                    Text("Es una media histórica de 416 viajes Uber/Lyft en Denver, no una medición argentina ni de tus viajes. No incluye esperas entre ofertas; un posible pago por espera puede cambiar el ingreso final.",
                        style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = { uriHandler.openUri(PickupWaitEstimate.STUDY_URL) }) {
                        Text("Ver estudio")
                    }
                }
            }
            }

            if (selectedTab == 0) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Jornada habitual", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    NumberField("Horas por jornada", usualHours, maxHours = 24) { usualHours = it }
                    EstimateRow("Lun – Mié", regularEstimate)
                    EstimateRow("Jue – Dom", busyEstimate)
                    Text("Objetivo bruto por jornada según tus horas y mínimos por hora, antes de gastos y pausas.",
                        style = MaterialTheme.typography.bodySmall)
                }
            }
            }

            if (selectedTab == 3) {
            OptionCard("Todo el tiempo", "Analizar ofertas todos los días a cualquier hora. Se conservan tus horarios.", alwaysOn) { alwaysOn = it }
            if (!alwaysOn) {
            Text("Horarios de trabajo", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text("Activa el lunes y toca las horas para elegirlas. Puedes copiar ese horario a toda la semana y luego editar o desactivar cualquier día. Un horario como 22:00 a 02:00 cruza medianoche; fuera del horario RideGuard no analiza ofertas.")
            schedule.days.forEachIndexed { index, day ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(day.day.label(), style = MaterialTheme.typography.titleMedium)
                            Switch(checked = day.enabled, onCheckedChange = { checked ->
                                schedule = WeeklySchedule(schedule.days.toMutableList().apply {
                                    this[index] = day.copy(enabled = checked)
                                })
                            })
                        }
                        if (day.enabled) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TimeField("Desde", day.startMinute, Modifier.weight(1f)) {
                                    showTimePicker(context, day.startMinute) { selected ->
                                        val current = schedule.days[index]
                                        val end = if (selected == 0 && current.endMinute == 0) 1440 else current.endMinute
                                        if (selected == end) {
                                            notifyUser("El inicio y el fin deben ser distintos.")
                                        } else {
                                            schedule = WeeklySchedule(schedule.days.toMutableList().apply {
                                                this[index] = current.copy(startMinute = selected, endMinute = end)
                                            })
                                        }
                                    }
                                }
                                TimeField("Hasta", day.endMinute, Modifier.weight(1f)) {
                                    showTimePicker(context, day.endMinute) { selected ->
                                        val current = schedule.days[index]
                                        val end = if (selected == 0 && current.startMinute == 0) 1440 else selected
                                        if (current.startMinute == end) {
                                            notifyUser("El inicio y el fin deben ser distintos.")
                                        } else {
                                            schedule = WeeklySchedule(schedule.days.toMutableList().apply {
                                                this[index] = current.copy(endMinute = end)
                                            })
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                if (day.day == DayOfWeek.MONDAY) {
                    OutlinedButton(
                        modifier = Modifier.fillMaxWidth(),
                        enabled = day.enabled,
                        onClick = {
                            schedule = schedule.copyMondayToAllDays()
                            notifyUser("Horario copiado. Guarda los cambios para aplicarlo.")
                        },
                    ) { Text("Copiar lunes a toda la semana") }
                }
            }
            if (schedule.days.none { it.enabled }) {
                Text("Activa al menos un día para que aparezca el análisis de ofertas.", color = MaterialTheme.colorScheme.secondary)
            }
            }
            }
            if (selectedTab == 0) {
            if (Build.VERSION.SDK_INT >= 30) {
                OptionCard("Lectura visual de DiDi",
                    "Dentro de tu horario, RideGuard lee DiDi en primer plano o en una ventana flotante visible. En Android 11 a 13 se captura la pantalla completa y puede incluir otras apps. Las imágenes se procesan en el teléfono y se descartan. Aumenta el uso de batería.",
                    didiOcr) { didiOcr = it }
            }
            Text("RideGuard necesita el pago, tiempo y distancia de ambos tramos en una ventana visible o notificación completa.",
                style = MaterialTheme.typography.bodySmall)
            Text("Privacidad: el análisis ocurre en el teléfono. Nunca se aceptan ni rechazan viajes automáticamente.",
                style = MaterialTheme.typography.bodySmall)
            }
            }
            }
        }
    }
}

@Composable
private fun StyleCard(
    style: RateUnitStyle, size: CardSize, light: Boolean,
    onSelect: (RateUnitStyle) -> Unit, onSize: (CardSize) -> Unit,
) {
    var compare by rememberSaveable { mutableStateOf(false) }
    val examples = remember {
        val goals = DriverGoals(15000.0, 800.0)
        listOf(
            RawOffer(RidePlatform.CABIFY, 6000.0, 4, 1.0, 14, 7.0, "Pago en efectivo"),
            RawOffer(RidePlatform.UBER, 9300.0, 3, 0.7, 26, 6.2, ""),
        ).map { OfferCalculator.evaluate(it, goals) }
    }
    val colors = MaterialTheme.colorScheme
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Estilo de la tarjeta", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Vista previa", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant)
                TextButton(onClick = { compare = !compare }) {
                    Text(if (compare) "Ver una tarjeta" else "Ver dos tarjetas")
                }
            }
            Column(Modifier.align(Alignment.CenterHorizontally), horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                examples.take(if (compare) 2 else 1).forEach { example ->
                    key(example.offer.platform, style, size, light) {
                        AndroidView(factory = { context ->
                            OfferCard(context, size, light).create(example, style, hasZoneAction = true, preview = true)
                        })
                    }
                }
            }
            Text("Tamaño de la tarjeta", fontWeight = FontWeight.SemiBold)
            CardOptions(CardSize.entries, size, onSize) {
                when (it) {
                    CardSize.STANDARD -> "Normal"
                    CardSize.LARGE -> "Grande"
                    CardSize.WIDE -> "Amplia"
                }
            }
            Text("Se adapta a la letra de Android. Si coinciden ofertas, se muestra una tarjeta por app.",
                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            Text("Unidades", fontWeight = FontWeight.SemiBold)
            CardOptions(listOf(RateUnitStyle.ICONS, RateUnitStyle.TEXT), style, onSelect) {
                if (it == RateUnitStyle.ICONS) "Iconos" else "Texto /h, /km"
            }
        }
    }
}

@Composable
private fun <T> CardOptions(options: List<T>, value: T, onSelect: (T) -> Unit, label: (T) -> String) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEach { option ->
            val selected = value == option
            val title = label(option)
            FilterChip(
                modifier = Modifier.weight(1f),
                selected = selected,
                onClick = { onSelect(option) },
                label = {
                    Text(if (selected) "✓  $title" else title, fontWeight = FontWeight.SemiBold)
                },
                colors = FilterChipDefaults.filterChipColors(
                    containerColor = colors.background, labelColor = colors.onBackground,
                    selectedContainerColor = colors.primary, selectedLabelColor = colors.onPrimary,
                ),
                border = BorderStroke(1.dp, if (selected) colors.primary else colors.onSurfaceVariant),
            )
        }
    }
}

@Composable
private fun SecondsField(label: String, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        modifier = Modifier.fillMaxWidth(), label = { Text(label) }, value = value,
        onValueChange = { if (it.length <= 4 && it.all(Char::isDigit)) onChange(it) },
        isError = value.toIntOrNull() == null, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
    )
}

@Composable
private fun OptionCard(title: String, detail: String, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Switch(checked = enabled, onCheckedChange = onChange)
            }
            Text(detail, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun ProfileCard(title: String, hourly: String, perKm: String,
    onHourlyChange: (String) -> Unit, onKmChange: (String) -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            NumberField("Mínimo ARS/h", hourly, onValueChange = onHourlyChange)
            NumberField("Mínimo ARS/km", perKm, onValueChange = onKmChange)
        }
    }
}

@Composable
private fun EstimateRow(days: String, estimate: Double?) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(days, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Text(estimate?.money() ?: "—", style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun ServiceCard(enabled: Boolean, activeNow: Boolean,
    onOpenAccessibility: () -> Unit, onOpenAppInfo: () -> Unit,
    onOpenBackgroundSettings: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            var expanded by rememberSaveable { mutableStateOf(false) }
            val status = when {
                !enabled -> "Permiso de Accesibilidad desactivado"
                activeNow -> "Permiso activo · dentro del horario"
                else -> "Permiso activo · fuera de horario"
            }
            Text(status, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                color = when {
                    !enabled -> MaterialTheme.colorScheme.error
                    activeNow -> MaterialTheme.colorScheme.tertiary
                    else -> MaterialTheme.colorScheme.secondary
                })
            Text("Uber  ·  Cabify  ·  DiDi en prueba", style = MaterialTheme.typography.bodyMedium)
            if (!enabled) Button(onClick = onOpenAccessibility) { Text("Activar Accesibilidad") }
            TextButton(onClick = { expanded = !expanded }) {
                Text(if (expanded) "Ocultar ajustes del teléfono" else "Ajustes del teléfono")
            }
            if (expanded) {
                Text("Si el análisis se detiene al cerrar la app o reiniciar, revisa el inicio automático y la batería.",
                    style = MaterialTheme.typography.bodySmall)
                if (enabled) OutlinedButton(onClick = onOpenAccessibility) { Text("Abrir Accesibilidad") }
                OutlinedButton(onClick = onOpenBackgroundSettings) { Text("Inicio en segundo plano") }
                OutlinedButton(onClick = onOpenAppInfo) { Text("Ajustes de RideGuard") }
            }
        }
    }
}

@Composable
private fun NumberField(label: String, value: String, maxHours: Int? = null, onValueChange: (String) -> Unit) {
    val invalid = value.numberOrNull(maxHours) == null
    OutlinedTextField(
        modifier = Modifier.fillMaxWidth(), value = value,
        onValueChange = { raw -> onValueChange(raw.filter { it.isDigit() || it == ',' || it == '.' }) },
        isError = invalid,
        supportingText = if (invalid) {
            { Text(if (maxHours == null) "Ingresa un valor mayor que cero." else "Ingresa más de 0 y hasta $maxHours horas.") }
        } else null,
        label = { Text(label) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        singleLine = true,
    )
}

@Composable
private fun TimeField(label: String, minutes: Int, modifier: Modifier, onClick: () -> Unit) {
    OutlinedButton(modifier = modifier, onClick = onClick) {
        Column {
            Text(label, style = MaterialTheme.typography.labelSmall)
            Text(formatTime(minutes), style = MaterialTheme.typography.titleMedium)
        }
    }
}

private fun showTimePicker(context: Context, currentMinutes: Int, onSelected: (Int) -> Unit) {
    TimePickerDialog(
        context,
        { _, hour, minute -> onSelected(hour * 60 + minute) },
        (currentMinutes / 60) % 24,
        currentMinutes % 60,
        true,
    ).show()
}

private fun formatTime(minutes: Int): String = "%02d:%02d".format(Locale.US, minutes / 60, minutes % 60)
private fun String.numberOrNull(maxHours: Int? = null): Double? =
    replace(',', '.').toDoubleOrNull()?.takeIf { value ->
        val stored = value.toFloat()
        stored.isFinite() && stored > 0f && (maxHours == null || value <= maxHours)
    }

private fun Double.plain(): String {
    val rounded = round(this * 100.0) / 100.0
    return if (rounded % 1.0 == 0.0) rounded.toLong().toString() else rounded.toString()
}
private fun Double.money(): String = NumberFormat.getCurrencyInstance(Locale.forLanguageTag("es-AR"))
    .apply { maximumFractionDigits = 0 }.format(this)

private fun DayOfWeek.label(): String = when (this) {
    DayOfWeek.MONDAY -> "Lunes"
    DayOfWeek.TUESDAY -> "Martes"
    DayOfWeek.WEDNESDAY -> "Miércoles"
    DayOfWeek.THURSDAY -> "Jueves"
    DayOfWeek.FRIDAY -> "Viernes"
    DayOfWeek.SATURDAY -> "Sábado"
    DayOfWeek.SUNDAY -> "Domingo"
}

private fun isAccessibilityServiceEnabled(context: Context): Boolean {
    val manager = context.getSystemService(AccessibilityManager::class.java)
    return manager.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
        .any { info ->
            info.resolveInfo.serviceInfo.packageName == context.packageName &&
                info.resolveInfo.serviceInfo.name.endsWith("OfferAccessibilityService")
        }
}

private fun openBackgroundStartSettings(context: Context) {
    val intents = listOf(
        Intent().setComponent(ComponentName(
            "com.miui.securitycenter",
            "com.miui.permcenter.autostart.AutoStartManagementActivity",
        )),
        Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri()),
    )
    val intent = intents.firstOrNull { it.resolveActivity(context.packageManager) != null } ?: return
    context.startActivity(intent)
}

private const val MAX_DESTINATION_RULES = 100
private const val MAX_DESTINATION_RULE_LENGTH = 80
