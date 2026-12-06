# Módulo InnerTube

Este módulo es la frontera Android de la integración de YouTube para NocturneMusic.

## Dependencia fijada

- InnerTubeX: `com.github.MetrolistGroup.innertubex:innertubex:v0.8.4`
- Ktor: `3.6.0`
- Kotlin: `2.4.20`

Se conserva la versión `v0.8.4` utilizada por Leo. No se debe actualizar a otra versión sin revisar de nuevo las APIs de extracción y los modelos.

## Estado

La estructura Gradle y la dependencia están declaradas. El módulo y la app usan Kotlin 2.4.20 con la DSL `compilerOptions` y JVM target 17. Los fuentes de la fachada `com.metrolist.innertube`, sus modelos y utilidades todavía deben importarse y compilarse en este módulo. La integración de reproducción (`InnerTubeXPlayer` y `StreamResolver`) permanece pendiente de adaptación y validación.

No se modifica el reproductor web ni se sustituye la implementación nativa actual.
