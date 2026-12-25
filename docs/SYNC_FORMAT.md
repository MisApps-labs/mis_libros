# Formato de los ficheros sincronizados (versión 1)

Para quien quiera leer sus datos sin la app, editarlos a mano o hacer otro programa compatible.

Todo son ficheros de texto en UTF-8 **sin cifrar**, juntos en la carpeta `MisLibros`.

| Fichero | Qué es |
|---|---|
| `libro_<id>.json` | Un libro |
| `genero_<id>.json` | Un género del catálogo |
| `portada_<id>.jpg` | Una portada |
| `objetivos.json` | Los objetivos de lectura de cada año |
| `Libros leídos.md`, `Por leer.md` | Listados para leer. La app los genera y nunca los lee |

En el móvil hay una copia igual en `Android/data/com.ferlagod.mislibros/files/MisLibros`. Esa es solo de salida: lo que cambies ahí se ignora.

## Un libro

```json
{
  "format": "mislibros",
  "version": 1,
  "type": "book",
  "id": "2f0c6e0e-6a1b-4a55-9a53-0d6b5a3f1c11",
  "title": "La isla del tesoro",
  "authors": [{ "name": "Robert Louis Stevenson" }],
  "genre": "Aventuras",
  "status": "reading",
  "progress": 69,
  "startedAt": 1766400000000,
  "notes": "",
  "pages": 272,
  "edition": "papel",
  "tags": ["verano", "piratas"],
  "quotes": [
    { "id": "9d1c…", "text": "Quince hombres sobre el cofre del muerto", "page": 12, "createdAt": 1766500000000 }
  ],
  "priority": 0,
  "trashed": false,
  "createdAt": 1766500000000,
  "updatedAt": 1766580000000
}
```

| Campo | Valores |
|---|---|
| `format`, `version`, `type`, `id` | Obligatorios. El `id` tiene que coincidir con el del nombre del fichero |
| `title` | Obligatorio |
| `authors` | Lista de `name` y, si hace falta, `role` («guion», «dibujo»…) |
| `status` | `read` (leído), `reading` (leyendo), `wishlist` (por leer) o `abandoned` (abandonado) |
| `progress` | De 0 a 100, con decimales. Solo con `reading` y `abandoned` (hasta dónde llegaste) |
| `startedAt` | Cuándo lo empezaste, en milisegundos desde 1970 |
| `readYear`, `readMonth`, `readDay` | Fecha de lectura. Puede faltar cualquiera |
| `rating` | De 0.5 a 5. Si no está, el libro está sin puntuar |
| `genre`, `notes`, `isbn`, `synopsis`, `publisher`, `language`, `series`, `sourceUrl` | Texto |
| `seriesNumber` | Texto, porque existen el «1.5» y el «2-3» |
| `originalYear`, `pages` | Números enteros |
| `cover` | El `<id>` de su `portada_<id>.jpg` |
| `priority` | 0 normal, 1 alta, 2 el siguiente |
| `edition` | En qué lo lees: `papel`, `ebook`, `audiolibro`, `comic` o `biblioteca`. Se llama así porque `format` ya es el nombre del formato del fichero |
| `loanedTo` | A quién se lo has prestado |
| `tags` | Lista de textos |
| `quotes` | Citas y apuntes. Cada uno lleva `id`, `text`, `createdAt` y, si la sabes, `page` |
| `importedFrom` | De qué fichero y fila salió |
| `conflictNote` | Valores descartados en un conflicto, pendientes de revisar |
| `trashed` | `true` = en la papelera |
| `createdAt`, `updatedAt` | Milisegundos desde 1970 |

`edition`, `loanedTo`, `tags` y `quotes` solo aparecen si tienen algo.

Para añadir una cita a mano, ponle un `id` que no se repita en ese libro. Con él sabe la app qué cita es cada una al juntar dos dispositivos.

## Un género

```json
{ "format": "mislibros", "version": 1, "type": "genre", "id": "ciencia-ficcion",
  "name": "Ciencia ficción", "position": 1, "updatedAt": 1766580000000 }
```

El `id` es el nombre en minúsculas, sin tildes y con guiones.

## Los objetivos anuales

```json
{ "format": "mislibros", "version": 1, "type": "goals", "id": "objetivos",
  "goals": { "2026": { "books": 40, "updatedAt": 1766580000000 } } }
```

Cada año va por su cuenta: si dos dispositivos lo cambian, vale el `updatedAt` mayor. Un objetivo de 0 libros es un objetivo quitado. Si apagas **Ajustes → Objetivos anuales**, ese móvil ni lee ni escribe este fichero.

## Borrados

Borrar un libro para siempre **no quita su fichero**: lo sustituye por una marca. Si el fichero desapareciera sin más, otro dispositivo pensaría que aún no se ha subido y el libro volvería.

```json
{ "format": "mislibros", "version": 1, "type": "book", "id": "…", "deleted": true, "deletedAt": 1766590000000 }
```

## Editar un libro a mano

1. Abre su `libro_<id>.json` en Nextcloud.
2. Cambia el valor que quieras, respetando las comillas y las comas.
3. Guarda. La app lo recoge en la siguiente sincronización.

Si el JSON queda mal escrito, la app ignora ese fichero, conserva lo que tenía y avisa en Ajustes.

## Si haces otro programa

- Sube siempre con `If-Match` y el ETag que leíste (o `If-None-Match: *` si el fichero es nuevo). Si el servidor responde 412, otro dispositivo lo ha cambiado: vuelve a leerlo antes de escribir.
- Pon la hora actual en `updatedAt`.
- No toques ficheros con una `version` mayor que la que conoces.
