package app.marumaru

actual fun processCpuSeconds(): Double = android.os.Process.getElapsedCpuTime() / 1000.0

actual fun batteryMicroAh(): Long? =
    (AppContext.context.getSystemService(android.content.Context.BATTERY_SERVICE) as android.os.BatteryManager)
        .getLongProperty(android.os.BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER).takeIf { it > 0 && it != Long.MIN_VALUE }

actual fun charging(): Boolean = (AppContext.context.getSystemService(android.content.Context.BATTERY_SERVICE) as android.os.BatteryManager).isCharging
