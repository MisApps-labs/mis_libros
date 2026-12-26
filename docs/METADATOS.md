# De dónde salen las portadas y las sinopsis

La app pregunta a la vez a varios catálogos y junta las respuestas. Ninguno te pide cuenta. Se pueden apagar uno a uno en **Ajustes**.

| Catálogo | Qué aporta | A tener en cuenta |
|---|---|---|
| [BookWyrm](https://joinbookwyrm.com) | Sinopsis y ediciones en español | Son muchos servidores. Por defecto se usa `lectura.social`; puedes poner otro |
| [Open Library](https://openlibrary.org) | El catálogo más grande, y muchas portadas | Muchas sinopsis están en inglés, y a veces responde muy despacio |
| [Inventaire](https://inventaire.io) | Sagas y su orden, a partir de Wikidata | Suele traer pocas sinopsis, y los autores tardan a veces: si no llegan, se enseña el libro sin ellos |
| [Google Books](https://books.google.com) | Muchas ediciones y sinopsis en español | Es de Google, y solo aparece si la app se compiló con clave |
| [Apple Books](https://books.apple.com) | Portadas grandes y sinopsis en español | Es de Apple. Son ebooks: no dice páginas ni editorial |

Los tres primeros son libres; los dos últimos, de empresas. Si no quieres que vean lo que buscas, apágalos.

## Clave de Google Books

Crea una en [Google Cloud](https://console.cloud.google.com/apis/library/books.googleapis.com), limítala a *Books API* y ponla en `local.properties`, que no se sube al repositorio:

```properties
googleBooksKey=TU_CLAVE
```

También vale la variable de entorno `MISLIBROS_GOOGLE_BOOKS_KEY`. La clave queda dentro del APK, y quien lo tenga puede sacarla: por eso conviene limitarla también a la app, con el nombre del paquete y la huella SHA-1 de cada firma que uses (la de publicar y la de depuración).

## Cómo se juntan

- Si un catálogo falla o tarda más de 20 segundos, se marca como «no responde» y se sigue con los otros.
- El mismo libro en varios catálogos aparece una sola vez.
- Si hay varias sinopsis, se prefiere la que está en español.
- **Nunca se cambia lo que ya has escrito.** Solo se rellenan los huecos.

## Completar muchos libros

**Ajustes → Completar libros en internet** repasa los libros a los que les faltan datos: portada, sinopsis, páginas, editorial o idioma. Va de uno en uno y con pausas, porque son proyectos sin ánimo de lucro y cientos de peticiones seguidas acabarían en un bloqueo.

Como aquí nadie revisa el resultado, es más prudente: exige que coincidan título y autor, no guarda sinopsis en otros idiomas y no rellena el ISBN, que identifica una edición concreta. Las páginas, la editorial y el idioma pueden ser de una edición distinta de la tuya: si prefieres que no se busquen la editorial y el idioma, ni se repasen los libros a los que solo les falten esos datos o las páginas, apaga **Buscar también páginas y editorial**. Puedes pararlo cuando quieras; lo ya encontrado se queda.

Con las páginas puestas, al apuntar por qué página vas el porcentaje se calcula solo.

## Los que no están

- **Goodreads** cerró el acceso para otras apps en 2020. Leer sus páginas por la fuerza va contra sus normas y se rompería con cada cambio. Alternativa: [importar tu biblioteca](IMPORTAR.md#goodreads) o pegar el enlace del libro en su ficha.
- **Hardcover** exige que cada persona cree un token en su web.
- **Biblioteca Nacional de España** bloquea las consultas automáticas.
