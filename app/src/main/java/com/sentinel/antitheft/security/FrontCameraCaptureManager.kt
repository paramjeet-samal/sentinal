package com.sentinel.antitheft.security

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import kotlin.coroutines.resume

sealed class CaptureOutcome {
    data class Captured(val filePath: String) : CaptureOutcome()
    data class BlockedOrFailed(val reason: String, val isOsRestriction: Boolean) : CaptureOutcome()
}

/**
 * Captures a front-camera intruder photo using CameraX strictly when running in an active
 * foreground LifecycleOwner. Respects Android camera permissions and background restrictions,
 * never silently bypassing OS privacy protections.
 */
class FrontCameraCaptureManager(private val context: Context) {

    fun hasCameraPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun hasFrontCamera(): Boolean {
        return context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_FRONT)
    }

    suspend fun captureFrontPhoto(lifecycleOwner: LifecycleOwner): CaptureOutcome {
        if (!hasCameraPermission()) {
            return CaptureOutcome.BlockedOrFailed(
                reason = "Front camera unavailable: CAMERA permission is not granted.",
                isOsRestriction = false
            )
        }
        if (!hasFrontCamera()) {
            return CaptureOutcome.BlockedOrFailed(
                reason = "Front camera unavailable: no front-facing camera hardware detected on this device.",
                isOsRestriction = false
            )
        }

        val intrudersDir = File(context.filesDir, "intruders").apply { mkdirs() }
        val outputFile = File(intrudersDir, "intruder_${System.currentTimeMillis()}.jpg")

        return withContext(Dispatchers.Main) {
            if (!lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                return@withContext CaptureOutcome.BlockedOrFailed(
                    reason = "Front camera unavailable: Android blocks camera capture when the window is not in foreground.",
                    isOsRestriction = true
                )
            }

            val cameraProvider = runCatching { getCameraProvider() }.getOrElse { err ->
                return@withContext CaptureOutcome.BlockedOrFailed(
                    reason = "Front camera unavailable: CameraX provider failed (${err.message ?: "Unknown error"}).",
                    isOsRestriction = true
                )
            }

            val hasBoundFrontCamera = runCatching {
                cameraProvider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)
            }.getOrDefault(false)

            if (!hasBoundFrontCamera) {
                return@withContext CaptureOutcome.BlockedOrFailed(
                    reason = "Front camera unavailable: CameraX reports no accessible front lens.",
                    isOsRestriction = false
                )
            }

            val imageCapture = ImageCapture.Builder()
                .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                .build()

            try {
                val bindResult = runCatching {
                    cameraProvider.unbindAll()
                    cameraProvider.bindToLifecycle(
                        lifecycleOwner,
                        CameraSelector.DEFAULT_FRONT_CAMERA,
                        imageCapture
                    )
                }

                if (bindResult.isFailure) {
                    val msg = bindResult.exceptionOrNull()?.message ?: "Camera access blocked by Android OS."
                    return@withContext CaptureOutcome.BlockedOrFailed(
                        reason = "Front camera blocked by Android lock-screen/background camera policy: $msg",
                        isOsRestriction = true
                    )
                }

                // Allow brief AE/AWB convergence after foreground lens bind
                delay(CAPTURE_WARMUP_MS)

                if (!lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                    return@withContext CaptureOutcome.BlockedOrFailed(
                        reason = "Front camera capture aborted: window left foreground before shutter fired.",
                        isOsRestriction = true
                    )
                }

                val outcome = withTimeoutOrNull(CAPTURE_TIMEOUT_MS) {
                    suspendCancellableCoroutine<CaptureOutcome> { cont ->
                        val outputOptions = ImageCapture.OutputFileOptions.Builder(outputFile).build()
                        imageCapture.takePicture(
                            outputOptions,
                            ContextCompat.getMainExecutor(context),
                            object : ImageCapture.OnImageSavedCallback {
                                override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                                    if (cont.isActive) {
                                        cont.resume(CaptureOutcome.Captured(outputFile.absolutePath))
                                    }
                                }

                                override fun onError(exception: ImageCaptureException) {
                                    outputFile.delete()
                                    if (cont.isActive) {
                                        val isPolicyBlock =
                                            exception.imageCaptureError == ImageCapture.ERROR_CAMERA_CLOSED ||
                                                exception.imageCaptureError == ImageCapture.ERROR_CAPTURE_FAILED
                                        cont.resume(
                                            CaptureOutcome.BlockedOrFailed(
                                                reason = "Front camera capture failed (${exception.imageCaptureError}): ${exception.message}",
                                                isOsRestriction = isPolicyBlock
                                            )
                                        )
                                    }
                                }
                            }
                        )
                    }
                }

                if (outcome == null) {
                    outputFile.delete()
                    CaptureOutcome.BlockedOrFailed(
                        reason = "Front camera capture timed out after ${CAPTURE_TIMEOUT_MS / 1000}s.",
                        isOsRestriction = true
                    )
                } else {
                    outcome
                }
            } finally {
                runCatching { cameraProvider.unbindAll() }
            }
        }
    }

    private suspend fun getCameraProvider(): ProcessCameraProvider =
        suspendCancellableCoroutine { cont ->
            val future = ProcessCameraProvider.getInstance(context)
            future.addListener(
                {
                    runCatching { future.get() }
                        .onSuccess { if (cont.isActive) cont.resume(it) }
                        .onFailure { if (cont.isActive) cont.cancel(it) }
                },
                ContextCompat.getMainExecutor(context)
            )
        }

    companion object {
        private const val CAPTURE_WARMUP_MS = 350L
        private const val CAPTURE_TIMEOUT_MS = 8000L
    }
}
