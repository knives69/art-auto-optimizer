# ART Auto-Optimizer for Android TV

<p align="center">
  <img src="banner_tv.png" alt="ART Auto-Optimizer Banner" width="100%" />
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Platform-Android%20TV%20%7C%20Google%20TV-blue?style=for-the-badge&logo=android" alt="Platform" />
  <img src="https://img.shields.io/badge/Android-6.0%2B%20(API%2023--35)-brightgreen?style=for-the-badge" alt="Android Version" />
  <img src="https://img.shields.io/badge/Arch-arm64--v8a%20%7C%20armeabi--v7a%20%7C%20x86-orange?style=for-the-badge" alt="Architectures" />
  <img src="https://img.shields.io/badge/Shizuku-Required-purple?style=for-the-badge" alt="Shizuku" />
  <img src="https://img.shields.io/badge/License-MIT-blueviolet?style=for-the-badge" alt="License" />
</p>

---

## 🚀 ¿Qué es ART Auto-Optimizer?

**ART Auto-Optimizer** es una herramienta ultraligera (< 300 KB) diseñada específicamente para **Android TV y Google TV** que acelera el rendimiento de todas las aplicaciones instaladas forzando la compilación nativa **AOT (Ahead-Of-Time)** al modo de máxima velocidad (`speed`) mediante el compilador interno de Android (`dex2oat`).

En televisores y reproductores multimedia, la mayoría de aplicaciones descargadas de Google Play o instaladas por APK se ejecutan en modo **interpretado** o con compilación parcial (`speed-profile`), provocando arranques lentos, tirones en las interfaces y retrasos al cambiar de canal o menú. **ART Auto-Optimizer** compila el 100% del código a instrucciones de máquina nativas para eliminar por completo el lag.

---

## 📸 Captura de Pantalla

<p align="center">
  <img src="docs/screenshot.png" alt="ART Auto-Optimizer en TV" width="85%" />
</p>

---

## ✨ Características Principales (v2.1.0)

* ⚡ **Auto-Mantenimiento Inteligente al Abrir:** Comprueba en tiempo real si hay aplicaciones actualizadas o pendientes y las compila automáticamente en segundo plano (`nice -n 19`) sin congelar la interfaz ni bloquear el mando de la TV.
* 📜 **Historial Persistente de Compilaciones (Últimos 30 eventos):** Registro duradero en memoria con fecha, hora relativa, resultado (`✔` / `✖`), filtro aplicado y origen del evento (`Instalación`, `Diario`, `Al abrir` o `Manual`).
* 🎯 **Selector de Alcance de Auto-Optimización:** Permite elegir entre optimizar únicamente aplicaciones externas/sideloaded (**Recomendado**, por defecto) o todas las aplicaciones de usuario instaladas.
* 📦 **Encolado Robusto en `JobScheduler` y Gestión de Carga en Instalación:** Evita timeouts y muertes prematuras del `BroadcastReceiver` al instalar APKs pesadas mediante tareas en segundo plano protegidas por el sistema y tolerancia a picos temporales de CPU del instalador.
* ⚡ **Lectura Instantánea Multi-ABI (`dumpsys package dexopt`):** Escanea el estado de todas las aplicaciones en **una sola llamada** (~20x más rápido) ignorando estados internos `kOat*` y tomando el filtro mínimo entre ABIs (`arm` / `arm64`).
* 🚀 **Compilación Dual (`speed` o `speed-profile`):** Selecciona por aplicación entre rendimiento nativo máximo (`✔ SPEED`) o perfil guiado para ahorrar espacio (`✔ PERFIL`), usando `pm compile` con respaldo automático a `cmd package compile`.
* ⏱ **Benchmark Real de Arranque (`am start -W -S`):** Mide la mediana de 3 arranques en frío **Antes vs Después** de optimizar (ej. `⚡ 3.44s → 2.58s (-25%)`) con protección automática ante interrupciones.
* 🛠 **Herramientas TV & Salud del Sistema:**
  * Diagnóstico completo en vivo (Modelo, Android/SDK, arquitectura ABI, RAM libre y almacenamiento).
  * **Limpiar cachés (`pm trim-caches`):** Libera espacio al instante sin borrar sesiones ni datos de apps.
  * **Velocidad de Animaciones (`1x` / `0.5x` / `0x`):** Acelera las transiciones del menú con copia de seguridad y restauración de valores originales (con protección especial para Fire OS).
