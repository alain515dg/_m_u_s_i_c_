# Corrección de la persistencia de la cola

Rama `fix/queue-persistence-restore` · PR borrador #1 (dentro del fork, sin integrar) · base `a742a6b` · último commit de código `2cb543b`.

## 1. Problema

La cola desaparece a veces tras forzar la detención y reabrir. La biblioteca se conserva; "Refresh Every Time" está desactivado.

## 2. Causas

**Defectos confirmados por lectura de código**
- Se podía guardar una cola vacía: `saveQueueState()` y `scanMedia` escribían sin comprobar nada.
- Una restauración a la que le faltaban canciones se guardaba encima de la original.
- Un error al leer los datos guardados cerraba la app.

**No confirmado:** la causa del fallo observado al forzar la detención. No se ha reproducido de forma controlada y **no puede afirmarse que esté corregido**.

## 3. Archivos modificados

| Archivo (bajo `app/src/`) | Cambio |
|---|---|
| `main/.../code/MediaController.kt` | No guarda sin canción actual ni durante la restauración; conserva la cola original si faltan canciones; captura errores de restauración |
| `main/.../data/libraries/MusicLibrary.kt` | `scanMedia` ya no escribe la cola |
| `main/.../code/QueueWriteGate.kt` (nuevo) | Decide si se puede reemplazar la cola guardada |
| `test/.../code/QueueWriteGateTest.kt` (nuevo) | 6 pruebas de esa decisión |

No cambian el formato guardado, las dependencias, `minSdk 23`, el identificador de Release ni el sufijo `.music` de Debug.

## 4. Biblioteca no inicializada

No añadí una barrera de sincronización. La lista de canciones se carga desde disco al primer acceso a `MusicLibrary` [inferido del funcionamiento de ComposeDataSaver; no verifiqué su código]. Si aun así estuviera vacía o incompleta, la cola guardada se conserva.

## 5. Riesgos y limitaciones

- La conservación dura **mientras la cola no cambie**. Al pasar de canción, añadir, quitar o reordenar, se guarda la cola reducida y las ausentes se pierden.
- No se reintenta la restauración cuando la biblioteca vuelve: hay que reiniciar el proceso.
- Con datos ilegibles la app abre sin cola; se conservan hasta que se reproduzca algo.
- Cambiar aleatorio con la cola vacía ya no actualiza `PlayListV1`.
- Lo que se guardaría durante la breve restauración se omite.
- Una escritura aún pendiente al matar el proceso puede perderse, como antes.

## 6-7. Pruebas ejecutadas y resultados

GitHub Actions, ejecución `52013954851` sobre `2cb543b`: **correcta**.

| Estado | Resultado |
|---|---|
| Inspeccionado | Sí, los fragmentos modificados |
| Compilado | Sí: Debug y Release (sin firmar) |
| Probado automáticamente | Tests unitarios correctos. No cubren la integración con MMKV ni Media3 |
| Android Lint | Tarea correcta; no comparé advertencias nuevas |
| Probado en dispositivo | **No** |
| Validado | **No** |

## 8. Pruebas pendientes en el teléfono

1. Cola corta: añadir, reordenar, cerrar y abrir. Orden, canción actual, siguientes e historial iguales.
2. Lo mismo con cola larga.
3. Esperar 15 s, forzar detención y abrir. Repetir 10 veces.
4. Forzar detención justo después de cambiar la cola.
5. Ocultar una canción de la cola, abrir sin tocar nada, mostrarla y reabrir: debe volver.
6. Regresión: reproducir, pausar, siguiente, anterior, aleatorio, repetir, añadir, quitar y reordenar.

Las pruebas 11 y 12 pedidas (biblioteca sin inicializar y restauración fallida) no se ejecutaron en dispositivo.
