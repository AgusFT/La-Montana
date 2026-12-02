# Caja de sucursal y ayuda de Mobile

La consulta `GET /api/operacion/sucursales/{sucursal}/caja/movimientos` comparte los mismos registros entre Web y Android. Admite `vista=INGRESOS|EGRESOS|MOVIMIENTOS|VALIDACIONES`, `desde`, `hasta` y `pagina` (25 registros). Las tres primeras vistas respetan el período. Validaciones reúne los avisos sin resolver de cualquier fecha para no ocultar transferencias antiguas.

Cada movimiento identifica clase, origen o destinatario, pedido si corresponde, referencia, medio, importe, estado, persona que informó y persona que confirmó. Las rendiciones se enlazan a su punto incluso después de recibirlas. Los estados son `PENDIENTE`, `CONFIRMADO` y `RECHAZADO`. Los avisos pendientes y rechazados no incrementan los saldos de Caja.

## Confirmar recepción

Quien recibe comprueba la cuenta en Mercado Pago o en el banco, o cuenta el efectivo. Después marca la comprobación y decide confirmar o rechazar. La aplicación no se conecta al banco ni interpreta un comprobante como acreditación automática.

`POST /api/operacion/sucursales/{sucursal}/caja/validaciones/{clase}/{codigo}` recibe una operación UUID estable, `corroborado=true`, `accion=CONFIRMAR|RECHAZAR` y motivo obligatorio para rechazar. Delega en los libros existentes: no crea un segundo ingreso. Los reintentos conservan la operación y el cuerpo originales. Los comprobantes se consultan en la misma ruta terminada en `/comprobante`, con autorización de sucursal y sin caché.

El acceso exige ser administrador o encargado de esa Caja. Acreditar una transferencia requiere `ACREDITAR_PAGO` y respetar la autorización de la cuenta. Recibir rendiciones requiere `CONFIRMAR_RENDICION_PUNTO`; quien informó una rendición no puede confirmarla. La cuenta del punto mantiene su vista de dinero rendido: esta validación es administrativa.

El escenario de pruebas versión 6 agrega el permiso de recepción a las tres cuentas ficticias de sucursal. La actualización conserva los pedidos, clientes, archivos y movimientos existentes y se ejecuta una sola vez. No modifica permisos en el perfil normal.

## Entregados y tutoriales

Android consulta Entregados con `periodo=HOY|SEMANA|MES` usando la fecha real de entrega y el calendario de Buenos Aires. SEMANA incluye hoy y los seis días anteriores; MES va desde el primer día del mes hasta hoy. La búsqueda y la paginación conservan el período. La Web puede seguir consultando la bandeja completa sin ese parámetro.

El botón de ayuda del encabezado abre una guía para punto, sucursal, repartidor o administración. Se ofrece al primer acceso y guarda el avance por cuenta y perfil en ese teléfono. Las instrucciones de Caja sólo se muestran a quien puede acceder a ella. La guía puede cerrarse y consultarse nuevamente.
