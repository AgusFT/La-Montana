# Impresión local

La Montaña 0.4.0 puede enviar el PDF confirmado de un trabajo a una cola del equipo que ejecuta la aplicación. Funciona mediante el servicio nativo de Windows 11 x64 o Ubuntu 26.04 x64. La computadora debe estar encendida y tener acceso a la impresora. La conexión puede ser USB o una cola local hacia un equipo de la LAN.

## Preparar y asociar la impresora

1. Desde el mantenimiento del instalador, abrí **Preparar impresoras y controladores**. Reutilizá una cola existente o prepará el equipo con un controlador que admita su modelo. La detección no imprime automáticamente.
2. En **Impresoras y papel**, creá o elegí la impresora de su sucursal. El catálogo y la carga de papel siguen siendo necesarios.
3. En **Envío a impresoras de esta instalación**, elegí la cola, marcá **Habilitar el envío local a esta cola** y guardá la asociación. Revisá color, dúplex y copias informadas.
4. Si cambiás el controlador o el destino de una cola, revisá y guardá nuevamente su asociación antes de enviar. Una misma cola no puede quedar habilitada para dos impresoras del catálogo en la misma instalación.

Administrar estas asociaciones requiere los permisos actuales de gestión de impresoras. Ver una cola del sistema no amplía el acceso a otras sucursales. Clientes, repartidores, puntos de retiro y soporte técnico no reciben permisos de producción con esta incorporación.

## Enviar un trabajo

En **Preparar producción**, elegí **Imprimir desde La Montaña**, seleccioná el destino, revisá el documento y sus opciones y confirmá **Enviar a imprimir**. Se respetan la autorización del pedido, el control económico, la sucursal, el archivo confirmado y las condiciones del equipo y del papel. Estos controles se repiten antes del despacho.

Se envían todas las páginas, las copias, el tamaño, la orientación, el color y el dúplex automático que correspondan al ítem. Las páginas se ajustan al área imprimible. Una cola que no admite una opción se rechaza; la aplicación no cambia silenciosamente a blanco y negro, otro tamaño o una cara. Los trabajos se ordenan por cola y hasta dos colas avanzan en paralelo.

El papel previsto se registra una sola vez por trabajo. Es una estimación operativa: cancelar o fallar no devuelve hojas automáticamente. **Simular tirada**, dentro de las prácticas, sigue siendo una simulación y no envía documentos reales.

## Registrar una impresión que ya se hizo fuera del sistema

Si usaste una impresora prestada, elegí **Preparar producción → Registrar impresión manual**. La selección de impresoras queda deshabilitada. Podés escribir un motivo opcional. Pulsá **Registrar impresión realizada**.

El sistema guarda el inicio y el fin en una sola operación, sin enviar el PDF ni descontar papel del inventario. El trabajo queda terminado y pendiente de **Controlar calidad**.

## Entender el resultado

| Estado mostrado | Qué significa y qué hacer |
|---|---|
| Pendiente / Preparando / Enviando | La solicitud está registrada o se está preparando. No repetir el envío. |
| En cola / Imprimiendo | El sistema aceptó el trabajo o informa actividad. Todavía no confirma el fin. |
| Requiere atención | Revisar papel, conexión y avisos del equipo. Algunas páginas pueden haber salido. |
| Resultado desconocido | Falta evidencia suficiente. Que el trabajo desaparezca de la cola no demuestra que se imprimió. |
| Cancelación solicitada | Se pidió detener las páginas pendientes; falta confirmar el resultado. |
| Finalizado según la cola | El sistema operativo informó el fin y existe constancia del envío completo. La fase de impresión se completa; falta revisar las hojas y aprobar calidad. |
| Verificado manualmente | Un operador comprobó el resultado y dejó su explicación. Se distingue del seguimiento automático. |

Los adaptadores de esta versión aportan evidencia de la **cola**, no certificación física del dispositivo. La aplicación conserva un nivel de evidencia separado para evitar confundir ambos resultados. Calidad, entrega, cobro y caja mantienen sus controles humanos y permisos actuales.

Si la respuesta de una operación se pierde, usá **Recuperar operación**. Conserva la misma identidad de solicitud. Ante un resultado desconocido no hay reenvío automático. Comprobá las hojas y el estado del trabajo en el sistema; después usá **Verifiqué el resultado personalmente**, elegí el resultado y describí lo que verificaste. Una reimpresión posterior es un nuevo trabajo explícito.

## Reinicios, restauración y diagnóstico

Un reinicio normal conserva los intentos y reconcilia sus identificadores con la cola. Restaurar un respaldo renueva la identidad de impresión: los intentos anteriores no se despachan y las asociaciones deben revisarse y habilitarse de nuevo. No alcanza con restaurar la base para saber qué papel salió físicamente mientras tanto.

Los registros privados están en `datos/registros` y el estado general en `datos/estado-runtime.properties`. El auxiliar conserva el identificador nativo y un comprobante durable por intento; elimina las copias temporales del PDF y las páginas renderizadas tras el despacho o resolución. No necesita un visor de PDF abierto ni toma la impresora predeterminada del usuario.

Consultá la [matriz de controladores](compatibilidad-impresoras.md), la [instalación nativa](../infra/instalador/nativo/README.md) y la [arquitectura](diagramas/README.md).

Una instancia alojada en Firebase todavía no envía a una impresora de una vivienda a través de Internet. El agente remoto con Raspberry/CUPS está **en desarrollo y no implementado**. Esto es independiente del CUPS local utilizado por Ubuntu.
