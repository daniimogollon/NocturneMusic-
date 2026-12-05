# Referencia Android: permisos para NocturneMusic

> Documento de referencia para la futura versión APK. **No modifica ni activa permisos en la PWA actual.** Los permisos Android deben declararse en el `AndroidManifest.xml` del proyecto nativo o del contenedor APK que finalmente se use.

## Permisos revisados a partir de Solare

| Permiso | Uso | Recomendación para Nocturne |
|---|---|---|
| `android.permission.INTERNET` | Acceso a Internet | Añadir si la APK necesita red |
| `android.permission.ACCESS_NETWORK_STATE` | Consultar el estado de la conexión | Opcional; útil si la app muestra estado online/offline |
| `android.permission.ACCESS_WIFI_STATE` | Consultar estado de Wi-Fi | No añadir salvo que una función lo necesite |
| `android.permission.FOREGROUND_SERVICE` | Ejecutar servicios en primer plano | Necesario si se implementa un servicio foreground |
| `android.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK` | Tipo de servicio foreground para reproducción multimedia | Necesario en Android moderno si el servicio usa el tipo `mediaPlayback` |
| `android.permission.POST_NOTIFICATIONS` | Mostrar notificaciones | Declarar y solicitar en tiempo de ejecución en Android 13+ cuando corresponda |
| `android.permission.WAKE_LOCK` | Adquirir bloqueos parciales de CPU | Solo si el código realmente adquiere un wake lock |
| `android.permission.READ_MEDIA_AUDIO` | Leer audio compartido en Android 13+ | Solo si Nocturne necesita importar audio desde almacenamiento compartido |
| `android.permission.READ_MEDIA_VIDEO` | Leer vídeo compartido en Android 13+ | Solo si Nocturne necesita importar vídeos |
| `android.permission.READ_EXTERNAL_STORAGE` | Acceso de almacenamiento en versiones antiguas | Compatibilidad antigua; limitar con `android:maxSdkVersion="32"` si se necesita |

## Ejemplo de declaraciones

Este fragmento es una **plantilla para revisar**, no un manifiesto listo para integrar. Ajustar según el wrapper/APK, las funciones reales y el target SDK:

```xml
<uses-permission android:name="android.permission.INTERNET" />
<uses-permission android:name="android.permission.ACCESS_NETWORK_STATE" />

<uses-permission android:name="android.permission.FOREGROUND_SERVICE" />
<uses-permission android:name="android.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK" />
<uses-permission android:name="android.permission.POST_NOTIFICATIONS" />
<uses-permission android:name="android.permission.WAKE_LOCK" />

<!-- Solo si la app importa audio/vídeo desde almacenamiento compartido -->
<uses-permission android:name="android.permission.READ_MEDIA_AUDIO" />
<uses-permission android:name="android.permission.READ_MEDIA_VIDEO" />

<!-- Solo compatibilidad con Android 12L o anterior -->
<uses-permission
    android:name="android.permission.READ_EXTERNAL_STORAGE"
    android:maxSdkVersion="32" />
```

## Importante: permisos no equivalen a reproducción en segundo plano

Declarar `FOREGROUND_SERVICE` y `FOREGROUND_SERVICE_MEDIA_PLAYBACK` no crea por sí solo la reproducción en segundo plano. La APK necesita implementar y registrar un servicio Android con tipo `mediaPlayback`, gestionar su ciclo de vida y mantener correctamente la notificación de reproducción. La implementación puede usar AndroidX Media3.

No copiar el servicio `PlaybackService` de Solare como si fuera intercambiable: revisar sus dependencias, paquete, acciones, notificación y comunicación con la interfaz antes de adaptar cualquier código.

## Instrucciones para revisar con Claude

1. Identificar primero cómo se empaquetará NocturneMusic (PWA/TWA/PWABuilder u otro wrapper, o proyecto Android nativo).
2. Ubicar el `AndroidManifest.xml` real generado o mantenido por ese proyecto. El archivo `manifest.webmanifest` de la raíz es un manifiesto web y **no sustituye** al manifiesto Android.
3. Añadir únicamente permisos necesarios para funciones existentes o aprobadas.
4. Si se implementa reproducción en segundo plano nativa, revisar también el servicio `mediaPlayback`; no limitar el cambio a copiar permisos.
5. Verificar los requisitos de permisos en tiempo de ejecución y las restricciones de la versión de Android/target SDK usada.
6. No cambiar `index.html`, `sw.js` ni la lógica del reproductor como parte de una tarea que solo trate de documentar permisos.

## Estado actual del repositorio

NocturneMusic está organizado como una PWA web (por ejemplo, `index.html`, `sw.js` y `manifest.webmanifest`). Mientras no exista un proyecto Android o un wrapper con su propio manifiesto, este documento sirve como referencia para la futura APK; no concede permisos al sitio web ni cambia el comportamiento actual.
