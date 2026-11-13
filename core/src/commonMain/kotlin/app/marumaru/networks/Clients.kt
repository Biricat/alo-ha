package app.marumaru

private val mastodon = MastodonApi(Network.Mastodon)
private val pixelfed = MastodonApi(Network.Pixelfed)
private val friendica = MastodonApi(Network.Friendica)

/** The network's client. Adding a network adds a line here (the `when` is exhaustive). */
val Network.client: NetworkClient get() = when (this) {
    Network.Mastodon -> mastodon
    Network.Pixelfed -> pixelfed
    Network.Friendica -> friendica
    Network.Lemmy -> LemmyClient
    Network.Bluesky -> BlueskyClient
    Network.Misskey -> MisskeyClient
    Network.PeerTube -> PeerTubeClient
    Network.Loops -> LoopsClient
    Network.Hubzilla -> HubzillaClient
    Network.Nostr -> NostrClient
    Network.Private -> PrivateNet
    Network.Matrix -> MatrixNetwork
}
