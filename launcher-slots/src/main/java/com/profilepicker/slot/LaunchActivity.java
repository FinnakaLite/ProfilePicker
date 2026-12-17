package com.profilepicker.slot;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Toast;

/**
 * The whole launcher stub: opens Profile Picker's picker for this slot (BuildConfig.SLOT,
 * "1".."4"), then goes away. Profile Picker decides which web app that is: the one with
 * policy id N, otherwise the Nth web app in its policy.
 *
 * This must never crash: it runs from kiosk launchers, and it is a Theme.NoDisplay activity,
 * which has to finish before onResume whatever happens.
 */
public class LaunchActivity extends Activity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        try {
            Uri link = new Uri.Builder()
                    .scheme("profilepicker")
                    .authority("open")
                    .appendQueryParameter("slot", BuildConfig.SLOT)
                    // Only read by Profile Picker versions that predate slot=; newer ones ignore it.
                    .appendQueryParameter("site", BuildConfig.SLOT)
                    .build();
            Intent intent = new Intent(Intent.ACTION_VIEW, link)
                    .setPackage("com.profilepicker.app")
                    // Same as Profile Picker's own home-screen shortcuts: a fresh picker on every tap.
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(intent);
        } catch (ActivityNotFoundException e) {
            toast(getString(R.string.not_installed));
        } catch (RuntimeException e) {
            // E.g. SecurityException, or "Activity could not be started" when lock task mode
            // (kiosk) refuses the start. Nothing to do but say so.
            toast(getString(R.string.could_not_open));
        } finally {
            finish();
        }
    }

    private void toast(String text) {
        try {
            Toast.makeText(getApplicationContext(), text, Toast.LENGTH_LONG).show();
        } catch (RuntimeException ignored) {
            // A toast is only a courtesy; never let it crash the stub.
        }
    }
}
