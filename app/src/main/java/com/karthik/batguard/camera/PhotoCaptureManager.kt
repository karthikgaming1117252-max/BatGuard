package com.karthik.batguard.camera

import android.content.Context
import android.util.Log
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.Executors
import kotlin.coroutines.resume

class PhotoCaptureManager(private val context: Context) {
    companion object {
        private const val TAG = "BatGuardCamera"
    }

    private val cameraExecutor = Executors.newSingleThreadExecutor()

    suspend fun captureEventPhoto(
        lifecycleOwner: LifecycleOwner,
        useFrontCamera: Boolean,
        timestampMs: Long
    ): String? {
        val dir = File(context.filesDir, "captures").apply { mkdirs() }
        val outputFile = File(dir, "event_${timestampMs}.jpg")

        return withContext(Dispatchers.Main) {
            var provider: ProcessCameraProvider? = null
            try {
                provider = suspendCancellableCoroutine { cont ->
                    val future = ProcessCameraProvider.getInstance(context)
                    future.addListener({
                        try {
                            cont.resume(future.get())
                        } catch (e: Exception) {
                            Log.w(TAG, "CameraProvider unavailable", e)
                            cont.resume(null)
                        }
                    }, ContextCompat.getMainExecutor(context))
                } ?: return@withContext null

                val selector = if (useFrontCamera) {
                    CameraSelector.DEFAULT_FRONT_CAMERA
                } else {
                    CameraSelector.DEFAULT_BACK_CAMERA
                }

                if (!provider.hasCamera(selector)) {
                    Log.w(TAG, "Requested camera not available")
                    return@withContext null
                }

                val imageCapture = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                    .build()

                provider.unbindAll()
                provider.bindToLifecycle(lifecycleOwner, selector, imageCapture)

                val outputOptions = ImageCapture.OutputFileOptions.Builder(outputFile).build()
                val savedPath = suspendCancellableCoroutine { cont ->
                    imageCapture.takePicture(
                        outputOptions,
                        cameraExecutor,
                        object : ImageCapture.OnImageSavedCallback {
                            override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                                cont.resume(outputFile.absolutePath)
                            }

                            override fun onError(exception: ImageCaptureException) {
                                Log.w(TAG, "Photo capture failed: ${exception.message}")
                                outputFile.delete()
                                cont.resume(null)
                            }
                        }
                    )
                }
                provider.unbindAll()
                savedPath
            } catch (e: Exception) {
                Log.w(TAG, "CameraX capture error: ${e.message}")
                try {
                    provider?.unbindAll()
                } catch (_: Exception) {
                }
                outputFile.delete()
                null
            }
        }
    }

    fun release() {
        cameraExecutor.shutdownNow()
    }
}
