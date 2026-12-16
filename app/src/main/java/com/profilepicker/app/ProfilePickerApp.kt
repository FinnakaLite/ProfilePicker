package com.profilepicker.app

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat

/** Applies the MDM policy when the app starts, and again whenever the MDM changes it. */
class ProfilePickerApp : Application() {

    override fun onCreate() {
        super.onCreate()
        ManagedConfig.sync(this)

        // Android only delivers this to receivers registered while the app is running;
        // when the app isn't running, the next start picks up the new policy instead.
        ContextCompat.registerReceiver(
            this,
            object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) = ManagedConfig.sync(context)
            },
            IntentFilter(Intent.ACTION_APPLICATION_RESTRICTIONS_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }
}
