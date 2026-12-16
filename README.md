# Vision SSOMA

**Inspección automatizada de Equipos de Protección Personal (EPP) mediante visión por computadora en dispositivos Android.**

![Plataforma](https://img.shields.io/badge/plataforma-Android-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-2.2-7F52FF?logo=kotlin&logoColor=white)
![Jetpack Compose](https://img.shields.io/badge/UI-Jetpack%20Compose-4285F4?logo=jetpackcompose&logoColor=white)
![ONNX Runtime](https://img.shields.io/badge/inferencia-ONNX%20Runtime-005CED?logo=onnx&logoColor=white)
![OpenCV](https://img.shields.io/badge/OpenCV-4.12-5C3EE8?logo=opencv&logoColor=white)

---

## Tabla de contenidos

1. [Descripción general](#1-descripción-general)
2. [Objetivos](#2-objetivos)
3. [Funcionalidades](#3-funcionalidades)
4. [Arquitectura del sistema](#4-arquitectura-del-sistema)
5. [Tecnologías utilizadas](#5-tecnologías-utilizadas)
6. [Estructura del proyecto](#6-estructura-del-proyecto)
7. [Requisitos e instalación](#7-requisitos-e-instalación)
8. [Manual de uso](#8-manual-de-uso)
9. [Pruebas](#9-pruebas)
10. [Limitaciones conocidas](#10-limitaciones-conocidas)
11. [Privacidad y protección de datos](#11-privacidad-y-protección-de-datos)
12. [Créditos y licencias de los modelos](#12-créditos-y-licencias-de-los-modelos)

---

## 1. Descripción general

**Vision SSOMA** es una aplicación móvil para Android orientada a la gestión de **Seguridad, Salud Ocupacional y Medio Ambiente (SSOMA)**. Usa la cámara del dispositivo para comprobar en tiempo real si los trabajadores llevan **casco** y **chaleco de seguridad**, identifica a cada persona, registra las infracciones durante una ronda de inspección y, al terminarla, genera automáticamente un **reporte en PDF** con la evidencia.

Toda la inferencia se ejecuta **en el propio dispositivo** (*on-device*), sin conexión a internet ni servidores externos. Así la aplicación funciona en obras o zonas industriales sin cobertura y los datos personales de los trabajadores no salen del equipo.

## 2. Objetivos

### Objetivo general

Desarrollar una herramienta móvil que apoye al supervisor de seguridad en la verificación del uso de EPP, reduciendo el tiempo de inspección y generando registros objetivos y trazables.

### Objetivos específicos

- Detectar personas y elementos de EPP (casco y chaleco) en video en tiempo real con modelos de *deep learning* optimizados para móviles.
- Mantener la identidad de cada persona a lo largo de la ronda mediante *tracking*, re-identificación corporal y reconocimiento facial.
- Reconstruir de forma aproximada el recorrido del inspector mediante odometría visual y marcadores ArUco.
- Persistir la información de cada ronda en una base de datos local y generar reportes PDF de forma automática.

## 3. Funcionalidades

| Módulo | Descripción |
|---|---|
| **Detección de EPP en tiempo real** | Detecta personas, casco y chaleco (y su ausencia) en cada fotograma de la cámara. |
| **Seguimiento de personas** | Asigna un identificador estable a cada persona aunque quede tapada por un momento. |
| **Identificación de trabajadores** | Reconoce a los trabajadores registrados por su rostro y une sus apariciones durante la ronda. |
| **Gestión de incidencias** | Lista las infracciones detectadas para que el supervisor las confirme o las descarte. |
| **Mapa del recorrido** | Dibuja el trayecto del inspector y la ubicación aproximada de cada infracción. |
| **Análisis de videos guardados** | Procesa videos de la galería con los mismos modelos y reglas que la cámara en vivo. |
| **Video con resultados** | Exporta un MP4 con los recuadros, los nombres y la hora dibujados sobre la imagen. |
| **Reportes PDF** | Genera el reporte al cerrar cada ronda, con las infracciones confirmadas y su evidencia. |
| **Recuperación automática** | Si la aplicación se cierra con una ronda abierta, la cierra y genera su reporte al volver a abrirla. |

## 4. Arquitectura del sistema

### 4.1 Flujo de procesamiento

```
 Cámara / Video
       │
       ▼
┌───────────────────┐    ┌───────────────────┐    ┌──────────────────────────┐
│ Detección de      │───►│ Tracking          │───►│ Re-identificación        │
│ persona y EPP     │    │ Kalman + estilo   │    │ corporal (LMBN-n)        │
│ (YOLO11n)         │    │ ByteTrack         │    │ + reconocimiento facial  │
└───────────────────┘    └───────────────────┘    │ (YuNet + SFace)          │
                                                  └────────────┬─────────────┘
                                                               ▼
┌───────────────────┐    ┌───────────────────┐    ┌──────────────────────────┐
│ Reporte PDF y     │◄───│ Base de datos     │◄───│ Evaluación de reglas     │
│ video con cuadros │    │ (Room / SQLite)   │    │ de EPP                   │
└───────────────────┘    └───────────────────┘    └──────────────────────────┘
                                  ▲
                                  │
                       ┌──────────┴──────────┐
                       │ Odometría visual    │
                       │ + marcadores ArUco  │
                       └─────────────────────┘
```

### 4.2 Componentes

| Etapa | Implementación | Modelo / técnica |
|---|---|---|
| Detección de persona y EPP | `detection/EppDetector.kt` | YOLO11n, entrada 480 × 480 |
| Seguimiento multi-objeto | `detection/PersonTracker.kt` | Filtro de Kalman + asociación estilo ByteTrack |
| Re-identificación corporal | `recognition/ReIdExtractor.kt` | LMBN-n entrenado en Market-1501 |
| Reconocimiento facial | `recognition/FaceEngine.kt` | YuNet (detección) + SFace (descriptor) |
| Unión de identidades | `recognition/IdentityManager.kt` | Comparación de descriptores |
| Evaluación de cumplimiento | `detection/ComplianceEvaluator.kt` | Reglas de asociación persona–EPP |
| Odometría visual | `odometry/VisualOdometry.kt` | Flujo óptico + ArUco (OpenCV, `DICT_4X4_50`) |
| Persistencia | `database/` | Room sobre SQLite |
| Generación de reportes | `reporting/` | PDF y MP4 con resultados |

El detector reconoce cinco clases: `Person`, `helmet`, `no_helmet`, `vest` y `no_vest`.

### 4.3 Jerarquía de identidades

```
track  ──►  persona  ──►  trabajador
```

- **track**: identificador del *tracker*. Cambia cuando la persona sale del encuadre.
- **persona**: identidad estable dentro de la ronda, obtenida con el descriptor corporal LMBN-n.
- **trabajador**: trabajador registrado, reconocido por su rostro.

### 4.4 Odometría visual

La odometría sigue puntos característicos de la imagen (flujo óptico) para estimar la dirección en que camina el inspector. Con una sola cámara no se puede medir la escala, así que se asume una velocidad de 1 m/s hasta detectar un marcador ArUco. Como el marcador tiene un tamaño conocido, permite calcular la distancia real, y cada vez que se vuelve a ver uno se corrige el error acumulado.

Los umbrales de decisión se configuran en los constructores de `IdentityManager` y `ComplianceEvaluator`.

## 5. Tecnologías utilizadas

| Categoría | Tecnología | Versión |
|---|---|---|
| Lenguaje | Kotlin | 2.2.10 |
| Interfaz | Jetpack Compose + Material 3 | BOM 2026.02.01 |
| Cámara | CameraX | 1.4.2 |
| Inferencia | ONNX Runtime Android | 1.22.0 |
| Visión clásica | OpenCV | 4.12.0 |
| Persistencia | Room | 2.8.4 |
| Compilación | Android Gradle Plugin | 9.5.3 |

## 6. Estructura del proyecto

```
ssoma/
├── app/
│   └── src/
│       ├── main/
│       │   ├── assets/models/      # Modelos ONNX (YOLO11, LMBN-n, YuNet, SFace)
│       │   ├── java/com/tuapp/ssoma/
│       │   │   ├── camera/         # Vista previa de la cámara y lectura de videos
│       │   │   ├── database/       # Entidades, DAOs y repositorio (Room)
│       │   │   ├── detection/      # Detector de EPP, tracker y reglas de cumplimiento
│       │   │   ├── odometry/       # Odometría visual y orientación del dispositivo
│       │   │   ├── recognition/    # Re-identificación, rostro e identidades
│       │   │   ├── reporting/      # Reportes PDF, video con resultados y marcadores
│       │   │   └── ui/             # Pantallas en Jetpack Compose
│       │   └── res/
│       ├── test/                   # Pruebas unitarias
│       └── androidTest/            # Pruebas instrumentadas
├── gradle/libs.versions.toml       # Catálogo de dependencias
├── build.gradle.kts
└── settings.gradle.kts
```

## 7. Requisitos e instalación

### 7.1 Requisitos

**Para compilar:**

- Android Studio (una versión compatible con AGP 9.5)
- JDK 11 o superior
- Android SDK con API 37

**Para ejecutar:**

- Dispositivo Android 7.0 (API 24) o superior
- Arquitectura `arm64-v8a`, `armeabi-v7a` o `x86_64` (emulador)
- Cámara trasera
- Al menos 300 MB libres para grabar las rondas en video

### 7.2 Instalación

```bash
git clone https://github.com/Yennybel01/ssoma.git
cd ssoma
```

1. Abrir la carpeta del proyecto en Android Studio.
2. Esperar a que termine la sincronización de Gradle.
3. Conectar un dispositivo con la depuración USB activada.
4. Ejecutar la configuración **app** (`Run ▶`).

También se puede compilar desde la terminal:

```bash
./gradlew assembleDebug        # Linux / macOS
gradlew.bat assembleDebug      # Windows
```

El APK queda en `app/build/outputs/apk/debug/`.

### 7.3 Permisos

| Permiso | Uso |
|---|---|
| `CAMERA` | Detección en tiempo real durante la ronda |
| `READ_MEDIA_VIDEO` / `READ_MEDIA_IMAGES` | Selección de videos de la galería para analizarlos |
| `READ_EXTERNAL_STORAGE` / `WRITE_EXTERNAL_STORAGE` | Acceso a archivos en versiones antiguas de Android |

## 8. Manual de uso

### 8.1 Ronda de inspección con la cámara

1. **Configurar el perfil.** En **Perfil**, registrar el nombre del supervisor, el lugar de la inspección y los trabajadores. Cada trabajador se registra con cinco muestras de su rostro.
2. **Iniciar la ronda.** En **Inicio**, pulsar **Iniciar ronda**. Desde ese momento se registran las personas, las infracciones y el recorrido.
3. **Revisar durante la ronda.** Las pantallas **Mapa** e **Incidencias** se pueden abrir sin detener la cámara. Cada incidencia se confirma o se descarta; las descartadas no aparecen en el reporte.
4. **Finalizar la ronda.** Al pulsar **Finalizar ronda** el PDF se genera automáticamente y queda disponible en **Reportes**.

### 8.2 Análisis de un video guardado

En **Inicio**, pulsar **Analizar un video** y elegir un archivo de la galería. El video se procesa a 5 fotogramas por segundo con los mismos modelos y reglas que la cámara en vivo, y al terminar se genera su reporte PDF. Cada infracción indica el minuto del video en que ocurrió. **Terminar ahora** cierra el análisis con lo revisado hasta ese momento.

### 8.3 Video con resultados

Las rondas con cámara y los videos analizados se guardan como MP4 con los recuadros, los nombres y la hora dibujados. Se abren o comparten desde **Reportes › Ver video con cuadros**.

- El video solo contiene los fotogramas analizados y no tiene audio.
- Con la cámara, la grabación se detiene si quedan menos de 300 MB libres.
- Si el sistema cierra la aplicación antes de finalizar la ronda, ese video se pierde.

### 8.4 Marcadores ArUco (opcional)

Los marcadores mejoran la precisión del mapa del recorrido.

1. En **Perfil › Marcadores de ubicación** (o con el ícono de engranaje en **Inicio**), asignar un nombre a cada lugar y generar las hojas.
2. Imprimirlas **al 100 %**: el cuadrado negro debe medir **15 cm**.
3. Pegarlas en las paredes, a la altura del pecho.
4. Durante la ronda, pasar a menos de **3 m** de cada marcador con este a la vista de la cámara.

## 9. Pruebas

El proyecto incluye pruebas unitarias en `app/src/test/` que cubren, entre otros:

- Conversión de color a YUV
- Orientación del dispositivo y proyección del recorrido en el mapa
- Mantenimiento del identificador del *tracker* tras una oclusión breve
- Descarte de detecciones aisladas
- Reglas de cumplimiento de EPP

Para ejecutarlas:

```bash
./gradlew test
```

## 10. Limitaciones conocidas

- **Uniformes idénticos:** LMBN-n puede confundir personas con la misma ropa. El reconocimiento facial corrige el error cuando el rostro es visible.
- **Tamaño del rostro:** el reconocimiento facial necesita que la cara mida unos 40 px de ancho en la imagen.
- **Precisión del mapa:** el mapa es aproximado y no representa paredes ni edificios. Sin marcadores, la distancia depende de caminar cerca de 1 m/s, y si el inspector se queda quieto mientras otras personas se mueven, se puede sumar recorrido falso.
- **Validación de la odometría:** solo se ha validado en simulación (error medio de 0,1 a 0,4 m en un recorrido de 23 m). Falta medirla con un celular en un recorrido real.
- **Videos de la galería:** no generan mapa, porque no se dispone de los parámetros de la cámara ni de su inclinación durante la grabación.
- **Revisión humana:** el sistema puede cometer errores de detección. Se debe revisar la evidencia antes de aplicar cualquier sanción.

## 11. Privacidad y protección de datos

- Se almacenan **descriptores faciales** (vectores numéricos), no las fotografías del registro.
- También se guardan los recortes de imagen de las infracciones y los videos con resultados.
- Toda la información queda **solo en el dispositivo** y está excluida de las copias de seguridad del sistema.
- Al eliminar un trabajador se borran también sus datos faciales.

## 12. Créditos y licencias de los modelos

| Modelo | Fuente | Licencia |
|---|---|---|
| LMBN-n | [LightMBN](https://github.com/jixunbo/LightMBN). Pesos `lmbn_n_market` publicados por BoxMOT y exportados a ONNX con la normalización incluida. | MIT |
| YuNet | [OpenCV Zoo](https://github.com/opencv/opencv_zoo) | MIT |
| SFace | [OpenCV Zoo](https://github.com/opencv/opencv_zoo) | Apache 2.0 |
| YOLO11 (EPP) | Entrenado para este proyecto con las clases `Person`, `helmet`, `no_helmet`, `vest` y `no_vest` | — |

---

<p align="center"><sub>Proyecto desarrollado como parte del curso de Visión Artificial.</sub></p>
