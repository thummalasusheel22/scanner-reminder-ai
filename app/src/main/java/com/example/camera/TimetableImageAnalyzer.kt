package com.example.camera

import android.util.Log
import androidx.annotation.OptIn
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.example.api.OcrScheduleParser
import com.example.model.ReminderItem
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions

/**
 * ImageAnalysis use case analyzer that processes CameraX video frames
 * and performs real-time text recognition using Google ML Kit Text Recognition.
 */
class TimetableImageAnalyzer(
    private val onTextDetected: (Text, List<ReminderItem>) -> Unit,
    private val onError: ((Exception) -> Unit)? = null
) : ImageAnalysis.Analyzer {

    companion object {
        private const val TAG = "TimetableImageAnalyzer"
    }

    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    private var isProcessing = false
    private var lastAnalyzedTimestamp = 0L
    private val throttleIntervalMs = 500L // Analyze every 500ms to balance responsiveness and battery

    @OptIn(ExperimentalGetImage::class)
    override fun analyze(imageProxy: ImageProxy) {
        val currentTimestamp = System.currentTimeMillis()
        if (isProcessing || (currentTimestamp - lastAnalyzedTimestamp < throttleIntervalMs)) {
            imageProxy.close()
            return
        }

        val mediaImage = imageProxy.image
        if (mediaImage == null) {
            imageProxy.close()
            return
        }

        isProcessing = true
        lastAnalyzedTimestamp = currentTimestamp

        try {
            val rotationDegrees = imageProxy.imageInfo.rotationDegrees
            val inputImage = InputImage.fromMediaImage(mediaImage, rotationDegrees)

            recognizer.process(inputImage)
                .addOnSuccessListener { visionText ->
                    if (visionText.text.isNotBlank()) {
                        val parsedItems = OcrScheduleParser.parseOcrTextToSchedule(visionText)
                        onTextDetected(visionText, parsedItems)
                    }
                }
                .addOnFailureListener { e ->
                    Log.e(TAG, "ML Kit frame text recognition error: ${e.message}", e)
                    onError?.invoke(e)
                }
                .addOnCompleteListener {
                    isProcessing = false
                    imageProxy.close()
                }
        } catch (e: Exception) {
            Log.e(TAG, "Exception in ML Kit frame analysis: ${e.message}", e)
            isProcessing = false
            imageProxy.close()
            onError?.invoke(e)
        }
    }
}
