# Cobros con Mercado Pago en Windows

El propietario configura una cuenta receptora argentina para toda la imprenta. Cada cobro conserva la cotización, la sucursal y la referencia del proveedor. Los clientes pagan en el checkout alojado por Mercado Pago.

## Publicar el servidor

En **Inicio → La Montaña → Mantenimiento → Configurar red y correo**, elegí cómo publicás la vidriera.

- Con Tailscale Funnel u otro proxy HTTPS, indicá la URL completa del sitio en **URL pública HTTPS del proxy externo o Funnel**. Dejá vacío el dominio de Caddy. Dirigí el proxy al puerto web de la instalación, normalmente `http://127.0.0.1:18320` en Standard.
- Con Caddy, completá **Dominio HTTPS atendido por Caddy** y dejá vacía la URL del proxy. El dominio necesita llegar a este servidor en los puertos 80 y 443.
- Para pruebas exclusivamente locales dejá ambos campos vacíos. El servicio mantiene desactivados los cobros online.

Ingresá por la URL HTTPS configurada. Confirmá que la vidriera y el acceso de clientes abran desde otra conexión. La base de datos, el backend de control y el instalador permanecen en la máquina de la imprenta.

## Vincular la cuenta y ofrecer el medio

1. En Mercado Pago Developers creá la aplicación de **Checkout Pro vía Orders API** para el comercio argentino. Obtené el Access Token y la clave de firma de Webhooks correspondientes al entorno elegido.
2. Entrá a La Montaña como propietario. En **Administración → Configuración → Cuenta de Mercado Pago**, elegí **Prueba**, ingresá las credenciales y pulsá **Verificar y guardar credenciales**. Verificá el identificador de la cuenta receptora.
3. En Webhooks de la aplicación de Mercado Pago, pegá la URL que muestra La Montaña para ese entorno. Seleccioná los eventos de órdenes y contracargos. Usá el simulador de notificaciones y pulsá **Consultar verificación** en La Montaña. Activá el checkout de prueba.
4. En **Fase 3 · Pagos y reglas de seña**, marcá Mercado Pago y guardá y activá la versión comercial. Creá una cotización nueva, aceptala e iniciá una compra con los datos de prueba oficiales. Revisá el resultado en el historial digital. Las transacciones de prueba llevan su propio estado y no modifican Caja.
5. Para empezar a cobrar, repetí la vinculación con las credenciales de **Producción**, registrá la nueva URL de Webhooks en ese entorno y comprobá el aviso firmado. Revisá la cuenta receptora y pulsá **Activar cobros reales**. La redirección del comprador al sitio muestra el estado conocido por La Montaña. La acreditación depende de la consulta autenticada al proveedor.

