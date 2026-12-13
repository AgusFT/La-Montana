# Instaladores nativos de Windows 11 y Ubuntu 26.04 x64

En Windows, la versión 0.4.15 permite guardar la vigencia de la cotización en minutos, horas o días. En Pagos y reglas, el aviso junto al botón identifica la edición guardada. **Continuar a recursos** abre la siguiente fase con los datos del borrador. Para actualizar una imprenta existente, elegí **Retomar, reparar o actualizar La Montaña**. El instalador comprueba la versión del perfil y la registrada en Windows antes de informar que terminó.

La versión 0.4.11 actualiza el tutorial integrado con el recorrido de Configuración: autorización local en Windows, modos y prueba de correo, red, controladores y asociación de impresoras, recuperación y respaldos. Explica el envío desde Preparar producción y el registro de trabajos ya impresos fuera del sistema. Conserva el avance previo del tutorial.

La versión 0.4.10 incorpora **Configuración** para correo, red, comprobaciones e impresoras desde la cuenta propietaria en la PC servidor. Standard permite correo real o buzón local persistente; el asistente de Windows confirma los cambios y prepara los controladores. Corrige el acceso de Mantenimiento y conserva la recuperación aunque la aplicación no arranque.

Esta versión reconoce también la marca de restauración del instalador 0.4.8. Verifica la clave de pagos antes de detener el servicio durante una actualización. Al restaurar una copia vuelve a generar los accesos de Windows con la dirección recuperada y deja los cobros de Mercado Pago pendientes de activación.

La versión 0.4.8 corrige la recuperación de cobros interrumpidos, el tratamiento de contracargos y devoluciones, y la protección de la clave de pagos. En un equipo de reemplazo, el instalador puede recuperar un respaldo verificado en un perfil nuevo. El acceso final abre la dirección HTTPS configurada para la imprenta.

La versión 0.4.7 incorpora Checkout Pro vía Orders para las imprentas publicadas por HTTPS. El asistente admite un origen público provisto por un proxy externo como Tailscale Funnel. Consultá la [guía de cobros y devoluciones](../../../docs/mercado-pago.md).

La versión 0.4.6 de Windows 11 x64 distingue las acciones de alta, edición, consulta, ayuda y navegación con botones e iconos. El dashboard agrupa los accesos rápidos por tarea.

La versión 0.4.5 confirma cada alta de usuario y sucursal y lleva a su ficha al aceptar. El asistente amplía el botón de confirmación del borrado y reserva la extracción del programa para instalar o reparar.

La versión 0.4.4 de Windows 11 x64 incorpora el panel **Usuarios**. Al crear un empleado, el formulario indica si falta una sucursal activa y permite actualizar la lista después de crearla. El propietario puede crear un administrador sin asignarle sucursales.

El instalador 0.4.3 de Windows 11 x64 reconoce la ruta registrada del perfil al actualizar. Si la ubicación guardada y la del servicio difieren, el asistente muestra el conflicto antes de crear carpetas. Esta versión incorpora la gestión de administradores, empleados con correo de prueba local y bajas de sucursales con revisión de vínculos. También mejora la carga del logotipo de la vidriera y la ayuda para configurar SMTP.

El instalador 0.4.2 de Windows 11 x64 corrige la carga de originales PDF en volúmenes NTFS. Los archivos heredan los permisos privados de la carpeta de datos del servicio. Incluye el libro de Caja, el cierre por arqueo y las operaciones de punto y reparto que usa Android. En una VM nueva, ejecutá el instalador y creá la cuenta propietaria desde el asistente.

La versión 0.4.0 incorpora envío a colas locales y un instalador nativo de Ubuntu. Ambos ejecutan la aplicación como servicio, sin requerir Docker. Consultá el [flujo de impresión](../../../docs/impresion-local.md) y la [matriz de controladores](../../../docs/compatibilidad-impresoras.md).

El EXE instala un servicio de Windows por perfil. El propietario se crea durante el asistente. La imprenta comienza con su vidriera genérica en la ruta `/`. Para configurar el acceso técnico se necesita la cuenta propietaria en **Asistencia de YG Soluciones**.

## Compilación

