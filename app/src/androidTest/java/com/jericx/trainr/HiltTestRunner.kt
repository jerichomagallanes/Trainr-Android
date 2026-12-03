package com.jericx.trainr

import android.Manifest
import android.app.Application
import android.content.Context
import android.os.Build
import androidx.test.runner.AndroidJUnitRunner
import dagger.hilt.android.testing.HiltTestApplication

// Swaps the app's Application for Hilt's, which is what lets a test inject the
// real graph. TrainrApplication's own start-up - the purchases SDK - does not
// run under it, and no instrumented test depends on it.
class HiltTestRunner : AndroidJUnitRunner() {
    override fun newApplication(
        classLoader: ClassLoader?,
        className: String?,
        context: Context?
    ): Application = super.newApplication(classLoader, HiltTestApplication::class.java.name, context)

    // The first rest of a workout asks for leave to notify. That is a system
    // dialog, and one left over a screen under test stops every tap after it,
    // so the leave is given before any test starts.
    override fun onStart() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            uiAutomation.grantRuntimePermission(
                targetContext.packageName, Manifest.permission.POST_NOTIFICATIONS
            )
        }
        super.onStart()
    }
}
