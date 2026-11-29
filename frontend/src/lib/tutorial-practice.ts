export const lessons = {
  cliente: [
    ["vidriera", "Elegir en la vidriera", "Explorá la oferta y elegí la ficha que querés cotizar."],
    ["acceso", "Entrar con una cuenta", "Probá el acceso de una persona que quiere hacer su primer pedido."],
    ["archivo", "Preparar el archivo", "Cargá el afiche de muestra y revisá su carilla antes de cotizar."],
    ["presupuesto", "Calcular el presupuesto", "Elegí las opciones de impresión y comprobá su importe."],
    ["pedido", "Decidir cómo seguir", "Podés guardar la preparación o confirmar el pedido de práctica."],
    ["seguimiento", "Seguir el trabajo", "Ubicá lo que guardaste y revisá qué pasaría después."],
  ],
  empleado: [
    ["sucursal", "Leer la bandeja", "Ubicá el trabajo de ejemplo en la sucursal."],
    ["archivo", "Revisar el archivo", "Comprobá el archivo que preparó el cliente."],
    ["cobro", "Revisar el cobro", "Identificá el pago y qué acciones te corresponden."],
    ["produccion", "Preparar la impresión", "Reconocé cómo se pasa un pedido a producción."],
    ["calidad", "Controlar la calidad", "Revisá el resultado antes de entregar."],
    ["entrega", "Entregar el pedido", "Comprobá el destino y la entrega del trabajo."],
    ["edicion", "Preparar la vidriera", "Elegí fotos, descripción y tarifa para el borrador de la imprenta."],
    ["vista", "Revisar el borrador", "Compará la vista privada en móvil y escritorio antes de dejarla lista."],
  ],
  propietario: [
    ["tablero", "Interpretar el tablero", "Ubicá las tareas y conocé las sucursales de la imprenta."],
    ["configuracion", "Revisar la configuración", "Revisá las condiciones con las que opera el local de práctica."],
    ["identidad", "Revisar la portada", "Comprobá la presentación y los datos de contacto que verán tus clientes."],
    ["catalogo", "Preparar el catálogo", "Revisá fichas, referencias de precio y orden de las secciones."],
    ["revision", "Comparar las versiones", "Contrastá la última publicación con el borrador preparado."],
    ["publicacion", "Publicar la vidriera", "Confirmá la versión que querés mostrar y abrí la portada de práctica."],
    ["tarifa", "Actualizar una tarifa", "Observá qué muestra la misma ficha al cambiar o retirar la tarifa base."],
    ["historial", "Consultar el historial", "Repasá los resultados del ejercicio y quién interviene en cada tarea."],
  ],
} as const;

export type PracticeRole = keyof typeof lessons;
export const roleTitles = {cliente: "Cliente", empleado: "Empleado", propietario: "Propietario"};
export const roleIntros = {
  cliente: "Entrá desde la vidriera, prepará tu archivo y seguí tu primer pedido.",
  empleado: "Acompañá un pedido de la sucursal y prepará la vidriera para su publicación.",
  propietario: "Recorré la configuración, publicá la vidriera y comprobá cómo se actualizan sus precios.",
};
export type PracticeState = {
  recorrido: PracticeRole;
  permisos: string[];
  estado: "NUEVO" | "ACTIVO" | "PAUSADO" | "COMPLETO";
  intento: number;
  revision: number;
  paso: string;
  completados: string[];
  elecciones: Record<string,string>;
};
export type ScenarioProps = Pick<PracticeState,"recorrido"|"permisos"|"paso"|"elecciones"> & {
  disabled: boolean;
  readOnly?: boolean;
  onChoice: (key:string,value:string) => void;
  onComplete: (choices?:Record<string,string>) => void;
};
const stringArray = (value:unknown): value is string[] => Array.isArray(value) && value.every(v => typeof v === "string");
export function isPracticeState(value:unknown): value is PracticeState {
  if (!value || typeof value !== "object") return false;
  const s = value as Partial<PracticeState>;
  if (!s.recorrido || !Object.hasOwn(lessons,s.recorrido)) return false;
  const steps = lessons[s.recorrido].map(([id]) => String(id));
  return typeof s.paso === "string" && steps.includes(s.paso)
    && Number.isSafeInteger(s.intento) && Number.isSafeInteger(s.revision)
    && ["NUEVO","ACTIVO","PAUSADO","COMPLETO"].includes(s.estado || "")
    && stringArray(s.permisos) && stringArray(s.completados) && s.completados.every(id=>steps.includes(id))
    && !!s.elecciones && typeof s.elecciones === "object" && !Array.isArray(s.elecciones)
    && Object.values(s.elecciones).every(v=>typeof v==="string");
}
