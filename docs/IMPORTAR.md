# Importar tus libros

Se hace todo desde el móvil: botón **+** → **Importar una lista**. También puedes abrir el fichero desde el gestor de archivos, el correo o Nextcloud y elegir **Mis Libros**.

**No se guarda nada hasta que lo confirmas.** Primero ves cada fila tal como se ha entendido, y el fichero original no se modifica.

## Excel o CSV

1. Pulsa **Elegir ficheros**. Puedes marcar varios a la vez.
2. Comprueba el **año de lectura**. Se saca del nombre del fichero («Libros leidos 2025.xlsx»); si no aparece, elígelo.
3. Revisa los avisos en rojo. Con **Solo las filas con avisos** ves únicamente las dudosas.
4. Si un libro sin puntuar es porque aún no lo has terminado, pulsa **Lo estoy leyendo**.
5. Pulsa **Importar**.

La tabla necesita una fila de títulos. Se reconocen estos (da igual mayúsculas y tildes): Título, Autores, Género, Año, Leído en, Punt. (1-5), Estrellas, Notas, ISBN, Editorial, Páginas, Saga, Nº saga, Formato, Etiquetas, Prestado a, Idioma, Sinopsis, Empezado. Si los tuyos se llaman de otra forma, ábrelos en **Columnas** y di qué es cada uno.

El mes vale escrito («Marzo», «mar.»), en número («3») o como fecha completa («14/03/2025»).

## Goodreads

Solo se puede exportar desde su **web**, no desde su app.

1. En la pantalla de importar, en **Desde Goodreads**, pulsa **Abrir la página** e inicia sesión.
2. Pulsa **Exportar biblioteca** (*Export Library*) y espera a que aparezca el enlace. Con muchos libros tarda un poco.
3. Descarga el fichero, vuelve a Mis Libros y elígelo.

## BookWyrm

1. En **Desde BookWyrm**, pulsa **Abrir la página**. Se abre el servidor que tengas puesto en Ajustes.
2. Descarga el fichero **CSV**. La otra opción, la copia completa de la cuenta (`.tar.gz`), no sirve.
3. Vuelve a Mis Libros y elígelo.

## The StoryGraph

1. En **Desde The StoryGraph**, pulsa **Abrir la página** e inicia sesión.
2. En *Manage Account*, baja hasta *Manage Your Data* y pulsa *Export StoryGraph Library*.
3. Descarga el CSV, vuelve a Mis Libros y elígelo.

## Calibre

Se hace en el ordenador: **Convertir libros → Crear un catálogo**, formato **CSV**. Después pasa el fichero al móvil.

Calibre es un catálogo de ficheros y **no sabe qué has leído**. Los libros con nota van a Leídos y el resto a Por leer, con un aviso para que los repases.

## Qué pasa con las estanterías

| En Goodreads, BookWyrm o The StoryGraph | En Mis Libros |
|---|---|
| Leído (*read*) | Leídos |
| Leyendo (*currently-reading*, *reading*) | Leyendo, al 0 %: el fichero no dice por dónde vas |
| Quiero leer (*to-read*) | Por leer |
| Sin terminar (*did-not-finish*, *stopped-reading*) | Abandonados |
| Otra que hayas creado tú | Leídos si tiene fecha de lectura o nota; si no, Por leer, con un aviso |

También se traen la fecha, la nota, la reseña, el ISBN, las páginas y, de Goodreads, la editorial y la saga. De The StoryGraph y Calibre vienen además las etiquetas y el formato. Los géneros no se traen. Las portadas se buscan después en **Ajustes → Completar libros en internet**.

## ¿Y si importo dos veces?

Los libros que ya tienes salen **desmarcados**, con el aviso «Ya está en tu lista». Se comparan el título, los autores y el año, así que una relectura de otro año sí se importa.

Si aun así se cuela alguno, **Ajustes → Buscar duplicados** lo encuentra y junta las fichas en una. Las sobrantes van a la papelera.
