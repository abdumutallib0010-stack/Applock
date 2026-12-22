package uz.applock.premium

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.*
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.ViewModelProvider
import uz.applock.premium.security.Biometrics
import uz.applock.premium.service.MonitorService
import uz.applock.premium.ui.AuthViewModel
import uz.applock.premium.ui.Dashboard
import uz.applock.premium.ui.LockScreen

abstract class SecureActivity : FragmentActivity() {
    protected val container get() = (application as App).container
    protected val auth by lazy {
        ViewModelProvider(this, AuthViewModel.factory(container))[AuthViewModel::class.java]
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // No screenshots, no preview in the recent apps list.
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    @Composable
    protected fun Theme(content: @Composable () -> Unit) =
        MaterialTheme(if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme(), content = content)

    @Composable
    protected fun Lock(onUnlocked: () -> Unit) {
        val state by auth.state.collectAsState()
        val biometric: (() -> Unit)? =
            if (!state.setup && Biometrics.available(this)) {
                { Biometrics.prompt(this, auth::onBiometricSuccess) }
            } else null
        LockScreen(state, auth::onInput, auth::submit, auth::selectMethod, auth::reset, biometric, onUnlocked)
    }
}

class MainActivity : SecureActivity() {
    private var unlocked by mutableStateOf(false)
    private var resumes by mutableIntStateOf(0)
    private var keepSession = false
    private var leftAt = 0L
    private val notifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}
    private var askedNotifications = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            Theme {
                if (unlocked) {
                    Dashboard(container, resumes, beforeLeaving = { keepSession = true }, startMonitor = ::startMonitor)
                } else {
                    Lock(onUnlocked = { unlocked = true })
                }
            }
        }
    }

    private fun startMonitor() {
        if (Build.VERSION.SDK_INT >= 33 && !askedNotifications) {
            askedNotifications = true
            keepSession = true
            notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        ContextCompat.startForegroundService(this, Intent(this, MonitorService::class.java))
    }

    override fun onResume() {
        super.onResume()
        // A picker or settings screen left open too long locks the app again.
        if (keepSession && unlocked && SystemClock.elapsedRealtime() - leftAt > 60_000) lock()
        keepSession = false
        resumes++
    }

    override fun onStop() {
        super.onStop()
        // Lock again when the user leaves, except for our own picker or settings screens.
        leftAt = SystemClock.elapsedRealtime()
        if (unlocked && !keepSession && !isChangingConfigurations) lock()
    }

    private fun lock() {
        unlocked = false
        container.vault.clearTemporary()
        auth.reset()
    }
}

/** Shown on top of a locked app. */
class LockActivity : SecureActivity() {
    private var target = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        target = intent.getStringExtra(EXTRA_PACKAGE).orEmpty()
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = goHome()
        })
        setContent {
            Theme {
                Lock(onUnlocked = {
                    container.decider.unlock(target)
                    finish()
                })
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        target = intent.getStringExtra(EXTRA_PACKAGE).orEmpty()
        auth.reset()
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) finish()
    }

    private fun goHome() {
        startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }

    companion object {
        const val EXTRA_PACKAGE = "target"
    }
}
