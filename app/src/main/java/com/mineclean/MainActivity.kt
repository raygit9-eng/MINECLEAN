package com.mineclean

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.mineclean.settings.ThemeMode
import com.mineclean.ui.MineCleanViewModel
import com.mineclean.ui.screens.*
import com.mineclean.ui.theme.MineCleanTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        setContent {
            val vm: MineCleanViewModel = viewModel()
            val s by vm.settings.collectAsStateWithLifecycle()
            MineCleanTheme(s.theme == ThemeMode.AMOLED) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    val nav = rememberNavController()
                    NavHost(nav, "home") {
                        composable("home") {
                            HomeScreen(vm, { nav.navigate("editor") }, { nav.navigate("settings") }, { nav.navigate("processing") })
                        }
                        composable("editor") {
                            EditorScreen(vm, onBack = { nav.popBackStack() }, onExport = { nav.navigate("processing") })
                        }
                        composable("processing") {
                            ProcessingScreen(vm, onHome = { nav.popBackStack("home", false) })
                        }
                        composable("settings") { SettingsScreen(vm) { nav.popBackStack() } }
                    }
                }
            }
        }
    }
}
