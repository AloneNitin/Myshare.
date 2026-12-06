package com.myshare.premium

import android.os.Bundle
import android.os.Build
import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.myshare.premium.ui.MyShareApp
import com.myshare.premium.ui.theme.MyShareTheme

class MainActivity : ComponentActivity() {
    private val permissionRequest =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val requiredPermissions = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
            val wifiPermission = if (Build.VERSION.SDK_INT >= 33) {
                Manifest.permission.NEARBY_WIFI_DEVICES
            } else {
                Manifest.permission.ACCESS_FINE_LOCATION
            }
            if (checkSelfPermission(wifiPermission) != PackageManager.PERMISSION_GRANTED) {
                add(wifiPermission)
            }
        }
        // Request the startup permissions in one activity-result flow to avoid
        // overlapping permission launches when the activity is first created.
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
