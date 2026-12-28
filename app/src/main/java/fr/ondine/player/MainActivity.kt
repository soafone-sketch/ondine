package fr.ondine.player

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import fr.ondine.player.data.Graph
import fr.ondine.player.ui.OndineRoot
import fr.ondine.player.ui.OndineTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        val transparent = android.graphics.Color.TRANSPARENT
        enableEdgeToEdge(SystemBarStyle.dark(transparent), SystemBarStyle.dark(transparent))
        super.onCreate(savedInstanceState)
        setContent { OndineTheme { OndineRoot() } }
    }

    override fun onStart() {
        super.onStart()
        Graph.player.connect()
    }

    override fun onStop() {
        Graph.player.disconnect()
        super.onStop()
    }
}
