package blue.mariner.mariner

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import blue.mariner.mariner.core.design.MarinerTheme
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MarinerTheme {
                MarinerRoot()
            }
        }
    }
}
