# NocturneMusic — handoff para revisar Capacitor

## Objetivo
Probar una envoltura Android con Capacitor sin modificar `main` ni perder la versión nativa anterior.

## Copia de seguridad
- Rama de respaldo: `backup/nocturne-before-capacitor`
- Esa rama apunta al estado anterior al experimento Capacitor, con la integración AndroidX Media3.
- Rama de trabajo: `feature/capacitor-native-android`
- No fusionar esta rama a `main` hasta revisar el APK y probarlo en el teléfono.

## Estado previo (antes de Capacitor)
- Aplicación web: `index.html` en la raíz; biblioteca local usa IndexedDB/localStorage.
- APK anterior generado por `.github/workflows/apk.yml`, que escribía un proyecto Android nativo durante GitHub Actions.
- Identificador Android: `com.dani.nocturne`.
- La app usa un puente JavaScript llamado `NocturneNativeMedia`.
- El servicio Media3 `PlaybackService` y el adaptador `NocturneWebPlayer` se generaban dentro del workflow.
- Media3 1.6.1 compiló correctamente en GitHub Actions (run #14), pero la tarjeta multimedia no apareció en el Samsung de la usuaria.
- PR #9 de Media3 fue fusionado a main. El merge commit reportado por GitHub fue `1d0574baeb46e479809267b03ad6b842bab88bbb`.

## Experimento Capacitor actual
- Dependencias fijadas a Capacitor 8.6.3.
- `capacitor.config.json` usa `com.dani.nocturne` y `www`.
- `.github/workflows/apk-capacitor.yml` copia el HTML y recursos web a `www`, genera Android con `npx cap add android`, sincroniza y compila un APK.
- Primer build falló porque `capacitor.config.ts` requería TypeScript; se reemplazó por `capacitor.config.json`.
- En el run #47510283848, `npm install`, `npx cap add android` y `npx cap sync android` finalizaron correctamente; el paso de Gradle estaba compilando al actualizar esta nota.
- `npm install` reportó una vulnerabilidad alta en el árbol de dependencias; revisarla con `npm audit` antes de publicar.
- Se añadió `android-native/NocturneMediaPlugin.kt`, registrado desde `MainActivity.java`, con Media3 1.6.1 y `MediaSessionService`.
- El plugin publica título, artista, álbum, portada, duración, posición y estado; recibe acciones play/pause/siguiente/anterior/seek y las envía al reproductor web.
- `android-native/native-bridge.js` adapta la API nativa a los nombres `window.NocturneNativeMedia.actualizar()` y `actualizarEstado()` que ya usa el HTML.
- La importación usa MediaStore y entrega los archivos uno a uno al método web `importarArchivosAudio()`, que conserva el guardado existente en IndexedDB. Los bytes se pasan como Base64; vigilar el uso de memoria con archivos grandes.
- El workflow ejecuta `scripts/prepare-capacitor-android.sh` después de `npx cap add android`, agrega dependencias/servicio/permisos y copia el puente a `www`.
- Se desactiva el service worker únicamente dentro de Capacitor para evitar interferencias con la inyección de plugins nativos; la PWA sigue registrándolo.
- El wrapper Gradle descargó la distribución desde GitHub y recibió HTTP 403; el workflow se cambió a usar el comando `gradle` del runner. Verificar el nuevo build.
- Build de integración nativa más reciente en curso al escribir esta nota: https://github.com/daniimogollon/NocturneMusic-/actions/runs/47511077469.
- Aún no se ha probado la sesión multimedia ni la importación en el Samsung. Compilar no confirma el comportamiento en el dispositivo.

## Tareas para continuar
1. Ejecutar el workflow `Crear APK con Capacitor` y resolver errores de compilación si aparecen.
2. Integrar la sesión multimedia/Media3 con la actividad de Capacitor mediante un plugin nativo Capacitor o un puente Android compatible.
3. Mantener controles play/pause/anterior/siguiente/seek y metadatos/portada sincronizados con el reproductor HTML.
4. Recuperar la importación masiva de audio del teléfono. La versión anterior la hacía con MediaStore, permisos y un puente WebView; el scaffold Capacitor todavía no lo incluye.
5. Verificar que la biblioteca guardada en IndexedDB no se pierda. No desinstalar la app antigua sin respaldo de datos.
6. Probar el APK en el Samsung real. Que compile no demuestra que aparezca la tarjeta multimedia.

## Restricciones importantes
- No editar ni fusionar directamente a `main` durante el experimento.
- No borrar `backup/nocturne-before-capacitor`.
- No cambiar el identificador `com.dani.nocturne` sin una razón clara.
- No eliminar ni reescribir el HTML de 2.6 MB como parte de una migración inicial.
