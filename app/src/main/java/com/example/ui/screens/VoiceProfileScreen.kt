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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.graphics.toColorInt
import coil.compose.AsyncImage
import com.example.ai.AiViewModel
import com.example.ai.AvatarGenState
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VoiceProfileScreen(viewModel: AiViewModel) {
    val context = LocalContext.current
    val voiceProfiles by viewModel.voiceProfiles.collectAsState()
    val availableVoices by viewModel.availableVoices.collectAsState()
    val isRecordingSample by viewModel.isRecordingSample.collectAsState()
    val isAnalyzingVoiceSample by viewModel.isAnalyzingVoiceSample.collectAsState()
    val isAnalyzingPhotos by viewModel.isAnalyzingPhotos.collectAsState()
    val analyzedSpecs by viewModel.analyzedSpecs.collectAsState()
    val avatarGenState by viewModel.avatarGenState.collectAsState()
    val ttsSpeaking by viewModel.isSpeaking.collectAsState()
    val isGeneratingAudio by viewModel.isGeneratingAudio.collectAsState()
    val audioGenStatus by viewModel.audioGenStatus.collectAsState()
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
    var chromaMode by remember { mutableStateOf("AI_MOTION_AVATAR") }
    var selectedVoiceName by remember { mutableStateOf("Aoede") }
    var selectedPhotoUris by remember { mutableStateOf<List<String>>(emptyList()) }
    var voiceSamplePath by remember { mutableStateOf("") }
    var sampleStatus by remember { mutableStateOf("Sin muestra grabada aún") }
    var audioErrorNotice by remember { mutableStateOf("") }

    val multiPhotoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 5)
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            val refDir = File(context.filesDir, "ref_photos").apply { mkdirs() }
            val ts = System.currentTimeMillis()
            val localPaths = uris.take(5).mapIndexedNotNull { idx, uri ->
                try {
                    val dest = File(refDir, "ref_${ts}_$idx.jpg")
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        dest.outputStream().use { output -> input.copyTo(output) }
                    }
                    if (dest.exists() && dest.length() > 0L) dest.absolutePath else uri.toString()
                } catch (_: Exception) {
                    uri.toString()
                }
            }
            selectedPhotoUris = localPaths
            viewModel.generateFreeAiAvatarFromPhotos(localPaths, voiceDesc, chromaColor)
        }
    }

    val recordPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.recordVoiceCloneSample(
                onResult = { path, status ->
                    voiceSamplePath = path
                    sampleStatus = status
                },
                onAnalysisReady = { analysis ->
                    selectedVoiceName = analysis.recommendedGeminiVoice
                    pitch = analysis.pitch
                    speed = analysis.speed
                    intonation = analysis.intonation
                    voiceDesc = analysis.styleDescription
                    audioErrorNotice = ""
                }
            )
        } else {
            sampleStatus = "Se necesita permiso de micrófono para clonar voz."
        }
    }

    val avatarSuccess = avatarGenState as? AvatarGenState.Success

    val previewProfile = VoiceProfileEntity(
        name = profileName.ifBlank { "Vista Previa" },
        pitch = analyzedSpecs?.pitch ?: pitch,
        speed = speed,
        intonation = intonation,
        generatedSpritePath = avatarSuccess?.idleFramePath.orEmpty(),
        avatarFramePaths = avatarSuccess?.framePathsPipeDelimited().orEmpty(),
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
            text = "ESTUDIO DE AVATAR IA GRATIS (GEMINI)",
            color = CockpitCyan,
            style = MaterialTheme.typography.titleLarge
        )
        Text(
            text = "Sube hasta 5 fotos sin pagar ni configurar claves: Gemini sintetiza 4 fotogramas de estudio de esa misma persona hablando, gesticulando y parpadeando.",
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
                    text = "1. Fotos de Referencia (hasta 5 fotos)",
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
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                        modifier = Modifier
                            .weight(0.95f)
                            .heightIn(min = 48.dp)
                            .testTag("pick_avatar_photos_button")
                    ) {
                        Icon(
                            Icons.Default.Image,
                            contentDescription = null,
                            tint = CockpitCyan,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (selectedPhotoUris.isEmpty()) "Elegir Fotos" else "${selectedPhotoUris.size} Foto(s)",
                            color = Color.White,
                            fontSize = 12.sp,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Button(
                        onClick = {
                            viewModel.generateFreeAiAvatarFromPhotos(selectedPhotoUris, voiceDesc, chromaColor)
                        },
                        enabled = selectedPhotoUris.isNotEmpty() && !isAnalyzingPhotos,
                        colors = ButtonDefaults.buttonColors(containerColor = CockpitCyan, contentColor = CockpitObsidian),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        modifier = Modifier
                            .weight(1.25f)
                            .heightIn(min = 48.dp)
                            .testTag("generate_video_avatar_button")
                    ) {
                        if (isAnalyzingPhotos) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), color = CockpitObsidian, strokeWidth = 2.dp)
                        } else {
                            Icon(
                                Icons.Default.Videocam,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Generar Avatar IA",
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                if (avatarSuccess != null) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "Fotogramas IA generados (${avatarSuccess.photosUsedCount} foto(s) de referencia):",
                        color = CockpitEmerald,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    val labeledFrames = listOf(
                        "Base" to avatarSuccess.idleFramePath,
                        "Habla" to avatarSuccess.talkMidFramePath,
                        "Gestos" to avatarSuccess.talkHighFramePath,
                        "Parpadeo" to avatarSuccess.blinkFramePath
                    ).filter { it.second.isNotBlank() }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(labeledFrames) { (label, path) ->
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                AsyncImage(
                                    model = File(path),
                                    contentDescription = label,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(64.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .border(1.5.dp, CockpitEmerald, RoundedCornerShape(12.dp))
                                )
                                Text(text = label, color = TextSecondary, fontSize = 9.sp)
                            }
                        }
                    }
                } else if (selectedPhotoUris.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(selectedPhotoUris) { uri ->
                            val imgModel: Any = if (uri.startsWith("/")) File(uri) else uri
                            AsyncImage(
                                model = imgModel,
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

                Spacer(modifier = Modifier.height(12.dp))

                // Live AI Avatar Preview Box + Generation Progress / Error Readout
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
                                audioErrorNotice = ""
                                viewModel.previewAvatarSpeech(
                                    pitch = analyzedSpecs?.pitch ?: pitch,
                                    speed = speed,
                                    intonation = intonation,
                                    voiceName = selectedVoiceName,
                                    voiceStyle = voiceDesc,
                                    onError = { audioErrorNotice = it }
                                )
                            },
                            onLongPress = {},
                            onSwipeProfile = {},
                            onAdjustExpressiveness = {}
                        )

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Avatar IA Multi-Fotograma",
                                color = CockpitCyan,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            when (val aState = avatarGenState) {
                                is AvatarGenState.Generating -> {
                                    Text(
                                        text = aState.statusMessage,
                                        color = CockpitAmber,
                                        fontSize = 11.sp
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    LinearProgressIndicator(
                                        progress = { aState.progress.coerceIn(0.05f, 1f) },
                                        color = CockpitCyan,
                                        trackColor = CockpitSurfaceElevated,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(6.dp)
                                            .clip(RoundedCornerShape(3.dp))
                                    )
                                }
                                is AvatarGenState.Success -> {
                                    Text(
                                        text = "Secuencia IA generada gratis desde ${aState.photosUsedCount} foto(s) con habla, gestos y parpadeo reales.",
                                        color = CockpitEmerald,
                                        fontSize = 11.sp
                                    )
                                }
                                is AvatarGenState.Error -> {
                                    Text(
                                        text = aState.message,
                                        color = CockpitCrimson,
                                        fontSize = 11.sp
                                    )
                                }
                                is AvatarGenState.Idle -> {
                                    Text(
                                        text = "Sube hasta 5 fotos (cuerpo entero o rostro) y pulsa 'Generar Avatar IA' sin necesidad de clave ni pagos.",
                                        color = TextSecondary,
                                        fontSize = 11.sp
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(8.dp))
                            Button(
                                onClick = {
                                    audioErrorNotice = ""
                                    viewModel.previewAvatarSpeech(
                                        pitch = analyzedSpecs?.pitch ?: pitch,
                                        speed = speed,
                                        intonation = intonation,
                                        voiceName = selectedVoiceName,
                                        voiceStyle = voiceDesc,
                                        onError = { audioErrorNotice = it }
                                    )
                                },
                                enabled = !isGeneratingAudio,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = CockpitSurfaceElevated,
                                    contentColor = CockpitCyan
                                ),
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("test_avatar_speech_button")
                            ) {
                                if (isGeneratingAudio) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        color = CockpitCyan,
                                        strokeWidth = 2.dp
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "Generando audio...",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                } else {
                                    Text(
                                        text = if (ttsSpeaking) "Hablando..." else "Probar Voz IA",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            if (audioErrorNotice.isNotBlank()) {
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = audioErrorNotice,
                                    color = CockpitCrimson,
                                    fontSize = 10.sp
                                )
                            } else if (audioGenStatus.isNotBlank()) {
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = audioGenStatus,
                                    color = CockpitEmerald,
                                    fontSize = 10.sp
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
                            viewModel.recordVoiceCloneSample(
                                onResult = { path, status ->
                                    voiceSamplePath = path
                                    sampleStatus = status
                                },
                                onAnalysisReady = { analysis ->
                                    selectedVoiceName = analysis.recommendedGeminiVoice
                                    pitch = analysis.pitch
                                    speed = analysis.speed
                                    intonation = analysis.intonation
                                    voiceDesc = analysis.styleDescription
                                    audioErrorNotice = ""
                                }
                            )
                        } else {
                            recordPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    },
                    enabled = !isRecordingSample && !isAnalyzingVoiceSample,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isRecordingSample) CockpitCrimson else CockpitSurfaceElevated
                    ),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("record_voice_sample_button")
                ) {
                    if (isAnalyzingVoiceSample) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), color = CockpitCyan, strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Analizando voz con Gemini IA...",
                            color = Color.White,
                            fontSize = 12.sp,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    } else {
                        Icon(Icons.Default.Mic, contentDescription = null, tint = CockpitCyan)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (isRecordingSample) "Grabando muestra (4.5s)..." else "Grabar Muestra Vocal (con ANC)",
                            color = Color.White,
                            fontSize = 12.sp,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = sampleStatus,
                    color = if ("403" in sampleStatus || "error" in sampleStatus.lowercase() || "no se pudo" in sampleStatus.lowercase()) CockpitCrimson else CockpitEmerald,
                    fontSize = 11.sp
                )

                Spacer(modifier = Modifier.height(8.dp))
                Button(
                    onClick = {
                        audioErrorNotice = ""
                        viewModel.previewAvatarSpeech(
                            pitch = pitch,
                            speed = speed,
                            intonation = intonation,
                            voiceName = selectedVoiceName,
                            voiceStyle = voiceDesc,
                            sampleText = "Hola, esta es una prueba de audio generada con Gemini usando la voz y el estilo vocal seleccionados para tu copiloto.",
                            onError = { audioErrorNotice = it }
                        )
                    },
                    enabled = !isGeneratingAudio && !isRecordingSample,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CockpitCyan.copy(alpha = 0.16f),
                        contentColor = CockpitCyan
                    ),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("generate_voice_audio_button")
                ) {
                    Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isGeneratingAudio) "Sintetizando audio con Gemini..." else "Generar Audio con esta Voz IA",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }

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
                    placeholder = { Text("Ej: Copiloto Laura", color = TextSecondary) },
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
                Text("Estilo Visual del HUD:", color = TextSecondary, fontSize = 12.sp)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        "AI_MOTION_AVATAR" to "Avatar IA Real",
                        "SILHOUETTE" to "Silueta",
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
                    enabled = !isAnalyzingPhotos,
                    colors = ButtonDefaults.buttonColors(containerColor = CockpitCyan, contentColor = CockpitObsidian),
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .testTag("save_activate_profile_button")
                ) {
                    Text(
                        text = if (isAnalyzingPhotos) "Generando Avatar IA..." else "Guardar y Activar Perfil",
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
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
                            val thumbModel: Any? = remember(profile.generatedSpritePath, profile.photoUris) {
                                when {
                                    profile.generatedSpritePath.isNotBlank() && File(profile.generatedSpritePath).exists() ->
                                        File(profile.generatedSpritePath)
                                    else -> profile.photoUriList().firstOrNull()
                                }
                            }
                            if (thumbModel != null) {
                                AsyncImage(
                                    model = thumbModel,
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
                            val modeBadge = if (profile.avatarFramePaths.isNotBlank()) "Avatar IA (${profile.avatarFrameList().size} poses)" else "${profile.buildType} · ${profile.outfitTop}"
                            Text(
                                text = modeBadge,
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
