<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/logo/horizontal-claro.svg">
  <img src="docs/logo/horizontal.svg" alt="Peña Protocol" width="360">
</picture>

# Teti Sound

**Teti Sound by Peña Protocol.**

## Descargar

Última versión: **29.53** (versionCode 2953), 20,4 MB. Requiere Android 8.0 o superior.

La última versión está en [Releases](https://github.com/penaprotocol142/teti-sound/releases/latest). Baja el APK y ábrelo desde el teléfono.

1. Abre el APK desde el teléfono.
2. Android pedirá permitir la instalación desde esa fuente. Concédelo para el navegador o el gestor de archivos con el que lo abras.
3. Si vienes de una versión de prueba anterior, desinstálala una vez: iba firmada con otra llave.

El APK va firmado con la llave del proyecto. A partir de esta versión las actualizaciones se instalan encima sin desinstalar.

Si el proyecto te sirve y quieres que siga, puedes invitarme un café en [Ko-fi](https://ko-fi.com/penaprotocol).

Reproductor de música para Android que suena con un motor de audio propio encima de Media3: ecualizador paramétrico de hasta 32 bandas, AutoEq, efectos, un perfil de sonido guardado por salida, letras, carátulas y una mascota que vive dentro del reproductor. Sin cuenta, sin servidores y sin analítica. Interfaz en español.


## Donaciones

Si Teti Sound te sirve, también puedes aportar en cripto. Manda siempre por la red que dice cada fila: si usas otra, el dinero se pierde y no hay forma de recuperarlo.

| | Red | Dirección |
|:--|:--|:--|
| <img src="https://img.shields.io/badge/Bitcoin-F7931A?logo=bitcoin&logoColor=white" alt="Bitcoin" height="20"> | Bitcoin | `bc1qtu7w5pkeze5u6v083x7qen76xvas6znv0ljck0` |
| <img src="https://img.shields.io/badge/Ethereum-627EEA?logo=ethereum&logoColor=white" alt="Ethereum" height="20"> | ETH, BNB, Polygon y demás redes EVM | `0x42F46837a39e68fC2B0ed8bc9eE0e8a261BF2a3A` |
| <img src="https://img.shields.io/badge/USDT-26A17B?logo=tether&logoColor=white" alt="USDT" height="20"> | TRON (TRC20) | `TMZZoN9HXuATaZV56Dm7hjMB9J7yaMdb1R` |
| <img src="https://img.shields.io/badge/Solana-9945FF?logo=solana&logoColor=white" alt="Solana" height="20"> | Solana | `EqXJdWHXLLRMJG2tu2sksXgc3iSNS6gSoToPzXQDnEXk` |

## Capturas

<img src="docs/screenshots/biblioteca-orbital.jpg" alt="Biblioteca en vista orbital" width="160"> <img src="docs/screenshots/efectos-medidor.jpg" alt="Efectos con medidor de salida" width="160"> <img src="docs/screenshots/parametrico.jpg" alt="Ecualizador paramétrico de 32 bandas" width="160"> <img src="docs/screenshots/reproductor-letra.jpg" alt="Reproductor con la letra en pantalla" width="160"> <img src="docs/screenshots/teti-escenario.jpg" alt="Teti en su escenario" width="160"> <img src="docs/screenshots/skins.jpg" alt="Selector de skins con Algodón de Azúcar" width="160"> <img src="docs/screenshots/letra-editor.jpg" alt="Editor de letra LRC con líneas sincronizadas" width="160">

## Teti

Teti es la mascota del reproductor: un personaje atrapado dentro de la app que baila con tu música, canta la letra y tiene su propia pantalla grande. La primera vez que abres la app te cuenta su historia en un cómic, y puedes repetirlo desde Ajustes.

## Funciones

### Biblioteca

- Pistas, Álbumes, Artistas y Listas, con cinco estilos de presentación: Lista, Compacta, Cuadrícula, Cartelera y 3D.
- Favoritas, listas propias y vistas inteligentes: Más escuchadas, Reproducidas hace poco, Añadidas hace poco, Nunca reproducidas, Sin pérdida (FLAC, WAV), Posibles duplicadas, Sin etiquetas y Sin carátula.
- Búsqueda y orden, con las etiquetas leídas del propio archivo. Nada se sube a ningún sitio.
- Letras sincronizadas con editor dentro de la app: pegas o escribes la letra y marcas cuándo empieza cada línea. Se guarda como `.lrc` junto a la canción.
- Editor de carátulas.

### Sonido

- Ecualizador paramétrico de hasta 32 bandas, con tipo de filtro, frecuencia, Q, ganancia y canal por banda. Las bandas se pueden añadir y borrar.
- Base AutoEq con 8.848 auriculares, búsqueda por marca o modelo e importación de perfiles propios. Ver [NOTICE.md](NOTICE.md).
- Presets por canción y por salida: el ajuste de una canción concreta, o el de cada salida (parlante, cable, cada audífono Bluetooth), se carga solo.
- Efectos: refuerzo de graves, brillo, espacial 3D, mono y balance, con limitador y su indicador.
- Modo bit-perfect USB en Android 14 o superior.
- Tres modos de uso (Ahorro, Balanceado, Rendimiento) que cambian solo las animaciones de la interfaz. El audio es idéntico en los tres.

### Teti

- Mascota animada con gestos, bailes y trajes, y pantalla grande con menú circular y skins.
- Historia en cómic la primera vez que abres la app, repetible desde Ajustes.
- Skins y fondos, con cambio de skin deslizando sobre Teti.
- Consejos dentro de la app: cada control trae una explicación de qué hace, cuánto moverlo y qué escuchar.

### Sistema

- Reproducción en primer plano con controles en la notificación.
- Android Auto y dos widgets.
- Accesos directos y temporizador de sueño.
- Respaldo y restauración de ajustes a un archivo, y exportación de listas y estadísticas.

### Música en línea (opcional)

- Audius, catálogo abierto sin cuenta.
- Radio por internet con Radio Browser.
- Teti Play: búsqueda y reproducción con NewPipeExtractor. Solo reproduce: no guarda audio en el teléfono.

## Estado

Proyecto en desarrollo activo, versión 29.53.

Probado en:

- Moto G86 Power, Android 16. Es el teléfono donde más se ha usado.
- Infinix Zero 8, Android 10. La app funciona, con una excepción: Teti Play no carga los resultados de búsqueda en ese teléfono. Audius y la radio sí funcionan ahí. Sigue sin resolver.

No está probado en otros teléfonos. Si algo falla en el tuyo, sirve saberlo.

El APK de cada versión se publica en [Releases](https://github.com/penaprotocol142/teti-sound/releases). El árbol depende de `app/libs/legacy.jar`, clases compiladas de versiones anteriores de este mismo proyecto cuya fuente se está recuperando (ver [NOTICE.md](NOTICE.md)): esa parte del código todavía no se puede recompilar desde fuente.

## Compilar

Requisitos: JDK 17 y Android SDK 35 (`compileSdk` y `targetSdk` 35, `minSdk` 26). El wrapper usa Gradle 8.9 y lo descarga solo.

```bash
./gradlew :app:assembleDebug           # compila el APK
./gradlew :app:testDebugUnitTest       # pruebas unitarias (JUnit + Robolectric)
```

Para una versión de release, la firma no está en el repositorio. Crea un `keystore.properties` fuera del control de versiones (ya está en `.gitignore`) y conéctalo en `app/build.gradle.kts` con un `signingConfig`. Sin eso, el release sale sin firmar.

Compilado en un clon limpio con JDK 17 y Android SDK 35, verificado el 14 de diciembre de 2026 con `./gradlew :app:assembleDebug`.

El build va justo de memoria: necesita alrededor de 800 MB de heap y en una máquina de 2 GB con un solo núcleo termina, pero con el heap al límite. El `gradle.properties` del proyecto ya viene preparado para eso (`daemon=false`, `kotlin.compiler.execution.strategy=in-process`, `workers.max=1`, `Xmx800m`). Si compilas en una máquina pequeña, no le subas esos valores sin necesidad; si tienes memoria de sobra, súbelos y tardará menos.

### Pruebas

```bash
./gradlew :app:testDebugUnitTest
```

Estado hoy: 43 pruebas, 43 pasan.

Las pruebas unitarias corren con `-Xverify:none` (ver `tasks.withType<Test>()` al final de `app/build.gradle.kts`). El motivo: `DspBridge` y `AudioTrackItem` vienen de `app/libs/legacy.jar`, compiladas sin stack map frames, y el verificador de la JVM se niega a cargarlas. Desactivar la verificación solo en las pruebas permite que corran. No afecta al APK ni al código de la app, que en el teléfono funciona porque D8 genera el dex igual con un aviso. Es una muleta temporal: cuando esa fuente se recupere y el jar se regenere, se quita.

Dos cosas que conviene saber antes de escribir una prueba nueva:
- El formato de `peqP` es de seis valores por banda: tipo, frecuencia, Q, ganancia, canal y un sexto que es el interruptor de la banda. Si ese sexto no vale 1, la banda se ignora y verás un ecualizador plano que no es un fallo de la app.
- Las pruebas de UI ponen a cero la escala de animaciones del sistema antes de arrancar. Sin eso, Compose nunca llega a estado idle porque Teti no deja de animar, y la prueba se cae por tiempo de espera.

## Estructura

```
app/src/main        código y recursos
app/src/test        pruebas unitarias
app/libs/legacy.jar clases compiladas pendientes de pasar a fuente
```

## Privacidad

Ver [PRIVACY.md](PRIVACY.md). Tu música, tus ajustes, tus letras y tus carátulas se quedan en el teléfono. No hay servidores, cuentas ni analítica. Internet solo se usa en Música en línea y en Teti Play.

## Licencia

GPL-3.0-or-later. Ver [LICENSE](LICENSE). Teti Sound usa [NewPipeExtractor](https://github.com/TeamNewPipe/NewPipeExtractor), que es GPL-3.0, así que el proyecto completo se distribuye bajo GPL-3 con su código fuente.

Copyright (C) 2026 Peña Protocol.

## Avisos y créditos

En [NOTICE.md](NOTICE.md) están los avisos de terceros: AutoEq (MIT, Jaakko Pasanen) y la base de 8.848 auriculares, NewPipeExtractor (GPL-3.0), Audius y Radio Browser como servicios de terceros, y el estado de `legacy.jar`.

Teti Sound no tiene relación con Sony, Google, YouTube, Audius, Moondrop ni con las demás marcas que aparecen en la app. Los servicios de terceros pueden cambiar sin aviso y dejar de funcionar.