Prepará el JAR de producción en `backend/target/lamontana.jar` y compilá el frontend con `pnpm build`. Usá un JDK 17 en `JAVA_HOME`, Python 3.12 o posterior, NSIS Unicode y un compilador MinGW-w64 x64 disponible como `x86_64-w64-mingw32-gcc` o indicado mediante `MINGW_CC`. Estas herramientas se usan en el equipo de compilación.

El directorio de insumos debe contener los archivos identificados en `dependencias.sha256` y los avisos `avisos/postgresql-REL_18_6-COPYRIGHT`, `avisos/main.cvd-COPYING` y `avisos/daily.cld-COPYING`. El compilador verifica las sumas y extrae los runtimes en un directorio temporal. La salida debe ser una carpeta nueva.

```sh
python3 infra/instalador/nativo/crear.py /ruta/a/insumos /ruta/a/entrega
```

El directorio de entrega contiene el EXE y un archivo `.exe.sha256`. En Windows se puede contrastar la suma con `Get-FileHash -Algorithm SHA256`.

## Instalación y mantenimiento

Elegí **Standard** para usar La Montaña en tu imprenta, incluso si vas a trabajar únicamente en la PC donde la instalás. Con la dirección predeterminada `127.0.0.1` podés dejar el dominio y el SMTP en blanco. Más adelante, desde **Configuración → Configuración del servidor**, el propietario puede conectar el correo y publicar la vidriera, confirmando el acceso en Windows. Standard también permite elegir un buzón local de pruebas.

La elección **Standard** registra el servicio `LaMontana-Standard`. **Desarrollo** registra `LaMontana-Desarrollo` y usa Mailpit; Standard también lo usa si elegís explícitamente el buzón de pruebas. Cada perfil conserva su identidad y sus puertos. Los procesos de PostgreSQL, antivirus y aplicación se ejecutan con la cuenta virtual del servicio. Elegí una IP de la imprenta si querés habilitar acceso por LAN y configurá las reglas de red del equipo para la dirección elegida. Una instalación con dominio requiere resolución DNS y acceso a los puertos 80 y 443. La prueba de correo confirma la recepción de un código.

### Primer ingreso del propietario

El dashboard muestra únicamente el paso pendiente actual. La flecha **Ver todos los pasos y el avance guardado** despliega el recorrido: 0 cuenta propietaria, 1 correo guardado, 2 sucursal con dirección y horarios, 3 papeles habilitados, 4 servicios activos, 5 tarifas publicadas, 6 modelo operativo, 7 pagos y condiciones, 8 impresoras y capacidades, 9 preparación y entrega, 10 revisión y activación efectiva. Una activación programada no habilita la imprenta antes de su fecha.

**Continuar instalación** vuelve a consultar los datos guardados y abre el primer requisito pendiente, incluyendo el apartado exacto de Catálogo o la fase de Configuración. Los pasos válidos conservan su marca aunque falte otro anterior. Empleados, página web y publicación HTTPS son opcionales para trabajar localmente.

### Configurar el correo en Windows

1. En la PC que hace de servidor, abrí La Montaña desde su dirección local, ingresá como propietario y elegí **Configuración → Configuración del servidor**.
2. En **Correo**, elegí **Correo real**, completá los datos del proveedor y guardá. Una contraseña vacía conserva la guardada si no cambiás el usuario. **Buzón local de pruebas** guarda los mensajes solo en esta PC, sin entregarlos a destinatarios reales; persisten al reiniciar y no se publican por LAN o HTTPS.
3. Pulsá **Guardar cambios**. Si el navegador pregunta, permití abrir la herramienta. Aceptá el permiso de Windows para aplicar los cambios o cancelá para seguir editando. Se reinician los servicios; no se permite aplicar mientras haya despachos pendientes. Ante un fallo, el asistente o el próximo arranque recupera la configuración anterior.
4. Esperá el aviso junto a **Guardar cambios** y pulsá **Continuar instalación** para abrir el próximo paso pendiente. Con Mailpit activo, **Abrir buzón local en esta PC** permite consultar los mensajes de la imprenta.
5. Desde **Red y publicación**, elegí acceso local, LAN o publicación HTTPS. Una prueba HTTPS desde esta PC no certifica acceso desde Internet. DNS y Funnel se configuran por separado.

