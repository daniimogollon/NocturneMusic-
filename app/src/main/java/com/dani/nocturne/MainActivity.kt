package com.dani.nocturne

import android.app.Activity
import android.app.Service
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.BroadcastReceiver
import android.Manifest
import android.content.ContentUris
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.MediaStore
import android.webkit.ServiceWorkerClient
import android.webkit.ServiceWorkerController
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.io.File
import java.io.FileOutputStream
import android.net.Uri
import android.os.Bundle
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.JavascriptInterface
import android.graphics.BitmapFactory
import android.util.Base64
import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture


class PlaybackService : MediaSessionService() {
    companion object {
        var instance: PlaybackService? = null
        var webAction: ((String, String) -> Unit)? = null
    }

    lateinit var webPlayer: NocturneWebPlayer
        private set
    private var mediaSession: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
        webPlayer = NocturneWebPlayer()
        mediaSession = MediaSession.Builder(this, webPlayer)
            .setId("NocturneMusic")
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    fun update(title: String, artist: String, album: String, durationMs: Long,
               positionMs: Long, playing: Boolean, artwork: ByteArray?) {
        webPlayer.update(title, artist, album, durationMs, positionMs, playing, artwork)
    }

    fun updatePlaybackState(positionMs: Long, durationMs: Long, playing: Boolean) {
        webPlayer.updatePlaybackState(positionMs, durationMs, playing)
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (!webPlayer.isPlaying) stopSelf()
    }

    override fun onDestroy() {
        mediaSession?.run {
            player.release()
            release()
        }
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
        val metadataBuilder = androidx.media3.common.MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artist)
            .setAlbumTitle(album)
        artwork?.let {
            metadataBuilder.setArtworkData(
                it,
                androidx.media3.common.MediaMetadata.PICTURE_TYPE_FRONT_COVER
            )
        }
        val metadata = metadataBuilder.build()
        val mediaItem = MediaItem.Builder()
            .setMediaId("nocturne-current-track")
            .setMediaMetadata(metadata)
            .build()
        val itemData = SimpleBasePlayer.MediaItemData.Builder("nocturne-current-track")
            .setMediaItem(mediaItem)
            .setMediaMetadata(metadata)
            .setDurationUs(if (durationMs > 0) durationMs * 1000 else androidx.media3.common.C.TIME_UNSET)
            .setIsSeekable(durationMs > 0)
            .build()

        val builder = State.Builder()
            .setAvailableCommands(supportedCommands)
            .setPlaybackState(if (hasTrack) Player.STATE_READY else Player.STATE_IDLE)
            .setPlayWhenReady(playing, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
            .setContentPositionMs(positionMs.coerceAtLeast(0))
            .setSeekBackIncrementMs(10000)
            .setSeekForwardIncrementMs(10000)
            .setMaxSeekToPreviousPositionMs(3000)
            .setPlaylist(if (hasTrack) listOf(itemData) else emptyList())
        if (hasTrack) builder.setCurrentMediaItemIndex(0)
        return builder.build()
    }

