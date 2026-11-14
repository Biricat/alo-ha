package app.marumaru

import kotlinx.coroutines.asCoroutineDispatcher
import java.util.concurrent.Executors

actual val backgroundWork: kotlinx.coroutines.CoroutineDispatcher =
    Executors.newFixedThreadPool(Runtime.getRuntime().availableProcessors().coerceAtLeast(2)) { r ->
        Thread({ android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND); r.run() }, "background-work").apply { isDaemon = true }
    }.asCoroutineDispatcher()
