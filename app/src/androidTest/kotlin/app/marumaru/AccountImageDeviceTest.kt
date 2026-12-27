package app.marumaru

import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.platform.app.InstrumentationRegistry
import app.marumaru.config.Brand
import app.marumaru.model.Account
import app.marumaru.model.Network
import app.marumaru.networks.private.PrivateNet
import app.marumaru.networks.private.imageAuth
import app.marumaru.model.accountImage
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
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Path.Companion.toOkioPath
import org.junit.Assert.*
import org.junit.Test

/** Two signed-in readers, one host, one URL. The final interceptor never opens a socket. */
@OptIn(ExperimentalCoilApi::class)
class AccountImageDeviceTest {
    @Test fun simultaneousReadersKeepSeparatePixelsAfterOneSignsOut() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        check(context.packageName == "${Brand.ID}.journey") { "Run on the isolated journey build" }
        val first = Account(Network.Private, "images.invalid", "@first", "fixture-a")
        val second = first.copy(handle = "@second", token = "fixture-b")
        val url = "https://${first.host}/photo.png"
        val transfers = AtomicInteger()
        val client = OkHttpClient.Builder().addInterceptor(imageAuth).addInterceptor { chain ->
            val request = chain.request()
            transfers.incrementAndGet()
            check(request.header(PrivateNet.IMAGE_SESSION_HEADER) == null) { "Internal image session header escaped" }
            val color = when (request.header("Authorization")) {
                "Bearer ${first.token}" -> Color.RED
                "Bearer ${second.token}" -> Color.BLUE
                else -> Color.GREEN
            }
            val bytes = ByteArrayOutputStream()
            Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).apply {
                eraseColor(color)
                compress(Bitmap.CompressFormat.PNG, 100, bytes)
                recycle()
            }
            val now = System.currentTimeMillis()
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .sentRequestAtMillis(now).receivedResponseAtMillis(now)
                .header("Content-Type", "image/png").header("Cache-Control", "public, max-age=3600")
                .body(bytes.toByteArray().toResponseBody("image/png".toMediaType())).build()
        }.build()
        val directory = Files.createTempDirectory(context.cacheDir.toPath(), "reader-test-").toFile()
        val disk = DiskCache.Builder().directory(directory.toOkioPath()).maxSizeBytes(1024L * 1024).build()
        val loader = ImageLoader.Builder(context).serviceLoaderEnabled(false).withMediaCache(context) {
            add(OkHttpNetworkFetcherFactory(
                callFactory = { client },
                cacheStrategy = { CacheControlCacheStrategy() },
                connectivityChecker = { ConnectivityChecker.ONLINE },
            ))
        }.diskCache(disk).build()
        suspend fun load(model: Any) = loader.execute(
            ImageRequest.Builder(context).data(model).size(8, 8).allowHardware(false).build()
        )
        suspend fun expect(model: Any, source: DataSource, color: Int) {
            val result = load(model)
            check(result is SuccessResult) { "Expected a readable private thumbnail" }
            assertEquals(source, result.dataSource)
            assertEquals(color, (result.image as BitmapImage).bitmap.getPixel(0, 0))
        }
        try {
            PrivateNet.useAccounts(listOf(first, second))
            val old = accountImage(url, first.host, first.key)
            val other = accountImage(url, second.host, second.key)
            expect(old, DataSource.NETWORK, Color.RED)
            expect(other, DataSource.NETWORK, Color.BLUE)
            expect(accountImage(url, first.host, first.key), DataSource.MEMORY_CACHE, Color.RED)
            expect(accountImage(url, second.host, second.key), DataSource.MEMORY_CACHE, Color.BLUE)
            assertEquals(2, transfers.get())
            assertEquals(0L, disk.size)

            // Retain the old model and decoded pixels to exercise the guard before a memory hit.
            PrivateNet.useAccounts(listOf(second))
            try {
                assertTrue("A signed-out reader must not resolve a stale model", load(old) is ErrorResult)
            } catch (_: CancellationException) {
                // A stale request can also be cancelled before it reaches Coil's fetcher.
            }
            expect(other, DataSource.MEMORY_CACHE, Color.BLUE)
            assertEquals(2, transfers.get())
            assertEquals(0L, disk.size)

            // Even a separate signed-in server must not lend credentials to this reader's CDN URL.
            val third = first.copy(host = "cdn.invalid")
            PrivateNet.useAccounts(listOf(second, third))
            for (origin in listOf(third.host, "unlisted.invalid")) {
                val external = accountImage("https://$origin/private.png", second.host, second.key)
                expect(external, DataSource.NETWORK, Color.GREEN)
                expect(external, DataSource.MEMORY_CACHE, Color.GREEN)
            }
            assertEquals(4, transfers.get())
            assertEquals(0L, disk.size)
        } finally {
            PrivateNet.useAccounts(emptyList())
            loader.shutdown()
            disk.shutdown()
            directory.deleteRecursively()
        }
    }
}