    fun update(title: String, artist: String, album: String, durationMs: Long,
               positionMs: Long, playing: Boolean, artwork: ByteArray?) {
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
            Player.COMMAND_SEEK_TO_NEXT, Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM ->
                PlaybackService.webAction?.invoke("next", "")
            Player.COMMAND_SEEK_TO_PREVIOUS, Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM ->
                PlaybackService.webAction?.invoke("previous", "")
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

class MainActivity : Activity() {
    private lateinit var web: WebView
    private var archivos: ValueCallback<Array<Uri>>? = null
    private var paginaLista = false
    private var importacionAutoLanzada = false
    private var nativeTransferOutput: FileOutputStream? = null
    private var nativeTransferFile: File? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        startService(Intent(this, PlaybackService::class.java))
        PlaybackService.webAction = { accion, valor -> accionWeb(accion, valor) }
        web = WebView(this)
        web.addJavascriptInterface(PuenteMedia(), "NocturneNativeMedia")
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest) = musica(request.url)
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                if (request.url.scheme != "nocturne") return false
                if (request.isForMainFrame) pedirPermiso()
                return true
            }
            override fun onPageFinished(view: WebView, url: String) {
                paginaLista = true
                view.evaluateJavascript(BOTON) { intentarImportacionAutomatica() }
            }
        }
        ServiceWorkerController.getInstance().setServiceWorkerClient(object : ServiceWorkerClient() {
            override fun shouldInterceptRequest(request: WebResourceRequest) = musica(request.url)
        })
        web.webChromeClient = object : WebChromeClient() {
            // Abre el selector cuando tocas "Elegir música"
            override fun onShowFileChooser(
                view: WebView, callback: ValueCallback<Array<Uri>>, params: FileChooserParams
            ): Boolean {
                archivos?.onReceiveValue(null)
                archivos = callback
                val elegir = Intent(Intent.ACTION_GET_CONTENT)
                    .addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("*/*")
                    .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, params.mode == FileChooserParams.MODE_OPEN_MULTIPLE)
                startActivityForResult(elegir, 1)
                return true
            }
        }
        web.layoutParams = android.view.ViewGroup.LayoutParams(
            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
            android.view.ViewGroup.LayoutParams.MATCH_PARENT
        )
        setContentView(web)

        // Prueba inspirada en el patrón de Leo: iniciar la carga solo después
        // de que el WebView haya sido conectado a la ventana de la Activity.
        web.post {
            if (web.isAttachedToWindow) {
                web.loadUrl("https://daniimogollon.github.io/NocturneMusic-/")
            } else {
                android.util.Log.e("NocturneWebView", "WebView aún no está conectado a la ventana")
            }
        }
        solicitarPermisosIniciales()
    }

    private fun accionWeb(accion: String, valor: String = "") {
        if (!::web.isInitialized) return
        web.post {
            web.evaluateJavascript(
                "window.nocturneNativeAction && window.nocturneNativeAction('$accion','$valor')",
                null
            )
        }
    }

    inner class PuenteMedia {
        // Transferencia por bloques desde IndexedDB al almacenamiento privado Android.
        @JavascriptInterface
        @Synchronized
        fun iniciarTransferencia(id: String, mime: String): Boolean {
            return runCatching {
                nativeTransferOutput?.close()
                val safeId = id.filter { it.isLetterOrDigit() || it == '-' || it == '_' }
                require(safeId.isNotBlank()) { "ID de canción inválido" }
                val dir = File(filesDir, "native_tracks").apply { mkdirs() }
                val extension = when (mime.lowercase()) {
                    "audio/mpeg" -> "mp3"
                    "audio/mp4", "audio/x-m4a" -> "m4a"
                    "audio/wav", "audio/x-wav", "audio/wave" -> "wav"
                    "audio/ogg" -> "ogg"
                    "audio/flac" -> "flac"
                    "audio/aac" -> "aac"
                    "audio/3gpp" -> "3gp"
                    else -> "audio"
                }
                val target = File(dir, "$safeId.$extension")
                nativeTransferFile = target
                nativeTransferOutput = FileOutputStream(target, false)
                true
            }.getOrElse {
                android.util.Log.e("NocturneNativeMedia", "No se pudo iniciar transferencia", it)
                false
            }
        }

        @JavascriptInterface
        @Synchronized
        fun escribirBloque(base64: String): Boolean {
            return runCatching {
                val output = requireNotNull(nativeTransferOutput) { "Transferencia no iniciada" }
                output.write(Base64.decode(base64, Base64.NO_WRAP))
                true
            }.getOrElse {
                android.util.Log.e("NocturneNativeMedia", "Error escribiendo bloque", it)
                false
            }
        }

        @JavascriptInterface
        @Synchronized
        fun finalizarTransferencia(): String {
            return runCatching {
                val output = requireNotNull(nativeTransferOutput) { "Transferencia no iniciada" }
                output.flush()
                output.fd.sync()
                output.close()
                nativeTransferOutput = null
                requireNotNull(nativeTransferFile).absolutePath
            }.getOrElse {
                android.util.Log.e("NocturneNativeMedia", "No se pudo finalizar transferencia", it)
                nativeTransferOutput?.runCatching { close() }
                nativeTransferOutput = null
                ""
            }
        }

        @JavascriptInterface
        fun actualizar(titulo: String, artista: String, album: String, portada: String,
                       duracion: Double, posicion: Double, reproduciendo: Boolean) {
            runOnUiThread {
                val artwork = if (portada.startsWith("data:image/") && portada.contains(",")) {
                    runCatching { Base64.decode(portada.substringAfter(","), Base64.DEFAULT) }.getOrNull()
                } else null
                val durationMs = if (duracion.isFinite() && duracion > 0) (duracion * 1000).toLong() else 0L
                val positionMs = if (posicion.isFinite() && posicion >= 0) (posicion * 1000).toLong() else 0L
                PlaybackService.instance?.update(
                    titulo, artista, album, durationMs, positionMs, reproduciendo, artwork
                )
            }
        }

        @JavascriptInterface
        fun actualizarEstado(posicion: Double, duracion: Double, reproduciendo: Boolean) {
            runOnUiThread {
                val pos = if (posicion.isFinite() && posicion >= 0) (posicion * 1000).toLong() else 0L
                val dur = if (duracion.isFinite() && duracion > 0) (duracion * 1000).toLong() else 0L
                PlaybackService.instance?.updatePlaybackState(pos, dur, reproduciendo)
            }
        }
    }

    private val permiso
        get() = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO
                else Manifest.permission.READ_EXTERNAL_STORAGE

    private fun tienePermiso() = checkSelfPermission(permiso) == PackageManager.PERMISSION_GRANTED

    private fun solicitarPermisosIniciales() {
        // Android 13+: pedir notificaciones primero, en un diálogo independiente.
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 3)
            return
        }
        solicitarPermisoAudioInicial()
    }

    private fun solicitarPermisoAudioInicial() {
        if (!tienePermiso()) {
            requestPermissions(arrayOf(permiso), 2)
        } else {
            intentarImportacionAutomatica()
        }
    }

    private fun pedirPermiso() {
        if (tienePermiso()) importar() else requestPermissions(arrayOf(permiso), 2)
    }

    override fun onRequestPermissionsResult(code: Int, permisos: Array<out String>, resultados: IntArray) {
        super.onRequestPermissionsResult(code, permisos, resultados)
        if (code == 3) {
            // Aunque se rechacen las notificaciones, continuar con el permiso de música.
            solicitarPermisoAudioInicial()
        } else if (code == 2 && tienePermiso()) {
            intentarImportacionAutomatica()
        }
    }

    private fun intentarImportacionAutomatica() {
        if (!paginaLista || !tienePermiso() || importacionAutoLanzada) return
        importacionAutoLanzada = true
        importar(true)
    }

    private fun importar(silencioso: Boolean = false) {
        web.evaluateJavascript("window.nocturneImportar($silencioso)", null)
    }

    // Le entrega a tu web la lista de canciones y cada archivo
    private fun musica(url: Uri): WebResourceResponse? {
        if (url.host != "nocturne.local") return null
        if (!tienePermiso()) return respuesta("text/plain", ByteArrayInputStream(ByteArray(0)))
        val base = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        if (url.path == "/lista") {
            val lista = JSONArray()
            val columnas = arrayOf(
                MediaStore.Audio.Media._ID,
                MediaStore.Audio.Media.DISPLAY_NAME,
                MediaStore.Audio.Media.MIME_TYPE
            )
            contentResolver.query(base, columnas, MediaStore.Audio.Media.IS_MUSIC + " != 0", null, null)?.use {
                while (it.moveToNext()) {
                    lista.put(JSONObject().put("id", it.getLong(0)).put("nombre", it.getString(1)).put("tipo", it.getString(2)))
                }
            }
            return respuesta("application/json", ByteArrayInputStream(lista.toString().toByteArray()))
        }
        val id = url.lastPathSegment?.toLongOrNull() ?: return null
        val datos = runCatching { contentResolver.openInputStream(ContentUris.withAppendedId(base, id)) }.getOrNull() ?: return null
        return respuesta("application/octet-stream", datos)
    }

    private fun respuesta(tipo: String, datos: InputStream) = WebResourceResponse(
        tipo, null, 200, "OK",
        mapOf("Access-Control-Allow-Origin" to "https://daniimogollon.github.io", "Cache-Control" to "no-store"),
        datos
    )

    // El botón que aparece en tu Biblioteca
    private val BOTON = """
    (function(){
      var fila = document.getElementById('filaOrdenExport');
      var b = document.getElementById('btnTelefono');
      if (!b) {
        b = document.createElement('button');
        b.id = 'btnTelefono'; b.type = 'button'; b.className = 'btn-util';
        b.textContent = '📲 Importar del teléfono';
        b.onclick = function(){ location.href = 'nocturne://permiso'; };
        if (fila) fila.appendChild(b);
      }
      window.nocturneImportar = async function(silencioso){
        if (b.disabled) return;
        b.disabled = true;
        try {
          var respuesta = await fetch('https://nocturne.local/lista');
          if (!respuesta.ok) throw new Error('No se pudo consultar la música.');
          var lista = await respuesta.json();
          var hechas = JSON.parse(localStorage.getItem('nocturneImportadas') || '[]');
          var nuevas = lista.filter(function(c){ return hechas.indexOf(c.id) < 0; });

          if (!nuevas.length) {
            if (!silencioso) alert('No hay canciones nuevas.');
            return;
          }

          var total = 0;
          for (var i = 0; i < nuevas.length; i++) {
            var c = nuevas[i];
            b.textContent = 'Importando ' + (i + 1) + ' de ' + nuevas.length;

            var respuestaAudio = await fetch('https://nocturne.local/audio/' + c.id);
            if (!respuestaAudio.ok) throw new Error('No se pudo leer: ' + c.nombre);

            var datos = await respuestaAudio.blob();
            var archivo = new File([datos], c.nombre, {
              type: c.tipo || 'audio/mpeg'
            });

            var cantidad = await importarArchivosAudio([archivo]);
            if (cantidad !== 1) throw new Error('No se confirmó el guardado de: ' + c.nombre);

            hechas.push(c.id);
            localStorage.setItem('nocturneImportadas', JSON.stringify(hechas));
            total += cantidad;
          }

          if (!silencioso) alert('¡Se importaron ' + total + ' canciones!');
        } catch (e) {
          console.error(e);
          alert('Error al importar: ' + e.message + '. Las canciones ya guardadas quedaron registradas; puedes reintentar las pendientes.');
        } finally {
          b.disabled = false;
          b.textContent = '📲 Importar del teléfono';
        }
      };
    })();
    """

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != 1) return
        val varios = data?.clipData
        val lista = when {
            resultCode != RESULT_OK -> null
            varios != null -> Array(varios.itemCount) { varios.getItemAt(it).uri }
            else -> data?.data?.let { arrayOf(it) }
        }
        archivos?.onReceiveValue(lista)
        archivos = null
    }

    override fun onDestroy() {
        PlaybackService.webAction = null
        super.onDestroy()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (web.canGoBack()) web.goBack() else moveTaskToBack(true)
    }
}
