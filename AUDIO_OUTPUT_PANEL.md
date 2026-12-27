# Panel de salida de audio

## Diseño
Hoja inferior con carátula, título, artista, salidas conectadas, volumen, **Change output** y **Close**. Sigue el tema claro u oscuro. Textos en inglés.

## API y funcionamiento
- Lista: `AudioManager.getDevices(GET_DEVICES_OUTPUTS)`. Muestra salidas conectadas, no equipos solo emparejados.
- Salida activa: `getAudioDevicesForAttributes` en Android 13+. En versiones anteriores solo se marca si hay una única salida.
- Cambiar salida: abre el selector del sistema (`SystemMediaControlResolver`). No modifica ExoPlayer ni el crossfade.
- Volumen: `STREAM_MUSIC`, el volumen multimedia del sistema; no el interno del reproductor. Si `isVolumeFixed`, se explica en lugar de mostrar el control.
- El panel se actualiza cada 700 ms mientras está abierto.

## Limitaciones
- La salida activa se identifica por tipo: con dos equipos del mismo tipo podrían marcarse ambos.
- Un equipo Bluetooth puede aparecer dos veces (A2DP y LE).
- Altavoces de red (Cast) no aparecen en la lista.
- Algunos equipos externos ignoran el volumen del teléfono sin informarlo.

## Pruebas
- CI en `1eb3775` (compilación, tests unitarios y lint): correcta.
- Dispositivo, modo claro y oscuro, pantalla pequeña, cambio de salida y volumen: **sin probar**.
