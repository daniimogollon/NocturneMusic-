package com.dani.nocturne

import android.Manifest
import android.content.ContentUris
import android.content.Intent
import android.os.Build
import android.os.Looper
import android.provider.MediaStore
import android.util.Base64
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.getcapacitor.JSArray
import com.getcapacitor.JSObject
import com.getcapacitor.Plugin
import com.getcapacitor.PluginCall
import com.getcapacitor.PluginMethod
import com.getcapacitor.annotation.CapacitorPlugin
import com.getcapacitor.annotation.Permission
import com.getcapacitor.PermissionState
import com.getcapacitor.annotation.PermissionCallback
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture

@CapacitorPlugin(
    name = "NocturneNativeMedia",
    permissions = [
        Permission(alias = "notifications", strings = [Manifest.permission.POST_NOTIFICATIONS]),
        Permission(alias = "audio", strings = [Manifest.permission.READ_MEDIA_AUDIO]),
        Permission(alias = "audioLegacy", strings = [Manifest.permission.READ_EXTERNAL_STORAGE])
    ]
)
class NocturneMediaPlugin : Plugin() {
    companion object {
        @Volatile var instance: NocturneMediaPlugin? = null
    }

    override fun load() {
        super.load()
        instance = this
        PlaybackService.webAction = { action, value ->
            val event = JSObject()
            event.put("action", action)
            event.put("value", value)
            instance?.notifyListeners("mediaAction", event)
        }
        val intent = Intent(context, PlaybackService::class.java)
        context.startService(intent)
    }


    @PluginMethod
    fun checkPermissions(call: PluginCall) {
        val result = JSObject()
        result.put("audio", getPermissionState(if (Build.VERSION.SDK_INT >= 33) "audio" else "audioLegacy") == PermissionState.GRANTED)
        result.put("audioLegacy", getPermissionState("audioLegacy") == PermissionState.GRANTED)
        result.put("notifications", Build.VERSION.SDK_INT < 33 || getPermissionState("notifications") == PermissionState.GRANTED)
        call.resolve(result)
    }

    @PluginMethod
    fun solicitarPermisos(call: PluginCall) {
        val aliases = if (Build.VERSION.SDK_INT >= 33) arrayOf("notifications", "audio") else arrayOf("audioLegacy")
        requestPermissionForAliases(aliases, call, "permissionResult")
    }

    @PermissionCallback
    private fun permissionResult(call: PluginCall) {
        val result = JSObject()
        result.put("notifications", if (Build.VERSION.SDK_INT >= 33) getPermissionState("notifications") == PermissionState.GRANTED else true)
        result.put("audio", getPermissionState(if (Build.VERSION.SDK_INT >= 33) "audio" else "audioLegacy") == PermissionState.GRANTED)
        call.resolve(result)
    }

    @PluginMethod
    fun solicitarPermisoBiblioteca(call: PluginCall) {
        val alias = if (Build.VERSION.SDK_INT >= 33) "audio" else "audioLegacy"
        if (getPermissionState(alias) == PermissionState.GRANTED) {
            val result = JSObject()
            result.put("granted", true)
            call.resolve(result)
            return
        }
        requestPermissionForAlias(alias, call, "libraryPermissionResult")
    }

    @PermissionCallback
    private fun libraryPermissionResult(call: PluginCall) {
        val alias = if (Build.VERSION.SDK_INT >= 33) "audio" else "audioLegacy"
        val result = JSObject()
        result.put("granted", getPermissionState(alias) == PermissionState.GRANTED)
        call.resolve(result)
    }

    @PluginMethod
    fun solicitarPermisoNotificaciones(call: PluginCall) {
        if (Build.VERSION.SDK_INT < 33 || getPermissionState("notifications") == PermissionState.GRANTED) {
            val result = JSObject()
            result.put("granted", true)
            call.resolve(result)
            return
        }
        requestPermissionForAlias("notifications", call, "notificationPermissionResult")
    }

    @PermissionCallback
    private fun notificationPermissionResult(call: PluginCall) {
        val result = JSObject()
        result.put("granted", Build.VERSION.SDK_INT < 33 || getPermissionState("notifications") == PermissionState.GRANTED)
        call.resolve(result)
    }

