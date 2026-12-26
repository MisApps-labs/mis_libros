<p align="center"><img src="docs/img/logo.png" alt="Logotipo de Mis Libros" width="120"></p>

<h1 align="center">Mis Libros</h1>

<p align="center">Tu historial de lecturas en el móvil: lo que has leído, lo que estás leyendo y lo que quieres leer. Sin cuentas, sin anuncios y sincronizado con tu propio Nextcloud si quieres.</p>

<p align="center">
  <a href="LICENSE"><img alt="Licencia: GPL v3" src="https://img.shields.io/badge/licencia-GPLv3-blue.svg"></a>
  <img alt="Android 8.0+" src="https://img.shields.io/badge/Android-8.0%2B-3DDC84.svg">
</p>

| Leídos | Progreso | Por leer | Estadísticas | Ficha |
|---|---|---|---|---|
| ![Lista de leídos](fastlane/metadata/android/es-ES/images/phoneScreenshots/1_leidos.png) | ![Apuntar avance](fastlane/metadata/android/es-ES/images/phoneScreenshots/2_progreso.png) | ![Por leer](fastlane/metadata/android/es-ES/images/phoneScreenshots/3_por_leer.png) | ![Estadísticas](fastlane/metadata/android/es-ES/images/phoneScreenshots/4_estadisticas.png) | ![Ficha](fastlane/metadata/android/es-ES/images/phoneScreenshots/5_ficha.png) |

