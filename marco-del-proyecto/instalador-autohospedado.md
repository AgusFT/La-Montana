# Instalador autohospedado de La Montaña

Estado: implementación local en curso; validación de Standard diferida expresamente por el usuario. Código en `desarrollo/infra/instalador/`. No se publicaron instaladores ni se realizó push.

## Propósito y límites

Un técnico de YG Soluciones trabaja presencialmente en la PC que alojará la app. El paquete nativo instala un asistente Java 17 con runtime privado. El asistente abre una interfaz en Firefox o Chrome, verifica dependencias, prepara la app y permite mantenimiento. El cliente no necesita instalar un JDK, Maven, Node ni compilar imágenes.

Plataformas objetivo: Ubuntu 26.04 x86-64 con sesión gráfica y Windows 11 x64. El `.deb` utiliza bibliotecas del escritorio de Ubuntu, declaradas como dependencias del paquete. Una instalación mínima sin escritorio no equivale al entorno gráfico validado. El `.exe` prepara WSL2, una Ubuntu propia y Docker Engine; no exige Docker Desktop. La compatibilidad se declara por la evidencia de pruebas, no solo por haber generado un archivo.

El instalador no ofrece acceso remoto al sistema operativo. SOPORTE opera únicamente dentro de la app, con autorización temporal del negocio. Trabajos sobre la PC requieren presencia física. El servicio de licencias, la recuperación de copias y el desarrollo de módulos comerciales todavía inexistentes quedan fuera de este alcance.

## Modos e identidad

| Decisión | Modo Desarrollo | Standard |
|---|---|---|
| Acceso | Solo esta PC por defecto; LAN explícita | Dominio público con HTTPS |
| Correo | Mailpit local | SMTP real con TLS y prueba de recepción |
| Datos nuevos | Pruebas | Base nueva, sin operaciones de Desarrollo |
| Integraciones externas | Simulación identificada donde exista un proveedor implementado | Canal real; una falla nunca simula aprobación |
| Sin Internet | Uso local de los flujos implementados | Preparación posible; publicación pendiente |

`desarrollo` es también el nombre de una rama Git. La rama no determina el modo de una instalación: ambos modos usan las imágenes de la versión contenida en el paquete. No se presupone una rama `releases`.

La instalación tiene UUID, proyecto Compose `lamontana-<12 caracteres>` y manifiesto local. La BD conserva identidad y modo mediante la migración V40; no admite convertir silenciosamente una BD Desarrollo en Standard. Una instalación Standard inicial exige un destino nuevo. Las actualizaciones Standard conservan sus propios datos.

Los flujos actuales de correo se completan con Mailpit en Desarrollo. No existe todavía una integración MercadoPago/MODO que se deba simular: no se agregaron módulos de pago externos. Cuando se implementen, su adaptador de Desarrollo deberá mostrar el aviso de simulación, identificar operaciones de prueba y conservar validaciones de negocio, permisos e idempotencia. Standard nunca seleccionará un simulador por falta de conexión.

## Instalación presencial

1. Abrir el paquete correspondiente al sistema. En Ubuntu instalar el `.deb` con APT: después de una instalación o actualización manual exitosa, el asistente se abre en la sesión gráfica local del usuario. Si la apertura no corresponde o falla, abrir **LaMontanaInstalador** desde el menú. En Windows ejecutar el `.exe` y abrir su acceso directo.
2. Se abre el navegador en `127.0.0.1` con un puerto disponible. Si no se encuentra Firefox/Chrome, se ofrece instalar el Firefox incluido, descargarlo del origen fijado o volver a comprobar una instalación manual.
3. Pulsar **Verificar el equipo**. Revisar sistema, arquitectura, Docker, Compose, recursos y paquete. Un Docker detenido o inaccesible no se interpreta como ausencia. No se reemplazan automáticamente otros entornos Docker.
4. Para cada dependencia, elegir copia incluida, descarga oficial o instalación manual y nueva verificación. Los recursos incluidos/descargados se comparan con sus SHA-256 antes de ejecutar. Un reinicio solicitado por Windows requiere volver a abrir el asistente desde el comienzo.
5. Elegir una carpeta exclusiva: se propone `LaMontana` dentro de la carpeta personal, editable o seleccionable con **Examinar…**. Pulsar **Comprobar carpeta** antes de continuar. En Desarrollo, conservar loopback o habilitar LAN indicando una IP local. Elegir un puerto libre. La interfaz del instalador permanece limitada a loopback en ambos casos.
6. Completar nombre, apellido, correo y contraseña del propietario. El paso 5 ofrece **Crear la cuenta de soporte ahora**, desmarcado por defecto: es opcional y sus datos solo se exigen al marcarlo. También puede crearse después desde la app. Revisar y confirmar la instalación para cargar imágenes, iniciar servicios y realizar el alta protegida; no hay credenciales universales.
7. Abrir la app cuando el asistente indique servicios saludables. Cerrar el asistente al terminar; sus procesos son independientes de los contenedores.

### Recorrido visual — instalador 0.2.7

La cabecera muestra el logo SVG original de YG-Soluciones, el título de instalación de la aplicación web La Montaña y las versiones del instalador y de la app por separado. El mapa horizontal se ubica arriba del contenido y centrado; indica pasos actuales, completados y pendientes; solo se muestra un panel a la vez. **Anterior**, **Siguiente** y el mapa permiten volver a pasos habilitados sin ejecutar acciones. Avanzar valida los campos y las comprobaciones requeridas; cambiar datos invalida las verificaciones que dependen de ellos.

