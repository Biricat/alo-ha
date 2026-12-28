package app.marumaru.ai

import app.marumaru.config.AppConfig
import app.marumaru.config.Brand
import app.marumaru.config.Has
import app.marumaru.platform.AppContext
import app.marumaru.platform.shouldEaseOff
import android.graphics.Bitmap
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.text.textembedder.TextEmbedder
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.tensorflow.lite.DataType
import org.tensorflow.lite.Interpreter

/** MediaPipe's sentence encoder, and LiteRT picture models fed by Coil's cache. */
actual object Models {
    private val app get() = AppContext.context

    private val embedder by lazy {
        TextEmbedder.createFromOptions(
            app,
            TextEmbedder.TextEmbedderOptions.builder()
                .setBaseOptions(BaseOptions.builder().setModelAssetPath("universal_sentence_encoder.tflite").build())
                .setL2Normalize(true)
                .build(),
        )
    }

    /** The sentence vector for [text] (100 numbers, unit length); one model shared with For you. */
    @Synchronized
    actual fun embed(text: String): FloatArray? {
        if (!Brand.TOPICS && !Has.forYou) return null
        return runCatching { embedder.embed(text).embeddingResult().embeddings()[0].floatEmbedding() }.getOrNull()
    }

    actual fun heads(): String = app.assets.open("classifiers.json").bufferedReader().readText()

    // ---------- pictures ----------

    private fun mapped(asset: String) = app.assets.openFd(asset).let { fd ->
        FileInputStream(fd.fileDescriptor).channel.map(FileChannel.MapMode.READ_ONLY, fd.startOffset, fd.declaredLength)
    }

    private val imagenet by lazy { app.assets.open("imagenet_labels.txt").bufferedReader().readLines() }

    private val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(2)

    /**
     * Thumbnails downloading at once, most urgent first: what's on screen or next (a low priority number) before
     * what's further down or in another tab. A plain queue let background work starve what you were about to see.
     */
    private val downloads = Ranked(if (shouldEaseOff()) AppConfig.PICTURE_DOWNLOADS_EASY else AppConfig.PICTURE_DOWNLOADS)

    /** Pictures going through the models at once: one per processor core. */
    private val models = Semaphore(cores)

    /** Interpreters for one model, one per core at most: an interpreter can't be shared between threads, so each check borrows one. */
    private class Pool(asset: String) {
        private val model by lazy { mapped(asset) }
        private val free = java.util.concurrent.LinkedBlockingQueue<Interpreter>()
        private val made = java.util.concurrent.atomic.AtomicInteger(0)

        fun <T> use(block: (Interpreter) -> T): T {
            val i = free.poll() ?: if (made.incrementAndGet() <= cores) {
                try {
                    // XNNPACK hits SIGILL on the arm64 emulator (ranchu), so plain kernels there; and if a model won't
                    // load with XNNPACK on a phone, it gets plain kernels too.
                    runCatching { Interpreter(model, Interpreter.Options().setNumThreads(1).setUseXNNPACK(android.os.Build.HARDWARE != "ranchu")) }
                        .getOrElse { Interpreter(model, Interpreter.Options().setNumThreads(1).setUseXNNPACK(false)) }
                } catch (e: Throwable) {
                    // Give the slot back, or after a few failures every check would wait here forever (and with
                    // sensitive content off, posts with pictures would never show).
                    made.decrementAndGet()
                    throw e
                }
            } else {
                made.decrementAndGet()
                free.take()
            }
            try { return block(i) } finally { free.put(i) }
        }
    }

    private val nsfwPool = Pool("nsfw_mobilenet.tflite")
    private val labelPool = Pool("efficientnet_lite0.tflite")

    /** What's in the picture at [model], from Coil's cache when the feed already loaded it. */
    actual suspend fun picture(model: Any, priority: Int, nudity: Boolean, labels: Boolean): Classify.Picture? {
        if (!Brand.PICTURE_CHECKS) return null
        val bmp = downloads.run(priority) {
            withTimeoutOrNull(AppConfig.PICTURE_TIMEOUT_MS) {
                val r = SingletonImageLoader.get(app).execute(ImageRequest.Builder(app).data(model).size(320).allowHardware(false).build())
                r.image?.toBitmap()
            }
        } ?: return null
        return models.withPermit { withContext(Dispatchers.Default) {
            // A model failure leaves the picture unchecked, so the reader can choose to reveal it.
            val sensitive = nudity && (runCatching { this@Models.nudity(bmp) }.getOrNull() ?: return@withContext null)
            val names = if (labels) runCatching { this@Models.labels(bmp) }.getOrDefault(emptyList()) else emptyList()
            Classify.Picture(names, sensitive)
        } }
    }

    /** Up to three ImageNet classes the model is fairly sure of, most likely first. */
    private fun labels(src: Bitmap): List<String> = labelPool.use { i ->
        val inT = i.getInputTensor(0)
        val (h, w) = inT.shape().let { it[1] to it[2] }
        val quantized = inT.dataType() == DataType.UINT8
        val px = IntArray(w * h).also { Bitmap.createScaledBitmap(src, w, h, true).getPixels(it, 0, w, 0, 0, w, h) }
        val input = ByteBuffer.allocateDirect(w * h * 3 * (if (quantized) 1 else 4)).order(ByteOrder.nativeOrder())
        for (c in px) for (shift in intArrayOf(16, 8, 0)) {
            val v = c shr shift and 0xFF
            if (quantized) input.put(v.toByte()) else input.putFloat((v - 127f) / 128f)
        }
        input.rewind()
        val outT = i.getOutputTensor(0)
        val n = outT.shape().last()
        val p = if (outT.dataType() == DataType.UINT8) {
            val o = ByteBuffer.allocateDirect(n).order(ByteOrder.nativeOrder())
            i.run(input, o)
            val q = outT.quantizationParams()
            FloatArray(n) { ((o.get(it).toInt() and 0xFF) - q.zeroPoint) * q.scale }
        } else {
            Array(1) { FloatArray(n) }.also { i.run(input, it) }[0]
        }
        val skip = n - imagenet.size // some exports add a "background" class first
        p.indices.filter { it >= skip && p[it] >= LABEL_MIN }.sortedByDescending { p[it] }.take(3).map { imagenet[it - skip] }
    }

    /** GantMan's classes: drawings, hentai, neutral, porn, sexy. */
    private fun nudity(src: Bitmap): Boolean {
        val bmp = Bitmap.createScaledBitmap(src, 224, 224, true)
        val px = IntArray(224 * 224).also { bmp.getPixels(it, 0, 224, 0, 0, 224, 224) }
        val input = ByteBuffer.allocateDirect(224 * 224 * 3 * 4).order(ByteOrder.nativeOrder())
        for (c in px) {
            input.putFloat((c shr 16 and 0xFF) / 255f); input.putFloat((c shr 8 and 0xFF) / 255f); input.putFloat((c and 0xFF) / 255f)
        }
        input.rewind()
        val out = Array(1) { FloatArray(5) }
        nsfwPool.use { it.run(input, out) }
        check(out[0].all { it.isFinite() })
        val (_, hentai, _, porn, sexy) = out[0].toList()
        return Classify.isNude(hentai, porn, sexy)
    }

    private const val LABEL_MIN = 0.3f
}
