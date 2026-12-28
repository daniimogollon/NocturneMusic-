# Audio online de NocturneMusic (prueba APK 1.5)

La opción **Audio online** está en Biblioteca, junto a las acciones de importación/exportación.
Permite guardar enlaces directos HTTPS de audio que el usuario tenga permiso de reproducir.
No abre un reproductor de vídeo ni extrae audio de YouTube. El módulo InnerTubeX existente
queda sin cambios; no se conecta su extractor al reproductor.

## Catálogo JSON

Se puede importar una lista JSON o un objeto con el campo `canciones`.
Ejemplo de estructura (sustituir por enlaces realmente autorizados de tu propio servidor):
```json
[
  {
    "titulo": "Mi canción",
    "artista": "Mi artista",
    "url": "https://example.org/audio/mi-cancion.mp3",
    "portada": "https://example.org/portadas/mi-cancion.png"
  }
]
```

El catálogo se conserva separado de la biblioteca local en localStorage. Los enlaces necesitan
conexión y un servidor compatible. Las portadas remotas requieren acceso CORS para convertirse
en carátulas nativas; si no hay portada se utiliza el icono de Nocturne. No se reescribe la PWA.

## Comprobación en Samsung

1. Instalar la APK de prueba como actualización si la firma coincide. No desinstalar la APK estable.
2. Comprobar que la canción local sigue mostrando la tarjeta de Android.
3. Biblioteca > Audio online > añadir un archivo HTTPS propio o autorizado.
4. Reproducir, pulsar pausa/reanudar desde ajustes rápidos, añadir otro audio a la cola y avanzar.
5. Probar catálogo vacío, enlace no válido, servidor caído y regreso a música local.

El historial, favoritos y exportación de la biblioteca local no incluyen el catálogo online.
La rama `backup/v1.4-media-card-working` se mantiene intacta.
