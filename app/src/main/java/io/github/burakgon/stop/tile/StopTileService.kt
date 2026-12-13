package io.github.burakgon.stop.tile

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast
import io.github.burakgon.stop.R
import io.github.burakgon.stop.graph
import io.github.burakgon.stop.model.AppSettings
import io.github.burakgon.stop.model.TileAction
import io.github.burakgon.stop.ui.MainActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Quick Settings tile. Depending on the "Quick Settings tile action" setting it either stops every
 * blocked app running in the background right now, or turns protection on and off.
 */
class StopTileService : TileService() {
    private var listening: Job? = null

    override fun onStartListening() {
        val daemon = graph.daemon
        daemon.connect()
        // The process may have just been started for the tile, so follow the connection as it comes up.
        // Settings are followed too, so the tile matches the master switch while it's on screen.
        listening = graph.scope.launch(Dispatchers.Main) {
            combine(daemon.service, graph.settings.settings) { service, settings -> (service != null) to settings }
                .collect { (ready, settings) -> render(ready, settings) }
        }
    }

    override fun onStopListening() {
        listening?.cancel()
        listening = null
    }

    override fun onClick() {
        graph.scope.launch {
            val settings = graph.settings.current()
            when (settings.tileAction) {
                TileAction.STOP_NOW -> stopNow()
                TileAction.START_PAUSE -> togglePaused(settings)
            }
        }
    }

    private suspend fun stopNow() {
        val daemon = graph.daemon
        if (daemon.awaitService(CONNECT_TIMEOUT_MS) == null) {
            withContext(Dispatchers.Main) { openApp() }
            return
        }
        val stopped = daemon.call { it.stopAllBlocked() }
        withContext(Dispatchers.Main) {
            val text = when (stopped) {
                null -> getString(R.string.stop_all_unavailable)
                0 -> getString(R.string.stop_all_none)
                else -> resources.getQuantityString(R.plurals.stop_all_result, stopped, stopped)
            }
            Toast.makeText(this@StopTileService, text, Toast.LENGTH_SHORT).show()
        }
    }

    /**
     * Flips the master switch, through the same setting the in-app switch writes; the daemon picks
     * it up from there. Pausing needs no daemon. Resuming does, so if it can't be reached the app
     * opens to show why, instead of looking like it's running.
     */
    private suspend fun togglePaused(settings: AppSettings) {
        if (!settings.onboarded) {
            withContext(Dispatchers.Main) { openApp() }
            return
        }
        graph.settings.update { it.copy(protectionEnabled = !it.protectionEnabled) }
        val enabled = graph.settings.current().protectionEnabled
        val reachable = !enabled || graph.daemon.awaitService(CONNECT_TIMEOUT_MS) != null
        withContext(Dispatchers.Main) {
            val text = getString(if (enabled) R.string.tile_toggle_running else R.string.tile_toggle_paused)
            Toast.makeText(this@StopTileService, text, Toast.LENGTH_SHORT).show()
            if (!reachable) openApp()
        }
    }

    private fun render(ready: Boolean, settings: AppSettings) {
        val tile = qsTile ?: return
        tile.label = getString(R.string.tile_label)
        // Never STATE_UNAVAILABLE: the system ignores taps on it, and a tap is what opens Stop.
        val subtitle = when (settings.tileAction) {
            TileAction.STOP_NOW -> {
                tile.state = Tile.STATE_INACTIVE
                if (ready) R.string.tile_subtitle_ready else R.string.tile_subtitle_paused
            }
            TileAction.START_PAUSE -> {
                tile.state = if (settings.protectionEnabled) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
                if (settings.protectionEnabled) R.string.tile_subtitle_running else R.string.tile_subtitle_paused
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = getString(subtitle)
        }
        tile.updateTile()
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun openApp() {
        val intent = MainActivity.intent(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE))
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }

    companion object {
        private const val CONNECT_TIMEOUT_MS = 3_000L

        /** Asks the system to redraw the tile, e.g. after the master switch changed in the app. */
        fun requestUpdate(context: Context) {
            runCatching { TileService.requestListeningState(context, ComponentName(context, StopTileService::class.java)) }
        }
    }
}
