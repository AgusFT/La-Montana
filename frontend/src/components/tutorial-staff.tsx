"use client";

import {useState, type ReactNode} from "react";
import {permissionLabels, type Permission} from "@/lib/organization-types";
import {segment} from "@/lib/tutorial-segments";
import {money} from "@/lib/quote-types";
import {practicePrice} from "@/lib/tutorial-sample-rates";
import type {ScenarioProps} from "@/lib/tutorial-practice";
import "@/app/tutorial/staff.css";

type Choices = ScenarioProps["elecciones"];
type Option = readonly [string, string];
const descriptionOptions: readonly Option[] = [
  ["simple", "Una carilla en papel A4 estándar, impresa a simple faz."],
  ["rapida", "Copias para tus apuntes y documentos en blanco y negro."],
];
const altOptions: readonly Option[] = [
  ["muestras", "Muestras de impresión de Pliego Sur"],
  ["papeles", "Papeles y terminaciones disponibles en el taller"],
];
const coverOptions: readonly Option[] = [["taller", "Muestras del taller"], ["papel", "Papelería de la imprenta"]];
const photoOptions: readonly Option[] = [["impresos", "Muestra de impresos"], ["papel", "Muestra de papelería"]];
const photo = (key: string) => `/tutorial/${key}.webp`;
const optionLabel = (options: readonly Option[], value: string | undefined) =>
  (options.find(([key]) => key === value) ?? options[0])[1];

function instruction(hint?: string) {
  return hint ? {"data-practice-target": "", "data-practice-hint": hint} : {};
}

function Select({label, value, options, hint, onChange}: {
  label: string; value?: string; options: readonly Option[]; hint?: string; onChange: (value: string) => void;
}) {
  return <label className="staff-field"><span>{label}</span>
    <select value={value ?? ""} onChange={event => onChange(event.target.value)} {...instruction(hint)}>
      <option value="" disabled>Elegí una opción</option>
      {options.map(([key, text]) => <option key={key} value={key}>{text}</option>)}
    </select>
  </label>;
}

function Proceed({children, onClick, hint, disabled}: {children: ReactNode; onClick: () => void; hint?: string; disabled?: boolean}) {
  return <button type="button" className="staff-primary" onClick={onClick} disabled={disabled} {...instruction(hint)}>{children}</button>;
}

type WorkFact = readonly [label:string, value:string, explanation:string];

function Facts({rows}: {rows: readonly WorkFact[]}) {
  return <dl className="staff-facts">{rows.map(([label, value, explanation], index) =>
    <div key={label} {...segment("dato-"+(index+1),label,explanation)}><dt>{label}</dt><dd>{value}</dd></div>)}</dl>;
}

function Result({children, hint}: {children: ReactNode; hint?: string}) {
  return <p className="staff-result" role="status" {...instruction(hint)}>{children}</p>;
}

function SiteSample({choices: content, mobile, checked}: {choices: Choices; mobile: boolean; checked: boolean}) {
  const print = <div className="staff-site-item" key="impresion">
    <img src={photo(content.foto ?? "impresos")} alt={optionLabel(altOptions, content.alternativo)}/>
    <div><small>Servicio</small><strong>Impresiones en blanco y negro</strong><p>{optionLabel(descriptionOptions, content.descripcion)}</p>
      <span>A4 · Blanco y negro · Simple faz</span><b>{practicePrice(content.referencia ?? "a4")}</b></div>
  </div>;
  const leaflets = <div className="staff-site-item" key="folletos"><img src={photo("papel")} alt="Papelería impresa de muestra"/>
    <div><small>Producto</small><strong>Folletos</strong><p>Piezas a color para dar a conocer tu proyecto.</p>
      <b>{practicePrice(null)}</b></div></div>;
  return <div className={`staff-site${mobile ? " staff-site-phone" : ""}`} data-sample-version="borrador">
    <div className="staff-site-bar"><strong>Pliego Sur</strong><span>Borrador privado</span></div>
    <div className="staff-site-hero" data-guide-resume={checked || undefined} {...(checked
      ? segment("portada-movil","Compará la portada en los dos tamaños","Comprobá cómo se acomodan el **nombre de la imprenta** y la foto de portada al cambiar el ancho de pantalla.")
      : segment("portada","Revisá la portada en escritorio","Identificá **Pliego Sur** y la foto guardada como portada. El visitante las verá antes de llegar a las fichas."))}><div><span>Imprenta Pliego Sur</span><b>Tus ideas, en papel.</b></div>
      <img alt={optionLabel(coverOptions, content.portada)} src={photo(content.portada ?? "papel")}/></div>
    <p className="staff-site-contact">Contacto · Taller Centro · WhatsApp de muestra</p>
    <div className="staff-site-catalog" {...(checked
      ? segment("catalogo-movil","Compará las fichas del catálogo","Comprobá que cada **foto, descripción y precio** quede junto al nombre del producto o servicio en el ancho elegido.")
      : segment("catalogo","Qué se muestra en cada ficha","Buscá la **descripción y el precio** de Impresiones. Contrastalos con Folletos, que admite una consulta de precio."))}><h4>Nuestro catálogo</h4>{print}{leaflets}</div>
  </div>;
}

