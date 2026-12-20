<p align="center">
  <img src="app/src/main/res/drawable-nodpi/pixelmacro_logo.png" alt="PixelMacro Logo" width="120" />
</p>

<h1 align="center">PixelMacro</h1>

<p align="center">
  Aplicación Android ligera para crear, compartir y ejecutar macros visuales basadas en gestos táctiles y detección de color en pantalla, sin necesidad de root.
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Kotlin-2.2-7F52FF?logo=kotlin&logoColor=white" alt="Kotlin" />
  <img src="https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?logo=jetpackcompose&logoColor=white" alt="Jetpack Compose" />
  <img src="https://img.shields.io/badge/Android-11%2B%20(API%2030--36)-3DDC84?logo=android&logoColor=white" alt="Android 11+" />
</p>

---

## Características Principales

- **Editor Modular de Bloques**:
  - Cuatro categorías con encaje seguro por tipo:
    - **CONTROL**: `IF / ELSE`, `WHILE`, `REPEAT`, `WAIT`, `BREAK`, `STOP`.
    - **CONDICION**: comparación de color en píxel (`PIXEL ==`), cronómetros (`TIMER`), variables enteras (`VAR`) y operadores lógicos compuestos (`AND`, `OR`, `NOT`).
    - **GESTO**: `TAP` (con duración y variación aleatoria), `LONG PRESS` y `SWIPE`.
    - **VARIABLE**: declaraciones reutilizables (`POINT`, `COLOR`, `INT`, `TIMER`) y mutaciones en ejecución.
  - Inserción híbrida pensada para móvil: **Tap-to-Insert** y **Drag & Drop** con reordenamiento y anidación visual.
- **Barra Flotante y Gotero en Pantalla**:
  - Pestaña lateral retraíble, panel de control flotante con selector rápido de macro activa y modo compacto con botón **STOP** siempre accesible durante la ejecución.
  - **Gotero de color**: mirilla con centro transparente que lee coordenadas físicas y código `#RRGGBB` en vivo y permite guardar muestras directamente para el editor.
  - Vibración háptica breve al iniciar o detener una macro.
- **Captura Bajo Demanda y Bajo Consumo**:
  - No guarda imágenes en almacenamiento interno ni externo.
  - Mantiene la superficie de captura desconectada (`0 FPS`) en reposo y adquiere un único frame (`maxImages = 2`) únicamente al leer un color, cerrándolo de inmediato en `finally`.
  - Opción integrada para **detener la captura automáticamente al finalizar la macro** y botón manual de liberación rápida.
- **Macros Portables en JSON**:
  - Exportación (copiar, guardar `.json` o compartir) e importación con validación de esquema, rangos y referencias de variables.
  - Las coordenadas se guardan normalizadas en `[0.0, 1.0]` y se reescalan automáticamente a la resolución del dispositivo actual.
- **Seguridad y Estabilidad**:
  - Detención automática al apagar la pantalla (`ACTION_SCREEN_OFF`) o al desconectarse el servicio de Accesibilidad / Captura.
  - Límites configurables por macro (máximo de iteraciones y tiempo máximo de ejecución) y pausa mínima cooperativa en bucles `WHILE`.

---

## Arquitectura del Proyecto

```text
app/src/main/java/com/example/pixelmacro/
├── MainActivity.kt               # Navegación principal y solicitud de captura
├── domain/
│   ├── model/                    # Macro, MacroVariable, ConditionNode, MacroBlock (@Serializable)
│   └── validation/               # MacroValidator (rangos, tipos y referencias)
├── data/
│   ├── json/                     # MacroJsonCodec (kotlinx.serialization)
│   └── repository/               # MacroRepository (persistencia local en filesDir/macros)
├── engine/                       # MacroEngine, MacroExecutionContext, CoordinateScaler
├── capture/                      # ScreenCaptureManager, EyedropperCaptureStore
├── gesture/                      # GestureManager (fachada suspend sobre Accesibilidad)
├── overlay/                      # OverlayManager, OverlayLifecycleOwner, OverlayContent
├── service/                      # MacroAccessibilityService, ScreenCaptureService, OverlayService
├── ui/
│   ├── permissions/              # PermissionsScreen
│   ├── macros/                   # MainMacrosScreen (lista, importar/exportar)
│   ├── editor/                   # MacroEditorScreen, BlockEditorSheets, MacroBlockTreeOps
│   ├── dashboard/                # DebugBenchScreen (pruebas rápidas de toques y color)
│   └── theme/                    # Tema Material 3
└── util/                         # PermissionManager, AppPreferences, HapticFeedbackHelper
```

---

## Requisitos y Permisos

| Permiso | Uso | Requerido |
|---|---|---|
| **Superposición sobre otras apps** (`SYSTEM_ALERT_WINDOW`) | Mostrar la barra flotante y el gotero sobre otras aplicaciones. | Sí |
| **Servicio de Accesibilidad** (`BIND_ACCESSIBILITY_SERVICE`) | Ejecutar toques y deslizamientos automatizados sin root. | Sí |
| **Captura de pantalla** (`MediaProjection`) | Leer colores de píxeles en condiciones `PIXEL ==` y en el gotero (solicitado solo bajo demanda). | Solo si se usan colores |
| **Notificaciones** (`POST_NOTIFICATIONS`) | Mostrar el estado de los servicios activos en Android 13+. | Recomendado |
| **Exclusión de ahorro de batería** | Evitar que el sistema pause ejecuciones prolongadas. | Recomendado |

---

## Compilación y Pruebas

Requisitos: **Android Studio** con JDK 17+ / Android SDK 36+ (Gradle Wrapper incluido).

```bash
# Ejecutar pruebas unitarias (modelo JSON, validaciones, árbol de bloques y motor)
./gradlew testDebugUnitTest

# Compilar APK de depuración
./gradlew assembleDebug

# Compilar APK de release optimizado con R8
./gradlew assembleRelease

# Ejecutar análisis Lint
./gradlew lintDebug
```

---

## Licencia

Uso personal y educativo. Revisa los términos de servicio de las aplicaciones donde utilices automatización.
