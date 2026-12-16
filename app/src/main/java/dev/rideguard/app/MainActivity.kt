package dev.rideguard.app

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.TimePickerDialog
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.runtime.key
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
            RideGuardTheme {
                key(currentSettings) {
                SettingsScreen(
                    initial = currentSettings,
                    accessibilityEnabled = accessibilityEnabled,
                    onOpenAccessibility = { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
                    onOpenAppInfo = {
                        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            "package:$packageName".toUri()))
                    },
                    onOpenBackgroundSettings = { openBackgroundStartSettings(this) },
                    onSave = { settings ->
                        val saved = settingsStore.save(settings)
                        if (saved) sendBroadcast(DetectorSettingsBroadcast.createIntent(this, settings))
                        saved
                    },
                )
                }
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
    accessibilityEnabled: Boolean,
    onOpenAccessibility: () -> Unit,
    onOpenAppInfo: () -> Unit,
    onOpenBackgroundSettings: () -> Unit,
    onSave: (RideGuardSettings) -> Boolean,
) {
    var regularHourly by remember { mutableStateOf(initial.regularGoals.targetArsPerHour.plain()) }
    var regularKm by remember { mutableStateOf(initial.regularGoals.minimumArsPerKm.plain()) }
    var busyHourly by remember { mutableStateOf(initial.busyDaysGoals.targetArsPerHour.plain()) }
    var busyKm by remember { mutableStateOf(initial.busyDaysGoals.minimumArsPerKm.plain()) }
    var usualHours by remember { mutableStateOf(initial.usualWorkHours.plain()) }
    var avoidedZones by remember { mutableStateOf(initial.avoidedZones) }
    var avoidedStreets by remember { mutableStateOf(initial.avoidedStreets) }
    var zoneDraft by remember { mutableStateOf("") }
    var streetDraft by remember { mutableStateOf("") }
    var streetZoneDraft by remember { mutableStateOf("") }
    var schedule by remember { mutableStateOf(initial.schedule) }
    var rateUnitStyle by remember { mutableStateOf(initial.rateUnitStyle) }
    var savedSchedule by remember { mutableStateOf(initial.schedule) }
    var message by remember(regularHourly, regularKm, busyHourly, busyKm, usualHours,
        avoidedZones, avoidedStreets, rateUnitStyle) { mutableStateOf("") }
    var selectedTab by rememberSaveable { mutableStateOf(0) }

    val hours = usualHours.numberOrNull(maxHours = 24)
    val regularEstimate = regularHourly.numberOrNull()?.let { hourly -> hours?.let { hourly * it } }
    val busyEstimate = busyHourly.numberOrNull()?.let { hourly -> hours?.let { hourly * it } }
    val today = LocalDateTime.now()
    val activeNow = savedSchedule.activeDay(today) != null
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val waitSeconds = DurationDisplay.roundedSeconds(PickupWaitEstimate.MINUTES)
    val estimatedWait = "${waitSeconds / 60} min ${waitSeconds % 60} s"

    val saveSettings: () -> Unit = save@{
        val regularHour = regularHourly.numberOrNull()
        val regularDistance = regularKm.numberOrNull()
        val busyHour = busyHourly.numberOrNull()
        val busyDistance = busyKm.numberOrNull()
        if (regularHour == null || regularDistance == null || busyHour == null || busyDistance == null || hours == null) {
            selectedTab = if (hours == null) 0 else 1
            message = if (hours == null) "Revisa las horas de tu jornada." else "Revisa los objetivos marcados."
            return@save
        } else {
            val settings = RideGuardSettings(
                regularGoals = DriverGoals(regularHour, regularDistance),
                busyDaysGoals = DriverGoals(busyHour, busyDistance),
                usualWorkHours = hours,
                schedule = schedule,
                avoidedZones = avoidedZones,
                avoidedStreets = avoidedStreets,
                rateUnitStyle = rateUnitStyle,
            )
            if (onSave(settings)) {
                savedSchedule = settings.schedule
                message = "Configuración guardada"
            } else message = "No se pudo guardar. Inténtalo de nuevo."
        }
    }

    Scaffold(containerColor = MaterialTheme.colorScheme.background, bottomBar = {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(horizontal = 20.dp, vertical = 8.dp)) {
            Button(modifier = Modifier.fillMaxWidth(), onClick = saveSettings) { Text("Guardar cambios") }
            if (message.isNotEmpty()) Text(message, color = MaterialTheme.colorScheme.primary)
        }
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Text("RideGuard", modifier = Modifier.padding(start = 20.dp, top = 12.dp, bottom = 8.dp),
                style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
            val tabs = listOf("Resumen", "Objetivos", "Destinos", "Horarios")
            ScrollableTabRow(selectedTabIndex = selectedTab, edgePadding = 12.dp) {
                tabs.forEachIndexed { index, title ->
                    Tab(selected = selectedTab == index, onClick = { selectedTab = index }, text = { Text(title) })
                }
            }
            key(selectedTab) {
            Column(
                modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
            if (selectedTab == 0) {
            ServiceCard(accessibilityEnabled, activeNow, onOpenAccessibility, onOpenAppInfo, onOpenBackgroundSettings)
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Estilo de la tarjeta", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("Unidades de precio por hora y por kilómetro", style = MaterialTheme.typography.bodyMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = rateUnitStyle == RateUnitStyle.ICONS,
                            onClick = { rateUnitStyle = RateUnitStyle.ICONS },
                            label = { Text("Iconos") },
                        )
                        FilterChip(
                            selected = rateUnitStyle == RateUnitStyle.TEXT,
                            onClick = { rateUnitStyle = RateUnitStyle.TEXT },
                            label = { Text("Texto /h, /km") },
                        )
                    }
                }
            }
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
            Text("Con el auto detenido, puedes usar «Restringir zona» en la tarjeta para guardar el barrio. Aquí puedes quitarlo.",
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
                                            message = "El inicio y el fin deben ser distintos."
                                        } else {
                                            schedule = WeeklySchedule(schedule.days.toMutableList().apply {
                                                this[index] = current.copy(startMinute = selected, endMinute = end)
                                            })
                                            message = ""
                                        }
                                    }
                                }
                                TimeField("Hasta", day.endMinute, Modifier.weight(1f)) {
                                    showTimePicker(context, day.endMinute) { selected ->
                                        val current = schedule.days[index]
                                        val end = if (selected == 0 && current.startMinute == 0) 1440 else selected
                                        if (current.startMinute == end) {
                                            message = "El inicio y el fin deben ser distintos."
                                        } else {
                                            schedule = WeeklySchedule(schedule.days.toMutableList().apply {
                                                this[index] = current.copy(endMinute = end)
                                            })
                                            message = ""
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
                            message = "Horario del lunes aplicado a todos los días. Puedes editarlos o desactivarlos antes de guardar."
                        },
                    ) { Text("Copiar lunes a toda la semana") }
                }
            }
            if (schedule.days.none { it.enabled }) {
                Text("Activa al menos un día para que aparezca el análisis de ofertas.", color = MaterialTheme.colorScheme.secondary)
            }
            }
            if (selectedTab == 0) {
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
