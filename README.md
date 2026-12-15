# Inspector SSOMA

App Android que detecta con la cámara si los trabajadores usan casco y chaleco, registra las
infracciones por ronda y genera un reporte PDF.

## Uso

1. **Trabajadores** (ícono de persona): registrar nombre, código y rostro. Se toman 5 muestras.
2. **Iniciar ronda**: desde ese momento se guardan personas e infracciones.
3. **Finalizar ronda**: el PDF se genera solo y se puede abrir o compartir.
4. **Historial** (ícono de lista): rondas anteriores y sus PDF.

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
| Base de datos (SQLite con Room) | `database/` | - |
| Reporte PDF | `reporting/` | - |

`track` (cambia al salir de cámara) -> `persona` (LMBN-n, estable en la ronda) -> `trabajador` (rostro).

Los umbrales están en los constructores de `IdentityManager` y `ComplianceEvaluator`.

## Límites conocidos

- Con uniformes iguales, LMBN-n puede confundir personas. El rostro corrige el error cuando se ve.
- El rostro necesita unos 40 px de ancho en la imagen.
- Un reporte puede contener errores de detección: revisar la evidencia antes de sancionar.

## Datos personales

Se guardan descriptores faciales (no la foto del registro) y recortes de las infracciones, solo en
el dispositivo y excluidos de las copias de seguridad. Al eliminar un trabajador se borra su rostro.

## Origen de los modelos

- LMBN-n: [LightMBN](https://github.com/jixunbo/LightMBN) (MIT), pesos `lmbn_n_market` publicados
  por BoxMOT, exportados a ONNX con la normalización incluida.
- YuNet (MIT) y SFace (Apache 2.0): [OpenCV Zoo](https://github.com/opencv/opencv_zoo).