**Impresoras → Agregar o preparar impresora en Windows** abre el asistente para consultar controladores, agregar una cola IPP o abrir la instalación de impresoras de Windows. Después actualizá la lista y continuá en **Impresoras y papel** para asociarla. No cambia la predeterminada ni imprime una prueba automáticamente.

Si la app no arranca, **Inicio → La Montaña → Mantenimiento** sigue ofreciendo recuperación, red/correo, respaldo y restauración. El lanzador muestra errores de apertura y escribe diagnósticos en `%LOCALAPPDATA%\LaMontana-mantenimiento.log`; los registros de servicios están en `datos\registros`. La política de ejecución se aplica solo al proceso, respetando las políticas de Windows.

Al actualizar una instalación preparada con el script manual de Mailpit, el asistente reconoce únicamente la tarea y los puertos del perfil, propone conservar sus mensajes y retira la tarea duplicada después de comprobar el reemplazo. Conserva una copia de los mensajes exportados y de la configuración anterior dentro de `datos\correo-anterior-*`. Una tarea o proceso diferente requiere revisión y no se reemplaza automáticamente.

El programa queda en una subcarpeta de `%ProgramFiles%\La Montana Comercial`. En `%ProgramData%\LaMontana-Comercial\<perfil>` se guardan los datos, los respaldos y las constancias del acuerdo. El botón **Sí, acepto** registra la aceptación expresa para esa instalación, la fecha con zona horaria, las versiones del acuerdo y del instalador y el SHA-256 del texto. Se conservan las constancias de versiones anteriores. Si los términos cambian, el asistente presenta el nuevo acuerdo antes de actualizar. Podés recuperar el acuerdo exacto en `licencias\<sha256>\acuerdo.txt`.

Cuando creás al propietario, **Abrir La Montaña** abre la vidriera y el archivo **Primer acceso.txt** en el Bloc de notas. La pantalla final indica la carpeta dentro de `%LOCALAPPDATA%\LaMontana\Primer acceso` del usuario que inició el asistente. El archivo contiene el correo exacto, la dirección de ingreso y la contraseña inicial. Guardalo en privado. Podés cambiar la clave en **Seguridad de la cuenta → Cambiar contraseña** y eliminar el archivo cuando quieras. Si la entrega quedó pendiente, abrí el instalador con el mismo usuario de Windows y elegí **Retomar, reparar o actualizar La Montaña**.

Si interrumpís el alta del propietario, volvé a abrir el EXE y seleccioná el mismo perfil. El asistente comprueba las cuentas existentes. Reparar o actualizar realiza una copia en frío si ya hay un clúster. El menú **Mantenimiento** permite crear una copia, verificarla y restaurarla en la instalación correspondiente. Los respaldos contienen credenciales, archivos y datos de negocio. Guardalos con el mismo control de acceso que el original. Los registros de servicio están en `datos\registros`.

Si un componente falla, consultá `datos\estado-runtime.properties`. El campo `detalle` indica qué revisar. El inicio del supervisor se registra en `datos\supervisor.log` y cada componente escribe en `datos\registros`. Después de corregir la causa, abrí **Servicios** de Windows e iniciá el servicio del perfil. Standard arranca al encender el equipo, incluso antes del ingreso al escritorio.

En Windows las dos desinstalaciones pueden reintentarse desde el instalador aunque falten accesos directos, el servicio o parte del programa. **Conservar los datos** retira solamente los archivos inventariados y mantiene la identidad, los datos y los archivos ajenos al inventario. **Borrar todos los datos** elimina las carpetas del perfil identificado. Antes de retirar archivos se detiene el servicio y el buzón heredado reconocido (si existe); solo se cierran procesos de las rutas de programa del perfil, sin forzar PostgreSQL. Si un archivo sigue bloqueado, cerrá la aplicación indicada y reintentá la misma operación. Una identificación ausente, rutas incompatibles o enlaces requieren revisión: no se borran otras ubicaciones por inferencia.

Para empezar nuevamente desde cero, elegí **Desinstalar el programa y borrar todos los datos** en el mantenimiento del perfil. El asistente muestra las carpetas registradas y pide escribir **BORRAR**. La eliminación incluye el programa, las cuentas, los clientes, los pedidos, los archivos, la configuración, los registros, los respaldos locales, las constancias y el comprobante original de primer acceso de esa instalación. Las copias exportadas a otras ubicaciones se administran desde esas ubicaciones. La opción también permite completar una limpieza interrumpida o borrar los datos conservados por una desinstalación anterior. Al terminar, podés instalar nuevamente ese perfil y crear al propietario.

