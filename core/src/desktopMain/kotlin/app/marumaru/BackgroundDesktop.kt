package app.marumaru

import kotlinx.coroutines.asCoroutineDispatcher
import java.util.concurrent.Executors

actual val backgroundWork: kotlinx.coroutines.CoroutineDispatcher =
    Executors.newFixedThreadPool(Runtime.getRuntime().availableProcessors().coerceAtLeast(2)) { r ->
        Thread(r, "background-work").apply { isDaemon = true; priority = java.lang.Thread.MIN_PRIORITY }
    }.asCoroutineDispatcher()
