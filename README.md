# RideGuard

RideGuard es una aplicación Android de código abierto que calcula la rentabilidad de ofertas visibles en Uber Driver y Cabify Driver. El análisis ocurre en el teléfono. La aplicación no acepta ni rechaza viajes y no simula toques.

La interfaz toma su paleta del ícono: fondo azul marino, superficies azul profundo y controles celestes/turquesa. Los indicadores de rentabilidad conservan verde, ámbar y rojo para que su significado no cambie con el tema.

## Estado del prototipo

La detección de Uber fue validada en un Xiaomi M2012K11AG mediante ADB y `uiautomator`. Una oferta real expuso estos textos en el árbol de accesibilidad:

```text
ARS3,903
ARS558/km (estimado)
A 6 min (1.4 km)
Viaje: 20 min (5.6 km)
```

Esto confirma que, en esa versión de Uber Driver, pago, tiempo y distancia pueden leerse sin OCR **cuando la oferta de Uber está visible**. RideGuard usa accesibilidad como fuente principal y mantiene ML Kit OCR como módulo opcional para pantallas o versiones que no expongan texto. El APK incluye el modelo local para DiDi y lo carga bajo demanda.

Cuando otra app está delante, Android no permite leer una pantalla oculta de Uber o Cabify. RideGuard analiza sus **ventanas de oferta visibles** sobre otra app y, cuando la plataforma la emite, el texto de una notificación completa. Las ofertas flotantes de Uber y Cabify se comprobaron en el Xiaomi de prueba tanto dentro como fuera de las apps; alguna oferta de Cabify no produjo tarjeta durante las pruebas, por lo que la cobertura aún no es perfecta. Solo muestra métricas si encuentra **pago, minutos y kilómetros tanto de recogida como de viaje**. Un aviso que solo invita a abrir la app no basta. El comportamiento puede variar según versión, teléfono y plataforma.

DiDi Conductor está en prueba. RideGuard intenta leer los dos tramos y el pago de la misma ventana o notificación. Si la oferta solo aparece como imagen, en Android 11 o posterior puedes activar **Resumen → Lectura visual de DiDi** y guardar. Durante el horario habilitado y con DiDi al frente o en una ventana flotante identificable sobre otra app, se procesa una imagen local por vez, con una pausa de 1,8 s entre lecturas. Android 14 o posterior permite limitar la captura a la ventana. En Android 11–13 se captura la pantalla y podrían aparecer otros avisos. Las imágenes se descartan. Una ventana protegida o sin identificación accesible puede impedir la lectura. Si la oferta queda oculta, se necesita una notificación con tarifa y ambos tramos. La lectura de ventanas flotantes sigue en prueba.

En **Horarios → Todo el tiempo** puedes habilitar la detección las 24 horas con los mínimos del día en curso. Al desactivar esta opción se recupera la programación semanal.

Un billete verde indica efectivo y una tarjeta azul indica pago electrónico. Si el texto es ambiguo o no identifica el medio, se omite el indicador. En **Objetivos → Tiempos por viaje**, indica los segundos de descenso y el tiempo adicional de cobro. El descenso se aplica a todas las ofertas y el cobro solo a las de efectivo confirmado. Ambos valores comienzan en cero. Los ejemplos siguientes usan esos valores iniciales.

Uber Priority puede mostrar un pago adicional por inicio del viaje además de la tarifa total. RideGuard ignora ese adicional como tarifa principal y, si Uber muestra ARS/km estimados, elige el importe coherente con los kilómetros totales. Hay pruebas basadas en dos capturas reales de Priority; la lectura de una oferta Priority en vivo aún debe comprobarse después de instalar esta versión.

## Cálculo

El tiempo usado para ARS/h incluye la recogida, el viaje y una espera estimada para que suba el pasajero. La distancia incluye recogida y viaje:

```text
tiempo total estimado = minutos hasta recogida + minutos del viaje + 1,28 min de espera al recoger + (descenso en segundos + cobro aplicable en segundos) / 60
distancia total = km hasta recogida + km del viaje
ARS/km = pago / distancia total
ARS/h = pago × 60 / tiempo total estimado
```

