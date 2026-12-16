package deltazero.amarok.receivers

import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import deltazero.amarok.ui.MainActivity

class DialerReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    if (!isDialCode(intent)) return

    val visible =
      ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
    dispatch(context, visible)
  }

  companion object {
    internal const val ACTION = "android.provider.Telephony.SECRET_CODE"
    internal const val CODE = "262765"
    internal const val DIAL_SEQUENCE = "*#*#$CODE#*#*"
    private const val EXTRA_LAUNCH_TIME = "dialerLaunchTime"
    private var pendingLaunch: Long? = null

    internal fun isDialCode(intent: Intent): Boolean {
      val code = intent.data
      return intent.action == ACTION && code?.scheme == "android_secret_code" && code.host == CODE
    }

    internal fun dispatch(context: Context, visible: Boolean) {
      val startedAt = SystemClock.elapsedRealtime()
      // A blocked launch can be queued in an existing task and delivered on a manual return.
      val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
      pendingLaunch = if (!visible && activityManager.appTasks.isEmpty()) startedAt else null
      context.startActivity(
        Intent(context, MainActivity::class.java)
          .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
          .putExtra(EXTRA_LAUNCH_TIME, startedAt)
      )
    }

    fun consumeLaunch(intent: Intent): Boolean {
      val startedAt = pendingLaunch ?: return false
      pendingLaunch = null
      return intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0 &&
        intent.getLongExtra(EXTRA_LAUNCH_TIME, -1) == startedAt &&
        SystemClock.elapsedRealtime() - startedAt < 5_000
    }
  }
}
