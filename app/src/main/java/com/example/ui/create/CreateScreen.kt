package com.example.ui.create

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.data.ReelCategory
import com.example.ui.components.ReelVideoPlayer
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.NeonCrimson
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.SurfaceDark
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CreateScreen(
    onPublishReel: (
        caption: String,
        hashtags: String,
        videoUri: String,
        soundTitle: String,
        category: ReelCategory,
        onDone: () -> Unit,
    ) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var selectedVideoUri by remember { mutableStateOf<String?>(null) }
    var isCameraMode by remember { mutableStateOf(false) }
    var isImportingVideo by remember { mutableStateOf(false) }
    var isPublishing by remember { mutableStateOf(false) }
    var statusError by remember { mutableStateOf<String?>(null) }

    var caption by remember { mutableStateOf("") }
    var hashtags by remember { mutableStateOf("#vibereel #shortfilm") }
    var soundTitle by remember { mutableStateOf("Original Audio") }
    var selectedCategory by remember { mutableStateOf(ReelCategory.FOR_YOU) }

    var hasCameraPermissions by remember {
        mutableStateOf(hasRecordPermissions(context))
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val granted = grants[Manifest.permission.CAMERA] == true &&
            grants[Manifest.permission.RECORD_AUDIO] == true
        hasCameraPermissions = granted
        if (granted) {
            isCameraMode = true
            statusError = null
        } else {
            statusError = "Camera & microphone permissions are required to record. You can still pick a video from your gallery."
        }
    }

    // Zero-permission Android Photo Picker (Google Play compliant)
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            isImportingVideo = true
            statusError = null
            scope.launch {
                val copied = copyPickedVideoToInternalStorage(context, uri)
                isImportingVideo = false
                if (copied != null) {
                    selectedVideoUri = copied
                    isCameraMode = false
                } else {
                    statusError = "Could not import selected video. Please try another clip."
                }
            }
        }
    }

    if (isCameraMode && hasCameraPermissions) {
        CameraCaptureStage(
            onVideoRecorded = { recordedUri ->
                selectedVideoUri = recordedUri
                isCameraMode = false
            },
            onClose = { isCameraMode = false },
        )
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBlack)
            .windowInsetsPadding(WindowInsets.statusBars)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp)
            .widthIn(max = 580.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = stringResource(R.string.create_title),
            style = MaterialTheme.typography.headlineMedium,
            color = TextPrimary,
        )

        if (!statusError.isNullOrBlank()) {
            Surface(
                color = NeonCrimson.copy(alpha = 0.14f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = statusError.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFFFF8FA3),
                    modifier = Modifier.padding(12.dp),
                )
            }
        }

        // Video preview or source selector
        if (selectedVideoUri != null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(9f / 12f)
                    .clip(RoundedCornerShape(22.dp))
                    .border(1.dp, BorderSubtle, RoundedCornerShape(22.dp)),
            ) {
                ReelVideoPlayer(
                    videoUri = selectedVideoUri.orEmpty(),
                    isActive = true,
                    isPausedByUser = false,
                    isMuted = false,
                    backdropTopHex = 0xFF28102A,
                    backdropBottomHex = 0xFF0A0A0F,
                    modifier = Modifier.fillMaxSize(),
                )

                Surface(
                    color = Color(0xAA0A0A0F),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(12.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = NeonCyan,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = "Clip ready",
                            style = MaterialTheme.typography.labelMedium,
                            color = TextPrimary,
                        )
                    }
                }

                IconButton(
                    onClick = { selectedVideoUri = null },
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(Color(0x990A0A0F)),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Remove selected video",
                        tint = TextPrimary,
                    )
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(SurfaceDark)
                    .border(1.dp, BorderSubtle, RoundedCornerShape(22.dp))
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(NeonCrimson.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Videocam,
                        contentDescription = null,
                        tint = NeonCrimson,
                        modifier = Modifier.size(32.dp),
                    )
                }

                Text(
                    text = "Add a vertical video clip",
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                )
                Text(
                    text = "Pick any clip from your device gallery or record live with CameraX.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )

                if (isImportingVideo) {
                    CircularProgressIndicator(color = NeonCyan, modifier = Modifier.size(28.dp))
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Button(
                            onClick = {
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                                )
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = NeonCrimson,
                                contentColor = TextPrimary,
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("pick_video_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PhotoLibrary,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Gallery",
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }

                        OutlinedButton(
                            onClick = {
                                if (hasCameraPermissions) {
                                    isCameraMode = true
                                } else {
                                    permissionLauncher.launch(
                                        arrayOf(
                                            Manifest.permission.CAMERA,
                                            Manifest.permission.RECORD_AUDIO,
                                        )
                                    )
                                }
                            },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("record_video_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Videocam,
                                contentDescription = null,
                                tint = NeonCyan,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Record",
                                style = MaterialTheme.typography.labelLarge,
                                color = TextPrimary,
                            )
                        }
                    }
                }
            }
        }

        // Caption & metadata form
        OutlinedTextField(
            value = caption,
            onValueChange = { if (it.length <= 220) caption = it },
            label = { Text("Caption (${caption.length}/220)") },
            placeholder = { Text("Describe what happens in your reel…", color = TextMuted) },
            minLines = 2,
            maxLines = 4,
            shape = RoundedCornerShape(14.dp),
            colors = createFieldColors(),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("create_caption_input"),
        )

        OutlinedTextField(
            value = hashtags,
            onValueChange = { if (it.length <= 120) hashtags = it },
            label = { Text("Hashtags") },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            colors = createFieldColors(),
            modifier = Modifier.fillMaxWidth(),
        )

        OutlinedTextField(
            value = soundTitle,
            onValueChange = { if (it.length <= 80) soundTitle = it },
            label = { Text("Audio Track") },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            colors = createFieldColors(),
            modifier = Modifier.fillMaxWidth(),
        )

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "Category",
                style = MaterialTheme.typography.titleSmall,
                color = TextSecondary,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ReelCategory.entries.forEach { cat ->
                    val selected = cat == selectedCategory
                    FilterChip(
                        selected = selected,
                        onClick = { selectedCategory = cat },
                        label = { Text(cat.label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = NeonCyan,
                            selectedLabelColor = ObsidianBlack,
                            containerColor = SurfaceDark,
                            labelColor = TextSecondary,
                        ),
                    )
                }
            }
        }

        val canPublish = selectedVideoUri != null && caption.trim().isNotEmpty() && !isPublishing
        Button(
            onClick = {
                val uri = selectedVideoUri ?: return@Button
                isPublishing = true
                onPublishReel(
                    caption.trim(),
                    hashtags.trim(),
                    uri,
                    soundTitle.trim().ifEmpty { "Original Audio" },
                    selectedCategory,
                ) {
                    isPublishing = false
                    selectedVideoUri = null
                    caption = ""
                }
            },
            enabled = canPublish,
            colors = ButtonDefaults.buttonColors(
                containerColor = NeonCrimson,
                contentColor = TextPrimary,
                disabledContainerColor = SurfaceElevated,
                disabledContentColor = TextMuted,
            ),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .testTag("publish_reel_button"),
        ) {
            if (isPublishing) {
                CircularProgressIndicator(
                    color = TextPrimary,
                    strokeWidth = 2.5.dp,
                    modifier = Modifier.size(22.dp),
                )
            } else {
                Text(
                    text = stringResource(R.string.create_publish),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
    }
}

@Composable
private fun CameraCaptureStage(
    onVideoRecorded: (String) -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var useFrontCamera by remember { mutableStateOf(false) }
    var videoCapture by remember { mutableStateOf<VideoCapture<Recorder>?>(null) }
    var activeRecording by remember { mutableStateOf<Recording?>(null) }
    var isRecording by remember { mutableStateOf(false) }
    var elapsedSeconds by remember { mutableIntStateOf(0) }
    var cameraError by remember { mutableStateOf<String?>(null) }

    val previewView = remember(context) { PreviewView(context) }

    LaunchedEffect(isRecording) {
        if (isRecording) {
            elapsedSeconds = 0
            while (isRecording) {
                delay(1000L)
                elapsedSeconds += 1
            }
        }
    }

    DisposableEffect(useFrontCamera, lifecycleOwner) {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
        val executor = ContextCompat.getMainExecutor(context)

        cameraProviderFuture.addListener({
            try {
                val cameraProvider = cameraProviderFuture.get()
                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }
                val recorder = Recorder.Builder()
                    .setQualitySelector(QualitySelector.from(Quality.HD))
                    .build()
                val capture = VideoCapture.withOutput(recorder)
                val selector = if (useFrontCamera) {
                    CameraSelector.DEFAULT_FRONT_CAMERA
                } else {
                    CameraSelector.DEFAULT_BACK_CAMERA
                }
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(lifecycleOwner, selector, preview, capture)
                videoCapture = capture
                cameraError = null
            } catch (e: Exception) {
                Log.e("CameraX", "Camera binding failed", e)
                cameraError = "Camera unavailable on this device. Use Gallery to pick a video."
            }
        }, executor)

        onDispose {
            activeRecording?.stop()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBlack)
    ) {
        AndroidView(
            factory = { previewView },
            modifier = Modifier.fillMaxSize(),
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = {
                    activeRecording?.stop()
                    onClose()
                },
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(Color(0x880A0A0F)),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Close camera",
                    tint = TextPrimary,
                )
            }

            if (isRecording) {
                Surface(
                    color = NeonCrimson,
                    shape = RoundedCornerShape(16.dp),
                ) {
                    Text(
                        text = String.format("REC %02d:%02d", elapsedSeconds / 60, elapsedSeconds % 60),
                        style = MaterialTheme.typography.labelLarge,
                        color = TextPrimary,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }

            IconButton(
                onClick = { if (!isRecording) useFrontCamera = !useFrontCamera },
                enabled = !isRecording,
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(Color(0x880A0A0F)),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Cameraswitch,
                    contentDescription = "Flip camera",
                    tint = TextPrimary,
                )
            }
        }

        if (cameraError != null) {
            Surface(
                color = SurfaceDark,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp),
            ) {
                Text(
                    text = cameraError.orEmpty(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextPrimary,
                    modifier = Modifier.padding(16.dp),
                )
            }
        }

        // Record / Stop button
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 36.dp)
                .size(78.dp)
                .clip(CircleShape)
                .border(4.dp, TextPrimary, CircleShape)
                .background(Color(0x440A0A0F))
                .clickable(enabled = videoCapture != null) {
                    val capture = videoCapture ?: return@clickable
                    if (isRecording) {
                        activeRecording?.stop()
                        activeRecording = null
                        isRecording = false
                    } else {
                        val reelsDir = File(context.filesDir, "reels").apply { mkdirs() }
                        val outFile = File(reelsDir, "cam_${UUID.randomUUID()}.mp4")
                        val outputOptions = FileOutputOptions.Builder(outFile).build()
                        val hasAudio = ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.RECORD_AUDIO
                        ) == PackageManager.PERMISSION_GRANTED

                        val pending = capture.output.prepareRecording(context, outputOptions).apply {
                            if (hasAudio) {
                                @Suppress("MissingPermission")
                                withAudioEnabled()
                            }
                        }

                        isRecording = true
                        activeRecording = pending.start(ContextCompat.getMainExecutor(context)) { event ->
                            if (event is VideoRecordEvent.Finalize) {
                                isRecording = false
                                if (!event.hasError()) {
                                    onVideoRecorded(Uri.fromFile(outFile).toString())
                                } else {
                                    cameraError = "Recording failed (${event.error})."
                                }
                            }
                        }
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = if (isRecording) Icons.Rounded.Stop else Icons.Rounded.FiberManualRecord,
                contentDescription = if (isRecording) "Stop recording" else "Start recording",
                tint = NeonCrimson,
                modifier = Modifier.size(if (isRecording) 34.dp else 54.dp),
            )
        }
    }
}

