package com.myshare.premium

import android.os.Bundle
import android.os.Build
import android.Manifest
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.myshare.premium.ui.MyShareApp
import com.myshare.premium.ui.theme.MyShareTheme

class MainActivity : ComponentActivity() {
    private val permissionRequest =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { results ->
            val nearbyPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                Manifest.permission.NEARBY_WIFI_DEVICES
            } else {
                Manifest.permission.ACCESS_FINE_LOCATION
            }
            if (results[nearbyPermission] == false) {
                Toast.makeText(
                    this,
                    "Allow Nearby devices permission so MyShare can find and connect to phones.",
                    Toast.LENGTH_LONG
                ).show()
            }
            // Notification permission is optional for foreground transfer notifications.
            // A denial must not prevent the user from opening MyShare.
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val requiredPermissions = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
            val wifiPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                Manifest.permission.NEARBY_WIFI_DEVICES
            } else {
                Manifest.permission.ACCESS_FINE_LOCATION
            }
            if (checkSelfPermission(wifiPermission) != PackageManager.PERMISSION_GRANTED) {
                add(wifiPermission)
            }
        }

        // Ask once automatically when the app opens. Android still requires the
        // user to approve nearby-device access; MyShare cannot grant it silently.
        if (requiredPermissions.isNotEmpty()) {
            permissionRequest.launch(requiredPermissions.toTypedArray())
        }

        setContent {
            MyShareTheme {
                MyShareApp()
            }
        }
    }
}