El recorrido nuevo separa equipo, destino, modo/acceso, propietario, SOPORTE opcional, revisión/ejecución y resultado. Una instalación existente utiliza el recorrido de mantenimiento, con versiones compatibles y respaldo obligatorio; una instalación incompleta conserva su diagnóstico. Instalar o mantener requiere una acción expresa, que bloquea duplicados y navegación incompatible hasta terminar. El resumen no muestra contraseñas; estas se eliminan tras enviarlas o abandonar el recorrido y no se guardan en almacenamiento del navegador.

La autorización de la interfaz permanece en memoria y su fragmento se retira de la URL. Recargar el navegador descarta esa autorización: se debe volver a abrir desde el acceso local para iniciar una detección nueva. No se recuperan formularios, contraseñas ni operaciones automáticamente. La prueba automatizada de reapertura usa esa entrada autenticada; no acredita continuidad de autorización al pulsar F5.

Los iconos de información explican los conceptos mediante una ayuda ampliada disponible con puntero, foco de teclado y clic/toque; Escape permite cerrarla. La disposición se adapta a ventanas estrechas. Las pantallas Standard conservan su flujo, pero inspeccionarlas con respuestas simuladas no acredita su aceptación real.

Cuando la verificación confirma todas las dependencias necesarias, **Necesito resolver una dependencia** se colorea de verde y muestra el aviso de que no hace falta resolver ninguna. Los controles permanecen disponibles por decisión del usuario. Una nueva verificación fallida o incompleta retira ese aviso.

### Carpeta y búsqueda de instalaciones

La ruta propuesta es `user.home/LaMontana`, calculada para el usuario actual; abrir el asistente no crea esa carpeta. **Examinar…** abre el selector del sistema, acepta rutas con espacios y acentos y conserva la ruta anterior al cancelar. Se utiliza el selector existente de Ubuntu o Windows, con alternativa Java incluida cuando corresponde. Si no hay entorno gráfico, se informa el problema y sigue disponible escribir la ruta completa. Elegir o escribir una ruta exige después **Comprobar carpeta** e invalida la comprobación anterior.

**Buscar instalaciones presentes en el sistema** consulta referencias de Docker y revisa ubicaciones habituales. **Buscar en otra carpeta o disco…** permite elegir una raíz adicional. La búsqueda solo lee metadatos acotados: no crea bloqueos, ejecuta Compose ni recupera pruebas públicas interrumpidas. En Windows no inicia una distribución WSL detenida para buscar; una referencia de Docker sin correspondencia local confirmada es informativa.

Los resultados distinguen instalaciones identificadas, incompletas, metadatos inconsistentes y carpetas del script anterior. Las copias con la misma identidad se conservan como resultados separados y se advierten. **Usar esta carpeta** copia la ruta, sin instalar ni adoptar automáticamente. Las carpetas antiguas o inconsistentes requieren revisión y no se ofrecen como adopción automática.

La búsqueda rápida tiene límites de profundidad 6, 20.000 entradas, 15 segundos y 100 resultados; la ampliada, 100.000 entradas, 60 segundos y 100 resultados. No sigue enlaces, uniones de Windows ni montajes internos, y omite cachés, repositorios Git internos, `node_modules`, sistemas virtuales y almacenes Docker. Las ubicaciones sin acceso y los límites se muestran en el alcance del resultado; no se afirma haber recorrido todo el sistema. **Cancelar** conserva los resultados ya encontrados. No se puede cambiar la instalación ni iniciar mantenimiento mientras trabaja el selector o la búsqueda.

La app requiere memoria adicional a la del sistema. ClamAV es el componente más exigente; el límite de su contenedor es 4 GiB, no una reserva exclusiva ni una medición del consumo habitual. En Windows también hay que considerar la memoria disponible dentro de WSL, además de la de Windows.

### Windows

Se utiliza exclusivamente la distribución `LaMontana-Ubuntu`, importada desde el recurso oficial incluido. La detección informa otras instalaciones Docker, pero las conserva. La distro pertenece a la cuenta Windows del técnico; importarla desde otra identidad administrativa crearía un entorno diferente. Las operaciones internas de Docker utilizan `wsl.exe` con el usuario root de esa distribución, sin exigir una terminal Bash al técnico.

El asistente mantiene un único proceso de sesión dentro de esa distribución, protegido con `flock`. Es necesario porque los servicios systemd no evitan por sí solos que WSL se apague. Esa sesión permite conservar Desarrollo al cerrar el asistente; termina al cerrar la sesión Windows, apagar el equipo o terminar explícitamente la distribución. No cambia `.wslconfig` ni inicia sesión automáticamente. Standard utiliza además su tarea de arranque, cuya aceptación continúa pendiente.

La instalación de WSL y las funciones de virtualización puede solicitar elevación y reinicio. El asistente vuelve a detectar el estado después del reinicio. No modifica automáticamente la configuración global de red/memoria de otras distribuciones. LAN y el servicio Standard usan la ruta NAT/virtioproxy comprobada por los auxiliares; una configuración incompatible requiere diagnóstico presencial.

### Ubuntu

Los auxiliares elevan únicamente las operaciones necesarias mediante el mecanismo nativo de permisos. El servidor HTTP del asistente conserva los permisos del usuario. La instalación incluida de Docker utiliza paquetes `.deb` con sus dependencias transitivas, sin descargas implícitas; puede requerir una nueva sesión para reconocer pertenencia al grupo Docker.

Desde 0.2.3, el `postinst` programa una tarea transitoria y acotada. La tarea espera a que termine APT y se liberen sus bloqueos, comprueba la transacción exitosa y vuelve a comprobar la misma sesión gráfica local. Inicia el lanzador como ese usuario, nunca como root. Solo se aplica a ejecuciones manuales mediante APT iniciadas con sudo en una terminal local identificable. Se omite sin escritorio, por SSH, en ejecución desatendida o ante una identidad/sesión ambigua. No añade un servicio permanente ni apertura en futuros arranques; un fallo auxiliar conserva el paquete instalado y el acceso del menú.

