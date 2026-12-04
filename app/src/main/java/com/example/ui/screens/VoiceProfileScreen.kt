package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.graphics.toColorInt
import coil.compose.AsyncImage
import com.example.ai.AiViewModel
import com.example.ai.PhotoRigData
import com.example.ai.SpriteGenState
import com.example.data.VoiceProfileEntity
import com.example.ui.components.ChromaAvatarHud
import java.io.File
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
fun VoiceProfileScreen(viewModel: AiViewModel) {
    val context = LocalContext.current
    val voiceProfiles by viewModel.voiceProfiles.collectAsState()
    val availableVoices by viewModel.availableVoices.collectAsState()
    val isRecordingSample by viewModel.isRecordingSample.collectAsState()
    val isAnalyzingPhotos by viewModel.isAnalyzingPhotos.collectAsState()
    val analyzedSpecs by viewModel.analyzedSpecs.collectAsState()
    val spriteGenState by viewModel.spriteGenState.collectAsState()
    val photoRigData by viewModel.photoRigData.collectAsState()
    val ttsSpeaking by viewModel.isSpeaking.collectAsState()
    val ttsSpeechEnergy by viewModel.speechEnergy.collectAsState()

    val previewTransition = rememberInfiniteTransition(label = "studioPreviewSpeech")
    val previewPhase by previewTransition.animateFloat(
        initialValue = 0f,
        targetValue = (Math.PI * 8.0).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 4800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "previewSpeechPhase"
    )
    val previewCadenceEnergy = if (ttsSpeaking) {
        ttsSpeechEnergy
    } else {
        val phraseGate = (kotlin.math.sin(previewPhase * 0.35f) + 0.5f).coerceIn(0f, 1.15f)
        val syllable = 0.50f + 0.35f * kotlin.math.sin(previewPhase * 2.1f) + 0.15f * kotlin.math.cos(previewPhase * 3.4f)
        (phraseGate * syllable).coerceIn(0.02f, 0.96f)
    }

    var profileName by remember { mutableStateOf("") }
    var voiceDesc by remember { mutableStateOf("Voz humana natural y expresiva") }
    var pitch by remember { mutableStateOf(1.0f) }
    var speed by remember { mutableStateOf(1.02f) }
    var intonation by remember { mutableStateOf(1.15f) }
    var expressiveness by remember { mutableStateOf(1.3f) }
    var fluidity by remember { mutableStateOf(1.15f) }
    var avatarScale by remember { mutableStateOf(1.0f) }
    var chromaColor by remember { mutableStateOf("#00F0D4") }
    var chromaMode by remember { mutableStateOf("REAL_PHOTO_RIG") }
    var selectedVoiceName by remember { mutableStateOf("") }
    var selectedPhotoUris by remember { mutableStateOf<List<String>>(emptyList()) }
    var voiceSamplePath by remember { mutableStateOf("") }
    var sampleStatus by remember { mutableStateOf("Sin muestra grabada aún") }

    val multiPhotoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 5)
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            selectedPhotoUris = uris.map { it.toString() }
            viewModel.analyzePhotosDeeply(selectedPhotoUris, voiceDesc)
        }
    }

    val recordPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.recordVoiceCloneSample { path, status ->
                voiceSamplePath = path
                sampleStatus = status
            }
        } else {
            sampleStatus = "Se necesita permiso de micrófono para clonar voz."
        }
    }

    val generatedPath = photoRigData?.fullCutoutPath
        ?: (spriteGenState as? SpriteGenState.Success)?.spritePath.orEmpty()
    val rigJson = remember(photoRigData) { photoRigData?.toJson().orEmpty() }

    val previewProfile = VoiceProfileEntity(
        name = profileName.ifBlank { "Vista Previa" },
        pitch = analyzedSpecs?.pitch ?: pitch,
        speed = speed,
        intonation = intonation,
        generatedSpritePath = generatedPath,
        rigMetadataJson = rigJson,
        buildType = analyzedSpecs?.buildType ?: "AVERAGE",
        hairStyle = analyzedSpecs?.hairStyle ?: "SHORT_SIDE",
        facialHair = analyzedSpecs?.facialHair ?: "NONE",
        glasses = analyzedSpecs?.glasses ?: "NONE",
        hatAccessory = analyzedSpecs?.hatAccessory ?: "NONE",
        outfitTop = analyzedSpecs?.outfitTop ?: "JACKET",
        outfitBottom = analyzedSpecs?.outfitBottom ?: "JEANS",
        shoulderRatio = analyzedSpecs?.shoulderRatio ?: 1.0f,
        waistRatio = analyzedSpecs?.waistRatio ?: 0.85f,
        hipRatio = analyzedSpecs?.hipRatio ?: 0.95f,
        headScale = analyzedSpecs?.headScale ?: 1.0f,
        chromaColorHex = chromaColor,
        chromaMode = chromaMode,
        expressiveness = analyzedSpecs?.expressiveness ?: expressiveness,
        fluidity = analyzedSpecs?.fluidity ?: fluidity,
        avatarScale = 0.92f
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CockpitObsidian)
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        Text(
            text = "ESTUDIO PROFUNDO DE AVATAR Y VOZ",
            color = CockpitCyan,
            style = MaterialTheme.typography.titleLarge
        )
        Text(
            text = "Sube una foto de cuerpo entero: la app aísla a esa misma persona real de la foto y anima su cabeza, boca al hablar, parpadeo y brazos gesticulando en croma.",
            color = TextSecondary,
            fontSize = 12.sp
        )

        Spacer(modifier = Modifier.height(14.dp))

        Card(
            colors = CardDefaults.cardColors(containerColor = CockpitSurface),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, CockpitBorder, RoundedCornerShape(16.dp))
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "1. Fotos de Referencia (Cuerpo Entero / Retrato)",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = {
                            multiPhotoLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = CockpitSurfaceElevated),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("pick_avatar_photos_button")
                    ) {
                        Icon(Icons.Default.Image, contentDescription = null, tint = CockpitCyan)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (selectedPhotoUris.isEmpty()) "Elegir Fotos" else "${selectedPhotoUris.size} Foto(s)",
                            color = Color.White,
                            fontSize = 12.sp
                        )
                    }

                    Button(
                        onClick = {
                            viewModel.analyzePhotosDeeply(selectedPhotoUris, voiceDesc)
                        },
                        enabled = selectedPhotoUris.isNotEmpty() && !isAnalyzingPhotos,
                        colors = ButtonDefaults.buttonColors(containerColor = CockpitCyan, contentColor = CockpitObsidian),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("analyze_photos_button")
                    ) {
                        if (isAnalyzingPhotos) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), color = CockpitObsidian, strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Default.AutoAwesome, contentDescription = null)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Animar Foto", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }
                }

                if (selectedPhotoUris.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    val frames = photoRigData?.allFrames().orEmpty()
                    if (frames.isNotEmpty()) {
                        Text(
                            text = "Recortes HD Integrados (${frames.size}/${selectedPhotoUris.size} fotos):",
                            color = CockpitEmerald,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(frames) { frame ->
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    AsyncImage(
                                        model = File(frame.cutoutPath),
                                        contentDescription = "Recorte ${frame.poseCategory}",
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier
                                            .size(64.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(Color(0xFF060B12))
                                            .border(1.5.dp, CockpitEmerald, RoundedCornerShape(12.dp))
                                    )
                                    Text(
                                        text = when (frame.poseCategory) {
                                            "BASE_FULL" -> "Base"
                                            "GESTURING" -> "Gesto"
                                            "PORTRAIT_DETAIL" -> "Rostro"
                                            else -> "Expres."
                                        },
                                        color = TextSecondary,
                                        fontSize = 9.sp
                                    )
                                }
                            }
                        }
                    } else {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(selectedPhotoUris) { uri ->
                                AsyncImage(
                                    model = uri,
                                    contentDescription = "Foto referencia",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(64.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .border(1.5.dp, CockpitCyan, RoundedCornerShape(12.dp))
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Live Full-Body Avatar Preview Box + Deep Gemini 4 Anatomy Readout
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF0A0F18)),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, CockpitCyan.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        ChromaAvatarHud(
                            profile = previewProfile,
                            isSpeaking = ttsSpeaking || previewCadenceEnergy > 0.14f,
                            isListening = false,
                            isThinking = isAnalyzingPhotos,
                            speechEnergy = previewCadenceEnergy,
                            micLevel = 0f,
                            onTap = {
                                viewModel.previewAvatarSpeech(
                                    pitch = analyzedSpecs?.pitch ?: pitch,
                                    speed = speed,
                                    intonation = intonation,
                                    voiceName = selectedVoiceName
                                )
                            },
                            onLongPress = {},
                            onSwipeProfile = {},
                            onAdjustExpressiveness = {}
                        )

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Avatar Cuerpo Completo",
                                color = CockpitCyan,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            when (val sState = spriteGenState) {
                                is SpriteGenState.Loading -> {
                                    Text(
                                        text = "Recortando fondo en HD y generando malla corporal con tus ${selectedPhotoUris.size} foto(s)...",
                                        color = CockpitAmber,
                                        fontSize = 11.sp
                                    )
                                }
                                is SpriteGenState.Success -> {
                                    val count = photoRigData?.photosUsedCount ?: 1
                                    val rigInfo = if (photoRigData?.hasArmRig == true) {
                                        "$count foto(s) fusionadas: malla orgánica continua de cuerpo, brazos, parpadeo y boca."
                                    } else {
                                        "$count foto(s) fusionadas con recorte limpio HD y movimiento orgánico."
                                    }
                                    Text(
                                        text = rigInfo,
                                        color = CockpitEmerald,
                                        fontSize = 11.sp
                                    )
                                }
                                is SpriteGenState.Error -> {
                                    Text(
                                        text = sState.message,
                                        color = CockpitAmber,
                                        fontSize = 10.sp
                                    )
                                }
                                is SpriteGenState.Idle -> {
                                    Text(
                                        text = "Sube hasta 5 fotos (pose normal, sonriendo y gesticulando) para fusionarlas en un avatar vivo.",
                                        color = TextSecondary,
                                        fontSize = 11.sp
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(8.dp))
                            Button(
                                onClick = {
                                    viewModel.previewAvatarSpeech(
                                        pitch = analyzedSpecs?.pitch ?: pitch,
                                        speed = speed,
                                        intonation = intonation,
                                        voiceName = selectedVoiceName
                                    )
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = CockpitSurfaceElevated,
                                    contentColor = CockpitCyan
                                ),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("test_avatar_speech_button")
                            ) {
                                Text(
                                    text = if (ttsSpeaking) "Hablando..." else "Probar Voz y Gestos",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            analyzedSpecs?.let { specs ->
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = "Complexión: ${specs.buildType} · Pelo: ${specs.hairStyle}",
                                    color = Color.White,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "Ropa: ${specs.outfitTop} + ${specs.outfitBottom} · Gafas: ${specs.glasses}",
                                    color = TextSecondary,
                                    fontSize = 10.sp
                                )
                                Text(
                                    text = specs.summary,
                                    color = CockpitCyan,
                                    fontSize = 10.sp
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = "2. Muestra y Clonación de Voz",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
                Spacer(modifier = Modifier.height(8.dp))

                Button(
                    onClick = {
                        val hasMic = ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.RECORD_AUDIO
                        ) == PackageManager.PERMISSION_GRANTED
                        if (hasMic) {
                            viewModel.recordVoiceCloneSample { path, status ->
                                voiceSamplePath = path
                                sampleStatus = status
                            }
                        } else {
                            recordPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    },
                    enabled = !isRecordingSample,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isRecordingSample) CockpitCrimson else CockpitSurfaceElevated
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("record_voice_sample_button")
                ) {
                    Icon(Icons.Default.Mic, contentDescription = null, tint = CockpitCyan)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isRecordingSample) "Grabando muestra (4.5s)..." else "Grabar Muestra Vocal (con ANC)",
                        color = Color.White,
                        fontSize = 12.sp
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(text = sampleStatus, color = CockpitEmerald, fontSize = 11.sp)

                if (availableVoices.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text("Motor Vocal Base:", color = TextSecondary, fontSize = 12.sp)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(availableVoices) { voice ->
                            FilterChip(
                                selected = selectedVoiceName == voice.id,
                                onClick = { selectedVoiceName = voice.id },
                                label = { Text(voice.displayName, fontSize = 11.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = CockpitCyan,
                                    selectedLabelColor = CockpitObsidian
                                )
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(
                    value = profileName,
                    onValueChange = { profileName = it },
                    placeholder = { Text("Nombre del perfil (ej: Copiloto Laura)", color = TextSecondary) },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = CockpitCyan,
                        unfocusedBorderColor = CockpitBorder,
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("profile_name_input"),
                    shape = RoundedCornerShape(10.dp),
                    singleLine = true
                )

                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = voiceDesc,
                    onValueChange = { voiceDesc = it },
                    label = { Text("Estilo de entonación", color = TextSecondary) },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = CockpitCyan,
                        unfocusedBorderColor = CockpitBorder,
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White
                    ),
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    singleLine = true
                )

                Spacer(modifier = Modifier.height(10.dp))
                Text("Tono (Pitch): ${String.format("%.2f", pitch)}x · Velocidad: ${String.format("%.2f", speed)}x", color = Color.White, fontSize = 12.sp)
                Slider(
                    value = pitch,
                    onValueChange = { pitch = it },
                    valueRange = 0.6f..1.6f,
                    colors = SliderDefaults.colors(thumbColor = CockpitCyan, activeTrackColor = CockpitCyan)
                )
                Slider(
                    value = speed,
                    onValueChange = { speed = it },
                    valueRange = 0.7f..1.5f,
                    colors = SliderDefaults.colors(thumbColor = CockpitEmerald, activeTrackColor = CockpitEmerald)
                )

                Text("Expresividad: ${String.format("%.1f", expressiveness)}x · Fluidez: ${String.format("%.1f", fluidity)}x", color = Color.White, fontSize = 12.sp)
                Slider(
                    value = expressiveness,
                    onValueChange = { expressiveness = it },
                    valueRange = 0.4f..2.0f,
                    colors = SliderDefaults.colors(thumbColor = CockpitAmber, activeTrackColor = CockpitAmber)
                )
                Slider(
                    value = fluidity,
                    onValueChange = { fluidity = it },
                    valueRange = 0.5f..2.0f,
                    colors = SliderDefaults.colors(thumbColor = CockpitCyan, activeTrackColor = CockpitCyan)
                )

                Spacer(modifier = Modifier.height(8.dp))
                Text("Estilo Visual Croma:", color = TextSecondary, fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        "REAL_PHOTO_RIG" to "Persona Real Croma",
                        "SILHOUETTE" to "Silueta Real Croma",
                        "NEON_WIRE" to "Neón Wire"
                    ).forEach { (modeKey, label) ->
                        FilterChip(
                            selected = chromaMode == modeKey,
                            onClick = { chromaMode = modeKey },
                            label = { Text(label, fontSize = 11.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = CockpitCyan,
                                selectedLabelColor = CockpitObsidian
                            )
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    listOf("#00F0D4", "#10E88A", "#FFB020", "#FF4D6D", "#3B82F6").forEach { hex ->
                        val c = Color(hex.toColorInt())
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(c)
                                .border(
                                    width = if (chromaColor == hex) 3.dp else 1.dp,
                                    color = if (chromaColor == hex) Color.White else CockpitBorder,
                                    shape = CircleShape
                                )
                                .clickable { chromaColor = hex }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
                Button(
                    onClick = {
                        viewModel.saveAndActivateNewProfile(
                            name = profileName,
                            pitch = analyzedSpecs?.pitch ?: pitch,
                            speed = speed,
                            intonation = intonation,
                            voiceName = selectedVoiceName,
                            voiceSamplePath = voiceSamplePath,
                            sampleDescription = voiceDesc,
                            photoUris = selectedPhotoUris,
                            chromaColorHex = chromaColor,
                            chromaMode = chromaMode,
                            expressiveness = analyzedSpecs?.expressiveness ?: expressiveness,
                            fluidity = analyzedSpecs?.fluidity ?: fluidity,
                            avatarScale = avatarScale
                        )
                        profileName = ""
                        selectedPhotoUris = emptyList()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CockpitCyan, contentColor = CockpitObsidian),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("save_activate_profile_button")
                ) {
                    Text("Guardar y Activar Perfil al Instante", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = "Perfiles Guardados (Toca para Cargar al Instante)",
            color = Color.White,
            style = MaterialTheme.typography.titleMedium
        )
        Spacer(modifier = Modifier.height(8.dp))

        voiceProfiles.forEach { profile ->
            val accentColor = try {
                Color(profile.chromaColorHex.toColorInt())
            } catch (_: Exception) {
                CockpitCyan
            }
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = if (profile.isActive) Color(0xFF10282A) else CockpitSurface
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
                    .border(
                        width = if (profile.isActive) 1.5.dp else 1.dp,
                        color = if (profile.isActive) accentColor else CockpitBorder,
                        shape = RoundedCornerShape(14.dp)
                    )
                    .clickable { viewModel.activateProfile(profile.id) }
            ) {
                Row(
                    modifier = Modifier
                        .padding(12.dp)
                        .fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(CockpitSurfaceElevated)
                                .border(2.dp, accentColor, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            val cutoutModel: Any? = remember(profile.rigMetadataJson, profile.generatedSpritePath, profile.photoUris) {
                                val rigPath = PhotoRigData.fromJson(profile.rigMetadataJson)?.fullCutoutPath
                                when {
                                    !rigPath.isNullOrBlank() && File(rigPath).exists() -> File(rigPath)
                                    profile.generatedSpritePath.isNotBlank() && File(profile.generatedSpritePath).exists() -> File(profile.generatedSpritePath)
                                    else -> profile.photoUriList().firstOrNull()
                                }
                            }
                            if (cutoutModel != null) {
                                AsyncImage(
                                    model = cutoutModel,
                                    contentDescription = profile.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Icon(Icons.Default.Person, contentDescription = null, tint = accentColor)
                            }
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(text = profile.name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                if (profile.isActive) {
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Icon(Icons.Default.CheckCircle, contentDescription = "Activo", tint = CockpitEmerald, modifier = Modifier.size(15.dp))
                                }
                            }
                            Text(
                                text = "${profile.buildType} · ${profile.hairStyle} · ${profile.outfitTop}",
                                color = TextSecondary,
                                fontSize = 11.sp
                            )
                            Text(
                                text = profile.characterSummary,
                                color = accentColor,
                                fontSize = 10.sp
                            )
                        }
                    }
                    if (voiceProfiles.size > 1) {
                        IconButton(onClick = { viewModel.deleteProfile(profile.id) }) {
                            Icon(Icons.Default.Delete, contentDescription = "Eliminar perfil", tint = TextSecondary)
                        }
                    }
                }
            }
        }
    }
}
