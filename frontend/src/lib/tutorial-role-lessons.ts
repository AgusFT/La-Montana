export const clientLessons = [
  ["vidriera", "Elegir un trabajo en la vidriera", "Buscá una categoría. La ficha te acompaña al portal para calcular el trabajo concreto."],
  ["acceso", "Crear una cuenta de cliente o ingresar", "Practicá con la identidad de Mara Paz y recuperá la ficha que eligió."],
  ["archivo", "Corregir una carga y revisar el PDF", "Resolvé el rechazo del archivo, abrí la vista de la carilla y comprobá sus datos."],
  ["presupuesto", "Comparar copias y presupuesto", "Probá otra cantidad y comprobá cómo cambia el subtotal de impresión."],
  ["pedido", "Guardar la cotización o crear el pedido", "Leé la seña, el saldo y la franja antes de reservar tu entrega."],
  ["seguimiento", "Encontrar mi cotización o mi pedido", "Volvé al portal y localizá el resultado de tu decisión."],
  ["correccion-cliente", "Responder a una corrección", "Revisá el mensaje del taller, proponé el archivo corregido y seguí su revisión."],
] as const;

export const employeeLessons = [
  ["sucursal", "Mi rol, mis permisos y mi sucursal", "Reconocé qué tareas podés hacer, cuándo hablar con tu jefe y cómo encontrar un pedido en tu sucursal."],
  ["archivo", "Detectar y pedir una corrección de PDF", "Revisá los márgenes y prepará la indicación que recibirá el cliente."],
  ["respuesta", "Revisar el archivo corregido", "El cliente respondió. Contrastá el nuevo PDF con la observación y decidí si se puede aprobar."],
  ["cobro", "Comprobar el cobro y el saldo", "Leé el dinero ya acreditado y registrá sólo el efectivo que recibiste."],
  ["produccion", "Elegir el equipo e imprimir", "Contrastá la orden del pedido con el papel y la capacidad del equipo."],
  ["calidad", "Corregir un defecto de impresión", "Inspeccioná la copia, registrá el defecto y controlá la nueva tirada."],
  ["entrega", "Entregar en la sucursal", "Verificá destino, autorización y saldo antes de registrar la entrega física."],
  ["edicion", "Preparar el borrador de la vidriera", "Elegí la portada, la ficha y su referencia de precio en Página de la imprenta."],
  ["vista", "Comprobar el borrador en dos tamaños", "Comprobá cómo se ven las fotos, la descripción y la tarifa antes de que el propietario publique el borrador."],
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
