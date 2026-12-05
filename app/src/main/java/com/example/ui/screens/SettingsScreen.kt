package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ai.AiViewModel
import com.example.ui.theme.CockpitBorder
import com.example.ui.theme.CockpitCrimson
import com.example.ui.theme.CockpitCyan
import com.example.ui.theme.CockpitEmerald
import com.example.ui.theme.CockpitObsidian
import com.example.ui.theme.CockpitSurface
import com.example.ui.theme.CockpitSurfaceElevated
import com.example.ui.theme.TextSecondary

@Composable
fun SettingsScreen(viewModel: AiViewModel) {
    val noiseCancellation by viewModel.noiseCancellationEnabled.collectAsState()
    val preferOfflineVoice by viewModel.preferOfflineVoice.collectAsState()
    val preferDirectMic by viewModel.preferDirectMic.collectAsState()
    val keepScreenOn by viewModel.keepScreenOn.collectAsState()
    val hardwareAncAvailable by viewModel.hardwareAncAvailable.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CockpitObsidian)
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        Text(
            text = "INTEGRACIÓN RADIO TS10 Y PRIVACIDAD",
            color = CockpitCyan,
            style = MaterialTheme.typography.titleLarge
        )
        Text(
            text = "Integra TS10 Gemini permanentemente en los botones del volante y el sistema de tu radio.",
            color = TextSecondary,
            fontSize = 12.sp
        )

        Spacer(modifier = Modifier.height(14.dp))

        // Permanent TS10 System Integration Card
        Card(
            colors = CardDefaults.cardColors(containerColor = Color(0xFF10282A)),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, CockpitCyan.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.DirectionsCar, contentDescription = null, tint = CockpitCyan)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Integración Permanente en Radio TS10",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Selecciona TS10 Gemini como 'Aplicación de asistencia digital predeterminada' para abrirlo directamente desde el botón del volante sin tener que buscar la app.",
                    color = TextSecondary,
                    fontSize = 12.sp
                )
                Spacer(modifier = Modifier.height(12.dp))
                Button(
                    onClick = { viewModel.systemController.openDefaultAssistantSettings() },
                    colors = ButtonDefaults.buttonColors(containerColor = CockpitCyan, contentColor = CockpitObsidian),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("set_default_assistant_button")
                ) {
                    Text(
                        text = "Fijar como Asistente Predeterminado TS10",
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Audio & Offline Precision Toggles
        SettingToggleCard(
            title = "Cancelación de Ruido Activa (ANC)",
            subtitle = if (hardwareAncAvailable) {
                "Hardware NoiseSuppressor + filtro digital de cabina activo."
            } else {
                "Filtro espectral digital activo para aislar ruido de motor y carretera."
            },
            checked = noiseCancellation,
            tag = "switch_anc",
            onCheckedChange = { viewModel.toggleNoiseCancellation() }
        )

        Spacer(modifier = Modifier.height(10.dp))

        SettingToggleCard(
            title = "Micrófono Directo TS10 (Audio IA)",
            subtitle = "Graba la cabina directamente sin depender de Google Voice y envía el audio a Gemini (se activa solo si el reconocimiento del sistema falla).",
            checked = preferDirectMic,
            tag = "switch_direct_mic",
            onCheckedChange = { viewModel.togglePreferDirectMic() }
        )

        Spacer(modifier = Modifier.height(10.dp))

        SettingToggleCard(
            title = "Priorizar Reconocimiento de Voz Offline",
            subtitle = "Mejora precisión y velocidad cuando hay señal intermitente en carretera.",
            checked = preferOfflineVoice,
            tag = "switch_offline_voice",
            onCheckedChange = { viewModel.togglePreferOfflineVoice() }
        )

        Spacer(modifier = Modifier.height(10.dp))

        SettingToggleCard(
            title = "Mantener Pantalla Activa al Conducir",
            subtitle = "Evita que la pantalla de la radio se apague durante la ruta.",
            checked = keepScreenOn,
            tag = "switch_keep_screen",
            onCheckedChange = { viewModel.toggleKeepScreenOn() }
        )

        Spacer(modifier = Modifier.height(14.dp))

        // Privacy Local Database Card
        Card(
            colors = CardDefaults.cardColors(containerColor = CockpitSurface),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, CockpitBorder, RoundedCornerShape(16.dp))
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "Base de Datos Local Privada (Room)",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Tus conversaciones, fotos de avatar y muestras de voz residen únicamente dentro de tu radio TS10.",
                    color = TextSecondary,
                    fontSize = 12.sp
                )
                Spacer(modifier = Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { viewModel.clearConversationHistory() },
                        colors = ButtonDefaults.buttonColors(containerColor = CockpitSurfaceElevated),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("clear_history_button")
                    ) {
                        Text(
                            text = "Borrar Charlas",
                            color = Color.White,
                            fontSize = 12.sp,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Button(
                        onClick = { viewModel.clearAllMemories() },
                        colors = ButtonDefaults.buttonColors(containerColor = CockpitCrimson.copy(alpha = 0.2f)),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("clear_memories_button")
                    ) {
                        Text(
                            text = "Borrar Memoria IA",
                            color = CockpitCrimson,
                            fontSize = 12.sp,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingToggleCard(
    title: String,
    subtitle: String,
    checked: Boolean,
    tag: String,
    onCheckedChange: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = CockpitSurface),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, CockpitBorder, RoundedCornerShape(14.dp))
    ) {
        Row(
            modifier = Modifier
                .padding(14.dp)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                Text(text = title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Spacer(modifier = Modifier.height(2.dp))
                Text(text = subtitle, color = TextSecondary, fontSize = 11.sp)
            }
            Switch(
                checked = checked,
                onCheckedChange = { onCheckedChange() },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = CockpitObsidian,
                    checkedTrackColor = CockpitEmerald
                ),
                modifier = Modifier.testTag(tag)
            )
        }
    }
}