La preferencia de un desarrollador de iniciar Docker manualmente es personal. No cambia el comportamiento esperado del instalador ni el servicio de los clientes.

## Standard: implementación y aceptación pendiente

Por decisión del usuario del 2026-10-12 no se ejecutan todavía las pruebas de publicación, SMTP real ni disponibilidad Standard. Lo siguiente describe el flujo implementado y su validación pendiente; no acredita un despliegue de producción comprobado.

El asistente permite configurar dominio y SMTP real, detener el proxy mientras se cambia configuración y preparar Caddy con almacenamiento persistente para certificados. El técnico ajusta DNS y router siguiendo el diagnóstico. La app no automatiza esos equipos externos.

La comprobación pública genera una dirección aleatoria y un código temporal de diez minutos. El técnico abre esa dirección en un celular con Wi-Fi apagado, utilizando datos móviles, e ingresa el código. La PC también verifica HTTPS y la respuesta del dominio. La dirección temporal se retira al confirmar, vencer o cerrar; una interrupción se detecta al reabrir. Los endpoints de instalación/alta se excluyen del proxy público.

El SMTP se verifica mediante un mensaje real y su código de recepción. La publicación permanece pendiente si falta dominio, HTTPS, prueba externa, correo, cuentas, salud o comprobación de arranque.

En Ubuntu, el arranque Standard utiliza systemd y Docker Engine del sistema. Un contexto Docker ligado a una sesión gráfica no acredita arranque sin iniciar sesión. En Windows, una tarea programada conserva mediante Windows las credenciales de la misma cuenta que posee la distribución y arranca antes del inicio de sesión. Un cambio de contraseña de esa cuenta obliga a revisar su registro. No se configura inicio de sesión automático.

El auxiliar Windows mantiene WSL activo y actualiza el reenvío cuando cambia su IP NAT. Conserva la propiedad de las reglas y rechaza apropiarse de reenvíos ajenos. Los permisos LAN se limitan a la subred y perfiles correspondientes. No se desactiva el firewall.

La configuración de arranque no equivale a comprobarlo: el asistente exige observar un reinicio posterior, una marca del servicio y contenedores saludables. Se usan políticas Docker `unless-stopped`, comprobaciones de salud y rotación de logs de 10 MiB × 3. La renovación real de certificados y la disponibilidad después de fallas siguen pendientes de aceptación Standard.

## Actualizar, reparar y respaldar

- **Actualizar** instala exactamente la versión de app del paquete abierto. No consulta una versión nueva automáticamente.
- **Reparar** exige un paquete de la misma versión. Conserva modo, datos y configuración.
- Una versión antigua rechaza el descenso automático. Se comparan componentes numéricos de versión.
- El paquete nativo instala solo el asistente y sus recursos. No actualiza datos de la app al instalarse: esa operación se realiza posteriormente desde el flujo de mantenimiento.

Antes del mantenimiento se inventarían imágenes, volúmenes y archivos propios. Se verifica que el destino de respaldo sea local, esté fuera de la instalación, tenga espacio y no sea una unidad de red. Se comprueban etiquetas de propiedad de los volúmenes; no se copia el almacén global de Docker ni recursos de otras aplicaciones.

Se registra el estado de respaldo, se detienen los servicios de La Montaña y se comprueba que no continúen ejecutándose. Se copian datos, archivos, configuración e imágenes; se genera un ZIP con inventario y SHA-256. Antes de declararlo completo se vuelve a leer y verificar cada entrada. La copia puede contener credenciales y datos del negocio: su directorio y archivo tienen permisos restringidos.

Un fallo de copia impide continuar. Si la app ya se detuvo, puede quedar detenida: se informa la causa y no se finge una recuperación. Si falla después de comenzar el mantenimiento, se conserva respaldo y estado parcial. La publicación de una app parcial no se habilita automáticamente.

**Esta copia bruta no cuenta con restauración implementada ni verificada.** No hay rollback automático. Tampoco protege contra la pérdida física del disco donde se guarda. El futuro sistema de recuperación y los respaldos periódicos pertenecen a la app y requerirán revisar esta integración.

### Instalaciones anteriores e interrupciones

El manifiesto permite reconocer versiones creadas por el asistente. Los contenedores del script histórico, con proyecto `lamontana`, se muestran como instalación anterior que requiere identificación. No se deduce una versión a partir de etiquetas mutables ni se adopta una BD sin manifiesto. Se conservan intactos y requieren revisión presencial; una nueva instalación debe usar otra carpeta y puertos libres.

Después de un corte se vuelve a recorrer el asistente. Las dependencias ya instaladas se detectan; no se borran datos para empezar de nuevo. Las altas consultan el estado real y no recrean cuentas ni cambian contraseñas existentes. Estados de respaldo/mantenimiento incompletos se conservan y se diagnostican. Una migración interrumpida no se declara resuelta solo por reabrir el instalador.

Si el corte ocurre antes de completar el alta obligatoria del propietario, debe retomarse el alta. Reparar o Actualizar no pueden omitir ese paso. Desde app 0.2.2, la ausencia de SOPORTE por elección del usuario no representa un alta incompleta y no bloquea mantenimiento. El alta local consulta el estado real antes de reintentar; una cuenta omitida se crea posteriormente desde la app con autorización del administrador, sin reutilizar el token local de instalación.

## SOPORTE conforme al DER

La migración V41 agrega la cuenta única `usuario.es_soporte`, las autorizaciones temporales y la auditoría. Desde el instalador 0.2.7 con app 0.2.2, el propietario sigue siendo obligatorio y SOPORTE es opcional. La opción del paso 5 está desmarcada por defecto. Al activarla se validan los datos; al desactivarla se limpian y no se envían. El resumen indica la elección sin mostrar contraseñas. Crear una cuenta nunca autoriza su acceso.

