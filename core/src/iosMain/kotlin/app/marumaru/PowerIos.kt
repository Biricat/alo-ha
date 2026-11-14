package app.marumaru

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import platform.posix.RUSAGE_SELF
import platform.posix.getrusage
import platform.posix.rusage

@OptIn(ExperimentalForeignApi::class)
actual fun processCpuSeconds(): Double = memScoped {
    val r = alloc<rusage>()
    getrusage(RUSAGE_SELF, r.ptr)
    r.ru_utime.tv_sec + r.ru_utime.tv_usec / 1e6 + r.ru_stime.tv_sec + r.ru_stime.tv_usec / 1e6
}

/** iOS reports battery only in whole percent, too coarse to measure a test run. */
actual fun batteryMicroAh(): Long? = null

actual fun charging(): Boolean = platform.UIKit.UIDevice.currentDevice.let { d ->
    d.batteryMonitoringEnabled = true
    d.batteryState == platform.UIKit.UIDeviceBatteryState.UIDeviceBatteryStateCharging || d.batteryState == platform.UIKit.UIDeviceBatteryState.UIDeviceBatteryStateFull
}

// Kotlin/Native's Default threads have no priority setting; the work is limited to half the cores instead.
actual val backgroundWork: kotlinx.coroutines.CoroutineDispatcher =
    kotlinx.coroutines.Dispatchers.Default.limitedParallelism(2)
