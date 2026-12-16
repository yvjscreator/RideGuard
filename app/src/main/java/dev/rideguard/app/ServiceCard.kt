package dev.rideguard.app

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
internal fun ServiceCard(
    connection: DetectorConnection,
    activeNow: Boolean,
    onCheck: () -> Unit,
    onOpenAccessibility: () -> Unit,
    onOpenAppInfo: () -> Unit,
    onOpenBackgroundSettings: () -> Unit,
    onSchedule: () -> Unit,
) {
    // This is navigation state, never an assertion about a protected Android setting.
    var reviewed by rememberSaveable { mutableStateOf(false) }
    var openedAccessibility by rememberSaveable { mutableStateOf(false) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    val step = setupStep(connection, Build.VERSION.SDK_INT, reviewed)
    val hasRestrictionsStep = Build.VERSION.SDK_INT >= 33
    val colors = MaterialTheme.colorScheme
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val total = if (hasRestrictionsStep) 3 else 2
            val number = when (step) {
                SetupStep.RESTRICTIONS -> 1
                SetupStep.ACCESSIBILITY -> total - 1
                SetupStep.CHECK, SetupStep.READY, SetupStep.RETRY -> if (openedAccessibility) total else null
            }
            if (number != null) {
                Text("Activar RideGuard · Paso $number de $total", color = colors.primary,
                    style = MaterialTheme.typography.labelLarge)
                if (step != SetupStep.CHECK) {
                    LinearProgressIndicator(progress = { number.toFloat() / total }, modifier = Modifier.fillMaxWidth())
                }
            }
            when (step) {
                SetupStep.CHECK -> {
                    Text("Comprobando el detector…")
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
                SetupStep.RESTRICTIONS -> {
                    Heading("Revisa los ajustes restringidos")
                    Text("Abre la información de RideGuard y toca ⋮ (Más). Busca «Permitir ajustes restringidos» o «Permitir configuración restringida».")
                    Text("Si aparece la opción, selecciónala, confirma en Android y vuelve aquí.")
                    Text("Hazlo solo si confías en el origen de la app. Accesibilidad permite leer contenido de la pantalla.",
                        style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                    Button(onClick = onOpenAppInfo, modifier = Modifier.fillMaxWidth()) {
                        Text("Abrir información de RideGuard")
                    }
                    Text("Si no ves esa opción, continúa. Si Android bloquea el siguiente paso, vuelve aquí.",
                        style = MaterialTheme.typography.bodyMedium)
                    OutlinedButton(onClick = { reviewed = true }, modifier = Modifier.fillMaxWidth()) {
                        Text("Continuar a Accesibilidad")
                    }
                }
                SetupStep.ACCESSIBILITY -> {
                    Heading("Activa Accesibilidad")
                    Text("En «Apps descargadas» o «Servicios instalados», activa «Analizador de ofertas RideGuard». Lee el aviso antes de confirmar y vuelve a RideGuard.")
                    Text("RideGuard lee ofertas y notificaciones de Uber, Cabify y DiDi para calcular la rentabilidad. No acepta ni rechaza viajes. La lectura visual de DiDi es opcional.",
                        style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                    Button(onClick = {
                        openedAccessibility = true
                        onOpenAccessibility()
                    }, modifier = Modifier.fillMaxWidth()) {
                        Text("Abrir Accesibilidad")
                    }
                    if (openedAccessibility) {
                        Text("Todavía no detectamos la conexión. Si ya activaste el servicio, compruébalo de nuevo.",
                            style = MaterialTheme.typography.bodyMedium)
                        OutlinedButton(onClick = onCheck) { Text("Comprobar conexión") }
                    }
                    if (hasRestrictionsStep) {
                        TextButton(onClick = { reviewed = false }) { Text("Volver a ajustes restringidos") }
                    }
                }
                SetupStep.RETRY -> {
                    Heading("Comprueba la conexión")
                    Text("Accesibilidad está habilitada, pero el detector todavía no respondió. Espera unos segundos y vuelve a comprobarlo.")
                    Button(onClick = onCheck) { Text("Volver a comprobar") }
                    OutlinedButton(onClick = onOpenAccessibility) { Text("Revisar Accesibilidad") }
                }
                SetupStep.READY -> {
                    Heading("Detector conectado", color = colors.tertiary)
                    Text(if (activeNow) "Dentro del horario de análisis." else
                        "Fuera de horario. El análisis se reanudará en el próximo horario activo.")
                    if (!activeNow) TextButton(onClick = onSchedule) { Text("Revisar horarios") }
                }
            }
            if (step == SetupStep.READY || step == SetupStep.RETRY) {
                TextButton(onClick = { expanded = !expanded }) {
                    Text(if (expanded) "Ocultar ajustes del teléfono" else "Ajustes del teléfono")
                }
                if (expanded) {
                    Heading("Inicio automático y batería")
                    Text("Opcional en Xiaomi, Redmi, POCO y otros equipos. Si el detector se detiene al cerrar la app o reiniciar el teléfono, revisa el inicio automático y el uso de batería de RideGuard.")
                    OutlinedButton(onClick = onOpenBackgroundSettings) { Text("Inicio en segundo plano") }
                    OutlinedButton(onClick = onOpenAppInfo) { Text("Información de RideGuard") }
                    if (step == SetupStep.READY) {
                        OutlinedButton(onClick = onOpenAccessibility) { Text("Revisar Accesibilidad") }
                        TextButton(onClick = onCheck) { Text("Comprobar conexión") }
                    }
                }
            }
        }
    }
}

@Composable
private fun Heading(text: String, color: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface) {
    Text(text, color = color, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
}