Si se omitió, cualquier administrador activo del negocio puede ingresar a **Administración → Asistencia de YG Soluciones** y crearla, indicando sus datos y confirmando su propia contraseña actual. La cuenta se crea bloqueada; después se puede autorizar por separado. El panel distingue «Sin cuenta de soporte» de «Soporte bloqueado». Si ya existe, muestra sus controles y no permite reemplazarla ni crear otra.

El servidor comprueba rol, identidad, contraseña actual, sesión y CSRF antes del alta posterior. Conserva la unicidad de cuenta y correo ante solicitudes simultáneas y registra el administrador creador en auditoría. La creación local inicial de propietario y soporte elegido es transaccional; si falla una cuenta solicitada, no se convierte silenciosamente en una instalación sin soporte. Tras completar el propietario, el token de instalación no permite una creación posterior de SOPORTE. No se cambió la migración V41 ni se añadieron dependencias.

Un administrador del negocio autoriza indicando motivo y vencimiento, con máximo de 24 horas, o revoca desde el panel de soporte. Se registran autorizante, período y revocación. El servidor valida vigencia en login y en cada petición; las acciones programadas vuelven a verificar al ejecutarse. Revocar o vencer impide continuar mediante sesiones previamente abiertas.

SOPORTE autorizado obtiene las facultades administrativas del DER. No se amplían por ello las operaciones reservadas al propietario para otros administradores: cinco guardas de configuración distinguen expresamente propietario de soporte autorizado. El instalador no incorpora acceso a terminal, archivos arbitrarios ni control remoto de la PC del cliente.

## Archivos y componentes

```text
infra/instalador/
  src/main/java/           servidor local, plataforma, despliegue y respaldo
  src/main/resources/web/ interfaz HTML/CSS/JavaScript
  src/main/resources/sistema/  auxiliares acotados de Ubuntu y Windows
  src/main/resources/despliegue/compose.yaml
  dependencias/           versiones, URLs y hashes; constructor de paquetes Docker
  antivirus/              imagen con firmas iniciales para trabajar offline
  build.sh                compilación y pruebas del asistente
  crear-paquete.sh         imágenes e inventario de una versión de app
  preparar-paquete.py      recursos completos para cada plataforma
  empaquetar-ubuntu.sh     .deb con runtime privado
  empaquetar-windows.ps1   .exe mediante JDK 17 y WiX 3.14
```

El directorio elegido para la app contiene `instalacion.properties`, `version.properties`, `secretos.properties`, `.env`, `compose.yaml`, `entrada/` y `proxy/`. Los volúmenes Docker contienen la BD y los datos persistentes. El respaldo se elige en otro directorio. Un bloqueo de archivo evita escrituras concurrentes de asistentes distintos.

El HTTP del asistente usa token aleatorio en el fragmento de la URL, eliminado por la interfaz del historial visible. Valida Host, Origin, autorización, tamaño y formato de formularios; sirve una lista cerrada de recursos y aplica CSP. Las operaciones disponibles son acotadas: no existe un endpoint para ejecutar comandos proporcionados por el navegador. Los secretos se guardan con permisos restrictivos y se evitan en argumentos visibles o logs.

## Construcción para desarrollo y entregas

Estas herramientas las utiliza YG Soluciones al construir una versión; no son requisitos del cliente. Las salidas grandes y los secretos se guardan fuera del checkout y no se agregan a Git.

Desde la raíz de la rama `desarrollo`, con JDK 17 en `JAVA_HOME`:

```bash
./infra/instalador/build.sh test
./infra/instalador/build.sh test-docker
./infra/instalador/crear-paquete.sh 0.2.1 /ruta/firmas-oficiales /ruta/app-0.2.1
python3 infra/instalador/preparar-paquete.py ubuntu /ruta/app-0.2.1 /ruta/dependencias /ruta/paquete-ubuntu
python3 infra/instalador/preparar-paquete.py windows /ruta/app-0.2.1 /ruta/dependencias /ruta/paquete-windows
./infra/instalador/empaquetar-ubuntu.sh /ruta/paquete-ubuntu /ruta/salida-ubuntu
```

`crear-paquete.sh` construye backend, frontend y ClamAV con firmas oficiales; incorpora PostgreSQL, Mailpit y Caddy. El destino debe ser nuevo. Ambas plataformas parten del mismo paquete de imágenes, con los mismos digests. El Compose instalado utiliza los identificadores de contenido, no etiquetas mutables.

`preparar-paquete.py --version-instalador 0.2.2` permite actualizar el asistente conservando la app 0.2.1 y sus imágenes. Sin esa opción ambas versiones coinciden. La versión nativa (`installer.version`) identifica el `.deb`/`.exe`; `app.version` gobierna Actualizar/Reparar.

`preparar-paquete.py` exige los nombres y hashes de `dependencias/versiones.properties`. No convierte un paquete parcial en completo cuando falta un recurso. Python es una herramienta de construcción; el runtime instalado es Java.

Para Windows, ejecutar en Windows con JDK 17 y WiX 3.14 en PATH:

```powershell
.\infra\instalador\empaquetar-windows.ps1 -Paquete C:\Paquetes\windows -Salida C:\Salidas\version
```

No se construye el `.exe` de Windows con `jpackage` de Linux. El script agrega accesos directos y usa una identidad estable de actualización del asistente. La app y sus datos se mantienen en su carpeta separada.

