package com.roploop.app

import android.app.Application
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.util.Date

/**
 * طبقة التطبيق: تسجل أي انهيار غير متوقع في crash.log
 * ليسهل تشخيصه على أي جهاز.
 */
class RoploopApp : Application() {

    override fun onCreate() {
        super.onCreate()
        val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, ex ->
            try {
                val sw = StringWriter()
                ex.printStackTrace(PrintWriter(sw))
                File(filesDir, CRASH_LOG).writeText(
                    "EX: ${ex.toString()}\n" +
                        "TIME: ${Date()}\n" +
                        "THREAD: ${thread.name}\n" +
                        sw
                )
            } catch (_: Exception) {
                // لا نريد انهياراً ثانياً أثناء التسجيل
            }
            defaultHandler?.uncaughtException(thread, ex)
        }
    }

    companion object {
        const val CRASH_LOG = "crash.log"
    }
}
