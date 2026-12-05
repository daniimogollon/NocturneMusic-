(function () {
  "use strict";
  function iniciarNocturneNativo() {
    var capacitor = window.Capacitor;
    if (!capacitor) return false;

    // En Capacitor 8 los plugins nativos personalizados deben registrarse
    // desde JavaScript; no aparecen automáticamente en Capacitor.Plugins.
    var native = typeof capacitor.registerPlugin === "function"
      ? capacitor.registerPlugin("NocturneNativeMedia")
      : (capacitor.Plugins && capacitor.Plugins.NocturneNativeMedia);
    if (!native) return false;

    // Mantiene compatible el puente que ya utiliza el reproductor web.
    window.NocturneNativeMedia = {
      actualizar: function (title, artist, album, artwork, duration, position, playing) {
        if (playing && !localStorage.getItem("nocturneNotificationsPrompted")) {
          localStorage.setItem("nocturneNotificationsPrompted", "1");
          native.solicitarPermisoNotificaciones().catch(function (error) {
            console.warn("Permiso de notificaciones:", error);
          });
        }
        return native.actualizar({ title: title, artist: artist, album: album, artwork: artwork,
          duration: Number(duration) || 0, position: Number(position) || 0, playing: !!playing });
      },
      actualizarEstado: function (position, duration, playing) {
        return native.actualizarEstado({ position: Number(position) || 0,
          duration: Number(duration) || 0, playing: !!playing });
      }
    };

    if (native.addListener && !window.__nocturneMediaActionListener) {
      window.__nocturneMediaActionListener = true;
      native.addListener("mediaAction", function (event) {
        if (typeof window.nocturneNativeAction === "function") {
          window.nocturneNativeAction(event.action, event.value || "");
        }
      });
    }

    async function importarDesdeTelefono(silencioso) {
      var btn = document.getElementById("btnTelefono");
      if (btn) { btn.disabled = true; btn.textContent = "Preparando…"; }
      try {
        var permiso = await native.solicitarPermisoBiblioteca();
        if (!permiso || !permiso.granted) {
          if (btn) btn.textContent = "🔒 Permitir acceso a tu música";
          alert("Nocturne necesita permiso de Música y audio. Si Android ya no muestra el aviso, actívalo en Ajustes > Aplicaciones > NocturneMusic > Permisos.");
          return;
        }
        var respuesta = await native.listarCanciones();
        var lista = respuesta.canciones || [];
        var hechas = JSON.parse(localStorage.getItem("nocturneImportadas") || "[]");
        var nuevas = lista.filter(function (c) { return hechas.indexOf(Number(c.id)) < 0; });
        if (!nuevas.length) {
          if (!silencioso) alert("No hay canciones nuevas para importar.");
          return;
        }
        var total = 0;
        for (var i = 0; i < nuevas.length; i++) {
          var song = nuevas[i];
          if (btn) btn.textContent = "Importando " + (i + 1) + " de " + nuevas.length;
          var raw = await native.leerAudio({ id: Number(song.id) });
          var binary = atob(raw.base64 || "");
          var bytes = new Uint8Array(binary.length);
          for (var j = 0; j < binary.length; j++) bytes[j] = binary.charCodeAt(j);
          var file = new File([new Blob([bytes], { type: song.tipo || "audio/mpeg" })],
            song.nombre || "audio-" + song.id, { type: song.tipo || "audio/mpeg" });
          if (typeof window.importarArchivosAudio !== "function") {
            throw new Error("No está disponible la función de importación de Nocturne.");
          }
          var count = await window.importarArchivosAudio([file]);
          if (count !== 1) throw new Error("No se confirmó el guardado de " + file.name);
          hechas.push(Number(song.id));
          localStorage.setItem("nocturneImportadas", JSON.stringify(hechas));
          total += count;
        }
        if (!silencioso) alert("¡Se importaron " + total + " canciones!");
      } catch (error) {
        console.error("Importación nativa:", error);
        if (!silencioso) alert("No se pudo completar la importación: " + (error.message || error));
      } finally {
        if (btn) { btn.disabled = false; btn.textContent = "📲 Importar del teléfono"; }
      }
    }
    window.nocturneImportar = importarDesdeTelefono;

    function colocarBoton() {
      var fila = document.getElementById("filaOrdenExport");
      if (!fila || document.getElementById("btnTelefono")) return !!fila;
      var b = document.createElement("button");
      b.id = "btnTelefono";
      b.type = "button";
      b.className = "btn-util";
      b.textContent = "📲 Importar música del teléfono";
      b.setAttribute("aria-label", "Permitir acceso e importar música del teléfono");
      b.style.flex = "1 1 100%";
      b.style.order = "-1";
      b.style.background = "var(--accent)";
      b.style.color = "#fff";
      b.style.fontWeight = "600";
      b.addEventListener("click", function () { importarDesdeTelefono(false); });
      fila.insertBefore(b, fila.firstChild);
      return true;
    }
    if (!colocarBoton()) {
      var intentos = 0;
      var timer = setInterval(function () {
        intentos++;
        if (colocarBoton() || intentos > 30) clearInterval(timer);
      }, 500);
    }

    // Solicita acceso a la biblioteca una sola vez al primer inicio.
    // El botón visible permite reintentar si el usuario lo deniega.
    async function solicitarPermisoInicial() {
      try {
        var estados = await native.checkPermissions();
        if (estados && (estados.audio === "granted" || estados.audioLegacy === "granted")) return;
        if (localStorage.getItem("nocturneAudioPromptShown") === "1") return;
        localStorage.setItem("nocturneAudioPromptShown", "1");
        var resultado = await native.solicitarPermisoBiblioteca();
        if (!resultado || !resultado.granted) {
          var b = document.getElementById("btnTelefono");
          if (b) b.textContent = "🔒 Permitir acceso a tu música";
        }
      } catch (error) {
        console.warn("Permiso inicial de biblioteca:", error);
      }
    }
    function programarPermisoInicial() {
      setTimeout(solicitarPermisoInicial, 1200);
    }
    if (document.readyState === "complete") {
      programarPermisoInicial();
    } else {
      window.addEventListener("load", programarPermisoInicial, { once: true });
    }

    return true;
  }

  if (!iniciarNocturneNativo()) {
    var intentos = 0;
    var timer = setInterval(function () {
      intentos++;
      if (iniciarNocturneNativo() || intentos > 40) clearInterval(timer);
    }, 250);
  }
})();
