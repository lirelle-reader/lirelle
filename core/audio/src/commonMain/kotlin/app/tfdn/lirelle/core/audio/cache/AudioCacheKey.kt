package app.tfdn.lirelle.core.audio.cache

/** The cache key of an audiobook file: its asset and its version. */
fun audioCacheKey(assetId: String, etag: String?): String = "$assetId:${etag.orEmpty()}"