    @PluginMethod
    fun actualizar(call: PluginCall) {
        val title = call.getString("title") ?: "NocturneMusic"
        val artist = call.getString("artist") ?: "Desconocido"
        val album = call.getString("album") ?: ""
        val artworkData = call.getString("artwork") ?: ""
        val duration = ((call.getDouble("duration") ?: 0.0) * 1000).toLong()
        val position = ((call.getDouble("position") ?: 0.0) * 1000).toLong()
        val playing = call.getBoolean("playing") ?: false
        val raw = artworkData.substringAfter(",", artworkData)
        val artwork = runCatching { if (raw.isNotBlank()) Base64.decode(raw, Base64.DEFAULT) else null }.getOrNull()
        PlaybackService.instance?.update(title, artist, album, duration, position, playing, artwork)
        call.resolve()
    }

    @PluginMethod
    fun actualizarEstado(call: PluginCall) {
        val position = ((call.getDouble("position") ?: 0.0) * 1000).toLong()
        val duration = ((call.getDouble("duration") ?: 0.0) * 1000).toLong()
        val playing = call.getBoolean("playing") ?: false
        PlaybackService.instance?.updatePlaybackState(position, duration, playing)
        call.resolve()
    }

    @PluginMethod
    fun listarCanciones(call: PluginCall) {
        if (getPermissionState(if (Build.VERSION.SDK_INT >= 33) "audio" else "audioLegacy") != PermissionState.GRANTED) {
            call.reject("Primero concede permiso para acceder a los archivos de audio.")
            return
        }
        val songs = JSArray()
        val base = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val columns = arrayOf(MediaStore.Audio.Media._ID, MediaStore.Audio.Media.DISPLAY_NAME, MediaStore.Audio.Media.MIME_TYPE)
        context.contentResolver.query(base, columns, null, null, MediaStore.Audio.Media.TITLE + " ASC")?.use { cursor ->
            while (cursor.moveToNext()) {
                val item = JSObject()
                item.put("id", cursor.getLong(0))
                item.put("nombre", cursor.getString(1) ?: "audio")
                item.put("tipo", cursor.getString(2) ?: "audio/mpeg")
                songs.put(item)
            }
        }
        val result = JSObject()
        result.put("canciones", songs)
        call.resolve(result)
    }

    @PluginMethod
    fun leerAudio(call: PluginCall) {
        if (getPermissionState(if (Build.VERSION.SDK_INT >= 33) "audio" else "audioLegacy") != PermissionState.GRANTED) {
            call.reject("No hay permiso para leer audio.")
            return
        }
        val id = call.getLong("id") ?: run {
            call.reject("ID de audio no válido.")
            return
        }
        try {
            val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: throw IllegalStateException("No se pudo abrir el archivo.")
            val result = JSObject()
            result.put("base64", Base64.encodeToString(bytes, Base64.NO_WRAP))
            call.resolve(result)
        } catch (e: Exception) {
            call.reject("No se pudo leer el audio: ${e.message}")
        }
    }

    override fun handleOnDestroy() {
        PlaybackService.webAction = null
        instance = null
        super.handleOnDestroy()
    }
}

class PlaybackService : MediaSessionService() {
    companion object {
        @Volatile var instance: PlaybackService? = null
        var webAction: ((String, String) -> Unit)? = null
    }

    lateinit var webPlayer: NocturneWebPlayer
        private set
    private var mediaSession: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
        webPlayer = NocturneWebPlayer()
        mediaSession = MediaSession.Builder(this, webPlayer).setId("NocturneMusic").build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    fun update(title: String, artist: String, album: String, durationMs: Long, positionMs: Long, playing: Boolean, artwork: ByteArray?) {
        webPlayer.update(title, artist, album, durationMs, positionMs, playing, artwork)
    }

    fun updatePlaybackState(positionMs: Long, durationMs: Long, playing: Boolean) {
        webPlayer.updatePlaybackState(positionMs, durationMs, playing)
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (!webPlayer.isPlaying) stopSelf()
    }

    override fun onDestroy() {
        mediaSession?.release()
        mediaSession = null
        instance = null
        super.onDestroy()
    }
}

