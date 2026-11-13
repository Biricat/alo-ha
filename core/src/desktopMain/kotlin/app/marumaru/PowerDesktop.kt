package app.marumaru

actual fun processCpuSeconds(): Double =
    (java.lang.management.ManagementFactory.getOperatingSystemMXBean() as com.sun.management.OperatingSystemMXBean).processCpuTime / 1e9

actual fun batteryMicroAh(): Long? = null