type WorkField = {
  key: string; label: string; options: readonly Option[]; correct: string; feedback: string;
};
type WorkStep = {
  path: string; title: string; intro: string; orientation: string; facts: readonly WorkFact[]; fields: WorkField[];
  action: string; result: string; readResult: string; receiver: string; other: string; handoff: string; permission?: Permission;
};

const workSteps: Record<string, WorkStep> = {
  sucursal: {
    path: "Operación → Tus sucursales activas → Ver sucursal", title: "Encontrá el pedido de Mara",
    intro: "Estás en el mostrador de Centro. Mara pregunta por su afiche, el pedido PED-024.",
    orientation: "Ubicá **Tus sucursales activas** en la ruta. Ahí empieza la búsqueda. En la consulta de Mara, **Centro** indica dónde buscar y **PED-024** identifica el trabajo.",
    facts: [["Sucursal asignada en el ejemplo", "Centro", "La sucursal **Centro** es el local que atiende a Mara. Tu cuenta muestra las sucursales asignadas a tu puesto."], ["Trabajo", "Encuentro de caminantes", "El nombre **Encuentro de caminantes** te ayuda a comprobar que el pedido PED-024 es el afiche correcto."]],
    fields: [
      {key:"sede",label:"Tus sucursales activas",options:[["centro","Centro · Ver sucursal"],["sur","Sur · Ver sucursal"]],correct:"centro",feedback:"El ejercicio transcurre en Centro. En la app tu cuenta muestra las sucursales que te asignaron."},
      {key:"pedidoBandeja",label:"Pedidos de esta sucursal",options:[["025","PED-025 · En producción · Talonarios"],["024","PED-024 · Pendiente de revisión · Afiche"]],correct:"024",feedback:"Comprobá el número y el título. Los talonarios ya están en producción."},
    ],
    action:"Abrir pedido",result:"Pedido PED-024 abierto · Pendiente de revisión. En el detalle podés consultar los archivos, pagos y estado.",
    readResult:"Buscá **Pendiente de revisión** junto al número del pedido. Significa que el equipo de Centro ya puede abrir los archivos para revisarlos.",
    receiver:"Personal asignado a Centro",other:"Visitante de la vidriera",handoff:"Mara consulta por **PED-024**. ¿Qué equipo puede buscarlo en la sucursal Centro?",
  },
  archivo: {
    path: "Operación → Pedido PED-024 → Correcciones", title:"Revisá el afiche original",
    intro:"El título del encuentro queda cortado en el borde derecho del PDF que envió Mara.",
    orientation:"Leé el problema que aparece en **Correcciones**. El título sale cortado en el archivo original. Ese detalle explica por qué el taller necesita una nueva versión.",
    facts:[["Trabajo cotizado","3 copias · A4 de 80 g/m² · Simple faz", "La orden indica **tres copias A4**. Leé el papel y las caras para identificar el trabajo afectado."],["Tipo de corrección","Archivo PDF", "El defecto está en el **archivo PDF**. La solicitud debe identificar la carilla para que Mara sepa qué volver a exportar."]],
    fields:[
      {key:"adjunto",label:"PDF que se debe corregir",options:[["orden","Orden de retiro"],["afiche","Afiche-original.pdf"]],correct:"afiche",feedback:"La corrección se vincula al PDF afectado. La orden de retiro corresponde a la entrega."},
      {key:"mensaje",label:"Mensaje para el cliente",options:[["interno","Dejar en bandeja de preimpresión"],["margen","¿Podés exportar el afiche con el título completo dentro del margen?"]],correct:"margen",feedback:"Mara necesita saber qué cambiar en su archivo. La bandeja es un dato del taller."},
      {key:"motivo",label:"Motivo interno",options:[["preimpresion","Preimpresión detectó texto fuera del área imprimible"],["entrega","Destinatario ausente en la entrega"]],correct:"preimpresion",feedback:"Dejá constancia del defecto observado en el PDF para quien continúe la revisión."},
    ],permission:"GESTIONAR_PEDIDOS",action:"Solicitar corrección",result:"Corrección solicitada. Mara ve el mensaje y el archivo observado. El motivo interno queda para el personal.",
    readResult:"Buscá **Corrección solicitada**. Mara recibe el mensaje y puede reemplazar el archivo. El **motivo interno** queda disponible para el taller.",
    receiver:"Personal que gestiona pedidos",other:"Personal de entrega",handoff:"El equipo que revise **PED-024** necesita el PDF y la ubicación del título cortado. ¿Quién puede solicitarle un reemplazo a Mara?",
  },
  respuesta: {
    path:"Operación → Pedido PED-024 → Correcciones",title:"Decidí si el archivo ya puede aprobarse",
    intro:"Mara reemplazó el PDF y confirmó el mismo precio y retiro. El pedido volvió a revisión.",
    orientation:"Buscá qué cambió en la respuesta de Mara. Hay un **PDF de reemplazo** para revisar. El precio y las condiciones de retiro siguen acordados.",
    facts:[["Respuesta del cliente","Reexporté el afiche con el título completo", "Mara informa que **reexportó el afiche**. Su mensaje orienta la revisión del archivo nuevo."],["Muestra corregida","Las tres copias conservan el tamaño A4 solicitado", "Las tres copias siguen siendo **A4**. Falta comprobar en la imagen que el título ahora entre en el margen."]],
    fields:[
      {key:"versionPdf",label:"Versión que vas a revisar",options:[["original","Afiche-original.pdf · observado"],["corregido","Afiche-corregido.pdf · respuesta del cliente"]],correct:"corregido",feedback:"Abrí la versión enviada en respuesta y verificá que resolvió la observación."},
      {key:"decisionPdf",label:"Decisión de revisión",options:[["retener","Volver a pedir el mismo cambio"],["aprobar","Aprobar el pedido con el PDF corregido"]],correct:"aprobar",feedback:"El título se ve completo y los datos coinciden. Revisá el nuevo PDF antes de aprobar."},
    ],permission:"GESTIONAR_PEDIDOS",action:"Guardar revisión del pedido",result:"Pedido aprobado con el archivo corregido. Ahora puede prepararse el trabajo de producción.",
    readResult:"Leé **Pedido aprobado** y comprobá a qué versión se refiere. Producción puede preparar la tirada con el archivo corregido.",
    receiver:"Personal que gestiona pedidos",other:"Responsable de reparto",handoff:"Mara envió un **PDF corregido**. ¿A quién le avisarías que ya puede volver a revisar el margen?",
  },
  cobro: {
    path:"Operación → Pedido PED-024 → Pagos",title:"Registrá el efectivo recibido",
    intro:"Mara ya pagó una seña por transferencia. Hoy vino al mostrador y entregó el resto en efectivo.",
    orientation:"Distinguí los dos movimientos que describe Mara. La **seña por transferencia** ya figura acreditada. El **efectivo de hoy** es el movimiento que falta registrar.",
    facts:[["Total del pedido",money("30")+" ARS", "Estos **$30 ARS** corresponden al pedido completo. Usá el total como punto de partida para leer los pagos."],["Seña acreditada",money("9")+" ARS", "Estos **$9 ARS** ya ingresaron por transferencia y reducen lo que falta cobrar."],["Efectivo recibido hoy",money("21")+" ARS", "De los $30 ARS, $9 ARS ya estaban acreditados. Hoy recibiste los **$21 ARS** del saldo. Ese es el nuevo cobro."]],
    fields:[
      {key:"medioCobro",label:"Medio de este cobro",options:[["transferencia","Transferencia"],["efectivo","Efectivo"]],correct:"efectivo",feedback:"La transferencia está acreditada. Hoy recibiste efectivo."},
      {key:"importeCobro",label:"Importe recibido",options:[["30","$30 ARS"],["9","$9 ARS"],["21","$21 ARS"]],correct:"21",feedback:"Restá la seña ya acreditada al total. El nuevo cobro corresponde a los $21 que recibiste."},
    ],permission:"REGISTRAR_COBRO",action:"Registrar efectivo",result:"Se acreditaron $21 ARS en efectivo. Pagos acreditados $30 ARS · saldo $0 ARS. El pedido conserva su estado operativo.",
    readResult:"Comprobá el **saldo de $0 ARS**. La seña y el nuevo cobro cubren los $30 ARS del pedido.",
    receiver:"Personal con permiso de registrar cobros",other:"Cliente del pedido",handoff:"Al derivar, informá la **seña acreditada** y el **efectivo recibido hoy**. ¿Quién puede registrar ese efectivo?",
  },
  produccion: {
    path:"Operación → Pedido PED-024 → Producción",title:"Prepará la tirada del afiche",
    intro:"El taller aprobó el PDF corregido. La orden ya está disponible para preparar la tirada del afiche.",
    orientation:"Fijate en **Producción** y en el estado del archivo. La aprobación habilita la impresión. La orden indica con qué papel y en qué cantidad se prepara.",
    facts:[["Archivo","Afiche-corregido.pdf", "La orden identifica **Afiche-corregido.pdf**. Usá la versión aprobada al elegir qué imprimir."],["Orden","3 copias · B/N · A4 de 80 g/m² · Simple faz", "El trabajo requiere **A4 de 80 g/m²**, blanco y negro y simple faz. El equipo debe admitir esa combinación."]],
    fields:[
      {key:"equipo",label:"Impresora o recurso manual",options:[["etiquetas","Etiquetadora · rollo de 62 mm"],["a4","Láser del taller · A4 de 80 g/m²"]],correct:"a4",feedback:"El afiche requiere hojas A4. El ancho de la etiquetadora admite únicamente etiquetas."},
      {key:"tirada",label:"Tirada para esta orden",options:[["una","1 copia A4"],["tres","3 copias A4"]],correct:"tres",feedback:"El pedido pide tres copias del mismo archivo, cada una de una carilla."},
    ],permission:"GESTIONAR_PRODUCCION",action:"Imprimir y registrar la tirada de muestra",result:"La tirada ficticia terminó con 3 copias. El trabajo pasó a control de calidad.",
    readResult:"Fijate en **3 copias** y en el destino de la tirada. Ahora control de calidad debe compararla con lo que pidió Mara.",
    receiver:"Personal de producción",other:"Cliente del pedido",handoff:"La **orden aprobada** identifica el archivo, el papel y la cantidad. ¿Qué equipo necesita esos datos para imprimir?",
  },
  calidad: {
    path:"Operación → Pedido PED-024 → Control de calidad",title:"Inspeccioná las tres copias",
    intro:"El PDF aprobado se ve completo. Dos copias salieron limpias y la tercera tiene una banda de tinta que tapa el título.",
    orientation:"Compará el **PDF aprobado** con la **tercera copia**. La banda solo aparece en el papel. Esa diferencia te ayuda a ubicar en qué etapa se produjo el defecto.",
    facts:[["Archivo aprobado","Título completo y legible", "El título se ve completo en el **PDF aprobado**. Es tu referencia para comparar las copias impresas."],["Defecto en papel","Banda de tinta en la tercera copia", "La **tercera copia** tiene una banda de tinta. Como el PDF se ve bien, la corrección corresponde a la impresión."]],
    fields:[
      {key:"accionCalidad",label:"Resultado de calidad",options:[["aprobar","Aprobar calidad"],["cliente","Pedir al cliente que cambie el PDF"],["reimpresion","Registrar incidencia para repetir el trabajo"]],correct:"reimpresion",feedback:"La banda apareció al imprimir. Repetí el trabajo afectado y revisá la nueva tirada antes de habilitar su entrega."},
      {key:"controlNuevo",label:"Resultado de la nueva inspección",options:[["antes","Aprobar basándome en la primera tirada"],["conforme","Comprobé cantidad, márgenes y legibilidad en la nueva tirada"]],correct:"conforme",feedback:"Compará la tirada nueva con la orden antes de aprobar la calidad."},
    ],permission:"CONTROLAR_CALIDAD",action:"Aprobar calidad de la nueva tirada",result:"Calidad aprobada. El pedido queda listo para entrega en Centro y conserva el registro de la incidencia.",
    readResult:"Buscá **Calidad aprobada**. La nueva tirada ya puede pasar a entrega y la incidencia sigue registrada en el pedido.",
    receiver:"Personal de control de calidad",other:"Cliente del pedido",handoff:"El **PDF está completo** y una copia tiene una banda de tinta. ¿Qué equipo debe evaluar esa diferencia?",
  },
  entrega: {
    path:"Operación → Pedido PED-024 → Logística y entrega",title:"Verificá el retiro de Mara",
    intro:"El pedido está listo para retirar en Centro. Una persona se presenta en el mostrador a buscar las copias de Mara.",
    orientation:"Leé **listo para retirar** como una etapa del pedido. Antes de entregar las copias se comprueban el lugar acordado, el saldo y la autorización de quien se presenta.",
    facts:[["Destino acordado","Sucursal Centro", "El pedido está listo para retirar en **Centro**. Comprobá que se entregue en el lugar acordado."],["Saldo pendiente","$0 ARS", "El **saldo de $0 ARS** indica que el total ya está acreditado. Ahora corresponde verificar quién retira."],["Verificación ficticia","Autorización de retiro disponible en mostrador", "En mostrador se comprueba la **autorización de retiro** y que corresponda al pedido PED-024."]],
    fields:[
      {key:"retiro",label:"Lugar de entrega",options:[["sur","Sucursal Sur"],["centro","Sucursal Centro"]],correct:"centro",feedback:"El pedido figura para retiro en Centro. Comprobá el destino antes de registrar una entrega física."},
      {key:"autorizacion",label:"Verificación del retiro",options:[["soloNombre","Me dijeron el nombre del pedido"],["validada","Verifiqué la autorización ficticia y que corresponde a PED-024"]],correct:"validada",feedback:"El nombre solo no alcanza para validar este retiro. Contrastá la autorización con el pedido."},
    ],permission:"GESTIONAR_ENTREGAS",action:"Registrar entrega física",result:"Entrega registrada en Centro. El detalle indica quién recibió el trabajo y el saldo sigue en cero.",
    readResult:"Buscá **Entrega registrada en Centro**. El detalle deja constancia de quién recibió el trabajo y cuánto quedó pendiente de pago.",
    receiver:"Personal de logística y entregas",other:"Personal de diseño",handoff:"El pedido está listo en **Centro** y hay una autorización de retiro. ¿Quién puede verificarla y registrar que entregó las copias?",
  },
};

