package app.marumaru

import de.connect2x.trixnity.client.MatrixClient
import de.connect2x.trixnity.client.key
import de.connect2x.trixnity.client.verification
import de.connect2x.trixnity.client.verification.ActiveSasVerificationMethod
import de.connect2x.trixnity.client.verification.ActiveSasVerificationState
import de.connect2x.trixnity.client.verification.ActiveVerification
import de.connect2x.trixnity.client.verification.ActiveVerificationState
import de.connect2x.trixnity.client.verification.SelfVerificationMethod
import de.connect2x.trixnity.client.verification.VerificationService.SelfVerificationMethods
import de.connect2x.trixnity.clientserverapi.client.UIA
import de.connect2x.trixnity.clientserverapi.model.uia.AuthenticationRequest
import de.connect2x.trixnity.clientserverapi.model.uia.AuthenticationType
import de.connect2x.trixnity.core.model.events.m.key.verification.VerificationMethod
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch

/**
 * Trusting this device on a Matrix account, so messages from before sign-in decrypt: verify it from another session
 * (compare emoji), or enter the recovery key (which also restores the key backup). An account that has never set up
 * cross-signing gets it here, with a new recovery key shown once.
 */
class MatrixTrust(private val client: MatrixClient, private val scope: CoroutineScope) {
    sealed interface State {
        data object Checking : State
        data object Trusted : State
        /** Ways in: another signed-in session ([device]) or the recovery key ([key]). */
        data class Choose(val device: Boolean, val key: Boolean) : State
        /** The account has no cross-signing yet. */
        data object SetUp : State
        /** The new recovery key: shown once, to be kept somewhere safe. */
        data class NewKey(val key: String) : State
        /** The server wants the account password before changing keys. */
        data object NeedsPassword : State
        /** The server wants approval on its own page ([url]) before changing keys. */
        data class NeedsBrowser(val url: String) : State
        /** Waiting for the other session. */
        data object Waiting : State
        /** The emoji both sessions show, as their numbers in [MatrixTrust.EMOJI]. */
        data class Compare(val emoji: List<Int>) : State
        data class Failed(val reason: String?) : State
    }

    private val _state = MutableStateFlow<State>(State.Checking)
    val state: StateFlow<State> = _state

    private var methods: Set<SelfVerificationMethod> = emptySet()
    private var comparison: ActiveSasVerificationState.ComparisonByUser? = null
    private var step: UIA.Step<Unit>? = null
    private var pendingKey: String? = null
    private var following: Job? = null

    fun start() {
        scope.launch {
            client.verification.getSelfVerificationMethods().collect { m ->
                if (_state.value !is State.Checking && _state.value !is State.Choose && _state.value !is State.Trusted) return@collect
                _state.value = when (m) {
                    is SelfVerificationMethods.PreconditionsNotMet -> State.Checking
                    SelfVerificationMethods.AlreadyCrossSigned -> State.Trusted
                    SelfVerificationMethods.NoCrossSigningEnabled -> State.SetUp
                    is SelfVerificationMethods.CrossSigningEnabled -> {
                        methods = m.methods
                        State.Choose(m.methods.any { it is SelfVerificationMethod.CrossSignedDeviceVerification }, m.methods.any { it is SelfVerificationMethod.AesHmacSha2RecoveryKey })
                    }
                }
            }
        }
        // A verification another session starts (from its settings) is followed here too.
        scope.launch { client.verification.activeDeviceVerification.filterNotNull().collect { follow(it) } }
    }

    fun useKey(key: String) {
        val method = methods.filterIsInstance<SelfVerificationMethod.AesHmacSha2RecoveryKey>().firstOrNull() ?: return
        _state.value = State.Waiting
        scope.launch {
            _state.value = method.verify(key.trim()).fold({ State.Trusted }, { State.Failed(it.message) })
        }
    }

    fun useDevice() {
        val method = methods.filterIsInstance<SelfVerificationMethod.CrossSignedDeviceVerification>().firstOrNull() ?: return
        _state.value = State.Waiting
        scope.launch { method.createDeviceVerification().fold({ follow(it) }, { _state.value = State.Failed(it.message) }) }
    }

