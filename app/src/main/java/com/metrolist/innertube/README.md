# InnerTube — integración preparada

Este paquete queda reservado para la capa de API de YouTube/YouTube Music que se está integrando en NocturneMusic.

## Estructura prevista

```
com/metrolist/
├── innertube/
│   ├── InnerTube.kt
│   └── models/
│       ├── YouTubeAccount.kt
│       ├── MediaInfo.kt
│       ├── YouTubeClient.kt
│       ├── YouTubeLocale.kt
│       ├── NextResponse.kt
│       └── PlayerResponse.kt
└── innertubex/
    └── InnerTube.kt
```

## Estado

- [x] Crear el paquete base en el proyecto Android nativo.
- [ ] Incorporar los archivos originales extraídos de InnerTify.
- [ ] Revisar imports y dependencias Gradle contra el proyecto Android actual.
- [ ] Compilar y probar la capa de API de forma aislada.
- [ ] Conectar la búsqueda y resolución de audio al reproductor sin reemplazar el reproductor web ni el servicio Media3 existente.

**Importante:** este archivo solo prepara y documenta la ubicación. No contiene implementaciones ficticias ni sustituye el código original. La importación queda pendiente de tener los archivos fuente exactos de Leo para evitar reconstruirlos de memoria o mezclar versiones incompatibles.
