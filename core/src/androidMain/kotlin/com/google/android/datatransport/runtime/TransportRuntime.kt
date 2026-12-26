package com.google.android.datatransport.runtime

import android.content.Context
import com.google.android.datatransport.Encoding
import com.google.android.datatransport.Event
import com.google.android.datatransport.Transformer
import com.google.android.datatransport.Transport
import com.google.android.datatransport.TransportFactory
import com.google.android.datatransport.TransportScheduleCallback

/*
 * Stand-ins for Google's transport-runtime, which the build leaves out (see the root build.gradle.kts). MediaPipe's
 * RemoteLoggingClient calls these by name to report usage to Google; here every event is dropped and nothing is sent.
 */

interface Destination

class TransportRuntime private constructor() {
    @Suppress("UNUSED_PARAMETER")
    fun newFactory(destination: Destination): TransportFactory = NoTransportFactory

    companion object {
        private val instance = TransportRuntime()

        @Suppress("UNUSED_PARAMETER")
        @JvmStatic fun initialize(context: Context) {}

        @JvmStatic fun getInstance(): TransportRuntime = instance
    }
}

private object NoTransportFactory : TransportFactory {
    @Deprecated("Part of the interface")
    override fun <T> getTransport(name: String, payloadType: Class<T>, payloadTransformer: Transformer<T, ByteArray>): Transport<T> = NoTransport()

    override fun <T> getTransport(name: String, payloadType: Class<T>, payloadEncoding: Encoding, payloadTransformer: Transformer<T, ByteArray>): Transport<T> = NoTransport()
}

private class NoTransport<T> : Transport<T> {
    override fun send(event: Event<T>) {}

    override fun schedule(event: Event<T>, callback: TransportScheduleCallback) = callback.onSchedule(null)
}
