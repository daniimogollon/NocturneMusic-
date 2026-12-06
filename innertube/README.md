# Módulo InnerTube

Este módulo es la frontera Android de la integración de YouTube para NocturneMusic.

## Dependencia fijada

- InnerTubeX: `com.github.MetrolistGroup.innertubex:innertubex:v0.8.4`
- Ktor: `3.6.0`
- Kotlin integrado en AGP 9.4.1; JVM target 17.

Se conserva la versión `v0.8.4` utilizada por Leo. No se debe actualizar a otra versión sin revisar de nuevo las APIs de extracción y los modelos.

## Fuentes importadas hasta ahora

- `com.metrolist.innertube.InnerTube`: fachada de compatibilidad original.
- `models.YouTubeClient` y `models.YouTubeLocale`: aliases al módulo InnerTubeX.
- `YouTubeConstants`: constantes de presentación.

## Bloqueadores de compilación conocidos

La fachada ya está en el módulo, pero todavía faltan los modelos originales que utiliza:

- `models/MediaInfo.kt`
- `models/ReturnYouTubeDislikeResponse.kt`
- `models/response/NextResponse.kt`

No se han creado modelos sustitutos ni se han inventado campos. Hay que importar esos archivos originales antes de esperar que compile el módulo.

## Pendiente después de esos modelos

- Importar el resto de modelos y respuestas.
- Importar `YouTube.kt` y sus páginas/mappers.
- Importar extensiones y utilidades recibidas.
- Adaptar `InnerTubeXPlayer` y `StreamResolver` después de validar las APIs.

La integración de reproducción permanece separada. No se modifica `MainActivity`, Media3 ni el reproductor web.
