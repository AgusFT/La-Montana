# Instalador comercial de Windows 11 x64

El EXE instala un servicio de Windows por perfil. El propietario se crea durante el asistente. La imprenta comienza con su vidriera genérica en la ruta `/`. Para configurar el acceso técnico se necesita la cuenta propietaria en **Asistencia de YG Soluciones**.

## Compilación

Prepará el JAR de producción en `backend/target/lamontana.jar` y compilá el frontend con `pnpm build`. Usá un JDK 17 en `JAVA_HOME`, Python 3.12 o posterior, NSIS Unicode y un compilador MinGW-w64 x64 disponible como `x86_64-w64-mingw32-gcc` o indicado mediante `MINGW_CC`. Estas herramientas se usan en el equipo de compilación.

El directorio de insumos debe contener los archivos identificados en `dependencias.sha256` y los avisos `avisos/postgresql-REL_18_6-COPYRIGHT`, `avisos/main.cvd-COPYING` y `avisos/daily.cld-COPYING`. El compilador verifica las sumas y extrae los runtimes en un directorio temporal. La salida debe ser una carpeta nueva.

```sh
python3 infra/instalador/nativo/crear.py /ruta/a/insumos /ruta/a/entrega
```

El directorio de entrega contiene el EXE y un archivo `.exe.sha256`. En Windows se puede contrastar la suma con `Get-FileHash -Algorithm SHA256`.

## Instalación y mantenimiento

Elegí **Standard** para usar La Montaña en tu imprenta, incluso si vas a trabajar únicamente en la PC donde la instalás. Con la dirección predeterminada `127.0.0.1` podés dejar el dominio y el SMTP en blanco. Más adelante, desde **Mantenimiento → Configurar la red y el correo**, podés conectar un remitente para enviar mensajes reales o publicar la vidriera.

La elección **Standard** registra el servicio `LaMontana-Standard`. **Desarrollo** registra `LaMontana-Desarrollo` y agrega Mailpit. Cada perfil conserva su identidad y sus puertos. Los procesos de PostgreSQL, antivirus y aplicación se ejecutan con la cuenta virtual del servicio. Elegí una IP de la imprenta si querés habilitar acceso por LAN y configurá las reglas de red del equipo para la dirección elegida. Una instalación con dominio requiere resolución DNS y acceso a los puertos 80 y 443. La prueba de correo confirma la recepción de un código.

El programa queda en una subcarpeta de `%ProgramFiles%\La Montana Comercial`. En `%ProgramData%\LaMontana-Comercial\<perfil>` se guardan los datos, los respaldos y las constancias del acuerdo. El botón **Sí, acepto** registra la aceptación expresa para esa instalación, la fecha con zona horaria, las versiones del acuerdo y del instalador y el SHA-256 del texto. Se conservan las constancias de versiones anteriores. Si los términos cambian, el asistente presenta el nuevo acuerdo antes de actualizar. Podés recuperar el acuerdo exacto en `licencias\<sha256>\acuerdo.txt`.

Cuando creás al propietario, **Abrir La Montaña** abre la vidriera y el archivo **Primer acceso.txt** en el Bloc de notas. La pantalla final indica la carpeta dentro de `%LOCALAPPDATA%\LaMontana\Primer acceso` del usuario que inició el asistente. El archivo contiene el correo exacto, la dirección de ingreso y la contraseña inicial. Guardalo en privado. Podés cambiar la clave en **Seguridad de la cuenta → Cambiar contraseña** y eliminar el archivo cuando quieras. Si la entrega quedó pendiente, abrí el instalador con el mismo usuario de Windows y elegí **Retomar, reparar o actualizar La Montaña**.

Si interrumpís el alta del propietario, volvé a abrir el EXE y seleccioná el mismo perfil. El asistente comprueba las cuentas existentes. Reparar o actualizar realiza una copia en frío si ya hay un clúster. El menú **Mantenimiento** permite crear una copia, verificarla y restaurarla en la instalación correspondiente. Los respaldos contienen credenciales, archivos y datos de negocio. Guardalos con el mismo control de acceso que el original. Los registros de servicio están en `datos\registros`.

Si un componente falla, consultá `datos\estado-runtime.properties`. El campo `detalle` indica qué revisar. El inicio del supervisor se registra en `datos\supervisor.log` y cada componente escribe en `datos\registros`. Después de corregir la causa, abrí **Servicios** de Windows e iniciá el servicio del perfil. Standard arranca al encender el equipo, incluso antes del ingreso al escritorio.

Para empezar nuevamente desde cero, elegí **Desinstalar el programa y borrar todos los datos** en el mantenimiento del perfil. El asistente muestra las carpetas registradas y pide escribir **BORRAR**. La eliminación incluye el programa, las cuentas, los clientes, los pedidos, los archivos, la configuración, los registros, los respaldos locales, las constancias y el comprobante original de primer acceso de esa instalación. Las copias exportadas a otras ubicaciones se administran desde esas ubicaciones. La opción también permite completar una limpieza interrumpida o borrar los datos conservados por una desinstalación anterior. Al terminar, podés instalar nuevamente ese perfil y crear al propietario.
