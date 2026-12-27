# Auditoría visual

Comparación estática: Flamingo v2.1.0 (ZIP) y `master` en `241ebd9`. Son recuentos por búsqueda de texto, no una revisión pantalla por pantalla.

| Indicador en `ui/` | Flamingo | m_u_s_i_c |
|---|---|---|
| Archivos `.kt` | 66 | 69 |
| `Color(0x...)` | 54 | 44 |
| `YosRoundedCornerShape(` | 37 | 34 |
| `RoundedCornerShape(` | 33 | 30 |
| `fontSize =` | 185 | 187 |

## Evaluación
- El fork conserva el lenguaje de Flamingo. `Color.kt` define los mismos colores y Material You está desactivado (`dynamicColor = false`).
- Hay 29 tamaños de texto distintos (16, 13, 15, 16.5, 14.5 sp, etc.). `Type.kt` solo define `bodyLarge`.
- Conviven `YosRoundedCornerShape` y `RoundedCornerShape` con radios 8, 10 y 12 dp.
- Las hojas añadidas (temporizador, selector de listas) usan muchos tamaños escritos a mano.

## Sistema visual propuesto
| Elemento | Criterio |
|---|---|
| Color | `MaterialTheme.colorScheme`; texto secundario `onSurface` al 60 %; seleccionado `primary`; deshabilitado al 40 % |
| Texto | Título de canción 16.5 sp SemiBold; fila 16 sp; artista 15 sp; etiqueta 13 sp |
| Formas | `YosRoundedCornerShape`: carátula pequeña 8 dp, botones 10 dp, paneles 24 dp arriba |
| Espaciado | 4, 8, 12, 16, 24 dp |
| Toque | Mínimo 48 dp |
| Efectos | Haze solo donde ya existe |

## Componentes
- Reutilizados: tema, `YosRoundedCornerShape`, `SystemMediaControlResolver`.
- Nuevo: `AudioOutputPanel`. Modificado: `AirPlay()` en `NowPlaying.kt`.
- No se restilizó ninguna otra pantalla. La unificación queda como etapa posterior, una pantalla por vez.
