package facil.app

import android.app.role.RoleManager
import android.content.ComponentCallbacks2
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.ContactsContract
import android.provider.Settings
import android.telecom.TelecomManager
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import kotlinx.coroutines.flow.map

class MainActivity : ComponentActivity(), Hands {
    private val brain: Brain by viewModels()
    private var then: (() -> Unit)? = null

    private val permissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { then?.invoke(); then = null }
    private val role = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { then?.invoke(); then = null }
    private val photo = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { it?.let(brain::photo) }

    private val someone = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { it.data?.data?.let(brain::picked) }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        volumeControlStream = android.media.AudioManager.STREAM_MUSIC
        brain.hands = this
        val folds = WindowInfoTracker.getOrCreate(this).windowLayoutInfo(this as android.app.Activity)
            .map { i -> i.displayFeatures.filterIsInstance<FoldingFeature>().firstOrNull { it.state == FoldingFeature.State.HALF_OPENED } }
        setContent {
            val fold by folds.collectAsState(null)
            BackHandler { brain.back() }
            CompositionLocalProvider(LocalPaint provides brain.look.paint) { Window(fold) }
        }
        if (state == null) arrived(intent)
    }

    @Composable
    private fun Window(fold: FoldingFeature?) {
        val bg = when (brain.at) { At.HELP -> alarm; At.LIGHT -> androidx.compose.ui.graphics.Color.White; else -> paint.bg }
        LaunchedEffect(bg) {
            val light = brain.at == At.LIGHT || brain.at != At.HELP && brain.look == Look.CREAM
            WindowCompat.getInsetsController(window, window.decorView).run { isAppearanceLightStatusBars = light; isAppearanceLightNavigationBars = light }
            window.attributes = window.attributes.apply { screenBrightness = if (brain.at == At.LIGHT) 1f else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE }
        }
        // Everything is sized to fill the screen already, so the system's own text size has nothing left to add.
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1f)) {
            BoxWithConstraints(Modifier.fillMaxSize().background(bg).windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout))) {
                val w = maxWidth
                val h = maxHeight
                val book = fold?.orientation == FoldingFeature.Orientation.VERTICAL
                val room = when {
                    fold != null && !book && w >= 600.dp -> Room(minOf(w * .0055f, h * .0048f), Split.DESK, 28.dp)
                    fold != null && !book -> Room(minOf(w * .01f, h * .00435f), Split.STACK, 28.dp)
                    book || w > h * .75f && w >= 600.dp -> Room(minOf(w * .005f, h * .0087f), Split.SIDE, if (book) 28.dp else 20.dp)
                    else -> Room(minOf(w * .01f, h * .0052f), Split.ONE, 0.dp)
                }
                CompositionLocalProvider(LocalRoom provides room) {
                    Box(Modifier.fillMaxSize().consumeWindowInsets(WindowInsets.systemBars).imePadding()) { brain.Now() }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); setIntent(intent); arrived(intent) }

    private fun arrived(i: Intent) {
        // Calls and reminders have to show over the lock screen; the rest waits behind it.
        val urgent = i.action == "call" || i.action == "med"
        setShowWhenLocked(urgent)
        setTurnScreenOn(urgent)
        brain.arrived(i)
    }

    override fun onResume() {
        super.onResume()
        brain.resumed = true
        brain.checkRoles()
        brain.refresh()
        if (brain.store.ready) brain.warm()
    }

    /** The list of keyboards opens over this screen without leaving it. */
    override fun onWindowFocusChanged(focused: Boolean) { super.onWindowFocusChanged(focused); brain.focused = focused; if (focused) brain.checkRoles() }

    override fun onPause() { brain.resumed = false; super.onPause() }
    override fun onStart() { super.onStart(); Alerts.onScreen = true }
    override fun onStop() { Alerts.onScreen = false; if (!isChangingConfigurations) { brain.quiet(); brain.away() }; super.onStop() }

    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) { super.onTrimMemory(level); if (level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) brain.rest() }

    override fun onDestroy() { if (brain.hands === this) brain.hands = null; super.onDestroy() }

    override fun ask(permissions: List<String>, then: () -> Unit) {
        val missing = permissions.filter { !may(it) }
        if (missing.isEmpty()) return then()
        this.then = then
        this.permissions.launch(missing.toTypedArray())
    }

    override fun ask(role: String, then: () -> Unit) {
        this.then = then
        val ok = if (Build.VERSION.SDK_INT >= 29) getSystemService(RoleManager::class.java).run {
            isRoleAvailable(role) && runCatching { this@MainActivity.role.launch(createRequestRoleIntent(role)) }.isSuccess
        } else false
        if (!ok) runCatching {
            this.role.launch(if (role.endsWith("HOME")) Intent(Settings.ACTION_HOME_SETTINGS)
            else Intent(TelecomManager.ACTION_CHANGE_DEFAULT_DIALER).putExtra(TelecomManager.EXTRA_CHANGE_DEFAULT_DIALER_PACKAGE_NAME, packageName))
        }
    }

    override fun appInfo() { runCatching { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.fromParts("package", packageName, null))) } }

    override fun settings(page: String) { runCatching { startActivity(Intent(page)) }.onFailure { appInfo() } }

    override fun pickContact() { runCatching { someone.launch(Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI)) } }

    override fun pickPhoto() = photo.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
}
