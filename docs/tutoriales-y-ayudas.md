# Tutoriales y ayudas de La Montaña

El botón **Tutorial** abre una práctica individual con ejemplos ficticios. Los ejercicios no crean pedidos, clientes, pagos, sucursales ni tickets en la imprenta. Se guarda únicamente el avance de la cuenta. El botón **Practicar con ejemplos** de las ayudas lleva al recorrido correspondiente.

La edición 3 cubre los siguientes perfiles.

| Recorrido | Contenido |
| --- | --- |
| Propietario | Preparación de la imprenta, organización por planta, configuración y catálogo, personal, caja, finanzas de puntos, logística, vidriera y asistencia. |
| Empleado | Pedidos de mostrador, archivos, cobros, producción, calidad, entrega y cierre. Caja, impresoras y rendiciones se practican según las facultades de la cuenta. |
| Cliente | Vidriera, cuenta, PDF, preparación, presupuesto, entrega, pago informado, seguimiento, corrección y retiro. |
| Repartidor | Asignaciones, recorridos, traspaso al punto, entrega con código e incidencias. |
| Punto de retiro | Recepción, entrega, cobros habilitados, movimientos e instrucciones de rendición de su punto. |
| Soporte técnico | Alcance de la intervención, diagnóstico, autorización temporal, vencimiento y revocación. La gestión de tickets y autorizaciones continúa en la cuenta del propietario. |

Una cuenta con operación y reparto puede cambiar entre sus recorridos desde el índice. El servidor vuelve a comprobar los permisos al guardar. Si una tarea no corresponde a la cuenta, la práctica explica a quién derivarla. Completar un ejercicio no concede permisos operativos.

**Consultar por tema** permite practicar un capítulo independiente sin mover el avance personal. **Pausar** guarda la posición; **Retomar** recupera los datos confirmados. Ante un error de conexión, **Reintentar guardado** recupera la misma acción. Si cambió la sesión, el permiso o la edición, corresponde actualizar el recorrido.

Los avances de las ediciones anteriores se conservan con sus títulos originales. La edición 3 empieza un recorrido nuevo y muestra el resumen anterior disponible. Reiniciar afecta solamente al intento del recorrido y edición actuales.

El botón **?** de cada área explica la pantalla sin modificar sus formularios. Las guías se pueden cerrar y volver a abrir. Los ejercicios y las ayudas usan la misma explicación para producción por planta, caja, códigos de entrega, transferencias y rendiciones.

## Criterios que conviene reconocer

- La ubicación productiva de una impresora es obligatoria. La planta asignada determina el calendario de preparación y los equipos compatibles.
- Consultar el PDF es opcional. Crear el pedido confirma el resumen sin aceptar cada carilla.
- Registrar un cobro no concede acceso a Caja. El arqueo compara el efectivo esperado con el contado y conserva la diferencia.
- Informar una transferencia o rendición no confirma la recepción del dinero.
- Entregar requiere la validación correspondiente del código y del pago. La entrega física y el cierre administrativo son hechos distintos.
- La autorización temporal del soporte puede vencer o revocarse aunque una pestaña siga abierta.

## Mantenimiento del contenido

La definición de los capítulos nuevos vive en `backend/src/main/resources/tutorial/edicion3.json`. Su copia idéntica en `frontend/src/lib/tutorial/edicion3.json` permite construir cada aplicación con su contexto Docker independiente. Al actualizarla, sincronizá ambos archivos. La prueba del frontend verifica su igualdad, y el servidor valida las respuestas y los requisitos de esa misma definición.
