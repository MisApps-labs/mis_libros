// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

// Reutilizado de BiblioHouse (mismo autor y misma licencia), con estos cambios: solo se leen
// códigos de libros, se respeta el ancho real de cada línea de la cámara (rowStride) y la cámara
// se suelta al cerrar.

package com.ferlagod.mislibros.ui.components

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.ferlagod.mislibros.R
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.NotFoundException
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import java.util.concurrent.Executors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Diálogo modal para escaneo de códigos de barras ISBN en tiempo real.
 * Emplea CameraX y la librería de código abierto ZXing (Apache 2.0, 100% FOSS y apto para F-Droid).
 *
 * Incluye visor animado con haz de luz láser, soporte para linterna (Torch) y feedback háptico.
 *
 * @param onDismiss Callback invocado al cancelar o cerrar el escáner.
 * @param continuous Modo estantería: sigue leyendo tras cada código, sin repetir los ya leídos.
 * @param count Cuántos libros van en modo estantería.
 * @param alreadyScanned Los que ya están en la lista: se avisa, pero no se añaden ni vibran otra vez.
 * @param onBarcodeDetected Callback invocado con el código de barras detectado.
 */
@Composable
fun BarcodeScannerDialog(
    onDismiss: () -> Unit,
    continuous: Boolean = false,
    count: Int = 0,
    alreadyScanned: Set<String> = emptySet(),
    onBarcodeDetected: (String) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    // La cámara se prepara una sola vez: sin esto se quedaría con los valores del principio.
    val currentOnDetected by rememberUpdatedState(onBarcodeDetected)
    val currentScanned by rememberUpdatedState(alreadyScanned)

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.CAMERA
            ) == PackageManager.PERMISSION_GRANTED
        )
    }

    val activity = LocalActivity.current
    var blocked by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { granted ->
            hasCameraPermission = granted
            // Android ya no pregunta después de dos negativas: contesta que no sin enseñar nada.
            blocked = !granted && activity != null && !ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.CAMERA)
        }
    )
    // Al volver de los ajustes del móvil puede que ya haya permiso.
    LifecycleResumeEffect(Unit) {
        hasCameraPermission = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        onPauseOrDispose { }
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) {
            launcher.launch(Manifest.permission.CAMERA)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = Color.Black
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                if (hasCameraPermission) {
                    val session = remember { CameraSession() }
                    val cameraExecutor = remember { Executors.newSingleThreadExecutor() }
                    var cameraControl by remember { mutableStateOf<Camera?>(null) }
                    var isTorchOn by remember { mutableStateOf(false) }
                    var detected by remember { mutableStateOf(false) }
                    // Solo lo toca el hilo del análisis.
                    val scans = remember { ScanSession() }
                    var notice by remember { mutableStateOf<ScanNotice?>(null) }
                    LaunchedEffect(notice) {
                        if (notice != null) { delay(NOTICE_MS); notice = null }
                    }

                    AndroidView(
                        factory = { ctx ->
                            val previewView = PreviewView(ctx)
                            val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
                            cameraProviderFuture.addListener({
                                // El diálogo pudo cerrarse mientras la cámara arrancaba: entonces ya
                                // no hay que encenderla, porque nadie la apagaría.
                                if (session.disposed) return@addListener
                                val cameraProvider = try {
                                    cameraProviderFuture.get()
                                } catch (e: Exception) {
                                    android.util.Log.w("BarcodeScanner", "Cámara no disponible", e)
                                    return@addListener
                                }
                                session.provider = cameraProvider

                                val preview = Preview.Builder().build().also {
                                    it.setSurfaceProvider(previewView.surfaceProvider)
                                }

                                val hints = mapOf<DecodeHintType, Any>(
                                    DecodeHintType.POSSIBLE_FORMATS to listOf(
                                        BarcodeFormat.EAN_13
                                    ),
                                    DecodeHintType.TRY_HARDER to true
                                )
                                val zxingReader = MultiFormatReader().apply { setHints(hints) }

                                val imageAnalysis = ImageAnalysis.Builder()
                                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                                    .build()

                                imageAnalysis.setAnalyzer(cameraExecutor) { imageProxy ->
                                    if (!detected) {
                                        val barcodeResult = decodeZxing(imageProxy, zxingReader)
                                        // El código de un libro empieza por 978 o 979; así se ignora el precio,
                                        // la revista de al lado o el paquete de galletas.
                                        if (barcodeResult != null && isBookCode(barcodeResult) && !detected) {
                                            scans.onCode(barcodeResult, currentScanned, SystemClock.elapsedRealtime())?.let { scan ->
                                                if (scan.isNew) {
                                                    detected = !continuous
                                                    triggerVibration(ctx)
                                                }
                                                ContextCompat.getMainExecutor(ctx).execute {
                                                    if (continuous) notice = scan
                                                    if (scan.isNew) currentOnDetected(barcodeResult)
                                                }
                                            }
                                        }
                                    }
                                    imageProxy.close()
                                }

                                try {
                                    cameraProvider.unbindAll()
                                    val cam = cameraProvider.bindToLifecycle(
                                        lifecycleOwner,
                                        CameraSelector.DEFAULT_BACK_CAMERA,
                                        preview,
                                        imageAnalysis
                                    )
                                    cameraControl = cam
                                } catch (e: Exception) {
                                    android.util.Log.w("BarcodeScanner", "No se pudo abrir la cámara", e)
                                }
                            }, ContextCompat.getMainExecutor(ctx))
                            previewView
                        },
                        modifier = Modifier.fillMaxSize()
                    )

                    DisposableEffect(Unit) {
                        onDispose {
                            // Sin esto la cámara seguiría encendida detrás de la pantalla.
                            session.disposed = true
                            session.provider?.unbindAll()
                            cameraExecutor.shutdown()
                        }
                    }

                    // Viewfinder con marco y animación láser
                    ScannerOverlay(
                        modifier = Modifier.fillMaxSize(),
                        primaryColor = MaterialTheme.colorScheme.primary
                    )

                    // Debajo del recuadro, la ayuda o lo último que se ha leído
                    val scan = notice
                    Box(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(top = 260.dp)
                            .background(if (scan == null) Color.Black.copy(alpha = 0.7f) else MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(20.dp))
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                            .semantics { liveRegion = LiveRegionMode.Polite }
                    ) {
                        Text(
                            text = if (scan == null) stringResource(R.string.apunta_al_codigo_de_barras) else stringResource(if (scan.isNew) R.string.leido_el_codigo else R.string.ya_estaba_en_la_lista, scan.isbn),
                            color = if (scan == null) Color.White else MaterialTheme.colorScheme.onPrimaryContainer,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    if (continuous) Button(onDismiss, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(24.dp).fillMaxWidth().height(50.dp)) {
                        Text(if (count == 0) stringResource(R.string.terminar) else pluralStringResource(R.plurals.terminar_libros, count, count))
                    }

                    // Barra superior de controles: Linterna y Cerrar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.TopCenter)
                            .statusBarsPadding().padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Botón de Linterna (Torch)
                        IconButton(
                            onClick = {
                                val nextState = !isTorchOn
                                cameraControl?.cameraControl?.enableTorch(nextState)
                                isTorchOn = nextState
                            },
                            modifier = Modifier
                                .background(
                                    if (isTorchOn) MaterialTheme.colorScheme.primaryContainer else Color.Black.copy(alpha = 0.5f),
                                    CircleShape
                                )
                        ) {
                            Icon(
                                imageVector = if (isTorchOn) Icons.Default.FlashOn else Icons.Default.FlashOff,
                                contentDescription = stringResource(R.string.linterna),
                                tint = if (isTorchOn) MaterialTheme.colorScheme.primary else Color.White
                            )
                        }

                        Spacer(modifier = Modifier.weight(1f))

                        // Botón de Cerrar
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .background(Color.Black.copy(alpha = 0.5f), CircleShape)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = stringResource(R.string.cerrar),
                                tint = Color.White
                            )
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Default.QrCodeScanner,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(64.dp)
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = stringResource(R.string.para_leer_el_codigo_hace),
                            color = Color.White,
                            fontWeight = FontWeight.Medium,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Button(onClick = { launcher.launch(Manifest.permission.CAMERA) }) {
                            Text(stringResource(R.string.permitir_la_camara))
                        }
                        if (blocked) TextButton(onClick = {
                            context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
                        }) {
                            Text(stringResource(R.string.abrir_los_ajustes_de_la), color = Color.White)
                        }
                    }

                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .statusBarsPadding().padding(16.dp)
                            .background(Color.Black.copy(alpha = 0.5f), CircleShape)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = stringResource(R.string.cerrar),
                            tint = Color.White
                        )
                    }
                }
            }
        }
    }
}

