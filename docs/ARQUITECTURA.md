# Cómo está hecha la app

Esta guía explica dónde está cada cosa y por qué se hizo así. No hace falta leerla entera para cambiar un botón.

## La idea principal

**Manda el móvil.** La app siempre lee y escribe en su base de datos local (Room). Internet es un extra: si no hay conexión, o un catálogo se cae, todo lo demás sigue igual.

```
Pantalla (Compose)  →  ViewModel  →  LibraryRepository  →  Room (en el móvil)
                                                              ↑
                              SyncRepository  ←→  Nextcloud   │ lee y escribe aparte
                                     └────────────────────────┘
```

Las pantallas nunca tocan la base de datos. Todo pasa por `LibraryRepository`, porque así hay **un solo sitio** donde se marca cada cambio como «pendiente de subir». Si se hiciera desde varios, tarde o temprano se olvidaría en uno.

## Las carpetas

Todo está en `app/src/main/java/com/ferlagod/mislibros/`.

| Carpeta | Qué hay |
|---|---|
| `data/local` | Tablas de Room, consultas y ajustes |
| `data/library` | `LibraryRepository` (guardar, papelera, géneros), los filtros, las sagas y la búsqueda de duplicados |
| `data/importer` | Lee .xlsx y .csv y los convierte en libros |
| `data/metadata` | Un fichero por catálogo, y `MetadataService`, que los junta |
| `data/sync` | Sincronización: `SyncRepository` (el proceso), `SyncMerger` (las reglas) y `RemoteCodec` (el JSON) |
| `data/remote` | Conexión con el servidor: WebDAV, certificados e inicio de sesión de Nextcloud |
| `data/export` | Listados en Markdown y CSV, copia ZIP (a mano y automática) y copia legible en el móvil |
| `data/stats` | Cálculo de las estadísticas |
| `ui/screen` | Una pantalla por fichero |
| `ui/components` | Piezas que se repiten: filas, estrellas, gráficas, escáner |
| `ui/share` | La imagen «Mi año en libros» |
| `ui/widget` | El widget de la pantalla de inicio |
| `ui/viewmodel` | Lo que cada pantalla necesita saber y hacer |
| `util` | Funciones sueltas: ISBN, nombres de autores, texto |

## Decisiones que conviene conocer

**Todos los libros están en la misma tabla.** Pasar uno de una lista a otra es cambiar un dato, no copiar una ficha. Tres columnas lo deciden:

| `isRead` | `isAbandoned` | `progress` | El libro está… |
|---|---|---|---|
| sí | no | vacío | leído |
| no | no | 0 a 100 | a medias |
| no | sí | vacío o 0 a 100 | abandonado, y hasta dónde llegaste |
| no | no | vacío | por leer |

**El progreso se guarda con decimales.** En pantalla ves «69 %», pero dentro puede haber 69,08. Si se redondeara, al apuntar la página 123 de 400 la app te devolvería la 124.

**Juntar duplicados usa las reglas de la sincronización.** Dos fichas del mismo libro y dos versiones de la misma ficha son el mismo problema, así que `Duplicates` llama a `SyncMerger.mergeBooks`. Las fichas sobrantes van a la papelera, no se borran.

**Lo que viene de fuera tiene un tope de tamaño.** Un servidor, un ZIP o un Excel mal hecho podría ocupar toda la memoria. `readLimited` (en `util/Streams.kt`) corta la lectura al pasarse. Úsalo siempre que leas algo que no ha escrito la app.

**Sin librerías para leer Excel.** Un `.xlsx` es un ZIP con ficheros XML. `SpreadsheetReader` lee lo justo; la librería habitual (Apache POI) añadiría varios megas para usar una parte mínima.

**Sin librerías de Google Play.** El escáner usa CameraX y ZXing, que son software libre. Funciona en móviles sin servicios de Google.

**La cuenta de Nextcloud y los catálogos usan conexiones distintas.** Así es imposible que tu contraseña acabe por error en una web de terceros.

**Nunca se pasa de `https` a `http`.** Si un servidor redirige a una dirección sin cifrar, la conexión se corta. La única excepción es un servidor de tu propia red al que te conectes con `http` a propósito.

**R8 está activado** en la versión publicada: quita el código que no se usa (de unos 25 MB a poco más de 3). Sus reglas, comentadas, están en `app/src/main/keepRules/rules.keep`.

## Qué se ha reutilizado

Las tres apps son del mismo autor y tienen la misma licencia. Cada fichero copiado lo dice en su cabecera.

| De | Qué |
|---|---|
| **Mis Notas** | Todo el motor de sincronización (rondas, ETags, lápidas, reintentos, freno de borrados), WebDAV, inicio de sesión de Nextcloud, certificados propios, diagnóstico de conexión, formulario de la cuenta, tema, tipografías, búsqueda sin tildes y mezcla de textos |
| **Rocinante** | Validación de ISBN, estrellas y consulta a Inventaire |
| **BiblioHouse** | Escáner de códigos de barras |

Diferencia importante con Mis Notas: allí un conflicto crea una nota duplicada. Aquí un libro duplicado contaría dos veces en las estadísticas, así que se mezcla campo a campo y el valor descartado se te enseña en la ficha. Está explicado en [NEXTCLOUD](NEXTCLOUD.md#si-cambias-lo-mismo-en-dos-sitios).

## Recetas

**Añadir un dato nuevo al libro** (por ejemplo, el traductor):

1. Añade la propiedad en `BookEntity`, con un valor por defecto.
2. En `AppDatabase`, sube `version` y añade otra `AutoMigration`. Compila: se creará un fichero en `app/schemas/`. Súbelo también al repositorio.
3. Añádelo en `RemoteCodec` (escribir y leer) y en `SyncMerger.mergeBooks`. **Si te saltas este paso, el dato no se sincroniza.**
4. Añádelo en `EditorScreen`, en `BookScreen` y, si debe salir al exportar, en `BookLists`.
5. Inclúyelo en la prueba `jsonRoundTrip` y apúntalo en [SYNC_FORMAT](SYNC_FORMAT.md).

**Añadir un catálogo**: crea una clase que implemente `MetadataSource`, añádela a `SourceId` y a `MetadataService.create`, y pon su interruptor en Ajustes.

**Añadir un texto**: va en `app/src/main/res/values/strings.xml`, nunca escrito directamente en la pantalla.
