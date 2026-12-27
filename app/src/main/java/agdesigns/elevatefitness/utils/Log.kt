package agdesigns.elevatefitness.utils

import android.util.Log as AndroidLog

/** The only place that knows how the platform writes logs. */
object Log {
    fun d(tag: String, message: String, error: Throwable? = null) {
        AndroidLog.d(tag, message, error)
    }

    fun i(tag: String, message: String, error: Throwable? = null) {
        AndroidLog.i(tag, message, error)
    }

    fun w(tag: String, message: String, error: Throwable? = null) {
        AndroidLog.w(tag, message, error)
    }

    fun e(tag: String, message: String, error: Throwable? = null) {
        AndroidLog.e(tag, message, error)
    }
}
