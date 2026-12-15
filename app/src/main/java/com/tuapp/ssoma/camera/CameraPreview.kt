package com.tuapp.ssoma.camera

import android.graphics.Bitmap
import android.graphics.Matrix
import android.util.Log
import android.util.Size
import androidx.camera.core.AspectRatio
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * [onImage] recibe todos los fotogramas en el hilo de la cámara y debe ser rápido.
 * [onFrameAvailable] corre en otro hilo y solo recibe un fotograma cuando terminó con el anterior.
 */
@Composable
fun CameraPreview(
    modifier: Modifier = Modifier,
    frontal: Boolean = false,
    onImage: ((ImageProxy) -> Unit)? = null,
    onFrameAvailable: ((Bitmap) -> Unit)? = null
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val previewView = remember {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FIT_CENTER
        }
    }
    val frameCallback = rememberUpdatedState(onFrameAvailable)
    val imageCallback = rememberUpdatedState(onImage)

    DisposableEffect(lifecycleOwner, frontal) {
        val analysisExecutor = Executors.newSingleThreadExecutor()
        val frameExecutor = Executors.newSingleThreadExecutor()
        val procesando = AtomicBoolean(false)
        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
        var liberar: (() -> Unit)? = null
        var descartado = false

        cameraProviderFuture.addListener({
            // La pantalla se cerró antes de que la cámara estuviera lista
            if (descartado) return@addListener
            try {
                val cameraProvider = cameraProviderFuture.get()

                // Vista previa y análisis en 4:3 para que las cajas calcen con la imagen
                val preview = Preview.Builder()
                    .setResolutionSelector(
                        ResolutionSelector.Builder()
                            .setAspectRatioStrategy(CUATRO_TERCIOS)
                            .build()
                    )
                    .build()
                preview.setSurfaceProvider(previewView.surfaceProvider)

                // 1280x960: con 640x480 los rostros a pocos metros no alcanzan para reconocerlos
                val imageAnalysis = ImageAnalysis.Builder()
                    .setResolutionSelector(
                        ResolutionSelector.Builder()
                            .setAspectRatioStrategy(CUATRO_TERCIOS)
                            .setResolutionStrategy(
                                ResolutionStrategy(
                                    Size(1280, 960),
                                    ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER
                                )
                            )
                            .build()
                    )
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()

                imageAnalysis.setAnalyzer(analysisExecutor) { imageProxy ->
                    try {
                        imageCallback.value?.invoke(imageProxy)
                        val callback = frameCallback.value
                        if (callback != null && procesando.compareAndSet(false, true)) {
                            val frame = try {
                                imageProxy.aBitmapVertical()
                            } catch (e: Exception) {
                                procesando.set(false)
                                throw e
                            }
                            frameExecutor.execute {
                                try {
                                    callback(frame)
                                } catch (e: Exception) {
                                    Log.e(TAG, "Error al analizar el fotograma", e)
                                } finally {
                                    procesando.set(false)
                                }
                            }
                        }
                    } catch (e: Exception) {
                        Log.e(TAG, "Error al leer el fotograma", e)
                    } finally {
                        imageProxy.close()
                    }
                }

                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(
                    lifecycleOwner,
                    if (frontal) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA,
                    preview,
                    imageAnalysis
                )
                // Solo los casos de uso propios: otra pantalla puede haber abierto ya la cámara
                liberar = { cameraProvider.unbind(preview, imageAnalysis) }
            } catch (e: Exception) {
                Log.e(TAG, "No se pudo abrir la cámara", e)
            }
        }, ContextCompat.getMainExecutor(context))

        onDispose {
            descartado = true
            liberar?.invoke()
            analysisExecutor.shutdown()
            frameExecutor.shutdown()
        }
    }

    AndroidView(
        factory = { previewView },
        modifier = modifier.fillMaxSize()
    )
}

private fun ImageProxy.aBitmapVertical(): Bitmap {
    val bmp = toBitmap()
    val rotation = imageInfo.rotationDegrees
    if (rotation == 0) return bmp
    val matrix = Matrix().apply { postRotate(rotation.toFloat()) }
    return Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, matrix, true)
}

private const val TAG = "CameraPreview"

private val CUATRO_TERCIOS =
    AspectRatioStrategy(AspectRatio.RATIO_4_3, AspectRatioStrategy.FALLBACK_RULE_AUTO)