* 🔄 **Auto-Compilación Propia y Eventos Limpios:** Se auto-optimiza en segundo plano una vez por versión y filtra actualizaciones duplicadas (`EXTRA_REPLACING`).
* 🌙 **Segundo Plano Sin Tirones (`nice -n 19`) + Monitor Térmico/CPU:** Pausa automáticamente si hay alta carga o temperatura elevada y respeta el ajuste **Optimizar en reposo (suspend)**.
* 🕒 **Mantenimiento Diario con `JobScheduler`:** Planificación nativa cada 24 horas y tras reinicio.
* 🎮 **Interfaz 100% Mando TV:** Cruceta D-pad, foco luminoso, menú de acciones por app y visor de registro reciente desplazable.
* 🪶 **Ultraligera (< 300 KB) y 0% Consumo en Reposo:** Sin servicios pesados residentes ni puertos ADB expuestos permanentemente en red local.

---

## ❓ Preguntas Frecuentes y Compatibilidad

### ¿Sirve para cualquier Android TV?
**Sí.** Es compatible con cualquier dispositivo con Android TV o Google TV:
* Smart TVs: Sony Bravia, Philips, TCL, Xiaomi TV, Hisense, etc.
* Reproductores / Dongles: Chromecast con Google TV, Xiaomi Mi Box / TV Stick, Fire TV Stick (FireOS 7+), televisores Orange/Movistar/Vodafone, cajas AOSP, etc.

### ¿Desde qué versión de Android hasta cuál funciona?
* **Mínimo:** Android 6.0 Marshmallow (API 23).
* **Óptimo:** Android 7.0 Nougat (API 24) hasta Android 14 / 15+ (API 34/35).
* Es compatible con todas las versiones modernas de ART (Android Runtime).

### ¿Funciona en arquitecturas de 64 bits (`arm64-v8a`) y 32 bits (`armeabi-v7a`)?
**Sí, en ambas.** La aplicación es 100% agnóstica de arquitectura porque está escrita en bytecode puro dex. Cuando se solicita al sistema que compile una aplicación a modo `speed`, el motor ART del dispositivo ejecuta automáticamente el compilador correspondiente de su arquitectura nativa:
* Dispositivos de 64 bits (`arm64-v8a`): compila usando `/apex/com.android.art/bin/dex2oat64`.
* Dispositivos de 32 bits (`armeabi-v7a`): compila usando `/apex/com.android.art/bin/dex2oat32`.
* Emuladores x86 / x86_64.

### ¿Por qué requiere Shizuku?
La instrucción de compilación del sistema (`cmd package compile`) y la lectura del estado Dexopt requieren permisos de usuario de sistema (`UID 2000 shell` o `UID 0 root`).
Por motivos de seguridad de SELinux, las aplicaciones normales de usuario no tienen permitido modificar la compilación de otras apps sin privilegios elevados.
**Shizuku** otorga estos privilegios de forma limpia, oficial y segura a través de un Binder IPC, sin necesidad de rootear el televisor (solo requiere activar depuración por red una única vez).

### ¿Qué significan las insignias de estado?
* **`✔ SPEED` (verde):** Optimización nativa completa (AOT). Rendimiento máximo y arranques inmediatos.
* **`⚠ PARCIAL` (amarillo):** Perfil básico de Google Play (`speed-profile`). Solo una parte de los métodos está compilada; el resto corre interpretado.
* **`⚠ SIN OPTIMIZAR` (amarillo):** La aplicación corre directamente interpretada o verificada sin compilar.
* **`⚪ OMITIDA` (gris):** Paquetes que no admiten compilación (modo debug o componentes fijos del fabricante).

---

## 🛠️ Compilación desde Código Fuente

El proyecto no requiere pesados entornos como Gradle o Android Studio. Incluye un script autónomo [`build.sh`](build.sh) que descarga las herramientas oficiales de Android (SDK 33, D8, Shizuku) y compila en segundos:

```bash
git clone https://github.com/knives69/art-auto-optimizer.git
cd art-auto-optimizer
chmod +x build.sh
./build.sh
```

El APK firmado y optimizado se genera en `./art-auto-optimizer-shizuku.apk`.

### Instalación rápida por ADB:
```bash
adb connect <IP_DE_TU_TV>:5555
adb install -r art-auto-optimizer-shizuku.apk
```

---

## 📄 Licencia

Este proyecto está bajo la licencia [MIT](LICENSE).