    private fun follow(v: ActiveVerification) {
        following?.cancel()
        following = scope.launch {
            v.state.collect { s ->
                when (s) {
                    is ActiveVerificationState.TheirRequest -> s.ready()
                    is ActiveVerificationState.Ready -> s.start(VerificationMethod.Sas)
                    is ActiveVerificationState.Start -> (s.method as? ActiveSasVerificationMethod)?.state?.collect { sas ->
                        when (sas) {
                            is ActiveSasVerificationState.TheirSasStart -> sas.accept()
                            is ActiveSasVerificationState.ComparisonByUser -> { comparison = sas; _state.value = State.Compare(sas.emojis.map { it.first }) }
                            else -> if (_state.value !is State.Compare) _state.value = State.Waiting
                        }
                    }
                    ActiveVerificationState.Done -> _state.value = State.Trusted
                    is ActiveVerificationState.Cancel -> if (_state.value != State.Trusted) _state.value = State.Failed(s.content.reason)
                    else -> if (_state.value !is State.Compare) _state.value = State.Waiting
                }
            }
        }
    }

    /** The emoji match on both screens. */
    fun match() { comparison?.let { c -> _state.value = State.Waiting; scope.launch { c.match() } } }
    fun noMatch() { comparison?.let { c -> scope.launch { c.noMatch() } } }

    /** Sets up cross-signing and a key backup, with a new recovery key. */
    fun setUp() {
        _state.value = State.Waiting
        scope.launch {
            val b = client.key.bootstrapCrossSigning()
            pendingKey = b.recoveryKey
            b.result.fold({ answer(it) }, { _state.value = State.Failed(it.message) })
        }
    }

    private fun answer(uia: UIA<Unit>) {
        _state.value = when (uia) {
            is UIA.Success -> State.NewKey(pendingKey.orEmpty())
            is UIA.Step -> { step = uia; ask(uia.state.flows.map { f -> f.stages }) }
            is UIA.Error -> { step = UIA.Step(uia.state, { uia.getFallbackUrl(it) }, { r -> uia.authenticate(r) }); State.Failed(uia.errorResponse.error) }
        }
    }

    private fun ask(flows: List<List<AuthenticationType>>): State {
        val s = step ?: return State.Failed(null)
        return if (flows.any { it == listOf(AuthenticationType.Password) }) State.NeedsPassword
            else State.NeedsBrowser(s.getFallbackUrl(flows.firstOrNull()?.firstOrNull() ?: AuthenticationType.Password).toString())
    }

    fun password(password: String) {
        val s = step ?: return
        _state.value = State.Waiting
        scope.launch {
            s.authenticate(AuthenticationRequest.Password(de.connect2x.trixnity.clientserverapi.model.authentication.IdentifierType.User(client.userId.localpart), password))
                .fold({ answer(it) }, { _state.value = State.Failed(it.message) })
        }
    }

    /** Approved on the server's page. */
    fun browserDone() {
        val s = step ?: return
        _state.value = State.Waiting
        scope.launch { s.authenticate(AuthenticationRequest.Fallback).fold({ answer(it) }, { _state.value = State.Failed(it.message) }) }
    }

    companion object {
        /** The emoji of Matrix's short authentication strings, by number (the spec's sas-emoji.json). */
        val EMOJI = listOf(
            "🐶", "🐱", "🦁", "🐎", "🦄", "🐷", "🐘", "🐰", "🐼", "🐓", "🐧", "🐢", "🐟", "🐙", "🦋", "🌷",
            "🌳", "🌵", "🍄", "🌏", "🌙", "☁️", "🔥", "🍌", "🍎", "🍓", "🌽", "🍕", "🎂", "❤️", "😀", "🤖",
            "🎩", "👓", "🔧", "🎅", "👍", "☂️", "⌛", "⏰", "🎁", "💡", "📕", "✏️", "📎", "✂️", "🔒", "🔑",
            "🔨", "☎️", "🏁", "🚂", "🚲", "✈️", "🚀", "🏆", "⚽", "🎸", "🎺", "🔔", "⚓", "🎧", "📁", "📌",
        )
    }
}