function DocumentSample({cropped = false, resume}: {cropped?: boolean; resume?: boolean}) {
  return <figure className="staff-pdf" data-guide-resume={resume || undefined} {...segment("pdf",cropped ? "Inspeccioná el borde del título" : "Compará el PDF corregido",cropped ? "Seguí el **borde derecho** del afiche. El título quedó recortado. Indicá ese punto al cliente cuando solicites el reemplazo." : "Mirá el título completo de **Encuentro de caminantes** y el margen derecho. Esta es la nueva versión que vas a evaluar.")}>
    <div className={cropped ? "staff-pdf-crop" : undefined}><img src="/tutorial/practica.webp" alt={cropped ? "Afiche de muestra con el borde derecho del título recortado" : "Afiche corregido con el título Encuentro de caminantes completo"}/></div>
    <figcaption>{cropped ? "Original observado · página 1 de 1 · el borde derecho quedó afuera al exportar" : "Versión corregida · página 1 de 1 · A4"}</figcaption></figure>;
}

function EmployeeOrientation({permisos}: Pick<ScenarioProps,"permisos">) {
  const hasBranch = permisos.includes("SUCURSAL_ACTIVA");
  const enabled = Object.entries(permissionLabels).filter(([code]) => permisos.includes(code));
  const example = !hasBranch
    ? "Hoy me toca atender en Centro y no veo la sucursal en mi panel. ¿Podés revisar si está activa y asignada a mi cuenta? Mientras tanto, ¿quién puede atender la consulta por el pedido PED-024?"
    : !permisos.includes("ACREDITAR_PAGO")
      ? "En Centro, Mara trajo el comprobante de transferencia del pedido PED-024. En mi panel no figura «Acreditar pagos». ¿Quién puede verificarlo hoy? Voy a cubrir caja esta semana, ¿podés revisar si necesito ese permiso?"
      : "En Centro, la ficha de impresiones muestra una tarifa que el taller quiere actualizar. Ya revisé la referencia del borrador. ¿Podés comprobar el precio de A4 blanco y negro en Servicios y precios?";

  return <>
    <section className="staff-orientation" {...segment("rol","Qué lugar ocupás en el taller","Seguí el recorrido del pedido de **Mara**. El cliente encarga el trabajo, el personal lo atiende y el administrador organiza la operación. En este ejercicio vas a ver en qué momento te toca intervenir o pasar el pedido a otra persona.")}>
      <h3>De la cotización a la entrega</h3>
      <p><strong>Cliente.</strong> Mara prepara su archivo, acepta la cotización y confirma el pedido.</p>
      <p><strong>Empleado.</strong> Desde Operación y cobros, seguís el pedido en tu sucursal. Según tu puesto podés revisar el archivo, cobrar, imprimir, controlar la calidad o entregar.</p>
      <p><strong>Administrador.</strong> Define los servicios y precios del taller y asigna las sucursales y los permisos del personal.</p>
    </section>
    <section className="staff-orientation" {...segment("alcance","Cómo saber qué podés hacer con tu cuenta","En **Operación y cobros**, mirá primero **Tus sucursales activas** para saber dónde podés trabajar. Después leé **Permisos asignados** para saber qué podés hacer allí. Los permisos que ves en esta práctica corresponden a tu cuenta. Centro y el pedido de Mara son ejemplos.")}>
      <h3>Tu acceso operativo</h3>
      <p><strong>Tus sucursales activas.</strong> {hasBranch ? "Tenés acceso a una o más sucursales. En tu panel podés ver sus nombres y abrir la bandeja de cada una." : "Hoy tu cuenta no tiene una sucursal activa habilitada. Pedile al administrador que revise la sucursal y tu asignación."}</p>
      <p><strong>Permisos asignados.</strong> {hasBranch ? (enabled.length ? "Estas son las tareas habilitadas para tu cuenta en esas sucursales." : "Podés abrir la bandeja de tu sucursal. Tu cuenta todavía no tiene permisos operativos adicionales.") : "Las acciones sobre pedidos requieren una sucursal activa asignada. Mientras tanto, podés practicar cómo derivar cada tarea."}</p>
      {hasBranch && enabled.length > 0 && <ul aria-label="Tareas habilitadas para tu cuenta">{enabled.map(([code,label]) => <li key={code}>{label}</li>)}</ul>}
      <p>Registrar efectivo, acreditar una transferencia y registrar una devolución requieren permisos distintos. Entregar un pedido y cerrarlo también.</p>
    </section>
    <section className="staff-orientation" {...segment("administracion","Cuándo interviene el administrador","Preguntate qué hace falta cambiar. Si hay que **continuar un pedido**, buscá a alguien habilitado en esa sucursal. Si hace falta **cambiar tu acceso o una regla del taller**, hablá con el administrador.")}>
      <h3>A quién pedirle ayuda</h3>
      <p><strong>Un pedido puntual.</strong> Si estás en mostrador y falta acreditar una transferencia, pasale el pedido a quien tenga «Acreditar pagos» en esa sucursal. Si no sabés quién está de turno, consultale al administrador.</p>
      <p><strong>Tu puesto o sucursal.</strong> Si empezás a cubrir caja o a trabajar en otro local, pedile al administrador que revise tu ficha en Administración → Empleados. Indicá la tarea y la sucursal que necesitás.</p>
      <p><strong>Una decisión del taller.</strong> Pedile a Administración los cambios de tarifas, horarios o medios de pago. En Editar página web podés preparar fotos y fichas del borrador. Para que se vean en la vidriera pública, pedile al propietario que lo revise y publique.</p>
    </section>
    <section className="staff-orientation" {...segment("consulta-admin","Cómo explicarle lo que necesitás","Leé este ejemplo como si fueras a comunicárselo al administrador por el **canal habitual del taller**. Ubicá la **sucursal**, explicá la **tarea** y qué verificaste en tu panel. Cuando se trate de un pedido, incluí su número para que puedan encontrarlo.")}>
      <h3>Un ejemplo de consulta</h3>
      <blockquote>{example}</blockquote>
      <p>Después de un cambio de acceso, volvé a abrir Operación y cobros y comprobá la sucursal y los permisos que figuran en tu panel.</p>
    </section>
  </>;
}

