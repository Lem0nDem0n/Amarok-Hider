package deltazero.amarok.apphider

import com.topjohnwu.superuser.Shell
import deltazero.amarok.R
import deltazero.amarok.core.ActivationResult
import deltazero.amarok.core.AppKey
import deltazero.amarok.core.Hider
import deltazero.amarok.utils.await
import deltazero.amarok.utils.awaitShell
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive

class RootAppHider(private val options: AppHiderOptions) : AppHider {
  override val mode = AppHiderMode.ROOT
  override val name = "Root"

  override suspend fun activate(): ActivationResult {
    val shell = awaitShell()
    return if (shell.isRoot) {
      ActivationResult(success = true, msgResId = 0)
    } else {
      ActivationResult(success = false, msgResId = R.string.root_not_ava)
    }
  }

  override suspend fun process(pkgNames: Set<String>, action: Hider.Action) {
    val primary = mutableListOf<String>()
    val clones = mutableListOf<String>()

    for (raw in pkgNames) {
      coroutineContext.ensureActive()
      val key = AppKey.parse(raw)
      // Clone-profile packages (dual apps, work profile) live in their own Android user. They
      // only support enable/disable for the management user when acting as shell; `pm hide`
      // needs a higher privilege. They are handled individually and immediately.
      if (key.userId != AppKey.PRIMARY_USER_ID) {
        clones += raw
        continue
      }
      primary += key.packageName
    }

    for (raw in clones) {
      coroutineContext.ensureActive()
      val key = AppKey.parse(raw)
      val command =
        when (action) {
          Hider.Action.HIDE ->
            if (options.disableOnly) "pm disable-user --user ${key.userId} ${key.packageName}"
            else "pm disable --user ${key.userId} ${key.packageName}"
          Hider.Action.UNHIDE -> "pm enable --user ${key.userId} ${key.packageName}"
        }
      Shell.cmd(command).await()
    }

    if (primary.isEmpty()) return

    // Primary-user packages on HyperOS 3: `pm hide` must happen only after the launcher has
    // processed the `pm disable` state. If `pm hide` lands while the disable event is still
    // pending, the launcher's PackageManager lookup throws NameNotFoundException, treats the app
    // as removed and deletes its icon from the launcher database — folder placement included —
    // and on unhide it comes back as a new shortcut in an empty cell.
    //
    // The delay is applied once per batch rather than per app: all `pm disable` commands run
    // first, we wait for the launcher to process them, then all `pm hide` commands run. The
    // total cost stays ~1.5 s regardless of how many apps are hidden.
    when (action) {
      Hider.Action.HIDE -> {
        runAll(primary.map { "pm disable $it" })
        delay(LAUNCHER_SETTLE_DELAY_MS)
        runAll(primary.map { "pm hide $it" })
      }
      Hider.Action.UNHIDE -> {
        runAll(primary.map { "pm unhide $it" })
        delay(LAUNCHER_SETTLE_DELAY_MS)
        runAll(primary.map { "pm enable $it" })
      }
    }
  }

  private suspend fun runAll(commands: List<String>) {
    coroutineContext.ensureActive()
    Shell.cmd(commands.joinToString("; ")).await()
  }

  companion object {
    /**
     * How long to wait between the disable (or unhide) step and the hide (or enable) step so the
     * launcher can process the first state change before the package appears/disappears. Measured
     * on HyperOS 3: the launcher handles `pm disable` within ~30 ms; 1.5 s leaves ample margin.
     */
    internal const val LAUNCHER_SETTLE_DELAY_MS = 1_500L
  }
}
