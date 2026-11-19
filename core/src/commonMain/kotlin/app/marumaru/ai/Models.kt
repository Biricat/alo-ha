package app.marumaru.ai

/**
 * The models that run on the device: the sentence encoder (Classify and For you) and the picture models.
 * Android: MediaPipe and LiteRT. iOS: the app installs them at start ([Models.install] in iosMain).
 */
expect object Models {
    /** The sentence vector for [text] (100 numbers, unit length), or null when the model can't run. */
    fun embed(text: String): FloatArray?

    /** What's in the picture at [url] (downloaded small, from the picture cache when it's there); [priority] orders downloads. */
    suspend fun picture(url: String, priority: Int): Classify.Picture?

    /** The topic and emotion heads (classifiers.json). */
    fun heads(): String
}