function EmployeeWork({paso, elecciones, permisos, onChoice, onComplete}: ScenarioProps) {
  const task = workSteps[paso];
  const hasBranch = permisos.includes("SUCURSAL_ACTIVA");
  const operational = hasBranch && (!task.permission || permisos.includes(task.permission));
  const referral = "deriva-" + paso;
  const done = elecciones[paso] === "hecho";
  const incident = elecciones.incidencia === "registrada";
  const firstMissing = task.fields.find(field => elecciones[field.key] !== field.correct);
  const ready = !firstMissing;
  const referralReady = elecciones[referral] === "responsable";
  const choosingPdf = paso === "respuesta" && elecciones.versionPdf !== "corregido";
  const recordingIncident = paso === "calidad" && !incident;
  const entered = task.fields.some(field=>!!elecciones[field.key]);
  const resumeOperation = entered && !(paso === "respuesta" && !elecciones.decisionPdf) && !(paso === "calidad" && incident && !elecciones.controlNuevo);
  const choose = (field: WorkField) => <div className="staff-work-field" key={field.key}>
    <Select label={field.label} value={elecciones[field.key]} options={field.options}
      hint={firstMissing === field ? (elecciones[field.key] ? field.feedback : "Completá «"+field.label+"» con los datos del pedido.") : undefined}
      onChange={value => onChoice(field.key, value)}/>
    {elecciones[field.key] && elecciones[field.key] !== field.correct && <p role="status" className="staff-note">{field.feedback}</p>}
  </div>;
  return <section className="staff-work">
    {paso === "sucursal" && <EmployeeOrientation permisos={permisos}/>}
    <div className="staff-segment" {...segment("contexto",operational ? "Dónde estás y qué vas a revisar" : "Qué información vas a derivar",task.orientation)}>
      <p className="staff-path">{task.path}</p><h3>{operational ? task.title : "Una consulta para el equipo autorizado"}</h3><p>{task.intro}</p>
      {operational && task.permission && <p>Con el permiso <strong>{permissionLabels[task.permission]}</strong> podés realizar esta tarea en las sucursales que tenés asignadas.</p>}
    </div>
    <Facts rows={task.facts}/>
    {!operational ? <div className="staff-segment" data-guide-resume={!!elecciones[referral] || undefined} {...segment("derivacion","Derivá el trabajo",task.handoff+" Elegí el equipo y confirmá la derivación.","accion")}>
      <p>{!hasBranch ? "Tu cuenta no tiene una sucursal activa habilitada. Pedile al administrador que revise tu asignación si te toca trabajar en este local." : task.permission && <>Tu cuenta no tiene el permiso <strong>{permissionLabels[task.permission]}</strong>. Si esta tarea forma parte de tu puesto, pedile al administrador que revise ese permiso en tu ficha.</>}</p>
      <p>Para que Mara pueda continuar hoy, pasale el número <strong>PED-024</strong> y los datos que acabás de revisar a una persona habilitada en Centro.</p>
      <Select label="¿A quién le corresponde este paso?" options={[["otro",task.other],["responsable",task.receiver]]}
        hint={!referralReady ? "Elegí el equipo autorizado para completar esta tarea." : undefined} value={elecciones[referral]} onChange={v=>onChoice(referral,v)}/>
      {elecciones[referral] === "otro" && <Result>Revisá qué permiso requiere esta tarea y a qué equipo pertenece.</Result>}
      <Proceed disabled={!referralReady} hint={referralReady ? "Confirmá la derivación con los datos del pedido." : undefined} onClick={()=>onComplete({[paso]:"explicado"})}>Confirmar derivación</Proceed>
    </div> : done ? <div className="staff-segment" data-guide-resume {...segment("resultado","Comprobá el resultado",task.readResult)}>
      <Result>{task.result}</Result><button type="button" className="staff-primary" data-guide-next onClick={() => onComplete()}>Continuar</button>
    </div> : <>
      {paso === "archivo" && <DocumentSample cropped/>}
      {paso === "respuesta" && !choosingPdf && <DocumentSample resume={!elecciones.decisionPdf}/>}
      {paso === "calidad" && incident && <div data-guide-resume={!elecciones.controlNuevo || undefined} {...segment("inspeccion","Inspeccioná la nueva tirada","Comprobá que las **tres copias nuevas** tengan márgenes completos y texto legible. Esta nueva inspección determina si se puede entregar el pedido.")}>
        <Result>Incidencia registrada. Producción repitió la tirada del ejemplo. La nueva muestra tiene tres afiches sin bandas, con el título completo.</Result>
      </div>}
      <div className="staff-segment" data-guide-resume={resumeOperation || undefined}
        {...(choosingPdf ? segment("seleccionar-archivo","Elegí la versión que respondió el cliente","Abrí **Afiche-corregido.pdf** para ver qué cambió en el margen. Después vas a registrar tu decisión.","accion")
          : recordingIncident ? segment("incidencia","Registrá el defecto","Elegí cómo tratar la **banda de tinta** y registrá la incidencia para que producción repita la tirada.","accion")
          : segment("operacion",task.action,"Usá los datos revisados para completar los campos. Cuando estés conforme, elegí **"+task.action+"**.","accion"))}>
        {task.fields.map((field, index) => {
          if (paso === "sucursal" && index === 1 && elecciones.sede !== "centro") return null;
          if (choosingPdf && index === 1) return null;
          if (paso === "calidad" && (index === 0 ? incident : !incident)) return null;
          return choose(field);
        })}
        {recordingIncident
          ? <Proceed disabled={elecciones.accionCalidad !== "reimpresion"} hint={elecciones.accionCalidad === "reimpresion" ? "Registrá el defecto observado para comenzar la repetición." : undefined} onClick={()=>onChoice("incidencia","registrada")}>Registrar incidencia y repetir la tirada</Proceed>
          : !choosingPdf && <Proceed disabled={!ready} hint={ready ? "Revisá los campos y elegí «"+task.action+"»." : undefined}
            onClick={() => onChoice(paso, "hecho")}>{task.action}</Proceed>}
      </div>
    </>}
  </section>;
}

