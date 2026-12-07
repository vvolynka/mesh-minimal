package ru.mesh.minimal

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import ru.mesh.minimal.log.DebugLog
import ru.mesh.minimal.ui.MainViewModel
import ru.mesh.minimal.ui.MeshApp

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        DebugLog.init(this)
        DebugLog.i("LIFE", "MainActivity.onCreate")
        enableEdgeToEdge()
        setContent {
            MeshApp(viewModel)
        }
    }

    override fun onStart() {
        super.onStart()
        DebugLog.d("LIFE", "MainActivity.onStart")
    }

    override fun onResume() {
        super.onResume()
        DebugLog.d("LIFE", "MainActivity.onResume")
    }

    override fun onPause() {
        DebugLog.d("LIFE", "MainActivity.onPause")
        super.onPause()
    }

    override fun onStop() {
        DebugLog.d("LIFE", "MainActivity.onStop")
        super.onStop()
    }

    override fun onDestroy() {
        DebugLog.d("LIFE", "MainActivity.onDestroy")
        super.onDestroy()
    }
}
