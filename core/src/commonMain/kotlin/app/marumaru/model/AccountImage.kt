package app.marumaru.model

import app.marumaru.networks.private.PrivateNet

/** Bind the reader before queuing a display or classifier request, including an external thumbnail.
 * The image loader validates this opaque session before either a memory hit or a download. */
data class AccountImage internal constructor(val url: String, val host: String, val session: String?) {
    override fun toString() = "AccountImage"
}

fun accountImage(url: String, host: String, via: String?): AccountImage =
    AccountImage(url, host, PrivateNet.imageSession(host, via))

fun Post.imageModel(url: String?): Any? =
    if (network == Network.Private && !url.isNullOrEmpty()) accountImage(url, host, via) else url
