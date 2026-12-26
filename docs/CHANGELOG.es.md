## [0.5.0] Tu resumen del año

El reproductor y Wave muestran la calidad real de la transmisión. Las portadas de una lista se comparan por su contenido para evitar duplicados. A partir de iOS 17 puedes añadir la acción SoundCloud Auto a una automatización Bluetooth en Atajos.

[Русский](../CHANGELOG.md) · [English](CHANGELOG.en.md) · [Беларуская](CHANGELOG.be.md) · [Deutsch](CHANGELOG.de.md) · Español · [Français](CHANGELOG.fr.md) · [Türkçe](CHANGELOG.tr.md) · [한국어](CHANGELOG.ko.md) · [中文](CHANGELOG.zh.md)

Si has acumulado al menos 20 reproducciones este año, verás tu resumen la primera vez que abras la app en diciembre. Puedes volver a verlo en Estadísticas, encima del selector de fechas.

### Biblioteca

- Tu foto de perfil sigue visible sin conexión incluso después de reiniciar la app. Al recuperar la conexión, la app comprueba si ha cambiado.
- Los nuevos Me gusta aparecen arriba. Corregimos un error que ocultaba los anteriores al marcar otra canción, descargarla o reiniciar la app.

### SoundCloud Core

Las peticiones a la API ahora usan los crates de Rust de SoundCloud Core. Corregimos el cambio automático entre servidores de retransmisión.

### Descargas y rendimiento

- Si se atasca una canción al descargar una lista, la cola continúa y vuelve a intentarlo más tarde. La canción que eliges escuchar tiene prioridad.
- Al iniciar, la app recorre la carpeta de descargas una sola vez. Con efectos ligeros o desactivados, la fila de géneros de la búsqueda solo se desplaza al deslizar el dedo.

Versiones anteriores · [Русский](../CHANGELOG.md) · [English](CHANGELOG.en.md)