Los **1,28 minutos decimales** provienen de la media de espera *después de llegar al punto de recogida* en [un estudio de 416 viajes Uber/Lyft realizados por un investigador en Denver](https://wp-cpr.s3.amazonaws.com/uploads/2019/06/cu-uber-lyft-study.pdf) (mediana: 1 minuto). Equivalen a **1 min 16,8 s**; la app muestra **1 min 17 s** al redondear la pantalla al segundo, pero conserva 1,28 minutos en el cálculo. Es una referencia histórica provisional, **no un promedio argentino ni una medición personal**. No incluye espera entre viajes. Se suma una vez por oferta; no aumenta los kilómetros. [Uber indica que las tarifas por espera, cuando correspondan, se añaden al precio anunciado](https://help.uber.com/driving-and-delivering/article/calculation-of-prices?nodeId=470cd474-831c-4e01-8e5a-3032ca39bab1), por lo que el ingreso final podría diferir. La app explica esta suposición en la tarjeta «Espera al recoger» y enlaza el estudio.

Con la oferta observada: 26 minutos anunciados + 1,28 minutos decimales de espera = 27,28 minutos decimales estimados, 7,0 km, aproximadamente ARS 558/km y ARS 8.584/h. El panel muestra **27:17** (min:seg) al redondear al segundo, pero calcula con 27,28 minutos decimales.

En **Resumen → Tema** podés elegir **Claro**, **Oscuro** (inicial) o **Sistema** para seguir la apariencia de Android. La configuración y la vista previa cambian al instante. Guardá los cambios para aplicar el tema a las próximas solicitudes.

En **Resumen → Estilo de la tarjeta** elegí **Normal** para conservar el tamaño inicial, **Grande** para aumentar las letras y los íconos o **Amplia** para disponer de más ancho y texto aún mayor. Los tres tamaños respetan la escala de letra de Android y ajustan las cifras al espacio disponible. Revisá la vista previa y guardá los cambios.

Las solicitudes simultáneas de Uber, Cabify y DiDi se apilan a la derecha, una por plataforma. Cada tarjeta tiene su propio botón de zona y vence a los 18 segundos como máximo. Una nueva oferta de la misma app reemplaza la anterior. Si falta espacio, se retira una tarjeta anterior para dar lugar a la nueva. Las ofertas en segundo plano necesitan datos accesibles en una ventana o notificación compatible.

Cada oferta se compara con dos mínimos independientes: ARS/h y ARS/km. Los valores iniciales son ARS 15.000/h y ARS 650/km de lunes a miércoles, y ARS 18.000/h y ARS 750/km de jueves a domingo. Se pueden editar en la app. La tarjeta muestra el importe por hora arriba y el importe por kilómetro debajo. En **Resumen → Estilo de la tarjeta**, puedes elegir entre unidades de texto (`/h`, `/km`) en un color neutro o iconos de reloj y carretera al lado de los importes; los iconos son el estilo inicial y puedes volver al texto cuando quieras. Debajo aparecen el tiempo total con un reloj y los kilómetros totales con una bandera, cada dato en su propia fila. El ancho se ajusta al contenido de la oferta, con un límite dado por la pantalla; si un importe es excepcionalmente largo, su letra puede reducirse para evitar recortes. El valor de ARS/h aparece en verde si alcanza su objetivo y en rojo si queda por debajo; ARS/km se colorea de la misma forma contra su propio mínimo. Por eso una oferta puede mostrar una métrica verde y la otra roja. RideGuard no convierte esa combinación en una decisión final: el conductor decide si la oferta le conviene.

## Destinos a evitar

La configuración tiene **listas separadas** de zonas y calles a evitar, vacías por defecto. Cada calle puede aplicarse en cualquier zona o limitarse a una zona concreta. Una calle restringida dispara la alerta aunque su zona no esté en la lista de zonas restringidas. La tarjeta mantiene el color de rentabilidad y añade un icono triangular y borde amarillo en modo oscuro o ámbar en modo claro; no acepta ni rechaza la oferta.

La pestaña izquierda muestra el ícono de la app de conducción instalada o su nombre si no está disponible. Cuando la oferta identifica la zona de destino de forma explícita (por ejemplo `CABA - Retiro`) y todavía no está restringida, aparece debajo del ícono un pin con un signo menos para **restringir la zona**. Un toque restringe inmediatamente la zona detectada; puedes deshacerlo desde **Configuración → Destinos**. El botón no aparece cuando el texto es ambiguo: un nombre de comercio o una calle no deben convertirse por error en zona restringida. El panel de métricas sigue sin recibir toques; solo el pequeño botón es interactivo. Úsalo únicamente con el vehículo detenido.

El parser lee únicamente la dirección **después del tramo del viaje**, no la recogida ni el texto del mapa de fondo. Reconoce formatos de dirección vistos en las ofertas, como `República Árabe Siria 3247, CABA - Palermo` (Uber) y `Palermo - Calle Silvio L. Ruggieri, 2767` (Cabify; en la muestra capturada era la recogida, no el destino). Compara nombres completos sin distinguir mayúsculas ni acentos, no fragmentos: una calle Avellaneda en Palermo no equivale a un destino en la localidad de Avellaneda. Si una calle se limitó a Palermo pero la oferta no indica una zona reconocible, no se dispara esa regla; puedes crearla sin zona si quieres alertar en todos los casos. Si el destino no está en el texto accesible, no habrá alerta. Una plataforma puede mostrar un nombre de lugar donde esperamos una zona, o cambiar el formato: la alerta es **orientativa**, no una garantía de ubicación o seguridad. No usa geocodificación, GPS ni red.

La app pregunta cuántas horas sueles trabajar y muestra una estimación bruta de la jornada: objetivo ARS/h × horas habituales. Esa tarjeta no utiliza la espera estimada de 1 min 17 s; la espera se añade al tiempo de **cada oferta** antes de calcular el ARS/h del panel. La tarjeta es una referencia, no una predicción de ingresos reales.

Para un viaje individual, el pago mínimo que cumple ambos objetivos es el mayor entre `objetivo ARS/h × minutos estimados / 60` y `mínimo ARS/km × km totales`. Por ejemplo, una oferta de 17 minutos anunciados y 4 km que paga ARS 3.604 se evalúa con 18,28 minutos decimales (se muestran **18:17**): aproximadamente ARS 11.829/h y ARS 901/km. Aunque supera los mínimos por kilómetro, necesitaría ARS 4.570 de lunes a miércoles o ARS 5.484 de jueves a domingo para cumplir el objetivo por hora.

Los colores de cada métrica son un filtro de la **oferta bruta**, no una garantía de rentabilidad de la jornada. La espera al recoger puede diferir de la media histórica; la espera entre viajes, kilómetros sin oferta, combustible, mantenimiento y desgaste del auto reducen el resultado real. La tarjeta de jornada supone que cada minuto de trabajo se factura al objetivo indicado y no descuenta gastos. Los umbrales personales deben calibrarse con ingresos, horas conectadas y kilómetros de odómetro de varias jornadas reales.

Cada día puede habilitarse y tener horas de inicio y fin elegidas con el selector horario de Android. Configura y activa el lunes; **Copiar lunes a toda la semana** aplica ese horario y activa los siete días. Después puedes cambiar o desactivar cualquier día antes de guardar. El detector analiza ofertas únicamente dentro de esos horarios. Los turnos que cruzan medianoche conservan el perfil del día de inicio. Inicialmente todos los días están desactivados para que el usuario elija sus horas de trabajo.

## Arquitectura

- `app`: interfaz Jetpack Compose y configuración.
- `core:model`: ofertas, objetivos, métricas, reglas de destino y contratos de parsers.
- `core:calculator`: cálculo y clasificación sin dependencias de UI.
- `core:settings`: persistencia local de objetivos, horas habituales, horarios y destinos a evitar.
- `detection:accessibility`: lectura limitada a paquetes de apps de conducción.
- `detection:ocr`: módulo opcional de reconocimiento con ML Kit para ofertas de DiDi.
- `platforms:uber`, `platforms:cabify`: parsers activos independientes.
- `platforms:didi`: detección experimental por texto.
- `overlay`: panel flotante no interactivo y botón opcional de zona en una ventana separada, mediante `TYPE_ACCESSIBILITY_OVERLAY`.

## Compilar

Requisitos:

- JDK 17
- Android SDK 36
- Un teléfono con Android 8.0 o posterior, o un emulador

```bash
./gradlew test
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Para compilar y validar también el módulo OCR:

```bash
./gradlew :detection:ocr:assemble
```

Después de instalar:

1. Abre **RideGuard → Resumen** con el vehículo detenido. Si ya aparece **Detector conectado**, puedes pasar al punto 4.
2. En Android 13 o posterior, abre **Información de RideGuard** y revisa **⋮ → Permitir ajustes restringidos**. También puede llamarse **Permitir configuración restringida**. Confirma solo si confías en el origen de la aplicación. Si la opción no existe, continúa. Consulta la [guía de Android](https://support.google.com/android/answer/12623953?hl=es-419).
3. En **Abrir Accesibilidad**, busca **Analizador de ofertas RideGuard** entre las apps descargadas o servicios instalados. Lee el aviso y confirma si estás de acuerdo. Si Android bloquea el acceso, vuelve al paso anterior. Regresa a RideGuard para que compruebe automáticamente si el detector responde. Puedes repetir la comprobación.
4. Configura **Objetivos**, **Destinos** y **Horarios**. Elige un horario activo o **Todo el tiempo** y pulsa **Guardar cambios**.
5. Si la detección se interrumpe al cerrar la aplicación o reiniciar, abre **Resumen → Ajustes del teléfono**. En Xiaomi, Redmi y POCO, revisa el inicio automático y el uso de batería. Los nombres pueden variar según la versión de [MIUI o HyperOS](https://www.mi.com/uk/support/faq/details/KA-728047/).
6. Dentro de tu horario, abre una app de conducción. Cuando aparezca una oferta completa, RideGuard mostrará ARS/h, ARS/km, tiempo total estimado y kilómetros totales. Si coincide un destino a evitar, añade icono y borde amarillo. El panel desaparece al cerrarse la oferta o, como máximo, tras 18 segundos.

El servicio de Accesibilidad permanece habilitado a nivel del sistema; el horario controla el **análisis**, no el permiso. [Android gestiona el ciclo de vida del servicio](https://developer.android.com/reference/android/accessibilityservice/AccessibilityService) después de que lo habilita el usuario. Si el sistema o el fabricante lo desactiva al cerrar la app o reiniciar, vuelve a activarlo desde la tarjeta de estado, configura el inicio automático desde **Resumen** y revisa las [restricciones de batería](https://developer.android.com/topic/performance/background-optimization) y el autoinicio del teléfono. Una app normal no puede concederse ese permiso por sí misma.

## Privacidad y seguridad

- El servicio declara únicamente los paquetes conocidos de Uber Driver, Cabify Driver y DiDi Conductor; también puede leer eventos de notificación emitidos por esas apps.
- No se envían capturas, textos ni métricas a servidores.
- La tarjeta de métricas no recibe toques. Solo el botón opcional «Restringir zona» recibe un toque y no cubre los controles de aceptar/rechazar de la app de conducción.
- El servicio no declara capacidad para ejecutar gestos.
- No existe código para aceptar o rechazar ofertas.
- La captura mediante Accesibilidad para DiDi está desactivada por defecto.

## Consumo de recursos

Con la lectura visual desactivada, el detector funciona por eventos mientras no hay oferta. Limita cada lectura a 350 nodos, 16.000 caracteres y espera al menos 750 ms entre escaneos. Solo mientras se muestra una tarjeta comprueba cada 1,5 segundos si la ventana de oferta sigue visible, para ocultarla poco después de que se cierre; la tarjeta dura como máximo 18 segundos. Libera nodos de accesibilidad en versiones antiguas de Android. El servicio corre en el proceso separado `:detector`, por lo que Android puede liberar la interfaz Compose mientras conduces. El overlay usa vistas Android pequeñas. El lector visual reduce el lado mayor de la imagen a un máximo de 1600 píxeles y cierra el reconocedor cuando DiDi sale del primer plano. La compilación `release` activa reducción y optimización de código y recursos.

Android reserva los servicios de accesibilidad para funciones que ayudan a usuarios con discapacidades. Una distribución pública debe revisar las políticas vigentes de Google Play y explicar claramente el propósito del servicio. Instalación directa o tiendas alternativas pueden tener requisitos distintos.

## Añadir un formato

Cada integración implementa `OfferParser`. Añade una muestra anonimizada como test antes de modificar expresiones regulares. Nunca incluyas nombres, direcciones, coordenadas ni capturas sin consentimiento.

## Licencia

Apache License 2.0. Consulta [LICENSE](LICENSE).