/** Lo que dura el aviso del último código. */
private const val NOTICE_MS = 2_500L

/** Lo que hay que saber al cerrar. Solo se toca desde el hilo principal. */
private class CameraSession {
    var provider: ProcessCameraProvider? = null
    var disposed = false
}

/**
 * Dibuja el visor del escáner con fondo oscurecido, esquinas acentuadas y haz láser animado.
 */
@Composable
private fun ScannerOverlay(
    modifier: Modifier = Modifier,
    primaryColor: Color
) {
    val infiniteTransition = rememberInfiniteTransition(label = "laser_transition")
    val laserProgress by infiniteTransition.animateFloat(
        initialValue = 0.05f,
        targetValue = 0.95f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "laser_pos"
    )

    Canvas(modifier = modifier) {
        val boxWidth = 290.dp.toPx()
        val boxHeight = 180.dp.toPx()
        val left = (size.width - boxWidth) / 2f
        val top = (size.height - boxHeight) / 2f
        val right = left + boxWidth
        val bottom = top + boxHeight
        val cornerLength = 26.dp.toPx()
        val cornerStroke = 4.dp.toPx()
        val cornerRadius = 16.dp.toPx()

        // 1. Marco exterior redondeado sutil
        drawRoundRect(
            color = Color.White.copy(alpha = 0.25f),
            topLeft = Offset(left, top),
            size = Size(boxWidth, boxHeight),
            cornerRadius = CornerRadius(cornerRadius, cornerRadius),
            style = Stroke(width = 1.5.dp.toPx())
        )

        // 2. Esquinas destacadas en color primario
        // Superior Izquierda
        drawLine(primaryColor, Offset(left, top + cornerLength), Offset(left, top + cornerRadius), cornerStroke)
        drawLine(primaryColor, Offset(left + cornerRadius, top), Offset(left + cornerLength, top), cornerStroke)

        // Superior Derecha
        drawLine(primaryColor, Offset(right, top + cornerLength), Offset(right, top + cornerRadius), cornerStroke)
        drawLine(primaryColor, Offset(right - cornerRadius, top), Offset(right - cornerLength, top), cornerStroke)

        // Inferior Izquierda
        drawLine(primaryColor, Offset(left, bottom - cornerLength), Offset(left, bottom - cornerRadius), cornerStroke)
        drawLine(primaryColor, Offset(left + cornerRadius, bottom), Offset(left + cornerLength, bottom), cornerStroke)

        // Inferior Derecha
        drawLine(primaryColor, Offset(right, bottom - cornerLength), Offset(right, bottom - cornerRadius), cornerStroke)
        drawLine(primaryColor, Offset(right - cornerRadius, bottom), Offset(right - cornerLength, bottom), cornerStroke)

        // 3. Haz láser animado con gradiente
        val laserY = top + (boxHeight * laserProgress)
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    primaryColor.copy(alpha = 0f),
                    primaryColor.copy(alpha = 0.85f),
                    primaryColor.copy(alpha = 0f)
                ),
                startY = laserY - 14.dp.toPx(),
                endY = laserY + 14.dp.toPx()
            ),
            topLeft = Offset(left + 8.dp.toPx(), laserY - 14.dp.toPx()),
            size = Size(boxWidth - 16.dp.toPx(), 28.dp.toPx())
        )

        // Línea central brillante del láser
        drawLine(
            color = primaryColor,
            start = Offset(left + 6.dp.toPx(), laserY),
            end = Offset(right - 6.dp.toPx(), laserY),
            strokeWidth = 2.dp.toPx()
        )
    }
}

