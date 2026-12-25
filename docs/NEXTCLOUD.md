# Sincronizar con Nextcloud

Es opcional. Sirve para tener los mismos libros en varios dispositivos y una copia en tu servidor.

## Conectar

1. Ve a **Ajustes → Nextcloud o WebDAV**.
2. Escribe la dirección de tu servidor, por ejemplo `https://nube.ejemplo.com`.
3. Pulsa **Iniciar sesión en el navegador** y autoriza la app.

Nextcloud le da a la app una **contraseña de aplicación**: es distinta de la tuya, solo vale para Mis Libros y la puedes anular cuando quieras en *Ajustes personales → Seguridad*.

Si prefieres no usar el navegador, crea tú la contraseña en ese mismo sitio y pulsa **Usar una contraseña de aplicación**.

Para otros servidores (Synology, Koofr, Apache…) elige **Otro WebDAV** y escribe la dirección completa de una carpeta **solo para Mis Libros**.

**¿No conecta?** Pulsa **Probar conexión**. Comprueba cada paso por separado y te dice cuál falla.

## Cuándo se sincroniza

Al abrir la app, un par de segundos después de cada cambio y, en segundo plano, cada 30 minutos más o menos. El icono de la nube, arriba, dice cómo va y sincroniza al tocarlo.

Sin conexión puedes seguir usando la app. Lo pendiente se sube cuando vuelva.

## Si cambias lo mismo en dos sitios

- **Cambios en datos distintos** (aquí la nota, allí el género): se conservan los dos.
- **El mismo dato con dos valores**: se queda el más reciente, y el otro aparece en la ficha del libro para que lo revises. No se pierde en silencio.
- **Notas y sinopsis**: se mezclan línea a línea si se puede.
- **Progreso de lectura**: vale el avance más nuevo, sin avisar. Y si en un sitio lo marcaste como terminado, está terminado.

- **Etiquetas y citas**: se juntan las de los dos sitios.
- **Objetivos anuales**: vale el último cambio de cada año. Si prefieres uno distinto en cada móvil, apágalo en Ajustes.

## Protecciones

- Antes de conectar una cuenta se guarda una copia de todos tus libros. Se recupera en Ajustes.
- La app nunca pasa de una conexión cifrada (`https`) a una sin cifrar, aunque el servidor lo pida.
- La app no sube un fichero si alguien lo cambió mientras tanto: primero lo descarga y lo mezcla.
- Si el servidor pide quitar muchos libros de golpe (5 o más, y al menos una cuarta parte), la app **no hace caso** y los vuelve a subir. Casi siempre significa que la carpeta está vacía o equivocada.

## Ver tus libros sin la app

En la carpeta `MisLibros` de tu servidor hay dos listados que puedes abrir desde el navegador: `Libros leídos.md` y `Por leer.md`. Se vuelven a generar en cada cambio, así que **no los edites**: se perdería lo que escribas.

Cada libro es, además, un fichero `libro_….json`. Esos sí se pueden editar; en [SYNC_FORMAT](SYNC_FORMAT.md#editar-un-libro-a-mano) se explica cómo.
