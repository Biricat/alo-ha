package app.marumaru

import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.platform.app.InstrumentationRegistry
import app.marumaru.config.Brand
import app.marumaru.model.Account
import app.marumaru.model.Network
import app.marumaru.networks.private.PrivateNet
import app.marumaru.networks.private.imageAuth
import app.marumaru.ui.platform.withMediaCache
import coil3.BitmapImage
import coil3.ImageLoader
import coil3.annotation.ExperimentalCoilApi
import coil3.decode.DataSource
import coil3.disk.DiskCache
import coil3.network.ConnectivityChecker
import coil3.network.cachecontrol.CacheControlCacheStrategy
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.serviceLoaderEnabled
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Path.Companion.toOkioPath
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/** The same URL serves a different PNG to each reader. The last interceptor never opens a socket. */
@OptIn(ExperimentalCoilApi::class)
class MediaCacheDeviceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext.also {
        check(it.packageName == "${Brand.ID}.journey") { "Run on the isolated journey build" }
    }
    private val first = Account(Network.Private, "images.invalid", "@first", "fixture-a")
    private val second = first.copy(handle = "@second", token = "fixture-b")
    private val url = "https://${first.host}/photo.png"
    private val directory = Files.createTempDirectory(context.cacheDir.toPath(), "coil-test-").toFile()
    private val disk = DiskCache.Builder().directory(directory.toOkioPath()).maxSizeBytes(1024L * 1024).build()
    private val transfers = CopyOnWriteArrayList<Request>()
    private lateinit var loader: ImageLoader
    @Volatile private var beforeResponse: (Int) -> Unit = {}

    @Before fun setUp() {
        PrivateNet.useAccounts(emptyList())
        val client = OkHttpClient.Builder().addInterceptor(imageAuth).addInterceptor { chain ->
            val request = chain.request()
            transfers.add(request)
            beforeResponse(transfers.size)
            val color = when (request.header("Authorization")) {
                "Bearer ${first.token}" -> Color.RED
                "Bearer ${second.token}" -> Color.BLUE
                else -> Color.GREEN
            }
            val output = ByteArrayOutputStream()
            Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).apply {
                eraseColor(color)
                compress(Bitmap.CompressFormat.PNG, 100, output)
                recycle()
            }
            val now = System.currentTimeMillis()
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .sentRequestAtMillis(now).receivedResponseAtMillis(now)
                .header("Content-Type", "image/png").header("Cache-Control", "public, max-age=3600")
                .body(output.toByteArray().toResponseBody("image/png".toMediaType())).build()
        }.build()
        loader = ImageLoader.Builder(context).serviceLoaderEnabled(false).withMediaCache(context) {
            add(OkHttpNetworkFetcherFactory(
                callFactory = { client },
                cacheStrategy = { CacheControlCacheStrategy() },
                connectivityChecker = { ConnectivityChecker.ONLINE },
            ))
        }.diskCache(disk).build()
    }

    @After fun tearDown() {
        PrivateNet.useAccounts(emptyList())
        if (::loader.isInitialized) loader.shutdown()
        disk.shutdown()
        directory.deleteRecursively()
    }

    private suspend fun load() = loader.execute(
        ImageRequest.Builder(context).data(url).size(8, 8).allowHardware(false).build()
    )

    private suspend fun expect(source: DataSource, color: Int) {
        val result = load()
        if (result is ErrorResult) throw result.throwable
        check(result is SuccessResult)
        assertEquals(source, result.dataSource)
        assertEquals(color, (result.image as BitmapImage).bitmap.getPixel(0, 0))
    }

    @Test fun publicImageTransfersOnceThenSurvivesMemoryEviction() = runBlocking {
        expect(DataSource.NETWORK, Color.GREEN)
        expect(DataSource.MEMORY_CACHE, Color.GREEN)
        assertTrue(disk.size > 0L)
        loader.memoryCache!!.clear()
        expect(DataSource.DISK, Color.GREEN)
        assertNull(transfers.single().header("Authorization"))
    }

    @Test fun privateBytesStayInTheirSessionEvenWhenTheServerAllowsCaching() = runBlocking {
        PrivateNet.useAccounts(listOf(first))
        expect(DataSource.NETWORK, Color.RED)
        PrivateNet.useAccounts(listOf(first))
        expect(DataSource.MEMORY_CACHE, Color.RED)
        assertEquals(1, transfers.size)
        loader.memoryCache!!.clear()
        expect(DataSource.NETWORK, Color.RED)
        PrivateNet.useAccounts(listOf(second))
        expect(DataSource.NETWORK, Color.BLUE)
        expect(DataSource.MEMORY_CACHE, Color.BLUE)
        assertEquals(0L, disk.size)

        // Intentionally leave earlier decoded images in memory to exercise session key isolation.
        PrivateNet.useAccounts(emptyList())
        expect(DataSource.NETWORK, Color.GREEN)
        PrivateNet.useAccounts(listOf(first))
        expect(DataSource.NETWORK, Color.RED)
        assertEquals(5, transfers.size)
        assertTrue(transfers.none { it.header(PrivateNet.IMAGE_SESSION_HEADER) != null })
    }

    @Test fun failedTransferIsRetriedAndTheSuccessfulResultIsReusable() = runBlocking {
        PrivateNet.useAccounts(listOf(first))
        beforeResponse = { if (it == 1) throw IOException("Synthetic transfer failure") }
        assertTrue(load() is ErrorResult)
        expect(DataSource.NETWORK, Color.RED)
        expect(DataSource.MEMORY_CACHE, Color.RED)
        assertEquals(2, transfers.size)
    }

    @Test fun cancellingAnInFlightTransferAllowsAnotherRequestForTheSameImage() = runBlocking {
        PrivateNet.useAccounts(listOf(first))
        val started = CompletableDeferred<Unit>()
        val release = CountDownLatch(1)
        beforeResponse = {
            if (it == 1) {
                started.complete(Unit)
                if (!release.await(10, TimeUnit.SECONDS)) throw IOException("Timed out waiting for cancellation")
            }
        }
        val pending = async { load() }
        try {
            withTimeout(10_000) { started.await() }
            pending.cancel()
        } finally {
            release.countDown()
        }
        pending.join()
        assertTrue(pending.isCancelled)
        expect(DataSource.NETWORK, Color.RED)
        assertEquals(2, transfers.size)
        assertEquals(0L, disk.size)
    }
}
