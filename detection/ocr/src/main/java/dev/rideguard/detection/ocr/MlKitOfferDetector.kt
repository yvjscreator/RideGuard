package dev.rideguard.detection.ocr

import android.content.Context
import android.graphics.Bitmap
import com.google.mlkit.common.MlKit
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import dev.rideguard.core.model.OfferParser
import dev.rideguard.core.model.RawOffer
import dev.rideguard.core.model.RidePlatform
import java.io.Closeable

class MlKitOfferDetector(
    private val parsers: List<OfferParser>,
) : Closeable {
    companion object {
        // The accessibility process outlives each short-lived recognizer.
        private var initialized = false

        @Synchronized
        fun initialize(context: Context) {
            if (initialized) return
            MlKit.initialize(context.applicationContext)
            initialized = true
        }
    }

    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    fun detect(
        bitmap: Bitmap,
        preferredPlatform: RidePlatform? = null,
        onUnparsed: (String) -> Unit = {},
        callback: (Result<RawOffer?>) -> Unit,
    ) {
        recognizer.process(InputImage.fromBitmap(bitmap, 0))
            .addOnCompleteListener { task ->
                callback(runCatching {
                    val lines = task.result.textBlocks.flatMap { it.lines }
                        .sortedBy { it.boundingBox?.top }
                    val text = lines.joinToString("\n") { it.text }
                    val ordered = if (preferredPlatform == null) parsers
                        else parsers.sortedBy { it.platform != preferredPlatform }
                    ordered.firstNotNullOfOrNull { it.parse(text) }.also { if (it == null) onUnparsed(text) }
                })
            }
    }

    override fun close() {
        recognizer.close()
    }
}