function EmployeeEditing({elecciones: choices, onChoice, onComplete}: ScenarioProps) {
  const items = [
    {key: "portada", label: "Imagen de portada", options: coverOptions},
    {key: "foto", label: "Foto de la ficha", options: photoOptions},
    {key: "descripcion", label: "Descripción breve", options: descriptionOptions},
    {key: "alternativo", label: "Texto alternativo de la foto", options: altOptions},
    {key: "referencia", label: "Tarifa base vinculada", options: [["a4", "A4 blanco y negro · Simple faz"], ["ninguna", "Sin tarifa de referencia"]] as const},
  ];
  const missing = items.find(item => !choices[item.key]);
  const started = items.some(item=>!!choices[item.key]);
  const field = ({key,label,options}: typeof items[number]) => <Select key={key} label={label} value={choices[key]} options={options}
    hint={missing?.key === key ? `Elegí una opción en «${label}».` : undefined} onChange={value => onChoice(key, value)}/>;
  const photos = !choices.portada || !choices.foto;
  const copy = !choices.descripcion || !choices.alternativo;
  return <section><div className="staff-segment" {...segment("borrador","Tu trabajo queda en un borrador","En **Página de la imprenta** vas a preparar material que el propietario podrá revisar y publicar. La portada identifica el taller y cada ficha presenta una oferta.")}><p className="staff-path">Operación → Página de la imprenta → Borrador</p><h3>Editar la ficha de impresiones</h3><p>Usá los materiales de la biblioteca del taller para preparar la portada y la ficha.</p></div>
    <div className="staff-segment" data-guide-resume={started && photos || undefined} {...segment("fotos","Elegí las dos imágenes",photos ? "Seleccioná una foto de **portada** y otra para la **ficha de impresión**. Podés ver las dos muestras debajo de los campos." : "Ya elegiste la **portada** y la imagen de la **ficha**. Comprobá cuál aparecerá en cada lugar.",photos ? "accion" : "lectura")}>
    <div className="staff-fields">{items.slice(0,2).map(field)}</div>
    <div className="staff-media-pair">{[[choices.portada ?? "taller", "Portada"], [choices.foto ?? "impresos", "Ficha"]].map(([key, label]) =>
      <figure key={label}><img src={photo(key)} alt={label === "Ficha" ? optionLabel(altOptions, choices.alternativo) : optionLabel(coverOptions, choices.portada)}/><figcaption>{label}</figcaption></figure>)}</div></div>
    <div className="staff-fields" data-guide-resume={started && !photos && copy || undefined} {...segment("ficha","Describí el servicio y la imagen","La **descripción breve** explica qué se ofrece. El **texto alternativo** describe lo que se ve en la foto para quien usa un lector de pantalla.",copy ? "accion" : "lectura")}>{items.slice(2,4).map(field)}</div>
    <div className="staff-segment" data-guide-resume={started && !photos && !copy && !choices.referencia || undefined} {...segment("referencia","De dónde sale el precio","Elegí la **tarifa base** que corresponde al servicio. La ficha mostrará ese valor como precio de partida. Sin referencia ofrecerá consultar el precio.",!choices.referencia ? "accion" : "lectura")}>
      {field(items[4])}<p className="staff-note">Precio en la ficha · <strong>{practicePrice(choices.referencia ?? "", undefined)}</strong></p>
      <p>Acá elegís una tarifa existente. Si el importe necesita cambiar, indicá al administrador el servicio y la variante para que los revise en Servicios y precios.</p>
    </div>
    <div className="staff-segment" data-guide-resume={!missing || undefined} {...segment("guardar","Guardá el borrador del taller","Ya preparaste la ficha. **Guardar borrador de práctica** deja los cambios listos para revisar cómo se verán en escritorio y móvil.","accion")}>
      <Proceed disabled={!!missing} onClick={() => onComplete()}>Guardar borrador de práctica</Proceed>
    </div>
  </section>;
}