[Crear una orden](https://www.mercadopago.com.ar/developers/es/docs/checkout-pro-orders/create-order) · [Notificaciones y simulador](https://www.mercadopago.com.ar/developers/es/docs/checkout-pro-orders/notifications) · [Compras de prueba](https://www.mercadopago.com.ar/developers/es/docs/checkout-pro-orders/integration-test/test-purchase-with-card)

El cliente puede pagar la seña, el saldo o un importe parcial. Por ejemplo, en un pedido de $100 puede pagar $20 por Mercado Pago y $80 en efectivo si la oferta admite ambos medios. La parte comprometida en un enlace vigente cuenta para el límite del pedido en todas las sucursales y puntos. Para recibir un importe que se superpone, abrí **Operaciones de Mercado Pago → Consultar y cancelar enlace** y verificá el saldo actualizado antes de aceptar el dinero.

Si el comprador cambia de seña a saldo, puede cancelar el intento anterior desde la cotización. La Montaña verifica la cancelación con Mercado Pago antes de emitir otro enlace. Al renovar las credenciales del mismo comercio, la cotización recupera el intento vigente.

## Devoluciones y conciliación

- **Devolver por Mercado Pago** envía dinero al comprador original. El propietario y los administradores de la imprenta pueden ordenar devoluciones totales o parciales. Revisá el pedido, el importe cobrado y el saldo reembolsable, completá el motivo y confirmá.
- **Registrar devolución realizada** asienta una entrega ya efectuada en efectivo o por transferencia. Completá el medio real, la fecha, el importe, la referencia y el motivo. Se mantienen los permisos por sucursal.
- Ante un corte, consultá **Operaciones de Mercado Pago** y el movimiento en la cuenta receptora. Una devolución en seguimiento reserva el importe. Si Mercado Pago confirma la devolución y la solicitud sigue en seguimiento, un administrador puede ingresar la referencia del reembolso y pulsar **Conciliar con Mercado Pago**. La Montaña verifica el comercio, el cobro y el importe antes de asentarla. Si figura **EN_REVISION**, comprobá en Mercado Pago el ID de la devolución, el importe y cualquier contracargo antes de realizar otro egreso.
- Caja atribuye el importe bruto a la sucursal del trabajo. Cuando el proveedor informa la comisión y el neto liquidado, aparecen en el detalle del cobro. Un excedente o cobro tardío queda identificado para su aplicación o devolución.

La fecha del egreso corresponde a la devolución del proveedor. Si falta, en **Operaciones de Mercado Pago** aparece **FECHA_PENDIENTE**. Un administrador puede contrastar la referencia y registrar la fecha y hora del comprobante. El dinero devuelto se descuenta del pago y de su aplicación al pedido desde la confirmación. Caja muestra un único egreso con la fecha efectiva verificada.

Un contracargo abierto bloquea nuevas devoluciones del cobro. La resolución favorable libera ese bloqueo. Si el comercio pierde, el débito se registra en Caja y se descuenta del pago aplicado. Una discrepancia con el saldo disponible, la moneda o un cierre queda para revisión.

Después de restaurar un respaldo, verificá el webhook para reactivar el checkout. La Montaña consulta las órdenes del período recuperado y conserva las solicitudes de devolución inciertas para conciliación. En **Administración → Caja**, los movimientos ausentes del respaldo aparecen en amarillo bajo **Revisión manual por restauración**. Contrastá la referencia y el importe con la cuenta receptora y registrá el resultado. Cuando existe evidencia del pedido, el sistema concilia su saldo. Cuando falta, la resolución queda documentada sin aplicar dinero a un cliente. Los demás pedidos pueden seguir cobrándose.

## Rotación y recuperación

Al cambiar las credenciales, verificá el receptor, configurá la nueva URL de Webhooks y repetí la activación. Desconectar la cuenta deshabilita los nuevos checkouts. Las operaciones anteriores conservan su identificación y su historial.

El instalador guarda la clave de cifrado en la carpeta protegida `claves-pagos` del perfil, separada de `datos`. Las actualizaciones y la restauración en el mismo equipo conservan esa clave. Los respaldos portables contienen las credenciales cifradas.

### Recuperar la imprenta en otra PC con Windows

1. Guardá una copia de **Mantenimiento → Respaldar** en un medio protegido. Conservá la carpeta completa que contiene `inventario.json` y `datos`. Detené el servidor anterior antes de dirigir el dominio o Funnel al reemplazo.
2. En la PC nueva, abrí el instalador 0.4.8 o posterior. Elegí **Instalar** en un perfil vacío del mismo tipo que el original. En **Recuperar un respaldo en este perfil nuevo**, ingresá la ruta local de la copia. Configurá la dirección y el correo del equipo de destino. El asistente comprueba el inventario y conserva los usuarios, la identidad de la imprenta, los pedidos y el historial de pagos.
3. Ingresá con la cuenta propietaria original. Al cambiar la clave del equipo, la vinculación anterior queda inactiva. Configurá el origen HTTPS, vinculá el mismo comercio, verificá la nueva URL de avisos y conciliá los movimientos pendientes antes de activar el checkout. Para restaurar en el mismo perfil, usá **Mantenimiento → Restaurar**.
4. Si una reparación avisa que falta la clave, podés cancelar y recuperar el archivo `maestra` original de una copia protegida. Si se perdió, elegí **Generar clave y revincular** y repetí la vinculación. El registro de cobros y devoluciones se conserva.
