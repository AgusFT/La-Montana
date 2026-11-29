export const clientLessons = [
  ["vidriera", "Elegir un trabajo en la vidriera", "Buscá una categoría. La ficha te acompaña al portal para calcular el trabajo concreto."],
  ["acceso", "Crear una cuenta de cliente o ingresar", "Practicá el registro o el ingreso con los datos ficticios de Mara Paz y recuperá la ficha que eligió."],
  ["archivo", "Corregir una carga y revisar el PDF", "Resolvé el rechazo del archivo, abrí la vista de la carilla y comprobá sus datos."],
  ["presupuesto", "Comparar copias y presupuesto", "Probá otra cantidad y comprobá cómo cambia el subtotal de impresión."],
  ["pedido", "Guardar la cotización o crear el pedido", "Leé la seña, el saldo y la franja antes de reservar tu entrega."],
  ["seguimiento", "Encontrar mi cotización o mi pedido", "Volvé al portal y localizá el resultado de tu decisión."],
  ["correccion-cliente", "Responder a una corrección", "Revisá el mensaje de la imprenta, proponé el archivo corregido y seguí su revisión."],
] as const;

export const employeeLessons = [
  ["sucursal", "Mi rol, mis permisos y mi sucursal", "Revisá qué permite tu cuenta. Después vas a practicar con un pedido ficticio."],
  ["archivo", "Detectar y pedir una corrección de PDF", "Revisá los márgenes del PDF de práctica y prepará una indicación para la clienta del ejemplo."],
  ["respuesta", "Revisar el archivo corregido", "En este caso, la clienta envió un PDF corregido. Comparalo con la observación inicial."],
  ["cobro", "Comprobar el cobro y el saldo", "Usá el pedido de ejemplo para distinguir la seña acreditada del efectivo que falta registrar."],
  ["produccion", "Elegir el equipo e imprimir", "Compará el papel y la cantidad de la orden de práctica con lo que admite cada equipo del ejemplo."],
  ["calidad", "Corregir un defecto de impresión", "Buscá el defecto en la copia de muestra y revisá cómo queda la siguiente tirada del ejercicio."],
  ["entrega", "Entregar en la sucursal", "Usá el pedido ficticio para practicar cómo comprobar el destino, la autorización y el saldo."],
  ["edicion", "Preparar el borrador de la vidriera", "Elegí la portada, la ficha y la tarifa de referencia para la vidriera de práctica."],
  ["vista", "Comprobar el borrador en dos tamaños", "Revisá las fotos, la descripción y la tarifa del borrador de ejemplo en móvil y escritorio."],
] as const;

export function roleExamples(role: "cliente" | "empleado", step: string): Record<string,string> {
  if (role === "empleado") {
    return step === "vista"
      ? {portada:"taller", foto:"impresos", descripcion:"simple", alternativo:"muestras", referencia:"a4"}
      : {};
  }
  const example: Record<string,string> = {};
  for (const [id] of clientLessons) {
    if (id === step) break;
    if (id === "vidriera") example.ficha = "impresiones";
    if (id === "acceso") example.acceso = "ingreso";
    if (id === "archivo") example.archivo = "pdf-practica";
    if (id === "presupuesto") Object.assign(example, {copias:"3", caras:"simple"});
    if (id === "pedido") Object.assign(example, {salida:"confirmar", entrega:"sucursal", pago:"efectivo", franja:"manana"});
  }
  return example;
}
