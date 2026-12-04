package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ai.AiViewModel
import com.example.ui.theme.CockpitAmber
import com.example.ui.theme.CockpitBorder
import com.example.ui.theme.CockpitCyan
import com.example.ui.theme.CockpitEmerald
import com.example.ui.theme.CockpitObsidian
import com.example.ui.theme.CockpitSurface
import com.example.ui.theme.CockpitSurfaceElevated
import com.example.ui.theme.TextSecondary

@Composable
fun MemoryScreen(viewModel: AiViewModel) {
    val memories by viewModel.memories.collectAsState()
    val commandLogs by viewModel.commandLogs.collectAsState()
    val activeProfile by viewModel.activeProfile.collectAsState()

    var newFactInput by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CockpitObsidian)
            .padding(16.dp)
    ) {
        Text(
            text = "MEMORIA Y AUTOAPRENDIZAJE LOCAL",
            color = CockpitCyan,
            style = MaterialTheme.typography.titleLarge
        )
        Text(
            text = "Guardado 100% en tu base de datos local Room. Cada charla adapta el tono, preferencias y rutas del copiloto.",
            color = TextSecondary,
            fontSize = 12.sp
        )

        Spacer(modifier = Modifier.height(12.dp))

        // Learning Metrics Strip
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MetricTile(
                label = "Aprendizaje Vocal",
                value = "${activeProfile?.learningScore?.toInt() ?: 90}%",
                accent = CockpitEmerald,
                modifier = Modifier.weight(1f)
            )
            MetricTile(
                label = "Recuerdos Activos",
                value = "${memories.size}",
                accent = CockpitCyan,
                modifier = Modifier.weight(1f)
            )
            MetricTile(
                label = "Órdenes TS10",
                value = "${commandLogs.size}",
                accent = CockpitAmber,
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = newFactInput,
                onValueChange = { newFactInput = it },
                placeholder = { Text("Ej: 'Prefiero evitar peajes y escuchar rock'...", color = TextSecondary, fontSize = 12.sp) },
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
                    .testTag("memory_fact_input"),
                shape = RoundedCornerShape(14.dp),
                singleLine = true
            )
            FilledIconButton(
                onClick = {
                    if (newFactInput.isNotBlank()) {
                        viewModel.sendCommand("Recuerda que $newFactInput")
                        newFactInput = ""
                    }
                },
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = CockpitCyan,
                    contentColor = CockpitObsidian
                ),
                modifier = Modifier
                    .size(52.dp)
                    .testTag("add_memory_button")
            ) {
                Icon(Icons.Default.Add, contentDescription = "Guardar recuerdo")
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (memories.isEmpty()) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = CockpitSurface),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(Icons.Default.Psychology, contentDescription = null, tint = CockpitCyan, modifier = Modifier.size(34.dp))
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "Aún no hay recuerdos guardados.",
                                color = Color.White,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Habla con Gemini 4 o di 'Recuerda que...' para que aprenda tus rutas, música y gustos.",
                                color = TextSecondary,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            } else {
                items(memories, key = { it.id }) { mem ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = CockpitSurface),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, CockpitBorder, RoundedCornerShape(12.dp))
                    ) {
                        Row(
                            modifier = Modifier
                                .padding(12.dp)
                                .fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${mem.category} · ${mem.memoryKey}",
                                    color = CockpitCyan,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(text = mem.memoryValue, color = Color.White, fontSize = 13.sp)
                            }
                            IconButton(onClick = { viewModel.deleteMemory(mem.id) }) {
                                Icon(Icons.Default.Delete, contentDescription = "Borrar recuerdo", tint = TextSecondary)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricTile(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = CockpitSurfaceElevated),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier.border(1.dp, CockpitBorder, RoundedCornerShape(14.dp))
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Text(text = value, color = accent, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            Text(text = label, color = TextSecondary, fontSize = 10.sp)
        }
    }
}
