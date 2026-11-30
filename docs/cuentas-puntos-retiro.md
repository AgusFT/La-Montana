# Cuentas y operación de puntos de retiro

Cada punto tiene una única cuenta, vinculada permanentemente a ese punto y con un solo responsable. El administrador la crea desde **Puntos de entrega → Cuentas de los puntos de retiro**, indicando usuario, correo del responsable, contraseña inicial y si puede registrar cobros. Puede cambiar el responsable, suspender/reactivar la cuenta o deshabilitar sus cobros; estos cambios invalidan sus sesiones anteriores. Las altas normales exigen cambiar la contraseña inicial. No se crea la cuenta mediante registro público de clientes.

La cuenta ingresa por **Usuario o correo** y abre `/punto-retiro`. Tiene tres bandejas: **Por llegar**, **Para retirar** y **Entregados**, más **Finanzas del punto**. Sólo aparecen pedidos cuyo destino es ese punto; no accede a producción, configuración, clientes de otros destinos ni descarga de PDF. El servidor comprueba el alcance en cada consulta y operación, además de las restricciones de pantalla.

La misma cuenta se utilizará en PC, tablet o teléfono. Para kioscos sin computadora, la vista responsive es la primera solución operativa y la aplicación Android reutiliza exactamente el mismo alcance: no se crea otra cuenta mobile ni se replica la lógica de negocio. El flujo conjunto con el repartidor se define en [Android Mobile: alcance y flujos de puntos de retiro y reparto](https://github.com/AgusFT/La-Montana/blob/android/docs/mobile-android-alcance-y-flujos.md).

## Recepción y entrega

- **Por llegar** permite marcar hasta 25 pedidos de la página y registrar juntos su recepción física. La operación es atómica: un pedido inválido revierte el lote completo. Sólo recibe pedidos enviados a ese punto y en viaje.
- **Para retirar** busca por nombre, correo, número de pedido o código de entrega. El código se envía en el cuerpo de la consulta, no en la URL, y no se revela en las respuestas. El detalle muestra al cliente, todos los trabajos del pedido, el saldo y el historial.
- Si el saldo está pagado, se ingresa el código y se confirma la entrega. No se exige teléfono, nombre del receptor ni observación. Si corresponde efectivo, **Cobrar [saldo] y entregar** usa el importe completo y el código en una sola acción; un código incorrecto no cobra nada.
- Una transferencia se informa con destinatario autorizado y referencia. La verificación por quien tiene acceso a la cuenta precede a la aplicación del pago y a la entrega.
- Se reutilizan las reglas vigentes de pagos, códigos, disponibilidad, calidad y conciliación. El pedido sólo se entrega si los controles habilitan la entrega y se cierra cuando la conciliación está completa. Los reintentos conservan la operación original para evitar duplicar dinero o recepciones.

## Finanzas

El mostrador y Android comparten **Cobros** y **Rendiciones**. Cobros muestra hoy por defecto, ayer o los últimos siete días. Rendiciones conserva la obligación acumulada desde la recepción efectiva, incluyendo cobros anteriores al período visible. El responsable puede informar entregas parciales o totales. La imprenta confirma la recepción o registra el motivo del rechazo.

Los contratos, reglas de imputación, permisos y pasos de prueba están en [Finanzas de puntos de entrega](finanzas-puntos.md).
