package com.jericx.trainr.presentation.workout.components

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.content.edit

// Leave to say a countdown is over on the lock screen, asked for the first
// time one runs, a rest or a hold: that is the moment the question explains
// itself. It is asked once. Someone who said no is not asked again every time
// they tick a set.
@Composable
fun AskToNotifyOnFirstCountdown(isCountingDown: Boolean) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return

    val context = LocalContext.current
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}

    LaunchedEffect(isCountingDown) {
        if (!isCountingDown || context.mayNotify() || context.wasAsked()) return@LaunchedEffect
        context.rememberAsking()
        ask.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
}

private fun Context.mayNotify(): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
        PackageManager.PERMISSION_GRANTED

private fun Context.wasAsked(): Boolean = preferences().getBoolean(KEY_ASKED, false)

private fun Context.rememberAsking() = preferences().edit { putBoolean(KEY_ASKED, true) }

private fun Context.preferences() = getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)

private const val PREFERENCES = "timer_alerts"
private const val KEY_ASKED = "asked_to_notify"
