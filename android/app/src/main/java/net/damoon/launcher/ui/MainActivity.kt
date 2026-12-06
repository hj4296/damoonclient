package net.damoon.launcher.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import net.damoon.launcher.game.GameActivity

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lifecycleScope.launch {
            vm.launchRequests.collect {
                startActivity(Intent(this@MainActivity, GameActivity::class.java))
            }
        }
        setContent {
            DamoonTheme {
                DamoonApp(vm)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        vm.checkLastExit()
        vm.refresh()
    }
}
