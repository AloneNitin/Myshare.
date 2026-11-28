package com.myshare.premium

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.myshare.premium.ui.MyShareApp
import com.myshare.premium.ui.theme.MyShareTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MyShareTheme {
                MyShareApp()
            }
        }
    }
}
