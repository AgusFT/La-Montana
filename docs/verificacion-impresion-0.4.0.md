# Verificación de impresión e instalación nativa 0.4.0

Verificación local realizada entre el 30 de noviembre y el 1 de diciembre de 2026. Se probaron Ubuntu 26.04 x64 y la VM compartida de Windows 11 x64. No se dispone todavía de una impresora física: la aceptación de la impresión para la presentación de la tesis sigue pendiente de esa prueba.

## Resultado comprobado

| Área | Comprobación y resultado |
|---|---|
| Backend | Tanda de 62 pruebas de producción, papel, calidad, seguridad, tutoriales e integración: sin fallos. Tras las correcciones finales, tanda de 26 pruebas de impresión persistente, integración HTTP con PostgreSQL y migraciones: sin fallos. Son tandas parcialmente superpuestas, no 88 casos distintos ni una ejecución de toda la suite histórica. |
| Frontend | Compilación de TypeScript y build de producción de Next.js correctos. Pasaron los tres archivos de pruebas de tareas, tipos de impresoras y guía de calidad. |
| Auxiliares | Compilación de C para Windows y Ubuntu con advertencias tratadas como errores. Compilación del supervisor Java compartido correcta. |
| Mantenimiento Ubuntu | Cinco pruebas automatizadas, incluida la regresión de permisos de archivos restaurados. PostgreSQL restaurado conserva directorios 0700 y archivos privados. |
| Autorización y negocio | La integración ejercita autorización de producción, asociación local, idempotencia, consumo único de papel, cierre automático de impresión, auditoría del sistema y calidad humana. El modo manual conserva su recorrido. |
| Evidencia insuficiente | Un recibo de creación sin constancia durable del envío completo no permite completar impresión aunque la cola informe fin. Un identificador ausente o perteneciente a otro intento produce resultado desconocido. |

Los informes anteriores de otras ejecuciones no forman parte de esta certificación. No se declara que toda la suite del repositorio haya sido ejecutada en esta tanda.

## Ubuntu

Se instaló el DEB final y sus dependencias desde la carpeta offline, sin descargar paquetes. La aplicación arrancó mediante systemd con una cuenta de servicio sin sesión gráfica, PostgreSQL propio y los componentes nativos incluidos. Se creó el propietario y se comprobaron cero clientes, pedidos, cotizaciones y envíos.

Se verificaron actualización con respaldo y parada previa, respaldo en frío, reparación, restauración conservando propietario y renovando identidad de impresión, mantenimiento de una familia de controladores incluida, desinstalación conservando datos, continuación del perfil y borrado completo del perfil de ensayo. La tanda final repitió la restauración con el DEB corregido sin intervención manual.

Dos colas CUPS locales hacia emuladores IPP recibieron el documento. Se observaron impresión en curso y finalización de cola, opciones de copias/color/dúplex, orden de páginas, cola pausada, cancelación confirmada y rechazo de papel incompatible. También se comprobó el envío con la cuenta real del servicio. Los emuladores permiten verificar el protocolo y las opciones, no el acabado físico ni el funcionamiento de mecanismos dúplex.

## Windows

En la VM existente se respaldó la instalación previa. La cuenta virtual del servicio de ensayo envió a dos colas separadas con Microsoft Print To PDF. Ambas informaron finalización de cola y generaron documentos de dos páginas, revisados visualmente y por orden de sus colores identificables. No hubo un visor de PDF abierto ni una sesión interactiva necesaria para el servicio.

Se creó un propietario en la instalación de ensayo y se comprobaron cero clientes, pedidos, cotizaciones y envíos. Pasaron respaldo, reinicio con el supervisor distribuido y restauración conservando el propietario y renovando la identidad de impresión. La pantalla de preparación de impresoras del instalador nuevo se comprobó sobre una instalación anterior. La instalación previa permanece conservada; no se crearon usuarios interactivos de Windows.

## Entregables identificados

| Archivo | SHA-256 |
|---|---|
| `LaMontana-0.4.0-Windows11-x64.exe` | `5e13db97a480d12c0873b3c9292f093c5dca62d06ede937272f4e519b1b28f09` |
| `LaMontana-0.4.0-Ubuntu26.04-x64.deb` | `ff0326c727f0eacc18cefa7a0c25753670975d70dad8397a3b3d345cf5db9b67` |

Para Ubuntu se necesita la carpeta completa con `instalar.sh`, los paquetes y `SHA256SUMS`; el DEB solo no sustituye las dependencias offline. Los datos usados para ensayar no forman parte de los instaladores.

## Pendiente con hardware

Registrar marca, modelo, conexión y versión del controlador; comprobar salida real, copias, color, orientación, tamaño y dúplex cuando estén disponibles. Ensayar desconexión, falta de papel, atasco cuando el equipo lo informe y cancelación. Comparar la evidencia de cola con las hojas obtenidas. No hay aún modelos físicos certificados ni prueba de una impresora USB real.

Las [instrucciones de operación](impresion-local.md), la [matriz de compatibilidad](compatibilidad-impresoras.md) y los [diagramas editables](diagramas/README.md) describen el alcance implementado. El enlace remoto entre una instancia cloud y una Raspberry/CUPS continúa **En desarrollo — no implementado**.
