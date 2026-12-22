package uz.applock.premium.domain

/** Decides whether an app that just came to the foreground must be locked. */
class LockDecider(private val ownPackage: String) {
    private var unlocked: String? = null

    @Synchronized
    fun onForeground(pkg: String, locked: Set<String>): Boolean {
        if (pkg == ownPackage) return false
        if (pkg != unlocked) unlocked = null // leaving an app locks it again
        return pkg in locked && pkg != unlocked
    }

    @Synchronized
    fun unlock(pkg: String) { unlocked = pkg }

    @Synchronized
    fun reset() { unlocked = null }
}
