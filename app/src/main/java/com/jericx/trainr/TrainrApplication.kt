package com.jericx.trainr

import android.app.Application
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.jericx.trainr.data.alerts.TimerNotification
import com.jericx.trainr.data.catalog.OwnExerciseShelf
import com.jericx.trainr.data.purchases.Entitlements
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@HiltAndroidApp
class TrainrApplication : Application() {

    @Inject
    lateinit var entitlements: Entitlements

    @Inject
    lateinit var ownExercises: OwnExerciseShelf

    override fun onCreate() {
        super.onCreate()

        // Configured here rather than on a screen: the SDK has to be running
        // before anything asks what the person has paid for.
        entitlements.configure()

        // Read off the main thread before any screen asks what a movement is.
        CoroutineScope(Dispatchers.IO).launch { runCatching { ownExercises.warm() } }

        // Whatever the lock screen said has been seen once the app is in front.
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) = TimerNotification.dismissAll(this@TrainrApplication)
        })
    }
}