Los scripts limitan el heap de `javac` a 256 MiB, `jar` a 128 MiB y `jpackage` a 512 MiB; Ubuntu comprime el `.deb` con un solo hilo y ubica tanto la entrada de `jpackage` como los temporales de `dpkg` dentro del directorio de salida. Elegir una salida en disco: `/tmp` puede ser `tmpfs` y copiar allí todo el paquete consumiría RAM. Estos límites no incluyen todos los procesos hijos ni el sistema. En el laboratorio se ejecuta una sola carga pesada por vez y la VM tiene un límite adicional de memoria mediante el supervisor del host. No superponer VM, empaquetados y suites completas.

### Actualización de dependencias incluidas

1. Elegir versiones oficiales y revisar notas de compatibilidad, licencias y requisitos de redistribución.
2. Descargar Firefox, WSL y Ubuntu desde los orígenes oficiales indicados por el lock; verificar los hashes publicados por el proveedor cuando existan.
3. Usar `dependencias/Dockerfile` para resolver Docker, Compose y dependencias transitivas de Ubuntu 26.04. Incluir paquetes presentes en la imagen constructora: un destino limpio podría no tenerlos.
4. Inventariar cada `.deb` con URL oficial y SHA-256 en `docker-descargas.properties`. El archivo comprimido y su hash deben corresponder a ese conjunto; un tar reconstruido puede tener otro hash por sus metadatos.
5. Actualizar los locks deliberadamente, reconstruir ambos paquetes y repetir una instalación sin red. La ruta de descarga de Docker usa ese mismo inventario fijado.
6. Medir los instaladores completos, incluido runtime. Los scripts rechazan archivos de 2 GiB o más. No reducir el alcance offline sin revisar la decisión de distribución.

Los avisos incluidos identifican componentes y fuentes oficiales. Antes de una publicación pública se debe cerrar la revisión de textos de licencia y obligaciones de redistribución/fuentes. Los SHA-256 acreditan integridad respecto del inventario; no equivalen a una firma del editor. Los binarios de prueba locales no se presentan como firmados.

GitHub Releases público será el origen de distribución cuando el usuario autorice publicar. La futura web de YG Soluciones podrá enlazarlo. En esta entrega no se crean Releases, no se suben binarios y no se hace push.

## Evidencia y pendientes

La evidencia detallada local se conserva en el área auxiliar de coordinación; contiene datos de laboratorio que no se distribuyen. Standard queda expresamente pendiente por indicación del usuario. Las pruebas en VM acreditan el entorno observado, no una certificación para cualquier hardware de cliente.

Resultados ya comprobados:

- Instalación Desarrollo aislada en Ubuntu, cinco servicios saludables y creación de cuentas.
- Reparación de la misma versión con copia bruta obligatoria e inventario verificado.
- Actualización 0.2.0 → 0.2.1 con copia previa, salud final, credenciales del propietario conservadas y SOPORTE bloqueado sin autorización.
- Regresión real de Compose para contraseñas con barras, comillas, dólar, espacios y Unicode.
- Autorización HTTP del asistente, rechazo de origen ajeno y bloqueo entre dos asistentes sobre una misma instalación.
- Paquete `.deb` completo de aproximadamente 770 MiB, por debajo de 2 GiB.
- Windows 11: WSL2, Ubuntu 26.04, Docker Engine y Compose preparados desde recursos incluidos, incluidos reinicio y rutas con espacios. Instalación Desarrollo finalizada con cinco servicios saludables; propietario operativo y SOPORTE bloqueado.
- Windows: reparación de la app 0.2.1 con respaldo bruto de 649.982.576 bytes, integridad verificada, salud final y credenciales conservadas.
- Windows: actualización real 0.2.0 → 0.2.1 en una segunda carpeta aislada, respaldo previo de 649.897.288 bytes, cinco servicios saludables, credenciales conservadas y SOPORTE bloqueado sin permiso.
- Windows: la app respondió después de cerrar el asistente durante 75 segundos y WSL conservó el mismo arranque. Las plantillas de etiquetas Docker usan literales compatibles con el paso de argumentos de `wsl.exe`.
- Pruebas Java en Windows: permisos NTFS del usuario ejecutor, manifiestos de solo lectura, bloqueo concurrente, alta incompleta y rechazo de respaldos alterados/incompletos o dentro de la carpeta de la app.
- El `.exe` final 0.2.2 actualizó el asistente 0.2.1 con código de salida 0. Se verificaron manifiesto, igualdad SHA-256 del JAR instalado y arranque con runtime privado; la app incluida conserva versión 0.2.1.
- El `.deb` 0.2.1-1 fue instalado mediante APT por el usuario; se abrió su runtime privado y se verificaron dependencias y detección de la instalación existente.
- Windows: el `.exe` instaló el asistente con runtime privado y acceso directo; desde ese acceso se instaló Firefox incluido y se abrió la interfaz. El recorrido dentro de Firefox queda pendiente de que el usuario acepte sus términos de primera ejecución; no se aceptaron automáticamente.

En la VM, una interrupción previa dejó dañada una capa descomprimida del almacén Docker. Se conservaron los almacenes afectados aparte y se volvió a importar el paquete para continuar el laboratorio. `Reparar` no promete recuperar un sistema de archivos o almacén interno Docker/WSL dañado; si no puede inventariar, respaldar o comprobar salud, deja el mantenimiento pendiente con diagnóstico.

La ejecución completa del backend detectó regresiones de permisos que se corrigieron y verificaron mediante las clases y casos afectados. Dos fallos funcionales también se reprodujeron sobre el commit inicial `d291bbef`: `ActivacionConfiguracionIntegrationTest#retiroVacioLimitesHorarioPermisosYActivacionNoInventanCupos` y `RevisionConfiguracionIntegrationTest#bloqueosVinculadosPreciosCapacidadesSucursalYAdvertencias`. Son anteriores al instalador; no se presenta la suite completa como verde.

