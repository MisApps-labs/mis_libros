# Probar la app en un Pixel 8

Vale para cualquier Android; los números concretos son del Pixel 8 (1080 × 2400, pantalla OLED, cámara en un agujero centrado arriba).

## 1. Preparar el móvil

1. **Ajustes → Información del teléfono** y toca siete veces **Número de compilación**.
2. **Ajustes → Sistema → Opciones para desarrolladores** y activa **Depuración por USB**.
3. Conecta el cable y acepta el aviso en el móvil.

Comprueba que el ordenador lo ve:

```bash
adb devices
```

Tiene que salir una línea que termine en `device`. Si pone `unauthorized`, falta aceptar el aviso. Si no se encuentra `adb`, en Mac está en `~/Library/Android/sdk/platform-tools/`.

## 2. Instalar y abrir

```bash
./gradlew installDebug
adb shell am start -n com.ferlagod.mislibros/.MainActivity
```

## 3. Qué comprobar

| Qué | Cómo | Tiene que pasar |
|---|---|---|
| Importar | **+** → Importar una lista | Se ve cada fila antes de guardar |
| Progreso | Toca el «69 %» de un libro a medias | Al cambiar la página cambia el porcentaje, y al revés |
| Terminar | Llévalo al 100 % y guarda | Pregunta mes, año y nota |
| Escáner | **+** → Escanear | Pide permiso, lee el ISBN y, al cerrar, se apaga la cámara |
| Escanear una estantería | **+** → Escanear una estantería, y pasa varios libros | Los va apuntando sin cerrar la cámara y los revisas antes de guardar |
| Varios a la vez | Mantén pulsado un libro y toca otros | Se pueden cambiar todos juntos |
| Widget | Mantén pulsada la pantalla de inicio → Widgets → Mis Libros | Enseña el libro que lees; al tocarlo, apuntas el avance |
| Mi año en libros | Estadísticas → Compartir | Sale una imagen del año |
| Sin conexión | Modo avión y busca un libro | Avisa y ofrece escribirlo a mano |
| Compartir | En Chrome, Compartir → Mis Libros | Se abre una ficha con el enlace |
| Borde de la pantalla | Gira el móvil | La cámara no tapa nada |
| Plegable | Abre o cierra el móvil mientras apuntas el avance | La hoja sigue abierta con lo que habías escrito |
| Gesto atrás | Desliza desde un lado mientras editas | Pregunta antes de perder los cambios |

Ajustes del móvil que conviene probar desde el ordenador:

```bash
adb shell cmd uimode night yes                      # tema oscuro (no = claro)
adb shell settings put system font_scale 1.5        # letra grande (1.0 = normal)
```

## 4. Si algo falla

```bash
adb logcat -d -b crash                              # por qué se ha cerrado la app
adb logcat --pid=$(adb shell pidof com.ferlagod.mislibros)   # lo que va diciendo
```

## 5. Probar la sincronización sin arriesgar tus datos

Usa una carpeta o una cuenta de prueba en tu Nextcloud, nunca la buena. Para simular dos dispositivos, edita un `libro_….json` desde la web mientras el móvil está en modo avión y cambia ese mismo libro en la app. Al recuperar la conexión tienen que quedar los dos cambios.

Para empezar de cero (**borra los libros de la app en ese móvil**):

```bash
adb shell pm clear com.ferlagod.mislibros
```

## 6. Pruebas automáticas

```bash
./gradlew testDebugUnitTest
```

Hay dos apagadas de serie, porque dependen de cosas que no están en el repositorio:

```bash
MISLIBROS_LIVE=1 ./gradlew testDebugUnitTest --tests '*MetadataTest*'          # catálogos de verdad
MISLIBROS_EXCEL_DIR=/ruta/a/tus/excel ./gradlew testDebugUnitTest --tests '*RealExcelTest*'
```
