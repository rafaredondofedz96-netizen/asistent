package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.ai.AiViewModel
import com.example.ai.UiState
import com.example.ui.components.ChromaAvatarHud
import com.example.ui.theme.CockpitAmber
import com.example.ui.theme.CockpitBorder
import com.example.ui.theme.CockpitCrimson
import com.example.ui.theme.CockpitCyan
import com.example.ui.theme.CockpitEmerald
import com.example.ui.theme.CockpitObsidian
import com.example.ui.theme.CockpitSurface
import com.example.ui.theme.CockpitSurfaceElevated
import com.example.ui.theme.TextSecondary

@Composable
fun DashboardScreen(viewModel: AiViewModel) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsState()
    val conversations by viewModel.conversations.collectAsState()
    val activeProfile by viewModel.activeProfile.collectAsState()
    val noiseCancellation by viewModel.noiseCancellationEnabled.collectAsState()
    val isSpeaking by viewModel.isSpeaking.collectAsState()
    val isListening by viewModel.isListening.collectAsState()
    val isDirectAudioMode by viewModel.isDirectAudioMode.collectAsState()
    val speechEnergy by viewModel.speechEnergy.collectAsState()
    val micLevel by viewModel.micLevel.collectAsState()
    val lastVoiceStatus by viewModel.lastVoiceStatus.collectAsState()

    var inputQuery by remember { mutableStateOf("") }
    var showQuickTune by remember { mutableStateOf(false) }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.startVoiceListening()
        } else {
            viewModel.reportVoiceStatus("Permiso de micrófono denegado en la radio.")
        }
    }

    fun triggerVoiceAction() {
        if (isListening) {
            viewModel.stopVoiceListening()
        } else {
            val hasMic = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            if (hasMic) {
                viewModel.startVoiceListening()
            } else {
                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(CockpitObsidian, Color(0xFF0B111E))
                )
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp)
        ) {
            // Cockpit Telemetry Header
            Card(
                colors = CardDefaults.cardColors(containerColor = CockpitSurface),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, CockpitBorder, RoundedCornerShape(16.dp))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "TS10 GEMINI 4",
                                color = CockpitCyan,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(CockpitSurfaceElevated)
                                    .clickable { viewModel.cycleActiveProfile() }
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                                    .testTag("cycle_profile_chip")
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        Icons.Default.Person,
                                        contentDescription = "Perfil activo",
                                        tint = CockpitEmerald,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "${activeProfile?.name ?: "Copiloto"} · ${activeProfile?.learningScore?.toInt() ?: 90}% IA",
                                        color = Color.White,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = lastVoiceStatus,
                            color = TextSecondary,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilledIconButton(
                            onClick = { showQuickTune = !showQuickTune },
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = if (showQuickTune) CockpitCyan else CockpitSurfaceElevated,
                                contentColor = if (showQuickTune) CockpitObsidian else Color.White
                            ),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("quick_tune_button")
                        ) {
                            Icon(Icons.Default.Tune, contentDescription = "Ajuste en directo")
                        }

                        Button(
                            onClick = { viewModel.toggleNoiseCancellation() },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (noiseCancellation) CockpitEmerald else CockpitSurfaceElevated,
                                contentColor = if (noiseCancellation) CockpitObsidian else Color.White
                            ),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("anc_toggle_button")
                        ) {
                            Text(
                                text = if (noiseCancellation) "ANC ON" else "ANC OFF",
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp
                            )
                        }
                    }
                }
            }

            // Real-time Session Quick-Tune Bar (expressiveness, fluidity, scale)
            AnimatedVisibility(visible = showQuickTune) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = CockpitSurfaceElevated),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                        .border(1.dp, CockpitCyan.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
                ) {
                    val curr = activeProfile
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = "Ajuste en Vivo del Avatar (o di 'más expresividad' / 'color verde')",
                            color = CockpitCyan,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Expresividad: ${String.format("%.1f", curr?.expressiveness ?: 1.2f)}x", color = Color.White, fontSize = 11.sp)
                                Slider(
                                    value = curr?.expressiveness ?: 1.2f,
                                    onValueChange = { viewModel.updateActiveProfileParams(expressiveness = it) },
                                    valueRange = 0.3f..2.0f,
                                    colors = SliderDefaults.colors(thumbColor = CockpitCyan, activeTrackColor = CockpitCyan)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Fluidez: ${String.format("%.1f", curr?.fluidity ?: 1.1f)}x", color = Color.White, fontSize = 11.sp)
                                Slider(
                                    value = curr?.fluidity ?: 1.1f,
                                    onValueChange = { viewModel.updateActiveProfileParams(fluidity = it) },
                                    valueRange = 0.3f..2.0f,
                                    colors = SliderDefaults.colors(thumbColor = CockpitEmerald, activeTrackColor = CockpitEmerald)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Tamaño: ${String.format("%.1f", curr?.avatarScale ?: 1.0f)}x", color = Color.White, fontSize = 11.sp)
                                Slider(
                                    value = curr?.avatarScale ?: 1.0f,
                                    onValueChange = { viewModel.updateActiveProfileParams(avatarScale = it) },
                                    valueRange = 0.6f..1.5f,
                                    colors = SliderDefaults.colors(thumbColor = CockpitAmber, activeTrackColor = CockpitAmber)
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Quick TS10 Car Control Buttons (real Android actions, >=48dp touch targets)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CarControlButton(
                    title = "Radio / Play",
                    icon = Icons.Default.Radio,
                    tag = "btn_radio_play",
                    modifier = Modifier.weight(1f)
                ) {
                    viewModel.sendCommand("Pon la radio")
                }
                CarControlButton(
                    title = "Volumen +",
                    icon = Icons.AutoMirrored.Filled.VolumeUp,
                    tag = "btn_volume_up",
                    modifier = Modifier.weight(1f)
                ) {
                    viewModel.sendCommand("Sube el volumen")
                }
                CarControlButton(
                    title = "Ir a Casa",
                    icon = Icons.Default.Navigation,
                    tag = "btn_nav_home",
                    modifier = Modifier.weight(1f)
                ) {
                    viewModel.sendCommand("Navega a casa")
                }
                CarControlButton(
                    title = "Llamar BT",
                    icon = Icons.Default.Call,
                    tag = "btn_call_bt",
                    modifier = Modifier.weight(1f)
                ) {
                    viewModel.sendCommand("Abrir teléfono bluetooth")
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Mic RMS meter when listening
            if (isListening) {
                LinearProgressIndicator(
                    progress = { micLevel.coerceIn(0.05f, 1f) },
                    color = CockpitCyan,
                    trackColor = CockpitSurfaceElevated,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(3.dp))
                )
                Spacer(modifier = Modifier.height(6.dp))
            }

            // Live Conversation & Self-Learning Memory Feed
            Card(
                colors = CardDefaults.cardColors(containerColor = CockpitSurface),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .border(1.dp, CockpitBorder, RoundedCornerShape(16.dp))
            ) {
                Column(
                    modifier = Modifier
                        .padding(12.dp)
                        .fillMaxSize()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Asistente en Directo · Autoaprendizaje Local",
                            color = Color.White,
                            style = MaterialTheme.typography.titleMedium,
                            fontSize = 14.sp
                        )
                        if (uiState is UiState.Loading || uiState is UiState.Streaming) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Default.GraphicEq,
                                    contentDescription = null,
                                    tint = CockpitCyan,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Gemini 4", color = CockpitCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    // Live streaming bubble or error notice
                    when (val state = uiState) {
                        is UiState.Streaming -> {
                            Card(
                                colors = CardDefaults.cardColors(containerColor = Color(0xFF132D2E)),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 8.dp)
                            ) {
                                Text(
                                    text = state.text,
                                    color = CockpitCyan,
                                    fontSize = 14.sp,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }
                        is UiState.Error -> {
                            Card(
                                colors = CardDefaults.cardColors(containerColor = CockpitCrimson.copy(alpha = 0.18f)),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 8.dp)
                            ) {
                                Text(
                                    text = state.message,
                                    color = CockpitCrimson,
                                    fontSize = 12.sp,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }
                        else -> Unit
                    }

                    if (conversations.isEmpty()) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(
                                    Icons.Default.Mic,
                                    contentDescription = null,
                                    tint = CockpitCyan.copy(alpha = 0.65f),
                                    modifier = Modifier.size(38.dp)
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = "Toca el micrófono o al avatar para hablar sin manos",
                                    color = Color.White,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.sp
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "Prueba: \"Sube el volumen\", \"Cambia al perfil noche\", \"Recuerda que prefiero rutas sin peajes\"",
                                    color = TextSecondary,
                                    fontSize = 11.sp
                                )
                            }
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            contentPadding = PaddingValues(end = 118.dp, bottom = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(conversations, key = { it.id }) { conv ->
                                val isUser = conv.role == "user"
                                Card(
                                    colors = CardDefaults.cardColors(
                                        containerColor = if (isUser) CockpitSurfaceElevated else Color(0xFF10282A)
                                    ),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(10.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = if (isUser) "Conductor" else "TS10 Gemini",
                                                color = if (isUser) Color(0xFF8AB4F8) else CockpitCyan,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 11.sp
                                            )
                                            Text(
                                                text = if (conv.isOffline) "OFFLINE" else "GEMINI 4",
                                                color = if (conv.isOffline) CockpitAmber else CockpitEmerald,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 9.sp
                                            )
                                        }
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = conv.message,
                                            color = Color.White,
                                            fontSize = 13.sp
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Bottom Hands-Free Voice & Command Input Bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledIconButton(
                    onClick = { triggerVoiceAction() },
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = if (isListening) CockpitCrimson else CockpitCyan,
                        contentColor = CockpitObsidian
                    ),
                    modifier = Modifier
                        .size(54.dp)
                        .testTag("handsfree_mic_button")
                ) {
                    Icon(
                        imageVector = if (isListening) Icons.Default.MicOff else Icons.Default.Mic,
                        contentDescription = when {
                            isListening && isDirectAudioMode -> "Enviar audio grabado"
                            isListening -> "Detener escucha"
                            else -> "Hablar por voz"
                        }
                    )
                }

                OutlinedTextField(
                    value = inputQuery,
                    onValueChange = { inputQuery = it },
                    placeholder = { Text("Comando de voz o texto...", color = TextSecondary, fontSize = 13.sp) },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = CockpitCyan,
                        unfocusedBorderColor = CockpitBorder,
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedContainerColor = CockpitSurface,
                        unfocusedContainerColor = CockpitSurface
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("command_text_input"),
                    shape = RoundedCornerShape(26.dp),
                    singleLine = true
                )

                FilledIconButton(
                    onClick = {
                        if (inputQuery.isNotBlank()) {
                            viewModel.sendCommand(inputQuery)
                            inputQuery = ""
                        }
                    },
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = CockpitSurfaceElevated,
                        contentColor = CockpitCyan
                    ),
                    modifier = Modifier
                        .size(54.dp)
                        .testTag("send_command_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Enviar comando")
                }
            }
        }

        // Bottom-Right Floating Full-Body Chroma Silhouette Avatar HUD (transparent chroma overlay)
        ChromaAvatarHud(
            profile = activeProfile,
            isSpeaking = isSpeaking,
            isListening = isListening,
            isThinking = uiState is UiState.Loading,
            speechEnergy = speechEnergy,
            micLevel = micLevel,
            onTap = { triggerVoiceAction() },
            onLongPress = { showQuickTune = !showQuickTune },
            onSwipeProfile = { viewModel.cycleActiveProfile() },
            onAdjustExpressiveness = { delta ->
                val currentExp = activeProfile?.expressiveness ?: 1.2f
                viewModel.updateActiveProfileParams(expressiveness = currentExp + delta)
            },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 10.dp, bottom = 76.dp)
        )
    }
}

@Composable
fun CarControlButton(
    title: String,
    icon: ImageVector,
    tag: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Button(
        onClick = onClick,
        colors = ButtonDefaults.buttonColors(containerColor = CockpitSurfaceElevated),
        shape = RoundedCornerShape(14.dp),
        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
        modifier = modifier
            .height(62.dp)
            .border(1.dp, CockpitBorder, RoundedCornerShape(14.dp))
            .testTag(tag)
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, contentDescription = title, tint = CockpitCyan, modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.height(3.dp))
            Text(title, color = Color.White, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
