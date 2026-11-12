package app.marumaru

import okio.Path.Companion.toPath

/** The picture cache on disk: pictures stay for later launches, up to this size (oldest dropped first). */
const val IMAGE_CACHE_BYTES = 512L * 1024 * 1024

/** Coil's disk cache in the cache folder ("image_cache", Coil's own name, so pictures already cached are kept). */
fun imageDiskCache(): coil3.disk.DiskCache =
    coil3.disk.DiskCache.Builder().directory(joinPath(cacheDir(), "image_cache").toPath()).maxSizeBytes(IMAGE_CACHE_BYTES).build()
