package app.marumaru.networks.private

/** OkHttp interceptor for the image loader: adds the token for private-network hosts only. */
val imageAuth = okhttp3.Interceptor { chain ->
    val req = chain.request()
    val t = PrivateNet.tokens[req.url.host]
    chain.proceed(if (t != null && req.header("Authorization") == null && req.url.isHttps) req.newBuilder().header("Authorization", "Bearer $t").build() else req)
}
