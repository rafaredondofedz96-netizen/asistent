package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ai.AiViewModel

@Composable
fun SettingsScreen(viewModel: AiViewModel) {
    val noiseCancellation by viewModel.noiseCancellationEnabled.collectAsState()
    val chromaColor by viewModel.chromaColorHex.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0F111A))
            .padding(16.dp)
    ) {
        Text(
            text = "CONFIGURACIÓN Y PARÁMETROS TS10",
            color = Color(0xFF00FFCC),
            fontWeight = FontWeight.Bold,
            fontSize = 16.sp
        )
        Text(
            text = "Optimización de rendimiento, privacidad local y estilo visual del avatar croma.",
            color = Color.LightGray,
            fontSize = 12.sp
        )

        Spacer(modifier = Modifier.height(16.dp))

        Card(
            colors = CardDefaults.cardColors(containerColor = Color(0xFF1A1D2B)),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(text = "Cancelación de Ruido Activa", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Text(text = "Filtra el ruido del motor y carretera en la cabina del TS10.", color = Color.Gray, fontSize = 11.sp)
                    }
                    Switch(
                        checked = noiseCancellation,
                        onCheckedChange = { viewModel.toggleNoiseCancellation() }
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Card(
            colors = CardDefaults.cardColors(containerColor = Color(0xFF1A1D2B)),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(text = "Color Estilo Chroma Silueta", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Text(text = "Personaliza el color del avatar flotante para máxima visibilidad sin distraer.", color = Color.Gray, fontSize = 11.sp)
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ColorButton(colorHex = "#00FFCC", label = "Cian", current = chromaColor) { viewModel.setChromaColor(it) }
                    ColorButton(colorHex = "#00FF66", label = "Verde", current = chromaColor) { viewModel.setChromaColor(it) }
                    ColorButton(colorHex = "#FF007F", label = "Magenta", current = chromaColor) { viewModel.setChromaColor(it) }
                    ColorButton(colorHex = "#FFD700", label = "Oro", current = chromaColor) { viewModel.setChromaColor(it) }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Card(
            colors = CardDefaults.cardColors(containerColor = Color(0xFF1A1D2B)),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(text = "Base de Datos Local y Privacidad", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Text(text = "Todas las conversaciones, comandos y perfiles de voz se almacenan localmente en Room Database para total privacidad.", color = Color.Gray, fontSize = 11.sp)
                Spacer(modifier = Modifier.height(12.dp))
                Button(
                    onClick = {
                        // Clear history action or export
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF333B52)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Limpiar Memoria de Conversaciones", color = Color.White, fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
fun ColorButton(colorHex: String, label: String, current: String, onClick: (String) -> Unit) {
    val isSelected = colorHex == current
    Button(
        onClick = { onClick(colorHex) },
        colors = ButtonDefaults.buttonColors(
            containerColor = if (isSelected) Color.White else Color(0xFF22283A)
        ),
        modifier = Modifier.height(40.dp)
    ) {
        Text(
            text = label,
            color = if (isSelected) Color.Black else Color.White,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold
        )
    }
}
