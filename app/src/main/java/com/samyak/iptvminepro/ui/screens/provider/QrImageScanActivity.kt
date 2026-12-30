package com.samyak.iptvminepro.ui.screens.provider

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.RectF
import android.media.ExifInterface
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.Result
import com.google.zxing.client.android.Intents
import com.google.zxing.common.GlobalHistogramBinarizer
import com.google.zxing.common.HybridBinarizer
import com.samyak.iptvminepro.ui.theme.IPTVMineProTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min

private data class DecodedQrResult(
    val text: String,
    /** Normalized QR bounding box in [0f, 1f] relative to the decoded bitmap. */
    val normalizedBounds: RectF
)

private enum class ImageScanState {
    SCANNING,
    ZOOMING_LOCKED,
    FAILED
}

private val EaseOutStrong = CubicBezierEasing(0.23f, 1f, 0.32f, 1f)

class QrImageScanActivity : ComponentActivity() {

    companion object {
        const val EXTRA_IMAGE_URI = "extra_image_uri"

        fun createIntent(context: Context, imageUri: Uri): Intent {
            return Intent(context, QrImageScanActivity::class.java).apply {
                putExtra(EXTRA_IMAGE_URI, imageUri.toString())
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val initialUri = intent.getStringExtra(EXTRA_IMAGE_URI)?.let { Uri.parse(it) }
        if (initialUri == null) {
            setResult(Activity.RESULT_CANCELED)
            finish()
            return
        }

        setContent {
            IPTVMineProTheme {
                var selectedUri by remember { mutableStateOf(initialUri) }

                val pickAnotherLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.PickVisualMedia()
                ) { newUri ->
                    if (newUri != null) {
                        selectedUri = newUri
                    }
                }

                QrImageScanScreen(
                    context = this,
                    imageUri = selectedUri,
                    onBack = {
                        setResult(Activity.RESULT_CANCELED)
                        finish()
                    },
                    onPickAnother = {
                        pickAnotherLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    onQrDecoded = { decodedText ->
                        val resultIntent = Intent().apply {
                            putExtra(Intents.Scan.RESULT, decodedText)
                            putExtra(Intents.Scan.RESULT_FORMAT, BarcodeFormat.QR_CODE.name)
                        }
                        setResult(Activity.RESULT_OK, resultIntent)
                        finish()
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QrImageScanScreen(
    context: Context,
    imageUri: Uri,
    onBack: () -> Unit,
    onPickAnother: () -> Unit,
    onQrDecoded: (String) -> Unit
) {
    val primaryColor = MaterialTheme.colorScheme.primary

    var bitmap by remember(imageUri) { mutableStateOf<Bitmap?>(null) }
    var scanState by remember(imageUri) { mutableStateOf(ImageScanState.SCANNING) }
    var decodedResult by remember(imageUri) { mutableStateOf<DecodedQrResult?>(null) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    var showVerifiedBadge by remember(imageUri) { mutableStateOf(false) }

    val zoomScale = remember(imageUri) { Animatable(1f) }
    val translateX = remember(imageUri) { Animatable(0f) }
    val translateY = remember(imageUri) { Animatable(0f) }
    val bracketProgress = remember(imageUri) { Animatable(0f) }
    val lockedLaserProgress = remember(imageUri) { Animatable(0f) }

    val infiniteTransition = rememberInfiniteTransition(label = "qrScanSweep")
    val idleSweep by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "idleLaserSweep"
    )

    // Decode bitmap & QR code off the main thread
    LaunchedEffect(imageUri) {
        scanState = ImageScanState.SCANNING
        decodedResult = null
        showVerifiedBadge = false
        zoomScale.snapTo(1f)
        translateX.snapTo(0f)
        translateY.snapTo(0f)
        bracketProgress.snapTo(0f)
        lockedLaserProgress.snapTo(0f)

        val loaded = withContext(Dispatchers.IO) {
            loadOrientedBitmap(context, imageUri, maxDimension = 1600)
        }
        bitmap = loaded
        if (loaded == null) {
            scanState = ImageScanState.FAILED
            return@LaunchedEffect
        }

        // Brief minimum scan sweep so the user sees the card being scanned
        val startMs = System.currentTimeMillis()
        val result = withContext(Dispatchers.IO) {
            decodeQrFromBitmap(loaded)
        }
        val elapsed = System.currentTimeMillis() - startMs
        if (elapsed < 450L) {
            delay(450L - elapsed)
        }

        if (result == null) {
            scanState = ImageScanState.FAILED
        } else {
            decodedResult = result
            scanState = ImageScanState.ZOOMING_LOCKED
        }
    }

    // Play zoom-into-QR + tightening brackets + laser sweep animation, then return decoded payload
    LaunchedEffect(scanState, decodedResult, containerSize, bitmap) {
        val result = decodedResult ?: return@LaunchedEffect
        val bmp = bitmap ?: return@LaunchedEffect
        if (scanState != ImageScanState.ZOOMING_LOCKED) return@LaunchedEffect
        if (containerSize.width <= 0 || containerSize.height <= 0) return@LaunchedEffect

        val cw = containerSize.width.toFloat()
        val ch = containerSize.height.toFloat()
        val bw = bmp.width.toFloat()
        val bh = bmp.height.toFloat()

        val fitScale = min(cw / bw, ch / bh)
        val drawW = bw * fitScale
        val drawH = bh * fitScale
        val offsetX = (cw - drawW) / 2f
        val offsetY = (ch - drawH) / 2f

        val nb = result.normalizedBounds
        val qrCenterX = offsetX + ((nb.left + nb.right) / 2f) * drawW
        val qrCenterY = offsetY + ((nb.top + nb.bottom) / 2f) * drawH
        val qrW = (nb.right - nb.left) * drawW
        val qrH = (nb.bottom - nb.top) * drawH
        val qrMaxSide = max(qrW, qrH).coerceAtLeast(32f)

        val targetScale = ((min(cw, ch) * 0.62f) / qrMaxSide).coerceIn(1.35f, 3.0f)
        val targetTx = (cw / 2f - qrCenterX) * targetScale
        val targetTy = (ch / 2f - qrCenterY) * targetScale

        val zoomJob = launch {
            zoomScale.animateTo(targetScale, tween(durationMillis = 520, easing = EaseOutStrong))
        }
        val txJob = launch {
            translateX.animateTo(targetTx, tween(durationMillis = 520, easing = EaseOutStrong))
        }
        val tyJob = launch {
            translateY.animateTo(targetTy, tween(durationMillis = 520, easing = EaseOutStrong))
        }
        val bracketJob = launch {
            bracketProgress.animateTo(1f, spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow))
        }

        zoomJob.join()
        txJob.join()
        tyJob.join()
        bracketJob.join()

        // Run a crisp scanning sweep across the zoomed QR code
        lockedLaserProgress.snapTo(0f)
        lockedLaserProgress.animateTo(1f, tween(durationMillis = 520, easing = LinearEasing))
        showVerifiedBadge = true
        delay(420L)
        onQrDecoded(result.text)
    }

    val targetFrameSide = remember(decodedResult, bitmap, containerSize) {
        val result = decodedResult
        val bmp = bitmap
        if (result == null || bmp == null || containerSize.width == 0 || containerSize.height == 0) {
            min(containerSize.width, containerSize.height) * 0.72f
        } else {
            val cw = containerSize.width.toFloat()
            val ch = containerSize.height.toFloat()
            val fitScale = min(cw / bmp.width.toFloat(), ch / bmp.height.toFloat())
            val drawW = bmp.width.toFloat() * fitScale
            val drawH = bmp.height.toFloat() * fitScale
            val nb = result.normalizedBounds
            val qrMaxSide = max((nb.right - nb.left) * drawW, (nb.bottom - nb.top) * drawH).coerceAtLeast(32f)
            val s = ((min(cw, ch) * 0.62f) / qrMaxSide).coerceIn(1.35f, 3.0f)
            (qrMaxSide * s * 1.06f).coerceIn(min(cw, ch) * 0.42f, min(cw, ch) * 0.82f)
        }
    }

    Scaffold(
        containerColor = Color(0xFF0B1117),
        topBar = {
            TopAppBar(
                title = { Text("Scan QR Image") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                },
                actions = {
                    IconButton(onClick = onPickAnother) {
                        Icon(
                            imageVector = Icons.Outlined.PhotoLibrary,
                            contentDescription = "Choose another image"
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    titleContentColor = MaterialTheme.colorScheme.onPrimary,
                    navigationIconContentColor = MaterialTheme.colorScheme.onPrimary,
                    actionIconContentColor = MaterialTheme.colorScheme.onPrimary
                )
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(horizontal = 20.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Animated Card Scan Stage
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color(0xFF111827))
                    .onSizeChanged { containerSize = it },
                contentAlignment = Alignment.Center
            ) {
                val bmp = bitmap
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "Selected QR code card",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                scaleX = zoomScale.value
                                scaleY = zoomScale.value
                                this.translationX = translateX.value
                                this.translationY = translateY.value
                            }
                    )
                }

                // Dim vignette outside the locked QR region + corner brackets + scanning laser
                if (containerSize.width > 0 && containerSize.height > 0) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val cw = size.width
                        val ch = size.height
                        val idleSide = min(cw, ch) * 0.84f
                        val frameSide = idleSide + (targetFrameSide - idleSide) * bracketProgress.value
                        val frameLeft = (cw - frameSide) / 2f
                        val frameTop = (ch - frameSide) / 2f
                        val frameRectSize = Size(frameSide, frameSide)

                        // Soft dark scrim around the frame when zooming in
                        val scrimAlpha = if (scanState == ImageScanState.ZOOMING_LOCKED) {
                            0.52f * bracketProgress.value
                        } else {
                            0.18f
                        }
                        if (scrimAlpha > 0f) {
                            val scrimColor = Color.Black.copy(alpha = scrimAlpha)
                            drawRect(scrimColor, Offset.Zero, Size(cw, frameTop))
                            drawRect(scrimColor, Offset(0f, frameTop + frameSide), Size(cw, ch - (frameTop + frameSide)))
                            drawRect(scrimColor, Offset(0f, frameTop), Size(frameLeft, frameSide))
                            drawRect(scrimColor, Offset(frameLeft + frameSide, frameTop), Size(cw - (frameLeft + frameSide), frameSide))
                        }

                        // Corner viewfinder brackets
                        val bracketColor = when (scanState) {
                            ImageScanState.FAILED -> Color(0xFFEF4444)
                            ImageScanState.ZOOMING_LOCKED -> primaryColor
                            ImageScanState.SCANNING -> Color.White.copy(alpha = 0.9f)
                        }
                        val cornerLen = (frameSide * 0.14f).coerceIn(22f, 46f)
                        val stroke = 5.dp.toPx()

                        // Top-left
                        drawLine(bracketColor, Offset(frameLeft, frameTop + cornerLen), Offset(frameLeft, frameTop), stroke, StrokeCap.Round)
                        drawLine(bracketColor, Offset(frameLeft, frameTop), Offset(frameLeft + cornerLen, frameTop), stroke, StrokeCap.Round)
                        // Top-right
                        drawLine(bracketColor, Offset(frameLeft + frameSide - cornerLen, frameTop), Offset(frameLeft + frameSide, frameTop), stroke, StrokeCap.Round)
                        drawLine(bracketColor, Offset(frameLeft + frameSide, frameTop), Offset(frameLeft + frameSide, frameTop + cornerLen), stroke, StrokeCap.Round)
                        // Bottom-left
                        drawLine(bracketColor, Offset(frameLeft, frameTop + frameSide - cornerLen), Offset(frameLeft, frameTop + frameSide), stroke, StrokeCap.Round)
                        drawLine(bracketColor, Offset(frameLeft, frameTop + frameSide), Offset(frameLeft + cornerLen, frameTop + frameSide), stroke, StrokeCap.Round)
                        // Bottom-right
                        drawLine(bracketColor, Offset(frameLeft + frameSide - cornerLen, frameTop + frameSide), Offset(frameLeft + frameSide, frameTop + frameSide), stroke, StrokeCap.Round)
                        drawLine(bracketColor, Offset(frameLeft + frameSide, frameTop + frameSide - cornerLen), Offset(frameLeft + frameSide, frameTop + frameSide), stroke, StrokeCap.Round)

                        // Scanning laser beam
                        val laserProgress = when {
                            scanState == ImageScanState.SCANNING -> idleSweep
                            scanState == ImageScanState.ZOOMING_LOCKED && !showVerifiedBadge && lockedLaserProgress.value > 0f && lockedLaserProgress.value < 1f -> lockedLaserProgress.value
                            else -> -1f
                        }
                        if (laserProgress >= 0f) {
                            val laserY = frameTop + frameSide * laserProgress
                            val glowHeight = (frameSide * 0.16f).coerceIn(24f, 64f)
                            drawRect(
                                brush = Brush.verticalGradient(
                                    colors = listOf(
                                        Color.Transparent,
                                        primaryColor.copy(alpha = 0.42f),
                                        Color.Transparent
                                    ),
                                    startY = laserY - glowHeight / 2f,
                                    endY = laserY + glowHeight / 2f
                                ),
                                topLeft = Offset(frameLeft + 4f, laserY - glowHeight / 2f),
                                size = Size(frameSide - 8f, glowHeight)
                            )
                            drawLine(
                                color = primaryColor,
                                start = Offset(frameLeft + 6f, laserY),
                                end = Offset(frameLeft + frameSide - 6f, laserY),
                                strokeWidth = 3.dp.toPx(),
                                cap = StrokeCap.Round
                            )
                        }

                        // Subtle frame outline
                        drawRect(
                            color = bracketColor.copy(alpha = 0.25f),
                            topLeft = Offset(frameLeft, frameTop),
                            size = frameRectSize,
                            style = Stroke(width = 1.dp.toPx())
                        )
                    }
                }

                // Centered checkmark lock-on badge once zoom sweep completes
                androidx.compose.animation.AnimatedVisibility(
                    visible = showVerifiedBadge,
                    enter = fadeIn(tween(180, easing = EaseOutStrong)) + scaleIn(
                        initialScale = 0.8f,
                        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium)
                    )
                ) {
                    Surface(
                        shape = CircleShape,
                        color = primaryColor,
                        shadowElevation = 6.dp,
                        modifier = Modifier.size(64.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.CheckCircle,
                                contentDescription = "QR code detected",
                                tint = Color.White,
                                modifier = Modifier.size(38.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Status panel
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = Color(0xFF161F2C),
                border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.08f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    when (scanState) {
                        ImageScanState.SCANNING -> {
                            CircularProgressIndicator(
                                color = primaryColor,
                                strokeWidth = 2.5.dp,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = "Scanning QR code card…",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White
                            )
                        }
                        ImageScanState.ZOOMING_LOCKED -> {
                            Icon(
                                imageVector = Icons.Filled.CheckCircle,
                                contentDescription = null,
                                tint = primaryColor,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = if (showVerifiedBadge) "QR Code Verified — Adding Provider…" else "QR Code Detected — Focusing…",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White
                            )
                        }
                        ImageScanState.FAILED -> {
                            Icon(
                                imageVector = Icons.Outlined.ErrorOutline,
                                contentDescription = null,
                                tint = Color(0xFFEF4444),
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = "No valid QR code found in this image",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Actions
            if (scanState == ImageScanState.FAILED) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedButton(
                        onClick = onBack,
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.28f)),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                    ) {
                        Text("Cancel", color = Color.White)
                    }
                    Button(
                        onClick = onPickAnother,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.PhotoLibrary,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Choose Another")
                    }
                }
            } else {
                OutlinedButton(
                    onClick = onBack,
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.28f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Text("Cancel", color = Color.White)
                }
            }
        }
    }
}

private fun loadOrientedBitmap(context: Context, uri: Uri, maxDimension: Int): Bitmap? {
    return try {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, boundsOpts)
        }
        val origW = boundsOpts.outWidth
        val origH = boundsOpts.outHeight
        if (origW <= 0 || origH <= 0) return null

        var sampleSize = 1
        while (max(origW / sampleSize, origH / sampleSize) > maxDimension) {
            sampleSize *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        } ?: return null

        val orientation = context.contentResolver.openInputStream(uri)?.use { stream ->
            runCatching {
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        } ?: ExifInterface.ORIENTATION_NORMAL

        val rotation = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        if (rotation == 0f) {
            decoded
        } else {
            val matrix = Matrix().apply { postRotate(rotation) }
            val rotated = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
            if (rotated !== decoded) decoded.recycle()
            rotated
        }
    } catch (_: Exception) {
        null
    }
}

private fun decodeQrFromBitmap(bitmap: Bitmap): DecodedQrResult? {
    val width = bitmap.width
    val height = bitmap.height
    val pixels = IntArray(width * height)
    bitmap.getPixels(pixels, 0, width, 0, 0, width, height)

    val source = RGBLuminanceSource(width, height, pixels)
    val baseHints = mapOf(
        DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
        DecodeHintType.TRY_HARDER to true,
        DecodeHintType.CHARACTER_SET to "UTF-8"
    )
    val invertedSource = source.invert()

    val attempts = listOf(
        BinaryBitmap(HybridBinarizer(source)),
        BinaryBitmap(GlobalHistogramBinarizer(source)),
        BinaryBitmap(HybridBinarizer(invertedSource)),
        BinaryBitmap(GlobalHistogramBinarizer(invertedSource))
    )

    val reader = MultiFormatReader()
    reader.setHints(baseHints)
    for (binaryBitmap in attempts) {
        try {
            val result = reader.decodeWithState(binaryBitmap)
            val bounds = computeNormalizedBounds(result, width.toFloat(), height.toFloat())
            return DecodedQrResult(text = result.text, normalizedBounds = bounds)
        } catch (_: Exception) {
            // Try next binarizer / inverted luminance pass
        } finally {
            reader.reset()
        }
    }
    return null
}

private fun computeNormalizedBounds(result: Result, width: Float, height: Float): RectF {
    val points = result.resultPoints
    if (points.isNullOrEmpty()) {
        return RectF(0.2f, 0.2f, 0.8f, 0.8f)
    }

    var minX = Float.MAX_VALUE
    var minY = Float.MAX_VALUE
    var maxX = Float.MIN_VALUE
    var maxY = Float.MIN_VALUE
    for (p in points) {
        if (p == null) continue
        if (p.x < minX) minX = p.x
        if (p.y < minY) minY = p.y
        if (p.x > maxX) maxX = p.x
        if (p.y > maxY) maxY = p.y
    }

    if (minX == Float.MAX_VALUE || maxX <= minX || maxY <= minY) {
        return RectF(0.2f, 0.2f, 0.8f, 0.8f)
    }

    // ZXing QR ResultPoints mark finder pattern centers (inset from edges); expand ~20% per side
    val span = max(maxX - minX, maxY - minY)
    val pad = span * 0.20f
    val left = ((minX - pad) / width).coerceIn(0f, 1f)
    val top = ((minY - pad) / height).coerceIn(0f, 1f)
    val right = ((maxX + pad) / width).coerceIn(0f, 1f)
    val bottom = ((maxY + pad) / height).coerceIn(0f, 1f)
    return RectF(left, top, right, bottom)
}
