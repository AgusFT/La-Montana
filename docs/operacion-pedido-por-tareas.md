# Pedido operativo: revisión, producción y calidad

**Actualización 30/10/2026:** la guía con conformidad global, observaciones opcionales y entrega con código automático reemplaza las casillas y la validación separada de los apartados originales. Contrato vigente y migraciones V54/V55: [Calidad y entrega simples](calidad-y-entrega-simples.md).

El detalle /operacion/pedidos/[id] utiliza seis cuadros para cliente, trabajo, documentos, entrega, importes e historial. Debajo se muestran la tarea y las acciones disponibles según el estado y los permisos. El recorrido superior señala la etapa actual, sin inventar nuevos estados persistidos ni fechas.

El recorrido visible es **Revisión → Preparación → Impresión y calidad → Entrega → Cierre**. Al aprobar se tilda Revisión; al iniciar la impresión se activa el paso 3 y se tildan los dos anteriores. Una reimpresión que aún necesita preparación vuelve al paso 2. Si hay varios archivos, una impresión en curso sigue mostrando el paso 3 aunque otros archivos todavía necesiten preparación. Se usan sólo los trabajos de la versión vigente; mientras llegan, el estado EN_PRODUCCION mantiene el paso 3. CERRADO deja todo completado; cancelación/rechazo no simulan etapas superadas.

## Revisión y aprobación

El responsable consulta el PDF desde Documentos y pulsa **Aprobar pedido**. Una ventana breve pide confirmar la revisión de archivos, opciones y entrega. Las observaciones son opcionales. Solicitar corrección es una alternativa visible; rechazar y cancelar quedan en Otras acciones y conservan motivos y confirmaciones obligatorias.

La operación APROBAR en el servidor:

1. Comprueba acceso al pedido, permiso GESTIONAR_PEDIDOS, versión, estado, sucursal y correcciones.
2. Verifica las condiciones económicas con CobroPedidoService.exigirAprobable: dinero acreditado y aplicado, medios admitidos, seña/total y bloqueos del plazo.
3. Exige la confirmación humana y verifica los originales privados de todos los PDF.
4. Si falta la revisión, guarda REVISAR con su responsable y fecha, y después APROBAR. Ambos hechos se guardan en la misma transacción, con versiones consecutivas.
5. Conserva una revisión anterior cuando ya existe. No inicia producción ni registra dinero.

La revisión derivada utiliza un identificador determinista ligado a la operación principal. Recuperar APROBAR con la misma operación y contenido no duplica la revisión ni la aprobación; cambiar el contenido del mismo intento genera conflicto. El contrato anterior REVISAR sigue disponible para otros consumidores.

La consulta de acciones APROBAR ya no exige una operación REVISAR previa: la revisión explícitamente confirmada puede registrarse al aprobar. Los demás bloqueos del servidor se conservan. Si el motor impide aprobar, la pantalla muestra la causa y el acceso a cobros para perfiles financieros. Abrir la vista previa no registra una revisión ni una aprobación.

## Producción y calidad

- Preparar producción abre tarjetas de impresoras con capacidades, estado diario, papel estimado y motivos de compatibilidad. La recomendación respeta los datos del motor y los registros actuales. **Iniciar producción** registra el comienzo manual y cambia el pedido a EN_PRODUCCION.
- Una impresora declarada admite observaciones opcionales. Un recurso fuera del inventario exige describir la excepción.
- Con permisos de producción y calidad, **Terminar impresión y controlar calidad** abre una sola ventana con datos, checklist y resultado. Al confirmar se registran el fin de impresión y la inspección en una misma transacción, con dos eventos auditados y versiones consecutivas. El pedido sólo queda listo cuando todos sus ítems superan calidad. No hay otra pantalla de confirmación del mismo trabajo después.
- POST `/api/operacion/pedidos/{pedido}/produccion/trabajos/{trabajo}/finalizar-calidad` exige ambos permisos, trabajo en curso del pedido, versión vigente, confirmación física y checklist completo para aprobar; una incidencia/reimpresión exige motivo. La operación principal identifica calidad; el fin usa un identificador derivado estable. Recuperar la misma petición no duplica ninguno de los hechos. Un fallo en el segundo evento revierte también el primero.
- Con perfiles separados se conserva **Registrar fin de impresión** para producción y **Controlar calidad** para el inspector autorizado. Los trabajos ya terminados antes de actualizar siguen admitiendo la inspección separada. No se amplían permisos de empleados.
- Controlar calidad abre datos del trabajo, checklist y resultado en columnas. La aprobación exige todos los controles y la confirmación del inspector; observaciones opcionales.
- Reimpresión, incidencia, error y cancelación de un trabajo exigen motivo.
- Sólo cuando todos los ítems superan calidad se avanza a LISTO_PARA_ENTREGA. Los ítems conservan sus intentos, recursos y controles anteriores.

Los textos de auditoría de acciones normales sin observaciones los genera el servidor como descripción del hecho. No se inventa una nota redactada por el empleado. Los permisos, restricciones de pago, integridad de archivos y guardas de producción se comprueban en el servidor.

Producción admite el registro manual y el envío local mediante las colas de Windows o CUPS de Ubuntu. El instalador prepara el auxiliar nativo; Gestión de impresoras asocia las colas de cada sucursal. El operador confirma el PDF, el destino y las opciones antes de enviar. «Finalizado según la cola» requiere inspección humana; un resultado desconocido nunca provoca un reenvío automático. Calidad continúa siendo un paso manual. Consultá [Impresión local](impresion-local.md) para preparación, recuperación y límites.

La operación diaria de impresoras, recargas y puntos se describe en [Operación diaria de impresoras y puntos](operacion-diaria-impresoras-y-puntos.md). Usa la migración V53 y no modifica capacidades ni configuraciones históricas.

## Consulta y navegación

Los paneles permanecen montados para conservar borradores al consultar herramientas. Las operaciones pendientes o de respuesta incierta bloquean el cambio de tarea; sus recuperaciones quedan disponibles dentro de las ventanas. Historia, notas, correcciones, cambio de fecha, PDF y caja siguen accesibles desde sus cuadros o Historial, notas y otras gestiones.

La entrega física, validación de código, conciliación y cierre conservan sus controles. El selector del resumen permite consultar todos los PDF y sus adicionales guardados. Los enlaces del menú del empleado mantienen altura normal.
