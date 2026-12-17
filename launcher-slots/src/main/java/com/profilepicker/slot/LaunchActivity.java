package com.profilepicker.slot;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Toast;

/**
 * The whole launcher stub: opens Profile Picker's picker for the web app whose policy id is
 * this slot's number (BuildConfig.SITE, "1".."4"), then goes away.
 */
public class LaunchActivity extends Activity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Uri link = new Uri.Builder()
                .scheme("profilepicker")
                .authority("open")
                .appendQueryParameter("site", BuildConfig.SITE)
                .build();
        Intent intent = new Intent(Intent.ACTION_VIEW, link)
                .setPackage("com.profilepicker.app")
                // Same as Profile Picker's own home-screen shortcuts: a fresh picker on every tap.
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException | SecurityException e) {
            Toast.makeText(this, R.string.not_installed, Toast.LENGTH_LONG).show();
        }
        // Theme.NoDisplay: must finish before onResume.
        finish();
    }
}
