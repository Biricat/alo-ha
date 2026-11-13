package app.marumaru

actual fun processCpuSeconds(): Double =
    (java.lang.management.ManagementFactory.getOperatingSystemMXBean() as com.sun.management.OperatingSystemMXBean).processCpuTime / 1e9

actual fun batteryMicroAh(): Long? = null

// shortcut: laptops on battery count as plugged in; read the power source (pmset, /sys/class/power_supply) if it matters.
actual fun charging(): Boolean = true
