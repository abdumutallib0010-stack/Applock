package uz.applock.premium.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uz.applock.premium.AppContainer
import uz.applock.premium.domain.AuthResult
import uz.applock.premium.domain.SecretPolicy
import uz.applock.premium.domain.SecretType

enum class Phase { IDLE, BUSY, ERROR, SUCCESS }

data class LockUiState(
    val setup: Boolean = false,
    val method: SecretType = SecretType.PIN,
    val methods: List<SecretType> = listOf(SecretType.PIN),
    val input: String = "",
    val phase: Phase = Phase.IDLE,
    val title: String = "Kodni kiriting",
    val message: String = "8 xonali maxfiy kod",
    val turn: Float = 0f,
)

class AuthViewModel(private val container: AppContainer) : ViewModel() {
    private val auth = container.auth
    private val mutable = MutableStateFlow(LockUiState())
    val state: StateFlow<LockUiState> = mutable
    private var firstPin: String? = null
    private var job: Job? = null

    init { reset() }

    /** Clears the screen. It never clears the failure counter or a running lockout. */
    fun reset() {
        job?.cancel()
        firstPin = null
        val setup = !auth.isSet(SecretType.PIN)
        mutable.value = LockUiState(
            setup = setup,
            methods = SecretType.entries.filter { it == SecretType.PIN || auth.isSet(it) },
            title = if (setup) "Yangi PIN yarating" else "Kodni kiriting",
            turn = mutable.value.turn,
        )
        if (auth.lockRemainingMs() > 0) countdown()
    }

    fun selectMethod(method: SecretType) {
        if (mutable.value.phase == Phase.BUSY || mutable.value.phase == Phase.SUCCESS) return
        val message = when (method) {
            SecretType.PIN -> "8 xonali maxfiy kod"
            SecretType.PASSWORD -> "Parolni kiriting"
            SecretType.PATTERN -> "Grafik kalitni chizing"
        }
        mutable.update { it.copy(method = method, input = "", message = message, phase = Phase.IDLE, title = "Kodni kiriting") }
        if (auth.lockRemainingMs() > 0) countdown()
    }

    fun onInput(raw: String) {
        val s = mutable.value
        if (s.phase == Phase.BUSY || s.phase == Phase.SUCCESS || auth.lockRemainingMs() > 0) return
        val value = if (s.method == SecretType.PIN) raw.filter { it in '0'..'9' }.take(SecretPolicy.PIN_LENGTH) else raw
        mutable.update { it.copy(input = value, phase = Phase.IDLE) }
        if (s.method == SecretType.PIN && value.length == SecretPolicy.PIN_LENGTH) submit()
    }

    fun submit() {
        val s = mutable.value
        if (s.phase == Phase.BUSY || s.phase == Phase.SUCCESS || s.input.isEmpty()) return
        if (s.setup) setupStep(s.input) else verify(s.method, s.input)
    }

    private fun setupStep(pin: String) {
        val first = firstPin
        val error = SecretPolicy.error(SecretType.PIN, pin)
        when {
            error != null -> fail("Boshqa PIN tanlang", error)
            first == null -> {
                firstPin = pin
                mutable.update { it.copy(input = "", title = "PIN'ni tasdiqlang", message = "Yana bir marta kiriting") }
            }
            first != pin -> {
                firstPin = null
                fail("Mos kelmadi", "PIN'ni boshidan yarating")
            }
            else -> {
                mutable.update { it.copy(phase = Phase.BUSY, title = "Saqlanmoqda") }
                job = viewModelScope.launch {
                    withContext(Dispatchers.Default) { auth.set(SecretType.PIN, pin) }
                    container.events.add("PIN yaratildi")
                    succeed()
                }
            }
        }
    }

    private fun verify(method: SecretType, secret: String) {
        mutable.update {
            it.copy(phase = Phase.BUSY, title = "Tekshirilmoqda", message = "Seyf qulfi aylanyapti", turn = it.turn + 360f)
        }
        job = viewModelScope.launch {
            val result = withContext(Dispatchers.Default) { auth.verify(method, secret) }
            delay(900)
            when (result) {
                AuthResult.Success -> {
                    container.events.add("Muvaffaqiyatli kirish")
                    succeed()
                }
                is AuthResult.Wrong -> {
                    container.events.add("Noto'g'ri urinish")
                    fail("Kirish rad etildi", "Mos kelmadi · ${result.triesLeft} ta urinish qoldi")
                }
                is AuthResult.Locked -> {
                    container.events.add("Ko'p xato urinish: vaqtincha bloklandi")
                    countdown()
                }
                AuthResult.NotSet -> reset()
            }
        }
    }

    fun onBiometricSuccess() {
        if (mutable.value.setup || mutable.value.phase == Phase.SUCCESS) return
        job?.cancel()
        auth.resetFailures()
        container.events.add("Biometrik kirish")
        succeed()
    }

    private fun succeed() = mutable.update {
        it.copy(phase = Phase.SUCCESS, title = "Seyf ochildi", message = "Kirish ruxsat etildi", turn = it.turn + 120f)
    }

    private fun fail(title: String, message: String) = mutable.update {
        it.copy(phase = Phase.ERROR, input = "", title = title, message = message, turn = it.turn - 45f)
    }

    private fun countdown() {
        job?.cancel()
        job = viewModelScope.launch {
            var left = auth.lockRemainingMs()
            while (left > 0) {
                mutable.update {
                    it.copy(phase = Phase.ERROR, input = "", title = "Kirish rad etildi", message = "${(left + 999) / 1000} soniya kuting")
                }
                delay(500)
                left = auth.lockRemainingMs()
            }
            mutable.update { it.copy(phase = Phase.IDLE, title = "Kodni kiriting", message = "Qayta urinib ko'ring") }
        }
    }

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory =
            viewModelFactory { initializer { AuthViewModel(container) } }
    }
}
