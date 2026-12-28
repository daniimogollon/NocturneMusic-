/* Audio online: catálogo de enlaces directos de audio con permiso de reproducción.
 * No resuelve páginas de vídeo ni extrae audio de servicios externos.
 */
(function () {
  'use strict';
  var STORAGE = 'nocturneAuthorizedAudioV1';
  var AUDIO_EXT = /\.(mp3|m4a|aac|wav|ogg|oga|opus|flac)$/i;
  var IMAGE_EXT = /\.(jpg|jpeg|png|webp|gif)$/i;
  function directUrl(value, ext) {
    var u;
    try { u = new URL(String(value || '').trim()); } catch (_) { return null; }
    if (u.protocol !== 'https:' || u.username || u.password || u.href.length > 2048) return null;
    var h = u.hostname.toLowerCase().replace(/\.$/, '');
    if (['youtube.com', 'youtube-nocookie.com', 'youtu.be', 'googlevideo.com'].some(function (blocked) {
      return h === blocked || h.endsWith('.' + blocked);
    })) return null;
    if (!ext.test(u.pathname)) return null;
    return u.href;
  }
  function normalize(raw) {
    if (!raw || typeof raw !== 'object') return null;
    var url = directUrl(raw.url, AUDIO_EXT);
    var title = String(raw.titulo || '').trim().slice(0, 140);
    if (!url || !title) return null;
    var cover = raw.portada ? directUrl(raw.portada, IMAGE_EXT) : null;
    if (raw.portada && !cover) return null;
    return { url: url, titulo: title, artista: String(raw.artista || '').trim().slice(0, 140) || 'Desconocido', portada: cover };
  }
  function unique(items) {
    var seen = new Set();
    return items.map(normalize).filter(function (item) {
      if (!item || seen.has(item.url)) return false;
      seen.add(item.url); return true;
    }).slice(0, 500);
  }
  // The pure validation helpers can be tested without a WebView.
  if (typeof module !== 'undefined' && module.exports) {
    module.exports = { normalize: normalize, unique: unique };
    return;
  }
  if (window.__nocturneOnlineReady) return;
  var row = document.getElementById('filaOrdenExport');
  if (!row || typeof cargarCancion !== 'function' || typeof reproducirTrasCargar !== 'function') return;
  window.__nocturneOnlineReady = true;
  var catalog = [];
  try { catalog = unique(JSON.parse(localStorage.getItem(STORAGE) || '[]')); } catch (_) {}
  var defaultCover = new URL('./icon-512.png', location.href).href;
  function asTrack(track) {
    return { id: null, onlineDirect: true, url: track.url, titulo: track.titulo, artista: track.artista,
      portada: track.portada || defaultCover, portadaBlob: null, favorito: false, nota: '' };
  }
  function el(tag, cls, text) {
    var node = document.createElement(tag);
    if (cls) node.className = cls;
    if (text != null) node.textContent = text;
    return node;
  }
  function button(text, fn, cls) {
    var b = el('button', cls || 'btn-util', text); b.type = 'button'; b.addEventListener('click', fn); return b;
  }
  function input(placeholder, type, max) {
    var e = el('input', 'nm-online-field'); e.type = type || 'text'; e.placeholder = placeholder; e.setAttribute('aria-label', placeholder);
    if (max) e.maxLength = max; return e;
  }
  var style = el('style');
  style.textContent = '.nm-online-dialog{width:min(92vw,460px);max-height:84vh;border:1px solid #42475b;border-radius:20px;background:#171923;color:#f2f4ff;padding:18px;overflow:auto;font:inherit}.nm-online-dialog::backdrop{background:#0009}.nm-online-head,.nm-online-actions,.nm-online-track{display:flex;align-items:center;gap:8px}.nm-online-head{justify-content:space-between;margin-bottom:12px}.nm-online-head h2{font-size:19px;margin:0}.nm-online-field{width:100%;border:1px solid #41465a;background:#242735;color:inherit;border-radius:10px;padding:10px;margin:4px 0;font:inherit}.nm-online-help,.nm-online-status{font-size:12px;color:#a9aec3;margin:5px 0}.nm-online-actions{flex-wrap:wrap;margin:8px 0}.nm-online-track{border-top:1px solid #34384b;padding:10px 0;flex-wrap:wrap}.nm-online-track img{width:44px;height:44px;object-fit:cover;border-radius:8px}.nm-online-info{min-width:0;flex:1;overflow-wrap:anywhere}.nm-online-info small{display:block;color:#adb3c7}.nm-online-track button{padding:8px 10px}.nm-online-permission{display:flex;gap:8px;align-items:flex-start;font-size:12px;color:#c0c5d9}.nm-online-list{margin-top:12px}.nm-online-dialog .btn-util{min-height:34px}';
  document.head.appendChild(style);
  var dialog = el('dialog', 'nm-online-dialog'); dialog.id = 'nmOnlineDialog';
  var head = el('div', 'nm-online-head'); head.append(el('h2', '', 'Audio online'), button('Cerrar', function(){ dialog.close(); })); dialog.appendChild(head);
  dialog.appendChild(el('p', 'nm-online-help', 'Añade archivos de audio HTTPS que tengas permiso de reproducir. Se escuchan en Nocturne, sin vídeo.'));
  var form = el('form');
  var title = input('Título de la canción', 'text', 140); title.required = true;
  var artist = input('Artista', 'text', 140);
  var url = input('Enlace directo de audio (HTTPS)', 'url', 2048); url.required = true;
  var cover = input('Enlace de portada (opcional)', 'url', 2048);
  var permissionLabel = el('label', 'nm-online-permission'); var permission = el('input'); permission.type = 'checkbox'; permission.required = true;
  permissionLabel.append(permission, el('span', '', 'Tengo permiso para reproducir estos archivos.'));
  form.append(title, artist, url, cover, permissionLabel);
  var actions = el('div', 'nm-online-actions'); var add = el('button', 'btn-util', 'Añadir audio'); add.type = 'submit';
  var importFile = el('input'); importFile.type = 'file'; importFile.accept = '.json,application/json'; importFile.hidden = true;
  actions.append(add, button('Importar catálogo JSON', function () {
    if (!permission.checked) { show('Confirma primero el permiso de reproducción.'); return; }
    importFile.click();
  }), importFile); form.appendChild(actions); dialog.appendChild(form);
  var status = el('p', 'nm-online-status'); status.setAttribute('role', 'status'); dialog.appendChild(status);
  var search = input('Buscar en tu catálogo online', 'search', 140); dialog.appendChild(search);
  var list = el('div', 'nm-online-list'); dialog.appendChild(list); document.body.appendChild(dialog);
  function show(message) { status.textContent = message; }
  function save(next) {
    try { localStorage.setItem(STORAGE, JSON.stringify(next)); catalog = next; return true; }
    catch (_) { show('No se pudo guardar el catálogo.'); return false; }
  }
  function filtered() {
    var q = search.value.trim().toLowerCase();
    return catalog.filter(function(t) { return (t.titulo + ' ' + t.artista).toLowerCase().includes(q); });
  }
  function play(track) {
    var queue = filtered(); var index = queue.findIndex(function(t){ return t.url === track.url; });
    if (index < 0) return;
    playlistActualLista = queue.map(asTrack);
    indiceActual = index;
    dialog.close();
    cargarCancion(index);
    reproducirTrasCargar();
    if (typeof irPlayer === 'function') irPlayer();
    else if (typeof actualizarMiniPlayer === 'function') actualizarMiniPlayer();
  }
  function render() {
    list.replaceChildren();
    var tracks = filtered();
    if (!tracks.length) { list.appendChild(el('p', 'nm-online-help', catalog.length ? 'No hay coincidencias.' : 'Aún no hay enlaces de audio.')); return; }
    tracks.forEach(function(track) {
      var line = el('div', 'nm-online-track'); var photo = el('img'); photo.alt = ''; photo.src = track.portada || defaultCover;
      photo.onerror = function(){ photo.onerror = null; photo.src = defaultCover; };
      var info = el('div', 'nm-online-info'); info.append(el('div', '', track.titulo), el('small', '', track.artista));
      line.append(photo, info, button('▶', function(){ play(track); }), button('+ Cola', function(){
        colaReproduccion.push(asTrack(track)); actualizarBadgeCola(); show('Añadida a la cola.');
      }), button('Quitar', function(){ if (save(catalog.filter(function(t){return t.url !== track.url;}))) { show('Enlace eliminado.'); render(); } }));
      line.children[2].setAttribute('aria-label', 'Reproducir ' + track.titulo);
      list.appendChild(line);
    });
  }
  form.addEventListener('submit', function(event){
    event.preventDefault(); if (!permission.checked) return;
    var track = normalize({titulo:title.value, artista:artist.value, url:url.value, portada:cover.value});
    if (!track) { show('Usa un enlace HTTPS directo a MP3, M4A, AAC, WAV, OGG, OPUS o FLAC. La portada debe ser un archivo de imagen HTTPS.'); return; }
    if (catalog.some(function(t){return t.url===track.url;})) { show('Ese enlace ya está en tu catálogo.'); return; }
    if (catalog.length >= 500) { show('El catálogo está lleno (500 enlaces).'); return; }
    if (save([track].concat(catalog))) { form.reset(); search.value=''; show('Audio añadido.'); render(); }
  });
  importFile.addEventListener('change', async function(){
    var file = importFile.files && importFile.files[0]; if (!file) return;
    try {
      if (!permission.checked || file.size > 1000000) throw Error('El catálogo no tiene permiso confirmado o supera 1 MB.');
      var parsed = JSON.parse(await file.text());
      var entries = Array.isArray(parsed) ? parsed : parsed && parsed.canciones;
      if (!Array.isArray(entries) || entries.length > 500) throw Error('Usa una lista JSON de hasta 500 canciones.');
      var old = catalog.length; var next = unique(catalog.concat(entries));
      if (save(next)) { search.value=''; show((next.length-old) + ' enlaces añadidos; los inválidos o repetidos se omitieron.'); render(); }
    } catch(error) { show(error.message || 'Catálogo inválido.'); }
    finally { importFile.value = ''; }
  });
  search.addEventListener('input', render);
  var entry = button('Audio online', function(){ render(); dialog.showModal(); });
  row.style.flexWrap = 'wrap'; row.appendChild(entry);
  var player = document.getElementById('audio');
  if (player) player.addEventListener('error', function(){
    var current = playlistActualLista && playlistActualLista[indiceActual];
    if (current && current.onlineDirect) {
      show('No se pudo reproducir el enlace. Comprueba que el archivo siga disponible y sea compatible.');
      if (!dialog.open) dialog.showModal();
    }
  });
})();
