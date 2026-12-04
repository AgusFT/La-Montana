# La Montaña Mobile

Base nativa Android de la rama `android`. No registra ni administra usuarios: autentica las cuentas creadas desde la Web y abre la experiencia permitida por el backend.

Al instalarse por primera vez, solicita la dirección principal de la web de la imprenta (por ejemplo, `https://imprenta.ejemplo.com`), consulta `/api/setup/estado` y guarda la vinculación en el dispositivo. El login y todas las operaciones usan esa dirección; la web redirige internamente `/api` hacia el backend de la misma instalación. Desde el login se puede tocar **Cambiar imprenta** para descartar la vinculación y elegir otra antes de ingresar. La sesión anterior no se reutiliza. El APK público exige HTTPS; las compilaciones debug permiten HTTP para pruebas locales. Las cuentas y permisos siempre los decide el servidor seleccionado.

## Estado v0.1

- Login real contra `POST /api/auth/login` y consulta de `GET /api/auth/me`.
- Enrutamiento por perfil: mostrador del punto, recorridos del rider o mostrador de sucursal para administradores y empleados autorizados.
- Mostrador mobile con cabecera, contadores y menú **Por llegar / Para retirar / Entregados / Finanzas**.
- Contexto real del punto mediante `GET /api/punto/contexto` y primeras bandejas reales mediante `POST /api/punto/pedidos/buscar` con sesión y CSRF.
- Cliente HTTP con sesión por cookie y CSRF para registrar movimientos.
- Las tarjetas del `@Preview` usan ejemplos exclusivamente visuales; al ejecutar la app, las bandejas y la búsqueda muestran la respuesta real del backend.
- El rider consulta sus recorridos y selecciona los pedidos que dejó en cada punto. La presentación deja el lote pendiente de recepción.
- Reparto tiene **Actuales / Puntos / A domicilio / Entregados** y búsqueda por cliente, destino o número. Las tres primeras vistas muestran sólo pendientes, incluso si vienen de días anteriores. Los domicilios aparecen primero, ordenados por el fin de su franja de entrega.
- **Entregados** muestra las finalizaciones del día de la sucursal. En puntos y sucursales cuenta la recepción física; en domicilios, la entrega al cliente. Una presentación todavía sin aceptar permanece pendiente. Las paradas mixtas separan los pedidos recibidos de los que faltan.
- La jornada se consulta con `GET /api/rider/recorridos?jornada=true`: conserva la asignación y los permisos del rider, deja fuera los completados de otros días y usa la hora de la sucursal en lugar del reloj del teléfono. Las listas se renderizan a medida que se recorren.
- En **Por llegar**, el punto confirma la recepción física de los pedidos presentados. Después aparecen en **Para retirar**.
- La ficha del punto muestra el estado, los trabajos, la franja y el saldo. Permite entregar con código y, cuando el servidor lo habilita, cobrar efectivo y entregar en una sola operación.
- El mostrador de sucursal tiene **Para retirar / En camino / Entregados**, búsqueda por cliente o número y selector limitado a las sucursales autorizadas. Se habilita con `GESTIONAR_ENTREGAS`.
- Desde la ficha permite confirmar la llegada, registrar el medio real del saldo (efectivo o transferencia), cobrar efectivo y entregar juntos cuando el servidor lo habilita, y entregar pedidos ya abonados. Todo usa los mismos servicios, permisos y auditoría que la web.
- Las transferencias se confirman después de verificar la acreditación e indicar la referencia. Si coincide con un aviso pendiente del cliente por referencia e importe, se acredita ese aviso. No vuelve a cobrar dinero que ya está recibido sin aplicar.
- El retiro de un invitado en la misma sucursal verifica nombre y número; un invitado con traslado y los clientes registrados presentan su código. Las confirmaciones de llegada y entrega conservan la versión del pedido.
- **Caja** muestra el efectivo acumulado y los movimientos del día para el responsable de esa sucursal o el administrador. Los egresos, arqueos y comprobantes se administran desde la web.
- Si se pierde una respuesta al cobrar o entregar, **Recuperar registro** conserva exactamente la misma operación y bloquea cambios hasta conocer el resultado.
- El administrador abre **Sucursales · Mostrador**, incluso si también es rider. El menú de la cabecera alterna entre esa vista, **Mis repartos**, **Impresoras** y **Pausas de atención**. Mis repartos conserva únicamente sus asignaciones y requiere que su usuario esté habilitado como rider.
- En **Impresoras** puede buscar por equipo o sucursal, filtrar por ubicación y habilitar o deshabilitar equipos para trabajos nuevos. Se respetan el estado configurado, los equipos retirados, el papel registrado y las versiones del servidor.
- En **Pausas de atención**, las pestañas **Sucursales / Puntos de entrega** impiden nuevas cotizaciones y confirmaciones en esas ubicaciones. Reanudar recupera su disponibilidad comercial; la pausa no desactiva la sucursal ni bloquea la producción, cobro o entrega de pedidos confirmados. Los cambios guardan responsable y fecha.
- Las pausas de puntos y los controles de impresoras comparten los servicios de la web. La pausa temporal de sucursales requiere la migración `V62` del backend de `pruebas`; no reemplaza la baja lógica de una sucursal. Una respuesta perdida conserva el mismo comando y ofrece **Recuperar el mismo cambio**.
- La pausa de una sucursal deja fuera de servicio sus puntos exclusivos. Un punto compartido sigue disponible únicamente por los orígenes activos con una ruta habilitada y cupo configurado. El panel muestra esos orígenes; la pausa propia del punto se conserva al reanudar una sucursal. Las listas de pedidos nuevos mantienen las ubicaciones pausadas visibles como **Momentáneamente fuera de servicio**, sin permitir seleccionarlas.

