package app.marumaru

import app.marumaru.platform.Bergamot
import org.junit.Assert.assertEquals
import org.junit.Test

class BergamotTest {
    @Test fun firefoxForAndroidReleaseFilters() {
        val e = mapOf(
            null to true, "" to true,
            "env.appinfo.OS == 'Android' " to true,
            "env.appinfo.OS != 'Android' || env.channel != 'release'" to false,
            "env.channel == 'default' || env.channel == 'nightly' || env.channel == 'beta'" to false,
            "env.channel == 'release' && env.appinfo.OS == 'Android'" to true,
            "env.version >= '120'" to false,
        )
        e.forEach { (expr, want) -> assertEquals(expr, want, Bergamot.forAndroid(expr)) }
    }
}
