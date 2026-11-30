# Servicio implícito y adicionales dinámicos

Actualización del 29/10/2026 en `pruebas`.

Cuando la oferta tiene un único servicio de impresión, la etapa 1 lo selecciona automáticamente y oculta el desplegable. El cliente empieza por tamaño de hoja, papel/gramaje y color; conserva copias, caras y adicionales. La misma selección implícita se utiliza para archivos nuevos, preparaciones recuperadas, indicadores de completitud y el envío del presupuesto. Si la oferta no tiene un servicio único, se conserva la selección explícita.

Los adicionales provienen de `GET /api/cliente/cotizaciones/opciones`, que cruza configuración operativa activa y catálogo comercial vigente mediante `OpcionesImpresion`. Se ofrecen todos los servicios de terminación habilitados compatibles con el formato y papel seleccionados. Los nombres visibles también proceden de la revisión comercial; no existe una lista fija de anillado/abrochado/plastificado en el formulario.

Al unificar combinaciones repetidas para distintos destinos, el frontend conserva todos sus identificadores de adicionales, sin duplicados ni mezcla con otros servicios, tamaños, papeles o colores. La pantalla muestra cuántos adicionales están disponibles. Cada selección se envía en `trabajo.terminaciones`; el servidor vuelve a validar habilitación y compatibilidad y calcula cada importe con su base de precio configurada.

No se cambian los precios, la configuración ni el backend de producción. Los adicionales deshabilitados, de revisiones futuras o incompatibles no deben ofrecerse como opciones válidas. La configuración vigente se recupera al cargar/actualizar los datos; una oferta desactualizada conserva el rechazo por versión del servidor.
