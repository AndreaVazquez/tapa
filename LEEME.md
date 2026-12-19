# Tapa

Tapa bloquea las apps que elijas hasta que acerques el móvil a una etiqueta NFC: tu llave. Si la llave está en otra habitación, para abrir la app tienes que levantarte antes, y eso suele bastar para cortar el gesto automático.

Funciona en Android y en iOS, no tiene cuentas ni servidores y nada de lo que haces sale del móvil. Las apps son software libre con licencia GPL-3.0; el soporte para imprimir en 3D tiene licencia CC BY-SA 4.0.

*[Read in English](README.md)*

![Tapa en Android](docs/img/screens-es.png)

## Qué hace

| | Android | iOS |
|---|---|---|
| Bloqueo hasta pasar la llave | Sí | Sí |
| Temporizador: 30 min, 1 h, 2 h o a medida | Sí | Sí |
| Horarios semanales (por ejemplo, uno de noche) | Sí | Sí |
| Pausa para respirar antes de abrir una app | Pantalla de 6 segundos y después *Mejor no* o 10 minutos de uso | La pantalla de bloqueo pide respirar; *Abrir* funciona pasados 6 segundos y dura 15 minutos |
| Límite diario por app, con un límite distinto para cualquier día de la semana (por ejemplo, más tiempo los sábados) | Sí | Sí |
| Cuando se agota un límite, la llave da 10 minutos más y después vuelve; aflojar un límite ya cumplido pide la llave | Sí | Sí |
| Desbloqueo de emergencia tras 10 minutos de espera | Sí | Sí |
| Modo estricto | Mientras está bloqueado, ni Ajustes ni desinstalar (no está en la versión de Google Play) | Mientras está bloqueado no se puede borrar ninguna app |
| Control parental con PIN | Sí, y opcionalmente protege Ajustes, Play Store y el instalador | Sí, y se puede autorizar con En familia |
| Estadísticas por día, semana y mes: horas, categorías, apps, desbloqueos, rato más largo, uso nocturno, mapa de calor día × hora, calendario del mes, informe semanal y objetivo diario con rachas | Sí, con ficha de cada app y exportación a CSV | Sí, en el informe de Tiempo de uso de Apple (con veces que lo coges y notificaciones) |
| Widgets de matriz de puntos | 16 widgets, 8 temas, puntos o píxeles | Estado, bloqueo rápido, foco y pantalla de bloqueo; 7 temas |
| Idiomas | Español, inglés | Español, inglés |

Mientras está bloqueado sólo puedes endurecer las reglas, nunca relajarlas: añadir apps o acortar un límite se puede; quitarlas, no.

![Temas de los widgets](docs/img/widgets.png)

## La llave

Sirve cualquier etiqueta NFC. Tapa no le graba nada: sólo lee su número de serie, así que puede estar vacía.

- **Pegatinas NFC NTAG213 o NTAG215.** Lo más barato: unos céntimos cada una en packs de 10 o 20. Busca «pegatinas NFC NTAG215 25 mm». Valen para cualquier móvil con NFC, también iPhone.
- **Llaveros y tarjetas NFC** llevan el mismo chip. Fíjate en que ponga NTAG o NFC 13,56 MHz.
- **Un soporte impreso.** En [`stl/`](stl/) hay un modelo de 36 × 36 × 12 mm con hueco para una pegatina de 25 mm, de una pieza (con una pausa en la impresión para meter la pegatina) o en cuerpo y tapita.

No sirven las tarjetas bancarias ni los móviles, porque dan un número distinto en cada lectura, ni los llaveros RFID de 125 kHz (garajes o gimnasios antiguos). Las tarjetas de transporte y de hotel suelen valer; prueba la tuya.

Importa más dónde dejas la llave que cuál compras. Funciona mejor un sitio al que tengas que ir: otra habitación, la entrada, un cajón.

![Modelos 3D](docs/img/stl-preview.png)

## Instalación

**Android**
- [Versiones](../../releases): la versión completa (`tapa-full-*.apk`), con modo estricto y protección de Ajustes. Desde Android 13 el permiso de accesibilidad de las apps instaladas fuera de una tienda es un *ajuste restringido*: si aparece en gris, ve a Ajustes → Apps → Tapa → ⋮ → *Permitir ajustes restringidos* y vuelve a intentarlo.
- Google Play: en preparación. Esa versión no incluye el modo estricto ni la protección de Ajustes, porque la política de accesibilidad de Google no lo permite.
- F-Droid: en preparación (versión completa).