function EmployeePreview({elecciones, onChoice, onComplete}: ScenarioProps) {
  const checkedMobile = elecciones.vista === "ambas";
  const [mobile, setMobile] = useState(checkedMobile);
  const sizes = <div className="staff-tabs" role="group" aria-label="Tamaño de vista previa">
      <button type="button" aria-pressed={!mobile} onClick={() => setMobile(false)}>Escritorio</button>
      <button type="button" aria-pressed={mobile}
        data-guide-control onClick={() => {setMobile(true); if (!checkedMobile) onChoice("vista","ambas");}}>Móvil</button></div>;
  return <section><div className="staff-segment" {...segment("borrador","La vista previa es privada","Los datos que ves pertenecen al **borrador** de la vidriera. El propietario puede revisarlo antes de publicar.")}><p className="staff-path">Página de la imprenta → Vista previa</p><h3>Vista previa privada</h3><p>El borrador guardado ya está disponible para el propietario. Comprobá la presentación en ambos tamaños antes de terminar.</p></div>
    <SiteSample choices={elecciones} mobile={mobile} checked={checkedMobile}/>
    <div className="staff-segment" {...(!checkedMobile ? segment("tamano","Probá la pantalla del teléfono","Elegí **Móvil** para ver qué cambia al reducir el ancho de la portada y las fichas.","accion")
      : segment("entregar","Dejá el borrador listo para publicar","Revisaste los dos tamaños. **Dejar listo para el propietario** completa tu revisión. El propietario decide cuándo publicar los cambios.","accion"))}>
      {sizes}
      <Proceed disabled={!checkedMobile} hint={checkedMobile ? "La decisión final de publicación queda en manos del propietario." : undefined}
        onClick={() => onComplete({vista: "ambas"})}>Dejar listo para el propietario</Proceed>
    </div>
  </section>;
}

export function StaffScenario(props: ScenarioProps) {
  let scenario: ReactNode;
  if (props.recorrido === "empleado") {
    if (props.paso === "edicion") scenario = <EmployeeEditing {...props}/>;
    else if (props.paso === "vista") scenario = <EmployeePreview {...props}/>;
    else if (Object.hasOwn(workSteps, props.paso)) scenario = <EmployeeWork {...props}/>;
  }
  return <fieldset key={props.recorrido + "/" + props.paso} className="staff-scenario" disabled={props.disabled} aria-label="Práctica del personal">
    {scenario ?? <p>No se pudo abrir esta etapa del tutorial.</p>}
  </fieldset>;
}