class NocturneWebPlayer : SimpleBasePlayer(Looper.getMainLooper()) {
    private var title = "NocturneMusic"
    private var artist = "Reproduciendo música"
    private var album = ""
    private var durationMs = 0L
    private var positionMs = 0L
    private var playing = false
    private var artwork: ByteArray? = null
    private var hasTrack = false

    private val supportedCommands = Player.Commands.Builder()
        .add(Player.COMMAND_PLAY_PAUSE)
        .add(Player.COMMAND_GET_CURRENT_MEDIA_ITEM)
        .add(Player.COMMAND_GET_TIMELINE)
        .add(Player.COMMAND_GET_METADATA)
        .add(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)
        .add(Player.COMMAND_SEEK_TO_NEXT)
        .add(Player.COMMAND_SEEK_TO_PREVIOUS)
        .add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
        .add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
        .add(Player.COMMAND_PREPARE)
        .add(Player.COMMAND_STOP)
        .build()

    override fun getState(): State {
        val metadataBuilder = androidx.media3.common.MediaMetadata.Builder().setTitle(title).setArtist(artist).setAlbumTitle(album)
        artwork?.let { metadataBuilder.setArtworkData(it, androidx.media3.common.MediaMetadata.PICTURE_TYPE_FRONT_COVER) }
        val metadata = metadataBuilder.build()
        val item = MediaItem.Builder().setMediaId("nocturne-current-track").setMediaMetadata(metadata).build()
        val itemData = SimpleBasePlayer.MediaItemData.Builder("nocturne-current-track")
            .setMediaItem(item).setMediaMetadata(metadata)
            .setDurationUs(if (durationMs > 0) durationMs * 1000 else androidx.media3.common.C.TIME_UNSET)
            .setIsSeekable(durationMs > 0).build()
        val builder = State.Builder()
            .setAvailableCommands(supportedCommands)
            .setPlaybackState(if (hasTrack) Player.STATE_READY else Player.STATE_IDLE)
            .setPlayWhenReady(playing, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
            .setContentPositionMs(positionMs.coerceAtLeast(0))
            .setSeekBackIncrementMs(10000).setSeekForwardIncrementMs(10000)
            .setMaxSeekToPreviousPositionMs(3000)
            .setPlaylist(if (hasTrack) listOf(itemData) else emptyList())
        if (hasTrack) builder.setCurrentMediaItemIndex(0)
        return builder.build()
    }

    fun update(title: String, artist: String, album: String, durationMs: Long, positionMs: Long, playing: Boolean, artwork: ByteArray?) {
        this.title = title.ifBlank { "NocturneMusic" }
        this.artist = artist.ifBlank { "Desconocido" }
        this.album = album
        this.durationMs = durationMs.coerceAtLeast(0)
        this.positionMs = positionMs.coerceAtLeast(0)
        this.playing = playing
        this.artwork = artwork
        hasTrack = true
        invalidateState()
    }

    fun updatePlaybackState(positionMs: Long, durationMs: Long, playing: Boolean) {
        this.positionMs = positionMs.coerceAtLeast(0)
        if (durationMs > 0) this.durationMs = durationMs
        this.playing = playing
        invalidateState()
    }

    override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
        playing = playWhenReady
        PlaybackService.webAction?.invoke(if (playWhenReady) "play" else "pause", "")
        invalidateState()
        return Futures.immediateVoidFuture()
    }

    override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int): ListenableFuture<*> {
        when (seekCommand) {
            Player.COMMAND_SEEK_TO_NEXT, Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM -> PlaybackService.webAction?.invoke("next", "")
            Player.COMMAND_SEEK_TO_PREVIOUS, Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM -> PlaybackService.webAction?.invoke("previous", "")
            else -> {
                this.positionMs = positionMs.coerceAtLeast(0)
                PlaybackService.webAction?.invoke("seek", this.positionMs.toString())
            }
        }
        invalidateState()
        return Futures.immediateVoidFuture()
    }

    override fun handleStop(): ListenableFuture<*> {
        playing = false
        PlaybackService.webAction?.invoke("pause", "")
        invalidateState()
        return Futures.immediateVoidFuture()
    }

    override fun handlePrepare(): ListenableFuture<*> = Futures.immediateVoidFuture()
}