## Abrir en Android Studio

Abrir la carpeta `android/`. El proyecto usa Java 17, Android Gradle Plugin 9.5, Kotlin 2.4.10, `compileSdk 37` y Compose BOM `2026.09.00`.

Para probar con el entorno `pruebas`, levantá la Web en `http://localhost:3100`. Desde el emulador vinculá `http://10.0.2.2:3100` (la dirección de la Web vista desde Android). Para un teléfono físico de prueba usá la dirección de red accesible de la Web; la versión pública requiere HTTPS.

Para probar la recepción de lotes, levantá primero la rama `pruebas` actualizada desde la copia web.

La vinculación se elige desde la app y ya no se compila una URL por imprenta. El tráfico HTTP sin cifrar sólo está habilitado en `debug`; `release` exige HTTPS. La primera sincronización desde Android Studio descargará Gradle y las dependencias. El repositorio incorporará el wrapper cuando se genere desde una instalación local de Android Studio/Gradle compatible.

## Límites deliberados

- No hay registro, recuperación ni alta de empleados desde Android.
- El cambio obligatorio de contraseña inicial se completa por Web.
- No se concede el perfil rider por asumir que un empleado lo es.
- No se muestran como reales pedidos ficticios del `@Preview`.
- Entregas, cobros y cambios de estado nunca mostrarán éxito sin confirmación del servidor.

Referencia funcional: [`docs/mobile-android-alcance-y-flujos.md`](../docs/mobile-android-alcance-y-flujos.md).


## Finanzas del punto de entrega

Requiere V64 del backend en la rama pruebas. **Cobros** presenta Hoy, Ayer y 7 días. Desde la ficha se puede cobrar efectivo y entregar con código o informar una transferencia a una cuenta autorizada. Consultá y verificá los avisos propios desde el detalle del movimiento cuando la cuenta lo permita. **Rendiciones** muestra la deuda acumulada, los fondos reservados, los disponibles y los últimos informes. Al perder una respuesta, usá **Recuperar registro** para reenviar el mismo comando. El pago al punto por sus servicios se registra desde Caja Web.

Para probar, actualizá primero el backend y después esta rama. En Android Studio ejecutá la variante debug contra `http://10.0.2.2:8180`. El build de comprobación usa `gradle :app:assembleDebug :app:testDebugUnitTest` con Gradle 9.6.1.

Para las pruebas de Finanzas, Administración debe habilitar las cuentas de transferencia y un acuerdo de rendición para cada punto. Mobile explica cuando falta un destinatario y muestra el formulario de importe, destinatario y referencia cuando hay acuerdo. La Caja de sucursal permite consultar Hoy, Ayer y 7 días; el detalle administrativo completo permanece en Web.
