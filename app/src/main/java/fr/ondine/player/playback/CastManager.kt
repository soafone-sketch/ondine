package fr.ondine.player.playback

import android.content.Context
import androidx.mediarouter.media.MediaRouteSelector
import androidx.mediarouter.media.MediaRouter
import com.google.android.gms.cast.CastMediaControlIntent
import com.google.android.gms.cast.framework.CastContext
import com.google.android.gms.cast.framework.CastOptions
import com.google.android.gms.cast.framework.OptionsProvider
import com.google.android.gms.cast.framework.SessionProvider
import com.google.android.gms.cast.framework.media.CastMediaOptions
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.Executors

/** Récepteur standard de Google : rien à installer ni à déclarer sur le Chromecast. */
private const val RECEIVER = CastMediaControlIntent.DEFAULT_MEDIA_RECEIVER_APPLICATION_ID

/** Lu par les services Google au démarrage (déclaré dans le manifeste). */
class CastOptionsProvider : OptionsProvider {
    // La notification et les commandes de l'écran verrouillé restent celles d'Ondine.
    override fun getCastOptions(context: Context): CastOptions = CastOptions.Builder()
        .setReceiverApplicationId(RECEIVER)
        .setCastMediaOptions(CastMediaOptions.Builder().setMediaSessionEnabled(false).setNotificationOptions(null).build())
        .setResumeSavedSession(false)
        .setEnableReconnectionService(false)
        .setStopReceiverApplicationWhenEndingSession(true)
        .build()

    override fun getAdditionalSessionProviders(context: Context): List<SessionProvider>? = null
}

data class CastDevice(
    val id: String,
    val name: String,
    val connected: Boolean,
    val connecting: Boolean,
    val volume: Int,
    val volumeMax: Int,
)

/** Trouve les Chromecast du réseau et s'y connecte. À utiliser depuis le fil principal. */
class CastManager(private val app: Context) {
    private val _castContext = MutableStateFlow<CastContext?>(null)
    /** Reste nul sur un téléphone sans services Google : le bouton n'apparaît alors pas. */
    val castContext: StateFlow<CastContext?> = _castContext.asStateFlow()

    private val _devices = MutableStateFlow<List<CastDevice>>(emptyList())
    val devices: StateFlow<List<CastDevice>> = _devices.asStateFlow()

    private var started = false
    private val router by lazy { MediaRouter.getInstance(app) }
    private val selector = MediaRouteSelector.Builder()
        .addControlCategory(CastMediaControlIntent.categoryForCast(RECEIVER))
        .build()

    fun init() {
        if (started) return
        started = true
        try {
            CastContext.getSharedInstance(app, Executors.newSingleThreadExecutor()).addOnSuccessListener { context ->
                _castContext.value = context
                router.addCallback(selector, watcher, 0)
                refresh()
            }
        } catch (e: RuntimeException) {
            // Services Google absents ou trop anciens : pas de Chromecast.
        }
    }

    private val watcher = object : MediaRouter.Callback() {
        override fun onRouteAdded(router: MediaRouter, route: MediaRouter.RouteInfo) = refresh()
        override fun onRouteRemoved(router: MediaRouter, route: MediaRouter.RouteInfo) = refresh()
        override fun onRouteChanged(router: MediaRouter, route: MediaRouter.RouteInfo) = refresh()
        override fun onRouteSelected(router: MediaRouter, route: MediaRouter.RouteInfo, reason: Int) = refresh()
        override fun onRouteUnselected(router: MediaRouter, route: MediaRouter.RouteInfo, reason: Int) = refresh()
        override fun onRouteVolumeChanged(router: MediaRouter, route: MediaRouter.RouteInfo) = refresh()
    }

    private val scanner = object : MediaRouter.Callback() {}

    /** Recherche active, seulement tant que la liste est affichée : elle consomme de la batterie. */
    fun startScan() {
        if (_castContext.value != null) router.addCallback(selector, scanner, MediaRouter.CALLBACK_FLAG_PERFORM_ACTIVE_SCAN)
    }

    fun stopScan() {
        if (_castContext.value != null) router.removeCallback(scanner)
    }

    private fun routes() = router.routes.filter { !it.isDefault && it.isEnabled && it.matchesSelector(selector) }

    private fun refresh() {
        _devices.value = routes().map {
            CastDevice(
                id = it.id,
                name = it.name,
                connected = it.isSelected && it.connectionState == MediaRouter.RouteInfo.CONNECTION_STATE_CONNECTED,
                connecting = it.isSelected && it.connectionState == MediaRouter.RouteInfo.CONNECTION_STATE_CONNECTING,
                volume = it.volume,
                volumeMax = it.volumeMax,
            )
        }.sortedBy { it.name.lowercase() }
    }

    fun connect(id: String) {
        routes().firstOrNull { it.id == id }?.select()
    }

    fun disconnect() {
        _castContext.value?.sessionManager?.endCurrentSession(true)
    }

    fun setVolume(id: String, volume: Int) {
        routes().firstOrNull { it.id == id }?.requestSetVolume(volume)
    }
}