/**
 * Decodifica una imagen en formato YUV proveniente de CameraX mediante ZXing.
 */
private fun decodeZxing(imageProxy: ImageProxy, reader: MultiFormatReader): String? {
    return try {
        val plane = imageProxy.planes[0]
        val buffer = plane.buffer
        val bytes = ByteArray(buffer.remaining())
        buffer.get(bytes)

        // Cada línea puede traer relleno al final; el ancho real de la línea es rowStride.
        val width = plane.rowStride
        val height = bytes.size / width
        val rotation = imageProxy.imageInfo.rotationDegrees

        val (rotatedBytes, rotWidth, rotHeight) = rotateYUV(bytes, width, height, rotation)

        val source = PlanarYUVLuminanceSource(
            rotatedBytes,
            rotWidth,
            rotHeight,
            0,
            0,
            rotWidth,
            rotHeight,
            false
        )
        val bitmap = BinaryBitmap(HybridBinarizer(source))
        val result = reader.decodeWithState(bitmap)
        result.text
    } catch (_: NotFoundException) {
        null
    } catch (_: Exception) {
        null
    } finally {
        reader.reset()
    }
}

/**
 * Rota el búfer Y de luminancia según la orientación del sensor de la cámara.
 */
private fun rotateYUV(data: ByteArray, width: Int, height: Int, rotation: Int): Triple<ByteArray, Int, Int> {
    return when (rotation) {
        90 -> {
            val rotated = ByteArray(width * height)
            var i = 0
            for (x in 0 until width) {
                for (y in height - 1 downTo 0) {
                    rotated[i++] = data[y * width + x]
                }
            }
            Triple(rotated, height, width)
        }
        180 -> {
            val rotated = ByteArray(width * height)
            var i = 0
            for (idx in width * height - 1 downTo 0) {
                rotated[i++] = data[idx]
            }
            Triple(rotated, width, height)
        }
        270 -> {
            val rotated = ByteArray(width * height)
            var i = 0
            for (x in width - 1 downTo 0) {
                for (y in 0 until height) {
                    rotated[i++] = data[y * width + x]
                }
            }
            Triple(rotated, height, width)
        }
        else -> Triple(data, width, height)
    }
}

/**
 * Emite una vibración corta de retroalimentación tras una lectura exitosa.
 */
private fun triggerVibration(context: Context) {
    try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vibratorManager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            vibratorManager?.defaultVibrator?.vibrate(
                VibrationEffect.createOneShot(70, VibrationEffect.DEFAULT_AMPLITUDE)
            )
        } else {
            @Suppress("DEPRECATION")
            val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            @Suppress("DEPRECATION")
            vibrator?.vibrate(70)
        }
    } catch (_: Exception) {}
}

internal fun isBookCode(code: String): Boolean =
    (code.startsWith("978") || code.startsWith("979")) && com.ferlagod.mislibros.util.IsbnUtils.hasValidChecksum(code)
