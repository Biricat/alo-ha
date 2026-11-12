package app.marumaru

/** OkHttp interceptor for the image loader: adds your token for private-network hosts only (their media may need signing in). */
val privateImageAuth = okhttp3.Interceptor { chain ->
    val req = chain.request()
    val t = PrivateNet.tokens[req.url.host]
    chain.proceed(if (t != null && req.header("Authorization") == null && req.url.isHttps) req.newBuilder().header("Authorization", "Bearer $t").build() else req)
}