## Ubuntu 26.04 x64

La entrega contiene el DEB, `instalar.sh`, las dependencias locales y `SHA256SUMS`. Conservá la carpeta completa. Desde el usuario del escritorio ejecutá `./instalar.sh`: verifica las sumas y pide administración local para instalar los paquetes sin descargar dependencias. Después abre **La Montaña — Instalación y mantenimiento**. También se puede abrir con `lamontana-instalar`. No ejecutes la interfaz gráfica como root.

El programa compartido queda en `/opt/lamontana`. Cada perfil usa `/var/lib/lamontana/<perfil>` y su cuenta de sistema sin inicio de sesión: `lamontana-standard` o `lamontana-desarrollo`. Sus unidades systemd arrancan antes del ingreso al escritorio. PostgreSQL tiene su propio clúster; no se usa el servidor PostgreSQL global. Standard usa la configuración de correo elegida; Desarrollo incluye un buzón local de prueba. La instalación no crea clientes, pedidos ni impresoras de ejemplo.

El asistente ofrece creación del propietario, apertura, configuración, comprobación de correo, respaldo/restauración, reparación y las dos desinstalaciones. El comprobante personal contiene correo y contraseña inicial en `~/.local/share/LaMontana/Primer acceso`, con permisos privados. Editarlo no modifica la cuenta. Las copias personales/exportadas y los comprobantes de altas que no llegaron a confirmarse deben administrarse desde su ubicación.

Una actualización del DEB respalda y detiene los perfiles existentes antes de sustituir los componentes compartidos. Al terminar, abrí el asistente y elegí **Instalar, retomar, reparar o actualizar** en cada perfil que uses. Reparar verifica la integridad del programa, conserva la identidad y los secretos y vuelve a preparar el servicio. Si la preparación se interrumpe, los datos y respaldos permanecen en la carpeta del perfil; no intentes iniciar procesos manuales contra el mismo clúster.

Los respaldos están en la carpeta privada `respaldos` del perfil y se verifican con SHA-256 antes de restaurar. La restauración conserva una copia previa y renueva la identidad de impresión. El borrado completo requiere escribir **BORRAR** y elimina los datos y respaldos del perfil seleccionado. Conserva el asistente compartido y los controladores/colas del sistema. Una instalación histórica registrada con Compose requiere revisar sus recursos por separado; el instalador nativo no retira Docker ni sus datos.

Los puertos predeterminados son 3000/18080/15432/13310 para web/control/base/antivirus Standard; Desarrollo utiliza esos valores más 100. El asistente permite cambiar el puerto web; la configuración del perfil valida que sus componentes no repitan puertos. Para un dominio, Caddy usa 80/443 y el servicio recibe únicamente la capacidad de abrir esos puertos. La impresión diaria no recibe administración de CUPS.

### Compilar la entrega Ubuntu

Prepará el mismo JAR/frontend de producción y un directorio de insumos con `componentes.json`: plataforma `ubuntu-26.04-x64`, `paquetesRequeridos` y cada archivo con `archivo`, `sha256`, `origen` y `licencia`. Debe contener `java`, `node`, `pg`, `clamav`, `correo`, `caddy`, `firmas`, `avisos`, `paquetes` y el ejecutable `impresion-local`, compilado desde `impresion/cups.c` contra libcups. `paquetes/grupos.json` separa base y familias opcionales, con sus dependencias resueltas. La compilación rechaza insumos faltantes, alterados o fuera del inventario.

```sh
python3 infra/instalador/nativo/ubuntu/crear.py /ruta/a/insumos /ruta/a/entrega-nueva
```

Usá JDK 17, Python 3.12 o posterior y `dpkg-deb`. Los insumos se obtienen de fuentes oficiales con sus avisos; no se reutilizan bases, pedidos, cuentas o configuraciones de una instalación de prueba. Conservá los manifiestos y el código fuente correspondiente a las dependencias redistribuidas antes de una publicación.
