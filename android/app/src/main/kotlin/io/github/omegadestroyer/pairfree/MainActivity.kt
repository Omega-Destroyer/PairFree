package io.github.omegadestroyer.pairfree

import android.content.Context
import android.content.Intent
import android.hardware.usb.UsbManager
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.core.content.IntentCompat
import io.github.omegadestroyer.pairfree.ui.PairFreeApp
import io.github.omegadestroyer.pairfree.ui.theme.LookSystemBars
import io.github.omegadestroyer.pairfree.ui.theme.LookTheme

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()

    override fun attachBaseContext(newBase: Context) = super.attachBaseContext(Languages.wrap(newBase))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) opened(intent)
        enableEdgeToEdge()
        setContent {
            LookTheme {
                // Light icons on a dark look, dark ones on a light look, whatever the phone's theme
                LookSystemBars()
                PairFreeApp(vm)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        opened(intent)
    }

    private fun opened(intent: Intent?) {
        if (intent?.action == UsbManager.ACTION_USB_DEVICE_ATTACHED) vm.donglePluggedIn() else shared(intent)
    }

    /**
     * A bug report shared to the app goes to the EQ capture (docs/DESIGN.md). Android shares
     * a bug report together with its screenshot, as several files; the reader skips the image.
     */
    private fun shared(intent: Intent?) {
        val files = when (intent?.action) {
            Intent.ACTION_SEND -> listOfNotNull(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java))
            Intent.ACTION_SEND_MULTIPLE -> IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
            else -> return
        }
        if (files.isNotEmpty()) vm.importBugReport(files)
    }
}
