package app.marumaru

import okio.Path.Companion.toPath

/** Coil's disk cache in the cache folder ("image_cache", Coil's own name, so pictures already cached are kept). */
fun imageDiskCache(): coil3.disk.DiskCache =
    coil3.disk.DiskCache.Builder().directory(joinPath(cacheDir(), "image_cache").toPath()).maxSizeBytes(AppConfig.IMAGE_CACHE_BYTES).build()
