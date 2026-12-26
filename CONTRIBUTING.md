# Cómo contribuir

¡Gracias por el interés!

**Si has encontrado un fallo**, abre una incidencia y cuenta qué versión de la app y de Android tienes, qué pasos diste y qué esperabas que pasara. No pegues contraseñas ni la dirección de tu servidor. Si es un problema de seguridad, usa el aviso privado de GitHub (*Security → Report a vulnerability*).

**Si quieres cambiar código:**

1. Crea una rama desde `main` y céntrate en un solo tema.
2. Lee [docs/ARQUITECTURA.md](docs/ARQUITECTURA.md). Al final hay recetas para los cambios más habituales.
3. Antes de enviarlo, comprueba que pasa todo:
   ```bash
   ./gradlew testDebugUnitTest lintDebug assembleRelease
   ```

## Normas

- Comentarios en español, que expliquen **por qué** se hace algo. El *qué* ya lo dice el código.
- Los textos que ve la gente van en `strings.xml`.
- Los cambios en `data/sync` o `data/importer` llevan pruebas.
- Si cambias una tabla, sube la versión y añade una migración. Nunca `fallbackToDestructiveMigration`: borraría los libros de quien actualice.
- Nada de servicios de Google (salvo el catálogo de Google Books, que es opcional y se puede apagar), rastreadores ni librerías que no sean libres.
- No subas tus Excel ni otros datos personales. Las pruebas usan libros inventados.

Al contribuir aceptas publicar tu código con la licencia GPL v3 o posterior.
