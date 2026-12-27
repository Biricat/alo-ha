package app.marumaru.networks.private

/** OkHttp interceptor for the image loader: adds the token for private-network hosts only. */
val imageAuth = okhttp3.Interceptor { chain ->
    val req = chain.request()
    val session = req.header(PrivateNet.IMAGE_SESSION_HEADER)
    val builder = req.newBuilder().removeHeader(PrivateNet.IMAGE_SESSION_HEADER)
    val authority = if (req.url.port == 443) req.url.host else "${req.url.host}:${req.url.port}"
    val token = PrivateNet.imageToken(authority, req.url.isHttps, session)
    if (token != null && req.header("Authorization") == null) builder.header("Authorization", "Bearer $token")
    chain.proceed(builder.build())
}
