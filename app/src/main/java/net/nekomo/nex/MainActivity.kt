package net.nekomo.nex

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import net.nekomo.nex.data.ThemeMode
import net.nekomo.nex.ui.NexApp
import net.nekomo.nex.ui.NexTheme
import net.nekomo.nex.ui.NexViewModel
import net.nekomo.nex.ui.isTv

class MainActivity : ComponentActivity() {
    private val vm: NexViewModel by viewModels()
    private val pendingRepoUrl = mutableStateOf<String?>(null)
    private val pendingTab = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // No screenshots, screen recording or recents thumbnails of NEX
        net.nekomo.nex.util.CapturePolicy.apply(this)
        enableEdgeToEdge()
        handle(intent)
        val tv = isTv(this)
        setContent {
            val settings by vm.settings.collectAsStateWithLifecycle()
            NexTheme(settings?.theme ?: ThemeMode.DARK, tv) {
                NexApp(vm, tv, pendingRepoUrl, pendingTab)
                net.nekomo.nex.ui.DevWarningDialog(enabled = (settings?.devWarning ?: false) && (settings?.legalAckVersion ?: 0) > 0) { vm.updateSettings { it.copy(devWarning = false) } }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    override fun onResume() {
        super.onResume()
        net.nekomo.nex.util.CapturePolicy.apply(this)
        net.nekomo.nex.util.AppIdentity.applyTaskDescription(this)
        vm.rescan()
    }

    private fun handle(intent: Intent?) {
        intent ?: return
        intent.getStringExtra(EXTRA_TAB)?.let { pendingTab.value = it }
        if (intent.action != Intent.ACTION_VIEW) return
        val data = intent.data
        // Assign directly so a second add-repo link without ?url clears the stale value.
        if (data?.scheme == "nex" && data.host == "add-repo") pendingRepoUrl.value = data.getQueryParameter("url")
    }

    companion object {
        const val EXTRA_TAB = "nex_tab"
    }
}
