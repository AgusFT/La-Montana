# Ayuda y Caja de sucursal

El encabezado incluye ayuda contextual para punto de entrega, mostrador de sucursal, repartidor y administración. La guía se ofrece una vez por cuenta y perfil en el dispositivo; guarda el paso y se puede reabrir desde el botón de ayuda. La sucursal sin acceso a Caja recibe únicamente instrucciones de entrega.

Entregados de sucursal permite Hoy, 7 días y Este mes. La búsqueda por cliente o pedido y la paginación conservan el filtro. El servidor filtra por la fecha real de entrega en Buenos Aires. El historial completo sigue disponible en Web.

Caja separa Ingresos, Egresos, Movimientos y Validaciones. Los importes pendientes no forman parte de los saldos confirmados. Cada registro muestra punto o cliente de origen, pedido si corresponde, medio, referencia, estado y personas que informaron y verificaron la operación.

Validaciones incluye los avisos antiguos pendientes, independientemente del período consultado. Después de revisar Mercado Pago, el banco o el efectivo, la persona autorizada marca la comprobación y confirma la recepción. También puede rechazar con un motivo. Puede consultar el comprobante adjunto. El archivo temporal se elimina al cerrar el detalle. No hay conciliación automática con Mercado Pago.

Se requiere el backend de `pruebas` actualizado: la consulta y las decisiones usan los mismos libros financieros de Web. Un reintento conserva exactamente la operación UUID y el cuerpo del primer envío. La navegación se bloquea mientras una respuesta de validación es incierta y ofrece recuperar el registro. Los permisos se comprueban nuevamente en el servidor, incluyendo sucursal y prohibición de confirmar una rendición propia.

Las cuentas ficticias `sucursal.floresta`, `sucursal.medicina` y `sucursal.la.plata` reciben el permiso de recepción al actualizar el escenario de pruebas, conservando sus datos. Las cuentas de producción requieren asignar el permiso explícitamente desde la administración de empleados.
