package com.example.camera

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.util.Log
import android.view.ViewGroup
import android.widget.Toast
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.FlipCameraAndroid
import androidx.compose.material.icons.filled.Image
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.model.ReminderItem
import com.google.mlkit.vision.text.Text
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * CameraX live preview and capture view designed specifically for scanning physical timetables.
 * Features:
 * - Real-time PreviewView with lifecycle binding
 * - High-resolution ImageCapture with rotation compensation
 * - Live Google ML Kit on-device Text Recognition analyzer feedback
 * - Tap-to-focus and metering with visual ring animation
 * - Flash / Torch toggle with status handling
 * - Front / Back camera switching
 * - High-contrast timetable viewfinder framing with corner brackets and guidelines
 * - Instant gallery upload shortcut
 */
@Composable
fun CameraXLiveScannerView(
    onCaptureComplete: (Bitmap, List<ReminderItem>) -> Unit,
    onClose: () -> Unit,
    onPickFromGallery: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val coroutineScope = rememberCoroutineScope()

    var activeCamera by remember { mutableStateOf<Camera?>(null) }
    var previewViewRef by remember { mutableStateOf<PreviewView?>(null) }
    var detectedSlotsCount by remember { mutableIntStateOf(0) }
    var detectedTextSnippet by remember { mutableStateOf("") }
    var liveParsedItems by remember { mutableStateOf<List<ReminderItem>>(emptyList()) }
    var isCapturing by remember { mutableStateOf(false) }
    var isFlashOn by remember { mutableStateOf(false) }
    var hasFlashUnit by remember { mutableStateOf(false) }
    var lensFacing by remember { mutableIntStateOf(CameraSelector.LENS_FACING_BACK) }

    // Tap-to-focus indicator state
    var focusTapOffset by remember { mutableStateOf<Offset?>(null) }

    val cameraExecutor = remember { Executors.newSingleThreadExecutor() }
    val imageCapture = remember {
        ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
            .build()
    }

    DisposableEffect(Unit) {
        onDispose {
            cameraExecutor.shutdown()
        }
    }

    // Toggle torch whenever isFlashOn state changes
    LaunchedEffect(isFlashOn, activeCamera) {
        activeCamera?.let { cam ->
            try {
                if (cam.cameraInfo.hasFlashUnit()) {
                    cam.cameraControl.enableTorch(isFlashOn)
                }
            } catch (e: Exception) {
                Log.e("CameraXScanner", "Failed to toggle torch: ${e.message}")
            }
        }
    }

    // Scanner animation line across viewfinder
    val infiniteTransition = rememberInfiniteTransition(label = "viewfinder_laser")
    val laserProgress by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "laser_progress"
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(previewViewRef, activeCamera) {
                detectTapGestures { offset ->
                    val previewView = previewViewRef ?: return@detectTapGestures
                    val camera = activeCamera ?: return@detectTapGestures

                    // Focus indicator animation
                    focusTapOffset = offset
                    coroutineScope.launch {
                        delay(1200)
                        if (focusTapOffset == offset) {
                            focusTapOffset = null
                        }
                    }

                    // Metering & Focus action
                    try {
                        val factory = previewView.meteringPointFactory
                        val point = factory.createPoint(offset.x, offset.y)
                        val action = FocusMeteringAction.Builder(
                            point,
                            FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE
                        )
                            .setAutoCancelDuration(3, TimeUnit.SECONDS)
                            .build()

                        camera.cameraControl.startFocusAndMetering(action)
                    } catch (e: Exception) {
                        Log.e("CameraXScanner", "Tap to focus error: ${e.message}")
                    }
                }
            }
    ) {
        // 1. CameraX AndroidView Preview
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                val previewView = PreviewView(ctx).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    scaleType = PreviewView.ScaleType.FILL_CENTER
                    implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                }
                previewViewRef = previewView

                val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
                cameraProviderFuture.addListener({
                    val cameraProvider = cameraProviderFuture.get()

                    val preview = Preview.Builder().build().also {
                        it.setSurfaceProvider(previewView.surfaceProvider)
                    }

                    val imageAnalysis = ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_YUV_420_888)
                        .build()

                    val analyzer = TimetableImageAnalyzer(
                        onTextDetected = { visionText: Text, items: List<ReminderItem> ->
                            detectedSlotsCount = items.size
                            liveParsedItems = items
                            detectedTextSnippet = visionText.text.take(90).replace("\n", " • ")
                        },
                        onError = { error ->
                            Log.e("CameraXScanner", "Analyzer error: ${error.message}")
                        }
                    )
                    imageAnalysis.setAnalyzer(cameraExecutor, analyzer)

                    val cameraSelector = CameraSelector.Builder()
                        .requireLensFacing(lensFacing)
                        .build()

                    try {
                        cameraProvider.unbindAll()
                        val camera = cameraProvider.bindToLifecycle(
                            lifecycleOwner,
                            cameraSelector,
                            preview,
                            imageCapture,
                            imageAnalysis
                        )
                        activeCamera = camera
                        hasFlashUnit = camera.cameraInfo.hasFlashUnit()
                        if (hasFlashUnit && isFlashOn) {
                            camera.cameraControl.enableTorch(true)
                        }
                    } catch (exc: Exception) {
                        Log.e("CameraXScanner", "Use case binding failed: ${exc.message}", exc)
                        Toast.makeText(ctx, "Could not initialize camera preview", Toast.LENGTH_SHORT).show()
                    }
                }, ContextCompat.getMainExecutor(ctx))

                previewView
            },
            update = { previewView ->
                // Handle lens facing change or re-binding
                val cameraProviderFuture = ProcessCameraProvider.getInstance(previewView.context)
                cameraProviderFuture.addListener({
                    val cameraProvider = cameraProviderFuture.get()

                    val preview = Preview.Builder().build().also {
                        it.setSurfaceProvider(previewView.surfaceProvider)
                    }

                    val cameraSelector = CameraSelector.Builder()
                        .requireLensFacing(lensFacing)
                        .build()

                    try {
                        cameraProvider.unbindAll()
                        val camera = cameraProvider.bindToLifecycle(
                            lifecycleOwner,
                            cameraSelector,
                            preview,
                            imageCapture
                        )
                        activeCamera = camera
                        hasFlashUnit = camera.cameraInfo.hasFlashUnit()
                    } catch (e: Exception) {
                        Log.e("CameraXScanner", "Update rebind error: ${e.message}")
                    }
                }, ContextCompat.getMainExecutor(previewView.context))
            }
        )

        // 2. Viewfinder Frame with High-Precision Corner Brackets & Timetable Grid
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp, vertical = 80.dp),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(360.dp)
                    .testTag("camera_viewfinder_frame"),
                contentAlignment = Alignment.Center
            ) {
                // Outer semi-translucent backdrop framing
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height
                    val cornerLen = 32.dp.toPx()
                    val strokeW = 4.dp.toPx()
                    val bracketColor = if (detectedSlotsCount > 0) Color(0xFF10B981) else Color(0xFF38BDF8)

                    // Draw 4 L-shaped corner brackets
                    // Top-Left
                    drawLine(bracketColor, Offset(0f, 0f), Offset(cornerLen, 0f), strokeW, StrokeCap.Round)
                    drawLine(bracketColor, Offset(0f, 0f), Offset(0f, cornerLen), strokeW, StrokeCap.Round)

                    // Top-Right
                    drawLine(bracketColor, Offset(w - cornerLen, 0f), Offset(w, 0f), strokeW, StrokeCap.Round)
                    drawLine(bracketColor, Offset(w, 0f), Offset(w, cornerLen), strokeW, StrokeCap.Round)

                    // Bottom-Left
                    drawLine(bracketColor, Offset(0f, h), Offset(cornerLen, h), strokeW, StrokeCap.Round)
                    drawLine(bracketColor, Offset(0f, h - cornerLen), Offset(0f, h), strokeW, StrokeCap.Round)

                    // Bottom-Right
                    drawLine(bracketColor, Offset(w - cornerLen, h), Offset(w, h), strokeW, StrokeCap.Round)
                    drawLine(bracketColor, Offset(w, h - cornerLen), Offset(w, h), strokeW, StrokeCap.Round)

                    // Subtle horizontal timetable row guides (3 dotted or soft rows)
                    val row1Y = h * 0.25f
                    val row2Y = h * 0.50f
                    val row3Y = h * 0.75f
                    val guideColor = Color.White.copy(alpha = 0.15f)

                    drawLine(guideColor, Offset(20f, row1Y), Offset(w - 20f, row1Y), 1.5.dp.toPx())
                    drawLine(guideColor, Offset(20f, row2Y), Offset(w - 20f, row2Y), 1.5.dp.toPx())
                    drawLine(guideColor, Offset(20f, row3Y), Offset(w - 20f, row3Y), 1.5.dp.toPx())
                }

                // Laser scan line animating inside frame
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.92f)
                        .height(2.5.dp)
                        .align(Alignment.TopCenter)
                        .offset(y = (350 * laserProgress).dp)
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    if (detectedSlotsCount > 0) Color(0xFF10B981) else Color(0xFF38BDF8),
                                    Color.Transparent
                                )
                            )
                        )
                )

                // Subtitle tip inside viewfinder
                if (detectedSlotsCount == 0) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color.Black.copy(alpha = 0.45f),
                        modifier = Modifier.padding(16.dp)
                    ) {
                        Text(
                            text = "Align days (Mon–Sun) & class hours inside frame",
                            style = MaterialTheme.typography.labelSmall.copy(
                                color = Color.White.copy(alpha = 0.9f),
                                fontWeight = FontWeight.Medium
                            ),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }

        // 3. Tap-to-focus ring animation
        focusTapOffset?.let { tapPos ->
            Box(
                modifier = Modifier
                    .offset { IntOffset((tapPos.x - 30.dp.toPx()).toInt(), (tapPos.y - 30.dp.toPx()).toInt()) }
                    .size(60.dp)
                    .border(2.dp, Color(0xFFFBBF24), CircleShape)
            )
        }

        // 4. Top Header Bar (Close, Live Detection Pill, Torch Toggle)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 44.dp, start = 16.dp, end = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Close Button
            IconButton(
                onClick = onClose,
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.55f))
                    .testTag("camera_close_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Close Camera",
                    tint = Color.White
                )
            }

            // Real-time Detection Status Pill
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = if (detectedSlotsCount > 0) Color(0xFF065F46).copy(alpha = 0.85f) else Color.Black.copy(alpha = 0.6f),
                border = androidx.compose.foundation.BorderStroke(
                    1.dp,
                    if (detectedSlotsCount > 0) Color(0xFF10B981) else Color.White.copy(alpha = 0.25f)
                ),
                modifier = Modifier.testTag("camera_detection_pill")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.DocumentScanner,
                        contentDescription = null,
                        tint = if (detectedSlotsCount > 0) Color(0xFF34D399) else Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (detectedSlotsCount > 0) {
                            "⚡ $detectedSlotsCount classes detected"
                        } else {
                            "Position timetable"
                        },
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    )
                }
            }

            // Flash / Torch Toggle
            IconButton(
                onClick = {
                    if (hasFlashUnit) {
                        isFlashOn = !isFlashOn
                    } else {
                        Toast.makeText(context, "Flash unavailable on this lens", Toast.LENGTH_SHORT).show()
                    }
                },
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.55f))
                    .testTag("camera_flash_toggle")
            ) {
                Icon(
                    imageVector = if (isFlashOn) Icons.Default.FlashOn else Icons.Default.FlashOff,
                    contentDescription = "Toggle Flash",
                    tint = if (isFlashOn) Color(0xFFFBBF24) else Color.White.copy(alpha = if (hasFlashUnit) 1f else 0.4f)
                )
            }
        }

        // 5. Live Text Preview snippet above bottom bar
        if (detectedTextSnippet.isNotBlank()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 126.dp, start = 20.dp, end = 20.dp),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color.Black.copy(alpha = 0.75f),
                    border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.15f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = Color(0xFF10B981),
                            modifier = Modifier.size(8.dp)
                        ) {}
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = detectedTextSnippet,
                            style = MaterialTheme.typography.bodySmall.copy(
                                color = Color.White.copy(alpha = 0.95f),
                                fontSize = 11.sp
                            ),
                            maxLines = 1
                        )
                    }
                }
            }
        }

        // 6. Bottom Controls: Gallery Shortcut, Tactile Shutter Button, Lens Switcher
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color.Black.copy(alpha = 0.85f),
                            Color.Black
                        )
                    )
                )
                .padding(bottom = 36.dp, start = 28.dp, end = 28.dp, top = 20.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                // A. Gallery Pick Button
                IconButton(
                    onClick = {
                        onPickFromGallery?.invoke()
                    },
                    modifier = Modifier
                        .size(50.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.15f))
                        .testTag("camera_gallery_shortcut")
                ) {
                    Icon(
                        imageVector = Icons.Default.Image,
                        contentDescription = "Pick photo from gallery",
                        tint = Color.White,
                        modifier = Modifier.size(24.dp)
                    )
                }

                // B. Large Primary Shutter Button
                Surface(
                    onClick = {
                        if (isCapturing) return@Surface
                        isCapturing = true

                        imageCapture.takePicture(
                            ContextCompat.getMainExecutor(context),
                            object : ImageCapture.OnImageCapturedCallback() {
                                override fun onCaptureSuccess(imageProxy: ImageProxy) {
                                    val bitmap = imageProxyToBitmap(imageProxy)
                                    imageProxy.close()
                                    isCapturing = false
                                    if (bitmap != null) {
                                        onCaptureComplete(bitmap, liveParsedItems)
                                    } else {
                                        Toast.makeText(context, "Could not process photo. Please retry.", Toast.LENGTH_SHORT).show()
                                    }
                                }

                                override fun onError(exception: ImageCaptureException) {
                                    Log.e("CameraXScanner", "Photo capture error: ${exception.message}", exception)
                                    isCapturing = false
                                    Toast.makeText(context, "Capture failed: ${exception.message}", Toast.LENGTH_SHORT).show()
                                }
                            }
                        )
                    },
                    shape = CircleShape,
                    color = Color.White,
                    modifier = Modifier
                        .size(78.dp)
                        .border(4.dp, MaterialTheme.colorScheme.primary, CircleShape)
                        .testTag("camera_shutter_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (isCapturing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(40.dp),
                                color = MaterialTheme.colorScheme.primary,
                                strokeWidth = 3.5.dp
                            )
                        } else {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(62.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.CameraAlt,
                                        contentDescription = "Take Photo of Timetable",
                                        tint = Color.White,
                                        modifier = Modifier.size(32.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // C. Flip Lens Switcher (Back / Front camera)
                IconButton(
                    onClick = {
                        lensFacing = if (lensFacing == CameraSelector.LENS_FACING_BACK) {
                            CameraSelector.LENS_FACING_FRONT
                        } else {
                            CameraSelector.LENS_FACING_BACK
                        }
                        isFlashOn = false
                    },
                    modifier = Modifier
                        .size(50.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.15f))
                        .testTag("camera_flip_lens_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.FlipCameraAndroid,
                        contentDescription = "Switch Camera Lens",
                        tint = Color.White,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
        }
    }
}

/**
 * Robust conversion of CameraX ImageProxy to an oriented Bitmap.
 */
private fun imageProxyToBitmap(imageProxy: ImageProxy): Bitmap? {
    return try {
        val plane = imageProxy.planes[0]
        val buffer = plane.buffer
        val bytes = ByteArray(buffer.remaining())
        buffer.get(bytes)
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        if (bitmap != null && imageProxy.imageInfo.rotationDegrees != 0) {
            val matrix = Matrix().apply {
                postRotate(imageProxy.imageInfo.rotationDegrees.toFloat())
            }
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        } else {
            bitmap
        }
    } catch (e: Exception) {
        Log.e("CameraXScanner", "Error converting imageProxy to Bitmap: ${e.message}", e)
        null
    }
}
