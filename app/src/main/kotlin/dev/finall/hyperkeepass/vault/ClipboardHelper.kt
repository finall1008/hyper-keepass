package dev.finall.hyperkeepass.vault

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.PersistableBundle

object ClipboardHelper {

    private val handler = Handler(Looper.getMainLooper())
    private var pendingClear: Runnable? = null

    fun copySensitive(
        context: Context,
        label: String,
        value: String,
        clearAfterSeconds: Int = 20,
        isSensitive: Boolean = true,
    ) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        val clip = ClipData.newPlainText(label, value).apply {
            if (isSensitive) {
                description.extras = PersistableBundle().apply {
                    putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
                }
            }
        }
        cm.setPrimaryClip(clip)

        pendingClear?.let { handler.removeCallbacks(it) }
        if (isSensitive && clearAfterSeconds > 0) {
            val task = Runnable {
                runCatching {
                    val current = cm.primaryClip?.getItemAt(0)?.text?.toString()
                    if (current == value) {
                        cm.clearPrimaryClip()
                    }
                }
            }
            pendingClear = task
            handler.postDelayed(task, clearAfterSeconds * 1000L)
        }
    }
}
