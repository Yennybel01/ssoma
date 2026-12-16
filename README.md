# Vision Ssoma

App Android que detecta con la cámara si los trabajadores usan casco y chaleco, registra las
infracciones por ronda y genera un reporte PDF.

## Uso

1. **Perfil**: nombre del supervisor, lugar de la inspección y trabajadores (5 muestras del rostro).
2. **Iniciar ronda** (Inicio): desde ese momento se guardan personas, infracciones y recorrido.
3. **Mapa** e **Incidencias**: se pueden abrir durante la ronda sin detener la cámara. Cada
   incidencia se confirma o se descarta; las descartadas no salen en el PDF.
4. **Finalizar ronda**: el PDF se genera solo y queda en **Reportes**.

### Analizar un video guardado

**Analizar un video** (Inicio) abre la galería. El video se revisa a 5 fotogramas por segundo con los
mismos modelos y reglas que la cámara, y al terminar se genera su PDF. Cada infracción indica el
minuto del video en que ocurrió. **Terminar ahora** cierra el análisis con lo revisado hasta ese momento.

### Video con resultados

Las rondas con la cámara y los videos analizados se guardan como MP4 con los cuadros, nombres y hora
dibujados. Se abre o se comparte desde **Reportes > Ver video con cuadros**. Solo incluye los fotogramas
que se analizan y no lleva audio. Con la cámara se deja de grabar si quedan menos de 300 MB libres, y
el video se pierde si el sistema cierra la app antes de finalizar la ronda.

### Marcadores ArUco (opcional, mejora el mapa)

En **Perfil > Marcadores de ubicación** (o el engranaje de Inicio) se nombra cada lugar y se crean las
hojas. Imprimir al 100 %: el cuadrado negro debe medir 15 cm. Pegarlas en paredes, a la altura del
pecho, y pasar a menos de 3 m con el marcador a la vista.

Si la app se cierra con una ronda abierta, la cierra y genera su PDF al volver a abrirla.

## Cómo funciona

| Etapa | Código | Modelo |
|---|---|---|
| Detección de persona y EPP | `detection/EppDetector.kt` | YOLO11n 480 |
| Tracking (Kalman + asociación estilo ByteTrack) | `detection/PersonTracker.kt` | - |
| Re-identificación corporal | `recognition/ReIdExtractor.kt` | LMBN-n, Market-1501 |
| Reconocimiento facial | `recognition/FaceEngine.kt` | YuNet + SFace |
| Unión de identidades | `recognition/IdentityManager.kt` | - |
| Reglas de EPP | `detection/ComplianceEvaluator.kt` | - |
| Odometría visual con ArUco | `odometry/VisualOdometry.kt` | OpenCV, DICT_4X4_50 |
| Base de datos (SQLite con Room) | `database/` | - |
| Reporte PDF | `reporting/` | - |

`track` (cambia al salir de cámara) -> `persona` (LMBN-n, estable en la ronda) -> `trabajador` (rostro).

La odometría sigue puntos de la imagen (flujo óptico) para saber hacia dónde se camina. Una sola cámara
no da la distancia: se supone 1 m/s hasta ver un marcador, que por su tamaño conocido permite medirla.
Al volver a ver un marcador se corrige el error acumulado.

Los umbrales están en los constructores de `IdentityManager` y `ComplianceEvaluator`.

## Límites conocidos

- Con uniformes iguales, LMBN-n puede confundir personas. El rostro corrige el error cuando se ve.
- El rostro necesita unos 40 px de ancho en la imagen.
- El mapa es aproximado y no muestra paredes ni edificios. Sin marcadores la distancia depende de que
  se camine cerca de 1 m/s, y estar quieto mientras otros se mueven puede sumar recorrido falso.
- La odometría se validó solo con una simulación (0.1 a 0.4 m de error medio en 23 m); falta medirla
  con un celular en un recorrido real.
- Los videos guardados no tienen mapa: faltan los datos de la cámara y la inclinación con que se grabaron.
- Un reporte puede contener errores de detección: revisar la evidencia antes de sancionar.

## Datos personales

Se guardan descriptores faciales (no la foto del registro) recortes de las infracciones y los videos con resultados, solo en
el dispositivo y excluidos de las copias de seguridad. Al eliminar un trabajador se borra su rostro.

## Origen de los modelos

- LMBN-n: [LightMBN](https://github.com/jixunbo/LightMBN) (MIT), pesos `lmbn_n_market` publicados
  por BoxMOT, exportados a ONNX con la normalización incluida.
- YuNet (MIT) y SFace (Apache 2.0): [OpenCV Zoo](https://github.com/opencv/opencv_zoo).
