package com.antigravity.aether

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.antigravity.aether.sensors.TiltSensorController
import com.antigravity.aether.ui.AetherScreen
import com.antigravity.aether.ui.AetherViewModel
import com.antigravity.aether.ui.theme.AetherTheme

class MainActivity : ComponentActivity() {

    private val viewModel: AetherViewModel by viewModels()
    private lateinit var tiltController: TiltSensorController

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )

        tiltController = TiltSensorController(this)

        setContent {
            val lifecycleOwner = LocalLifecycleOwner.current
            DisposableEffect(lifecycleOwner) {
                val observer = LifecycleEventObserver { _, event ->
                    when (event) {
                        Lifecycle.Event.ON_RESUME -> {
                            tiltController.start()
                            viewModel.startAudio()
                        }
                        Lifecycle.Event.ON_PAUSE -> {
                            tiltController.stop()
                            viewModel.stopAudio()
                        }
                        else -> Unit
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose {
                    lifecycleOwner.lifecycle.removeObserver(observer)
                    tiltController.stop()
                    viewModel.stopAudio()
                }
            }

            AetherTheme {
                AetherScreen(
                    viewModel = viewModel,
                    tiltFlow = tiltController.tilt
                )
            }
        }
    }
}