**iOS**
- App Store: en preparación. Antes Apple tiene que aprobar el permiso de Family Controls.
- Puedes compilarla tú con Xcode; mira [Compilar](#compilar).

Requisitos: Android 8.0 o posterior con NFC; iOS 17 o posterior (iPhone XS o más reciente).

## Cómo funciona

**Android.** Un servicio de accesibilidad mira qué app pasa a primer plano; sólo lee el nombre del paquete, nunca el contenido de la pantalla. Si esa app está bloqueada, en pausa o ha pasado su límite, Tapa la tapa con su propia pantalla. El tiempo de uso sale de las estadísticas de Android (*Acceso a uso*). La app no pide el permiso `INTERNET`.

**iOS.** Tapa usa las API de Tiempo de uso de Apple. `ManagedSettings` pone las pantallas de bloqueo, `DeviceActivity` despierta a una extensión cuando acaba un temporizador, empieza un horario o se agota un límite, y la pestaña de uso la pinta una extensión de informe cuyos datos Tapa no puede leer. Las etiquetas se leen con Core NFC al pulsar *Pasa la llave para salir*; iOS no deja leer etiquetas vacías en segundo plano.

## Control parental

Para el móvil de un niño o un adolescente, pon un PIN en Ajustes → Control parental. A partir de ahí, todo lo que afloje las reglas lo pide: quitar apps de la lista, alargar o quitar límites, editar horarios, cambiar la llave o desactivar el modo estricto. El botón de emergencia de 10 minutos pasa a ser *PIN de adulto*. Tras cinco intentos fallidos el PIN se bloquea un minuto, luego dos, cuatro y así hasta una hora; los fallos quedan en un registro que el adulto puede consultar.

- **Android (versión de GitHub y F-Droid):** *Proteger Ajustes y desinstalación* pone también detrás del PIN los Ajustes de Android, Play Store y el instalador de paquetes, de modo que no se puede apagar el servicio ni desinstalar Tapa. El registro anota además cuándo estuvo apagado el servicio.
- **iOS:** si la cuenta de Apple del menor está en tu grupo de En familia, autoriza Tapa con la tuya. iOS impide entonces borrar Tapa o quitarle el permiso de Tiempo de uso sin ti. *Impedir borrar apps* bloquea el borrado de cualquier app.

Lo que Tapa no puede impedir por sí sola: en Android, reiniciar en modo seguro (desactiva los servicios de accesibilidad de terceros hasta el siguiente reinicio) o restablecer el móvil de fábrica. Ante un adolescente decidido, combina Tapa con Google Family Link en Android o con un código de Tiempo de uso en iOS.

## Compilar

### Android

JDK 17 o posterior y el SDK de Android (plataforma 36).

```sh
./gradlew assembleFullDebug        # versión completa, depuración
./gradlew assembleFullRelease      # versión completa, APK firmado para GitHub/F-Droid
./gradlew bundlePlayRelease        # versión de Google Play (AAB)
```

Hay dos variantes. `full` incluye el modo estricto y la protección de Ajustes; `play` no (`BuildConfig.STRICT_MODE`). La firma de las versiones release se lee de `keystore.properties`, en la raíz del proyecto, que no está en el repositorio:

```properties
storeFile=../tu-clave.jks
storePassword=...
keyAlias=...
keyPassword=...
```

**Guarda bien la clave y sus contraseñas.** Sin ellas no se puede publicar una actualización que se instale encima de la anterior.

### iOS

Xcode 16 o posterior y [XcodeGen](https://github.com/yonaskolb/XcodeGen).

```sh
brew install xcodegen
cd ios
xcodegen            # genera Tapa.xcodeproj a partir de project.yml
open Tapa.xcodeproj
```

Antes de probarla en un iPhone, pon tu `DEVELOPMENT_TEAM` en `project.yml` y, si vas a publicar tu propia versión, cambia `BASE_BUNDLE_ID` y `APP_GROUP`. Family Controls necesita una cuenta de pago de Apple Developer. En desarrollo funciona en tus propios dispositivos; para TestFlight o la App Store, Apple tiene que aprobar el permiso *Family Controls (Distribution)* para la app y para cada extensión que lo usa.

El proyecto tiene seis objetivos: la app, `TapaMonitor` (temporizadores, horarios y límites), `TapaShieldConfig` y `TapaShieldAction` (lo que muestra una app bloqueada y qué hacen sus botones), `TapaReport` (uso) y `TapaWidgets`.

## Estructura

```
app/                     App de Android (Kotlin, sin dependencias externas)
ios/                     App de iOS y sus extensiones (SwiftUI)
stl/                     Modelos 3D del soporte de la llave y el script que los genera
docs/                    Política de privacidad (publicada con GitHub Pages) e imágenes
```

## Traducir

- Android: copia `app/src/main/res/values/strings.xml` a `values-xx/strings.xml` (por ejemplo `values-fr`) y tradúcelo.
- iOS: copia `ios/Shared/es.lproj/Localizable.strings` a `xx.lproj/` y traduce la parte derecha. Las claves son los textos en inglés.

## Licencia

- Apps (`app/`, `ios/`): [GPL-3.0](LICENSE).
- Modelos 3D y su script (`stl/`): [CC BY-SA 4.0](stl/LICENSE).
