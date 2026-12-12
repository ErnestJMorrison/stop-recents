package io.github.burakgon.stop.daemon

import android.app.ITaskStackListener
import android.os.IBinder
import android.os.Parcel
import android.util.Log

/**
 * Hears from the activity task manager whenever the task list changes (a task created, moved,
 * removed from Recents, …). The framework's callbacks differ between releases, so every call is
 * taken as "Recents may have changed" without decoding it; the daemon then reads Recents once.
 * The interface is one-way, so nothing is ever written back.
 */
internal class TaskListener(private val onChange: () -> Unit) : ITaskStackListener.Stub() {

    override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean = try {
        if (code in IBinder.FIRST_CALL_TRANSACTION..IBinder.LAST_CALL_TRANSACTION) {
            onChange()
            true
        } else {
            super.onTransact(code, data, reply, flags)
        }
    } catch (t: Throwable) {
        Log.w("StopDaemon", "task listener transaction $code failed", t)
        true
    }
}
