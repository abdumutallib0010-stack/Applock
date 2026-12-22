package uz.applock.premium

import android.app.Application
import uz.applock.premium.data.EventLog
import uz.applock.premium.data.LockedApps
import uz.applock.premium.data.MediaVault
import uz.applock.premium.data.PrefsStore
import uz.applock.premium.domain.AuthRepository
import uz.applock.premium.domain.LockDecider
import uz.applock.premium.security.Keystore

/** Manual dependency injection: one place that builds every shared object. */
class AppContainer(app: Application) {
    val auth = AuthRepository(PrefsStore(app), Keystore.pepper)
    val lockedApps = LockedApps(app)
    val events = EventLog(app)
    val vault = MediaVault(app)
    val decider = LockDecider(app.packageName)
}

class App : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.vault.clearTemporary()
    }
}
