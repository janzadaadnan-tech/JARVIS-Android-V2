package com.jarvis.assistant

import android.app.Application
import com.jarvis.assistant.diagnostics.CrashReporter

class JarvisApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        // Install first so that a crash in any later init is recorded.
        CrashReporter.install(this)
    }
}