## Entrega local verificada — 2026-10-13

Instalador **0.2.2**, aplicación **0.2.1**, x86-64. Los dos paquetes comparten imágenes y digests; contienen runtime Java privado y dependencias offline.

| Plataforma | Archivo | Tamaño exacto | Verificación |
|---|---|---:|---|
| Ubuntu | `lamontana-instalador_0.2.2-1_amd64.deb` | 806.973.048 bytes | SHA-256, metadatos, JAR extraído y arranque del runtime privado |
| Windows | `LaMontanaInstalador-0.2.2.exe` | 1.592.705.536 bytes | SHA-256 después de transferir, actualización nativa 0.2.1 → 0.2.2, JAR instalado y arranque |

SHA-256 Ubuntu: `85f332aac099a2ac62316d849732a2713399110cf3569e2cfb52ff7f1b31c3d8`.

SHA-256 Windows: `95ad6e3d89077fe41a9b0899509b20bae5f01becd63a47304bd1375cf67d8424`.

La entrega queda fuera de Git, en `.local-tools/entrega-instalador-final/` del espacio de coordinación, con guía, inventario e índice de commits. Fuente Windows: `7c203a83`. Fuente Ubuntu: `63bd5d88`; el cambio posterior afecta únicamente los temporales del constructor Ubuntu. Se verificó `build.sh test-docker` sobre el código final en Ubuntu, además de las pruebas Java y Docker ejecutadas en Windows.

El primer intento acotado de construir Ubuntu fue detenido por su límite de memoria porque `/tmp` era tmpfs. Se corrigió el constructor para usar el disco, incluidos los temporales de `dpkg`, y la construcción final terminó con límite de 1,5 GiB. No se superpusieron la VM y el empaquetado Ubuntu. Al cerrar, la VM quedó apagada y Docker Desktop y los cinco contenedores originales del host fueron restaurados y comprobados saludables.

### Validación pendiente del usuario

- La actualización global Ubuntu a 0.2.2-1 y su apertura desde el menú fueron confirmadas por el usuario el 2026-10-14. También confirmó la actualización 0.2.2-1 → 0.2.3-1 y la apertura automática real al finalizar APT. La siguiente entrega 0.2.4 incorpora su ajuste de mapa horizontal; el usuario aprobó la disposición horizontal. Detectó falta de apertura automática porque seguía activa la instancia anterior; se corrigió para deduplicar por transacción. El usuario confirmó después la actualización 0.2.4-1 → 0.2.5-1 y su apertura automática; el PDF de la primera pantalla muestra Instalador 0.2.5 y app incluida 0.2.1. Continúa pendiente completar el recorrido manual.
- Completar su recorrido manual del asistente. Firefox de la VM exige aceptar los términos de primera ejecución; esa aceptación quedó pendiente.
- Validar Standard, HTTPS/dominio/SMTP, confirmación desde datos móviles y disponibilidad tras reinicio sin sesión. Esta etapa está expresamente diferida; no se declara puesta en producción aprobada.
- Antes de distribuir públicamente: cerrar la revisión de licencias y obligaciones de redistribución, y autorizar push/publicación. La entrega sigue siendo local y sin firma de editor.

La implementación no agrega restauración de respaldos ni integra proveedores de negocio todavía inexistentes. Esos límites pertenecen al alcance aprobado. La validación aquí registrada no equivale a certificar todos los equipos cliente ni toda la matriz de fallas posibles.

## Validación de v3 — 2026-10-14

- Código: interfaz por pasos y versiones explícitas en `bf7e83e1`, apertura Ubuntu en `dae2b2ba`, mapa horizontal superior centrado solicitado por el usuario en `5fa2296a`. La revisión visual corresponde al instalador 0.2.4; la app sigue siendo 0.2.1.
- Navegación automatizada en Chrome real: dependencia bloqueante, validaciones de campos, Anterior/Siguiente/mapa, invalidación al modificar datos, mantenimiento, errores y reintento, bloqueo de envíos duplicados, borrado de contraseñas y ausencia de almacenamiento persistente. Se inspeccionaron escritorio, ventana de 683 × 500 píxeles CSS y móvil de 390 píxeles; la ventana reducida no acredita por sí sola zoom real del navegador. Standard solo usó respuestas simuladas.
- Firefox real con servidor Java: versiones, mapa horizontal por encima del contenido, paso único, ayuda con foco, Escape y bloqueo de avance sin verificar el equipo. En ventanas angostas el mapa mantiene la fila y permite desplazamiento horizontal; la ayuda se reposiciona al desplazarse la pantalla.
- Pruebas Java y auxiliares de apertura: acceso HTTP, versiones, recurso SVG permitido, rechazo de recursos ajenos, historial APT fallido/incompleto/antiguo/de otro usuario, transacción fallida posterior a una exitosa y sesiones ambiguas/remotas/desatendidas.
- El usuario ejecutó el ensayo aislado con paquetes pequeños 1.0 y 1.1. Ambas aperturas registraron `uid=1000`, incluida la actualización. El ensayo no abrió navegador ni modificó la app; dejó instalado el auxiliar `lamontana-apertura-prueba` 1.1, que puede retirarse con APT.
- El usuario actualizó luego el paquete real 0.2.2-1 → 0.2.3-1 y confirmó que el navegador abrió el asistente al finalizar APT. El PDF aportado muestra la interfaz, el logo y ambas versiones. Después solicitó el mapa horizontal incorporado en 0.2.4. Esta evidencia no acredita aún su recorrido manual completo.