Forma parte de **Mis Apps**, la misma familia que [Mis Notas](https://github.com/MisApps-labs/mis_notas).

## Qué hace

- **Leídos**: lista por meses con búsqueda (sin preocuparte por las tildes), filtros por año, mes, género y nota, y cuatro formas de ordenar. Las notas van de media en media estrella.
- **Leyendo**: apunta por dónde vas con el porcentaje o con la página, y guarda citas. Hay un widget para verlo desde la pantalla de inicio. Si la ficha tiene el número de páginas, el porcentaje se calcula solo. Al llegar al 100 % te pregunta cuándo lo terminaste y qué tal.
- **Por leer**: con prioridad, notas, filtros y el enlace donde lo viste. Si no te decides, **¿Qué leo ahora?** elige uno. Desde el navegador, *Compartir → Mis Libros* lo guarda aquí.
- **Estadísticas**: libros por año, mes, género y nota, autores y sagas que más lees, y un objetivo anual. Toca cualquier dato para ver sus libros, o comparte el año en una imagen.
- **Ordenar tu biblioteca**: sagas, etiquetas, formato, préstamos y abandonados. Puedes cambiar varios libros a la vez y juntar los repetidos.
- **Buscar en internet** por título, autor o ISBN, también escaneando el código de barras, de uno en uno o varios seguidos. Trae portada, sinopsis, editorial, páginas y saga.
- **Completar tus libros de una vez** con los datos que les falten: portada, sinopsis, páginas, editorial e idioma. Nunca cambia lo que ya has escrito. [De dónde salen](docs/METADATOS.md).
- **Importar** tus Excel, y tu biblioteca de Goodreads, BookWyrm, The StoryGraph o Calibre. [Cómo se hace](docs/IMPORTAR.md).
- **Sincronizar** con Nextcloud, ownCloud o cualquier WebDAV. [Cómo se configura](docs/NEXTCLOUD.md).
- **Copia automática** cada 24 horas en la carpeta del móvil que elijas (**Ajustes → Copia automática**). Se guardan las tres últimas.
- **Llevarte tus datos** cuando quieras: CSV, ZIP completo y ficheros que se leen sin la app.

Todo funciona sin conexión. Internet solo hace falta para buscar libros y para sincronizar.

## Instalarla

La versión actual es la **0.0.2**, una versión preliminar: activa la copia automática o haz copias de vez en cuando (**Ajustes → Guardar copia completa**). Todavía no está en ninguna tienda. Necesitas Android 8.0 o posterior.

### Con Obtainium (recomendado)

[Obtainium](https://github.com/ImranR98/Obtainium) es una app libre que instala otras desde su página de GitHub y te avisa cuando hay una versión nueva.

1. Instala Obtainium desde [sus versiones publicadas](https://github.com/ImranR98/Obtainium/releases/latest) y ábrelo.
2. En **Añadir aplicación**, pega esta dirección en **URL origen de la aplicación**:
   ```text
   https://github.com/MisApps-labs/mis_libros
   ```
   Si lees esto en el móvil, también puedes [abrirla directamente en Obtainium](https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/https://github.com/MisApps-labs/mis_libros).
3. Activa **Incluir versiones preliminares**. Por ahora todas lo son, y sin esto no encuentra ninguna.
4. Pulsa **Añadir** y después instala la app. Android te pedirá permiso para que Obtainium instale aplicaciones.

Las siguientes versiones se instalan encima y tus libros se conservan.

### A mano

Descarga el APK de la [página de versiones](https://github.com/MisApps-labs/mis_libros/releases) y ábrelo en el móvil. Así no te enterarás de las versiones nuevas: tendrás que mirarlo tú.

### Compilarla

Una versión compilada por ti lleva otra firma, y Android no deja instalarla encima de la publicada ni al revés. Para cambiar de una a otra, guarda una copia completa, desinstala y restáurala después.

1. Instala [Android Studio](https://developer.android.com/studio), que ya trae el SDK, y un JDK 21.
2. Descarga el código y entra en la carpeta:
   ```bash
   git clone https://github.com/MisApps-labs/mis_libros.git
   cd mis_libros
   ```
3. Conecta el móvil con la [depuración USB activada](docs/PRUEBAS_PIXEL8.md#1-preparar-el-móvil) y ejecuta:
   ```bash
   ./gradlew installDebug
   ```

## Para programar

```bash
./gradlew testDebugUnitTest    # pruebas (no necesitan móvil)
./gradlew lintDebug            # busca errores típicos de Android
./gradlew assembleRelease      # versión optimizada con R8
```

La versión optimizada sale sin firmar si no has creado tu clave: copia `keystore.properties.example` como `keystore.properties` y rellénalo. Ese fichero no se sube nunca al repositorio.

| Documento | Para qué |
|---|---|
| [ARQUITECTURA](docs/ARQUITECTURA.md) | Cómo está organizado el código, por qué, y qué viene de otras apps |
| [IMPORTAR](docs/IMPORTAR.md) | Excel, CSV, Goodreads, BookWyrm, The StoryGraph y Calibre |
| [NEXTCLOUD](docs/NEXTCLOUD.md) | Conectar tu servidor y qué pasa cuando hay conflictos |
| [SYNC_FORMAT](docs/SYNC_FORMAT.md) | Los ficheros que se guardan en el servidor, campo a campo |
| [METADATOS](docs/METADATOS.md) | De dónde salen las portadas y las sinopsis |
| [PRUEBAS_PIXEL8](docs/PRUEBAS_PIXEL8.md) | Probar la app en un móvil real |
| [PRIVACIDAD](docs/PRIVACIDAD.md) | Qué sale del móvil y qué no |

## Limitaciones conocidas

- Los datos del servidor **no van cifrados**, para que puedas leerlos sin la app. Quien entre en tu Nextcloud los verá.
- Goodreads no deja que otras apps consulten su catálogo. Se puede importar su fichero, pero no buscar en él.
- Google Books necesita una clave. La versión publicada ya la trae; si compilas la app, pon [la tuya](docs/METADATOS.md#clave-de-google-books) o ese catálogo no aparecerá. No se busca en Hardcover (exige un token personal).
- «Completar libros en internet» va de uno en uno y tarda unos segundos por libro. Conviene dejar la app abierta mientras tanto.
- Los ajustes son de cada móvil: no se sincronizan. Los libros, los géneros y los objetivos anuales, sí.
- Los datos que se completan solos pueden ser de otra edición. Si el porcentaje no te cuadra, revisa el número de páginas.
- En pantallas grandes, como la de un plegable abierto, funciona, pero el diseño aún no aprovecha el ancho.
- La app está solo en español.

## Licencia

Copyright © 2026 ferlagod. Software libre bajo la **GNU GPL v3** o posterior; el texto completo está en [LICENSE](LICENSE). Se distribuye sin ninguna garantía.

Las tipografías [Outfit](https://github.com/Outfitio/Outfit-Fonts) e [Inter](https://github.com/rsms/inter) usan la SIL Open Font License 1.1.
