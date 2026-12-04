package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ai.AiViewModel
import com.example.ui.components.ChromaAvatarHud

@Composable
fun DashboardScreen(viewModel: AiViewModel) {
    val conversations by viewModel.conversations.collectAsState()
    val voiceProfiles by viewModel.voiceProfiles.collectAsState()
    val avatarState by viewModel.avatarState.collectAsState()
    val chromaColor by viewModel.chromaColorHex.collectAsState()
    val noiseCancellation by viewModel.noiseCancellationEnabled.collectAsState()

    val activePhotoUri = voiceProfiles.firstOrNull()?.photoUri.orEmpty()

    var inputQuery by remember { mutableStateOf("") }

    Box(modifier = Modifier.fillMaxSize().background(Color(0xFF0F111A))) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp)
        ) {
            // Top TS10 Car Head Unit Header Status Bar
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFF1A1D2B)),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp).fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "TS10 CAR RADIO ASSISTANT",
                            color = Color(0xFF00FFCC),
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                        Text(
                            text = if (noiseCancellation) "🔇 Cancelación de Ruido Activa (Cabina)" else "🔊 Audio Estándar",
                            color = Color.LightGray,
                            fontSize = 11.sp
                        )
                    }
                    Button(
                        onClick = { viewModel.toggleNoiseCancellation() },
                        colors = ButtonDefaults.buttonColors(containerColor = if (noiseCancellation) Color(0xFF00AA77) else Color.DarkGray),
                        modifier = Modifier.height(36.dp)
                    ) {
                        Text(if (noiseCancellation) "ANC ON" else "ANC OFF", fontSize = 11.sp)
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Car Quick Control Action Grid
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CarControlButton(
                    title = "Radio FM",
                    icon = Icons.Default.Radio,
                    modifier = Modifier.weight(1f)
                ) {
                    viewModel.sendCommand("Reproducir radio FM y música local")
                }
                CarControlButton(
                    title = "Volumen +",
                    icon = Icons.Default.VolumeUp,
                    modifier = Modifier.weight(1f)
                ) {
                    viewModel.sendCommand("Subir volumen del sistema")
                }
                CarControlButton(
                    title = "Navegar Casa",
                    icon = Icons.Default.Navigation,
                    modifier = Modifier.weight(1f)
                ) {
                    viewModel.sendCommand("Navegar a casa con mapas")
                }
                CarControlButton(
                    title = "Comando Voz",
                    icon = Icons.Default.Mic,
                    modifier = Modifier.weight(1f)
                ) {
                    viewModel.sendCommand("Estado del coche y diagnóstico general")
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Conversation / Memory List
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFF161925)),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f).fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp).fillMaxSize()) {
                    Text(
                        text = "Memoria de Interacciones y Autoaprendizaje",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    LazyColumn(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(conversations) { conv ->
                            val isUser = conv.role == "user"
                            Card(
                                colors = CardDefaults.cardColors(
                                    containerColor = if (isUser) Color(0xFF22283A) else Color(0xFF1E332D)
                                ),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = if (isUser) "Conductor" else "Asistente TS10",
                                            color = if (isUser) Color(0xFF8AB4F8) else Color(0xFF00FFCC),
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 11.sp
                                        )
                                        if (conv.isOffline) {
                                            Text(
                                                text = "OFFLINE",
                                                color = Color.Yellow,
                                                fontSize = 9.sp
                                            )
                                        }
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

            Spacer(modifier = Modifier.height(8.dp))

            // Voice Command Input Box
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = inputQuery,
                    onValueChange = { inputQuery = it },
                    placeholder = { Text("Ej: 'Sube el volumen', 'Pon música'...", color = Color.Gray) },
                    modifier = Modifier.weight(1f).height(56.dp),
                    shape = RoundedCornerShape(28.dp),
                    singleLine = true
                )
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    onClick = {
                        if (inputQuery.isNotBlank()) {
                            viewModel.sendCommand(inputQuery)
                            inputQuery = ""
                        }
                    },
                    shape = RoundedCornerShape(28.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF00FFCC)),
                    modifier = Modifier.height(56.dp)
                ) {
                    Icon(Icons.Default.Mic, contentDescription = "Enviar", tint = Color.Black)
                }
            }
        }

        // Bottom-Right Floating Animated Chroma Silhouette Avatar HUD with active photo
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(24.dp)
        ) {
            ChromaAvatarHud(
                avatarState = avatarState,
                chromaHex = chromaColor,
                photoUri = activePhotoUri
            )
        }
    }
}

@Composable
fun CarControlButton(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Button(
        onClick = onClick,
        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF22283A)),
        shape = RoundedCornerShape(12.dp),
        modifier = modifier.height(60.dp)
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, contentDescription = title, tint = Color(0xFF00FFCC), modifier = Modifier.size(22.dp))
            Spacer(modifier = Modifier.height(2.dp))
            Text(title, color = Color.White, fontSize = 10.sp, maxLines = 1)
        }
    }
}