La validación manual de 0.2.4 confirmó el mapa horizontal, pero descubrió que una instancia previa activa impedía toda apertura automática posterior. La corrección para Ubuntu usa una unidad transitoria por evento APT: no detiene asistentes anteriores y no duplica un mismo evento. Pasó pruebas simuladas y una prueba real de servicios bajo UID 1000 con la instancia anterior activa. Se distribuye como 0.2.5-1 en Ubuntu; Windows conserva 0.2.4, pues comparte la interfaz y no utiliza el auxiliar APT. El usuario confirmó la actualización real del `.deb` corregido y la apertura automática el 2026-10-14. No especificó si mantuvo abierta la instancia anterior durante ese ensayo.

### Paquetes de la entrega v3

La entrega se conserva en `.local-tools/entrega-instalador-v3/`, fuera de Git. Ubuntu 0.2.5 incorpora la corrección de apertura por evento APT; Windows 0.2.4 contiene la misma interfaz horizontal y no utiliza el auxiliar Ubuntu. Ambas plataformas conservan la aplicación 0.2.1 y sus mismos digests de imágenes.

El empaquetado y la VM se ejecutan por separado, bajo límites de memoria. Windows demoró por actualizaciones del sistema en segundo plano; se cerró únicamente el Firefox del laboratorio y se elevó temporalmente la prioridad de los procesos del constructor. No se aceptaron sus términos iniciales ni se interrumpieron las actualizaciones de Windows. Para Ubuntu 0.2.5 se conserva el formato zstd del `.deb` y se usa nivel de compresión 3, sin cambiar los archivos instalados.

Windows: `LaMontanaInstalador-0.2.4.exe`, 1.592.717.824 bytes, SHA-256 `90b4932bfd91d33c39de0d9814d3bcb1153b25303d4099747fff69aec7bcaf5c`. Fuente de producto `5fa2296a`. Pasaron las pruebas Java con aserciones habilitadas y la actualización nativa 0.2.2 → 0.2.4, con salida 0. Se comprobó la igualdad del JAR instalado con el construido, las versiones 0.2.4/0.2.1, el arranque del runtime privado y la entrega del HTML, CSS y SVG final. No se ejecutaron operaciones de la aplicación.

El ejecutable Windows fue transferido a la entrega local y su SHA-256 se verificó también en Ubuntu. La VM terminó su apagado normal antes de iniciar el empaquetado Ubuntu; no se superpusieron ambas cargas. Docker Desktop del anfitrión permaneció inactivo.

Ubuntu: `lamontana-instalador_0.2.5-1_amd64.deb`, 812.962.108 bytes, SHA-256 `fb0c76c8465ee4da965fc84fa5e5d3edd67b64616f45b5830f99fa04cb87f02d`. Fuente de producto `4c44e799`, que incluye la corrección `8a53e0fe`. Se verificaron metadatos amd64/0.2.5-1, checksum, `postinst`, igualdad del JAR y auxiliar con el código final, y runtime privado con versiones 0.2.5/0.2.1, logo y mapa horizontal. La comprobación cerró su propio servidor. El usuario completó la actualización real mediante APT desde 0.2.4-1 y confirmó la apertura automática. Su PDF muestra el primer paso, Instalador 0.2.5 y aplicación incluida 0.2.1. La verificación del equipo y el recorrido manual completo siguen pendientes; Standard permanece diferido.


## Validación de v4 — 2026-10-14

El usuario confirmó que, al iniciar Docker Desktop, la verificación de dependencias de Ubuntu 0.2.5 fue correcta. Solicitó el estado verde manteniendo los controles, la ruta recomendada dentro de la carpeta personal, un selector gráfico y búsqueda rápida ampliable. Esas decisiones se implementaron en `3b9a892b`; `ef1fedcd` corrige rutas abreviadas de Windows, resultados repetidos ante metadatos ilegibles y la exclusión de montajes en el límite de profundidad.

- Java y HTTP: clasificación de instalaciones/copias/incompletas/antiguas, manifiestos inválidos o excesivos, límites, cancelación, cierre, rechazo concurrente y autorización/origen. El inventario de los candidatos permanece intacto, incluida una marca de prueba pública interrumpida; no se leen secretos ni se crean bloqueos. Windows pasa además con rutas temporales abreviadas y una unión NTFS real excluida.
- Interfaz: recorrido automatizado Chrome con datos simulados, aviso verde con controles, retirada del éxito ante fallo, ruta propuesta, selector/cancelación, ampliación, selección explícita e invalidación de la comprobación previa. La navegación Standard se limita a respuestas simuladas y no cuenta como aceptación real.
- Ubuntu: Firefox real contra el runtime privado del candidato 0.2.6 verificó dependencias, búsqueda de lectura, clasificación del script anterior y diseño de ventana estrecha. Selector GTK real con ruta de espacios/acentos, cancelar desde el diálogo y desde la API, y rechazo de una búsqueda concurrente. Sin escritorio se informa el error y se libera la tarea. Las pruebas existentes de apertura por evento APT siguen pasando.
- Windows: pruebas Java con aserciones y selector `FolderBrowserDialog` real, aceptación y cancelación con ruta de espacios/acentos. La prueba de nombres cortos encontró un falso positivo entre alias 8.3 y enlaces; se corrigió comparando las rutas reales con y sin seguimiento de enlaces. La unión NTFS sigue excluida. UI Automation expuso los botones como paneles, por lo que el ensayo activó los controles Win32 reales mediante `BM_CLICK`.

La actualización pendiente de Windows demoró el arranque del laboratorio; se dejó completar y se recuperó su tarea local de comunicación. No se aceptaron los términos iniciales de Firefox de la VM. La aceptación manual del usuario y Standard siguen pendientes; no hay push ni publicación.


### Paquete Windows 0.2.6