@Composable
private fun createFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = NeonCyan,
    unfocusedBorderColor = BorderSubtle,
    focusedContainerColor = SurfaceDark,
    unfocusedContainerColor = SurfaceDark,
    focusedTextColor = TextPrimary,
    unfocusedTextColor = TextPrimary,
    focusedLabelColor = NeonCyan,
    unfocusedLabelColor = TextSecondary,
)

private fun hasRecordPermissions(context: Context): Boolean {
    val cam = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
        PackageManager.PERMISSION_GRANTED
    val mic = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
        PackageManager.PERMISSION_GRANTED
    return cam && mic
}

private suspend fun copyPickedVideoToInternalStorage(context: Context, sourceUri: Uri): String? =
    withContext(Dispatchers.IO) {
        try {
            val reelsDir = File(context.filesDir, "reels").apply { mkdirs() }
            val destFile = File(reelsDir, "pick_${UUID.randomUUID()}.mp4")
            context.contentResolver.openInputStream(sourceUri)?.use { input ->
                destFile.outputStream().use { output ->
                    input.copyTo(output)
                }
            } ?: return@withContext null
            Uri.fromFile(destFile).toString()
        } catch (e: Exception) {
            Log.e("CreateScreen", "Failed to copy picked video", e)
            null
        }
    }