El ejecutable final se construyó con fuente `ef1fedcd`, app 0.2.1 y todos los recursos comparados con sus SHA-256. La actualización nativa 0.2.4 → 0.2.6 terminó con salida 0. Se verificaron el JAR instalado, las versiones de asistente/app, la ruta recomendada y el selector nativo real desde el runtime privado. No se ejecutaron operaciones de la aplicación ni pruebas Standard. Tamaño: 1.592.738.304 bytes; SHA-256 `12d4dcdb4e1569aab676f808f58cc991626e00f454e0787e0fd9c920aeb814c5`.


### Paquete Ubuntu 0.2.6 y entrega local

El `.deb` final, reconstruido después de las correcciones Windows, usa la misma fuente `ef1fedcd` y conserva app 0.2.1 e imágenes. Pasaron nuevamente Java/HTTP en Linux, metadatos amd64/0.2.6-1, checksum, comparación del JAR y auxiliar con la fuente final, runtime privado, Firefox con búsqueda real de lectura y selector GTK real desde ese runtime (aceptar, cancelar y bloqueo concurrente). Tamaño: 812.986.880 bytes; SHA-256 `0ac13cf0273de2f561848c096f099e1612ed98923cb788babc9eafab8a3c4978`.

Ambos paquetes quedan en `.local-tools/entrega-instalador-v4/`, con guía, inventario y archivos de checksum. La VM y el receptor temporal están detenidos; Docker Desktop se restauró con cero contenedores previamente activos. Se preservan las entregas anteriores y el primer candidato Ubuntu de laboratorio. No hubo push ni publicación.

Se pidió al usuario instalar el `.deb` final mediante APT. Respondió que lo ejecutaría y compartiría el resultado; esa respuesta todavía no confirma instalación ni apertura. Quedan pendientes la apertura posterior a APT de 0.2.6 y el recorrido manual de las pantallas nuevas. Standard continúa diferido expresamente.

## Validación de v5 — 2026-10-14

Se implementaron SOPORTE opcional y creación posterior desde la app en `b2926b13`, `28351f2f` y `08ccd7a5`. Pasaron las pruebas focalizadas Java/HTTP del instalador, el recorrido Chrome con datos simulados, la comprobación TypeScript y tres casos de integración del backend con PostgreSQL aislado (incluidos ambos tipos de administrador, denegaciones, duplicados, auditoría y autorización/revocación). Se construyeron backend/frontend 0.2.2 sin agregar dependencias ni modificar migraciones aplicadas.

En Ubuntu se completaron instalaciones Desarrollo 0.2.2 sin y con SOPORTE, reparación con respaldo sin SOPORTE y actualización 0.2.1 → 0.2.2 con respaldo bruto y cuentas/credenciales conservadas. Chrome sobre la app real verificó alta posterior, errores de reautenticación, limpieza de contraseñas, bloqueo inicial y autorización/revocación. Los contenedores de laboratorio quedaron detenidos; sus datos se conservan. Estas comprobaciones no equivalen a aceptación Standard ni convierten en verde toda la suite backend, que conserva los dos fallos preexistentes documentados.

El `.deb` final 0.2.7-1 incluye app 0.2.2: 812.978.580 bytes, SHA-256 `0a3ab3180b8cfacd5a514a83e948361668e2e87a4cc7aa3ba7691f6cf2863161`. Pasaron metadatos, checksum, comparación del JAR y auxiliar, arranque del runtime privado y recorrido Firefox del paso opcional y revisión, incluida ventana estrecha. Está en `.local-tools/entrega-instalador-v5/ubuntu/` del espacio de coordinación.

El usuario confirmó con APT la actualización 0.2.6-1 → 0.2.7-1 y aportó un PDF con las versiones correctas. El fallo de Docker mostrado coincide con la detención temporal que hizo el agente para Windows. Se restauró Docker y el usuario eligió luego terminar Windows antes de retomar Ubuntu; el apartado siguiente registra su cierre y la restauración definitiva del anfitrión. La apertura automática de 0.2.7 no fue confirmada expresamente; el recorrido manual sigue pendiente. Standard continúa diferido.

### Cierre técnico Windows y entrega v5

El `.exe` final 0.2.7 incluye las mismas imágenes de app 0.2.2 y fuente `08ccd7a5`: 1.592.734.208 bytes, SHA-256 `8763057e6442f609c63cd519b1215b5e89df2b5281eefb727bbf3a618a8cfc37`. Pasaron las pruebas Java/HTTP con aserciones, los hashes de recursos offline y la actualización nativa 0.2.6 → 0.2.7 con salida 0. Se verificaron JAR, runtime privado, versiones, recursos de interfaz y selector Windows real con espacios/acentos y ruta recomendada. La transferencia al anfitrión confirmó hash y tamaño.

Desde el runtime Windows instalado se completó un alta Desarrollo 0.2.2 sin SOPORTE, con propietario operativo y servicios saludables. La creación posterior mediante el frontend real aceptó la contraseña actual del administrador y dejó SOPORTE bloqueado. La comprobación se realizó por HTTP; la interfaz compartida se probó en Chrome/Firefox Ubuntu. No se declara completado el recorrido manual en Firefox Windows ni se aceptaron automáticamente sus términos iniciales.

La VM y Docker Desktop se ejecutaron por separado. Se cerró Firefox del laboratorio y se ajustó solo la prioridad del constructor cuando competían por recursos, conservando el límite de memoria de 7 GiB. Los contenedores de prueba quedaron detenidos, Windows terminó su apagado normal y el receptor temporal se cerró. Docker Desktop del anfitrión quedó restaurado con cero contenedores previamente activos.

La entrega local v5 contiene ambos paquetes, cada uno menor de 2 GiB, sus checksums, inventario y guía. La implementación y las pruebas técnicas están completas. Quedan la verificación manual de Ubuntu con Docker restaurado, el resto del recorrido del usuario y Standard expresamente diferido; no hubo push ni publicación.
