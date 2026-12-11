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
  ["muestras", "Muestras de impresión de Imprenta Ejemplo"],
  ["papeles", "Papeles y terminaciones de la imprenta"],
];
const coverOptions: readonly Option[] = [["taller", "Muestras de impresión"], ["papel", "Papelería de la imprenta"]];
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
    <div className="staff-site-bar"><strong>Imprenta Ejemplo</strong><span>Borrador de práctica</span></div>
    <div className="staff-site-hero" data-guide-resume={checked || undefined} {...(checked
      ? segment("portada-movil","Compará la portada en los dos tamaños","Comprobá cómo se acomodan el **nombre de la imprenta** y la foto de portada al cambiar el ancho de pantalla.")
      : segment("portada","Revisá la portada en escritorio","Identificá **Imprenta Ejemplo** y la foto guardada como portada. El visitante las verá antes de llegar a las fichas."))}><div><span>Imprenta Ejemplo</span><b>Tus ideas, en papel.</b></div>
      <img alt={optionLabel(coverOptions, content.portada)} src={photo(content.portada ?? "papel")}/></div>
    <p className="staff-site-contact">Contacto de ejemplo · Sucursal Centro · WhatsApp de muestra</p>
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
    intro: "En la imprenta ficticia Imprenta Ejemplo, Mara consulta por su afiche. Centro es la sucursal del ejemplo y PED-024 es su número de pedido.",
    orientation: "Ubicá **Tus sucursales activas** en la ruta. Ahí empieza la búsqueda. En la consulta de Mara, **Centro** indica dónde buscar y **PED-024** identifica el trabajo.",
    facts: [["Sucursal asignada en el ejemplo", "Centro", "Buscá **Centro** en la bandeja del ejercicio. Es la sucursal elegida para el pedido de Mara."], ["Trabajo", "Encuentro de caminantes", "El nombre **Encuentro de caminantes** te ayuda a comprobar que el pedido PED-024 es el afiche correcto."]],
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
    orientation:"Leé el problema que aparece en **Correcciones**. El título sale cortado en el archivo original. La imprenta necesita una versión que conserve el título completo.",
    facts:[["Trabajo cotizado","3 copias · A4 de 80 g/m² · Simple faz", "La orden indica **tres copias A4**. Leé el papel y las caras para identificar el trabajo afectado."],["Tipo de corrección","Archivo PDF", "El defecto está en el **archivo PDF**. La solicitud debe identificar la carilla para que Mara sepa qué volver a exportar."]],
    fields:[
      {key:"adjunto",label:"PDF que se debe corregir",options:[["orden","Orden de retiro"],["afiche","Afiche-original.pdf"]],correct:"afiche",feedback:"La corrección se vincula al PDF afectado. La orden de retiro corresponde a la entrega."},
      {key:"mensaje",label:"Mensaje para el cliente",options:[["interno","Dejar en bandeja de preimpresión"],["margen","¿Podés exportar el afiche con el título completo dentro del margen?"]],correct:"margen",feedback:"Mara necesita saber qué cambiar en su archivo. La bandeja de preimpresión es una referencia para el personal."},
      {key:"motivo",label:"Motivo interno",options:[["preimpresion","Preimpresión detectó texto fuera del área imprimible"],["entrega","Destinatario ausente en la entrega"]],correct:"preimpresion",feedback:"Dejá constancia del defecto observado en el PDF para quien continúe la revisión."},
    ],permission:"GESTIONAR_PEDIDOS",action:"Solicitar corrección",result:"Corrección solicitada. Mara ve el mensaje y el archivo observado. El motivo interno queda para el personal.",
    readResult:"Buscá **Corrección solicitada**. Mara recibe el mensaje y puede reemplazar el archivo. El **motivo interno** queda disponible para el personal de la imprenta.",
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
    facts:[["Total del pedido",money("30")+" ARS", "Estos **$30 ARS** corresponden al pedido completo. Usá el total como punto de partida para leer los pagos."],["Seña acreditada",money("9")+" ARS", "Estos **$9 ARS** ya ingresaron por transferencia y reducen lo que falta cobrar."],["Efectivo recibido hoy",money("21")+" ARS", "En este ejemplo, de los $30 ARS ya se acreditaron $9 ARS. El cobro que vas a practicar corresponde a los **$21 ARS** del saldo."]],
    fields:[
      {key:"medioCobro",label:"Medio de este cobro",options:[["transferencia","Transferencia"],["efectivo","Efectivo"]],correct:"efectivo",feedback:"La transferencia ya figura acreditada en el pedido de práctica. Mara paga el saldo en efectivo."},
      {key:"importeCobro",label:"Importe recibido",options:[["30","$30 ARS"],["9","$9 ARS"],["21","$21 ARS"]],correct:"21",feedback:"Restá la seña ya acreditada al total. El nuevo cobro corresponde a los $21 que recibiste."},
    ],permission:"REGISTRAR_COBRO",action:"Registrar efectivo",result:"Se acreditaron $21 ARS en efectivo. Pagos acreditados $30 ARS · saldo $0 ARS. El pedido conserva su estado operativo.",
    readResult:"Comprobá el **saldo de $0 ARS**. La seña y el nuevo cobro cubren los $30 ARS del pedido.",
    receiver:"Personal con permiso de registrar cobros",other:"Cliente del pedido",handoff:"Mara ya pagó la **seña** y hoy trajo el **saldo en efectivo**. ¿Quién puede registrar ese cobro?",
  },
  produccion: {
    path:"Operación → Pedido PED-024 → Producción",title:"Prepará la tirada del afiche",
    intro:"En este pedido de práctica, la imprenta ya aprobó el PDF corregido. La orden ya está disponible para preparar la tirada del afiche.",
    orientation:"Fijate en **Producción** y en el estado del archivo. La aprobación y la cobertura de pago habilitan el trabajo. Abrí **Preparar producción**, elegí la impresora vinculada y confirmá **Enviar a imprimir** para usar el PDF y las opciones del pedido. Si ya imprimiste fuera del sistema, elegí **Registrar impresión manual** y **Registrar impresión realizada**: el motivo es opcional, no se elige impresora, no se envía el PDF ni se descuenta papel. Queda terminado y pendiente de **Controlar calidad**. **Volver** o **Escape** cierran la preparación sin enviar. **Finalizado según la cola** exige revisar las hojas antes de aprobar calidad. Si el resultado es desconocido, verificá la cola y las hojas antes de registrar el resultado; no reenvíes a ciegas. Esta práctica no envía trabajos físicos.",
    facts:[["Archivo","Afiche-corregido.pdf", "La orden identifica **Afiche-corregido.pdf**. Usá la versión aprobada al elegir qué imprimir."],["Orden","3 copias · B/N · A4 de 80 g/m² · Simple faz", "El trabajo requiere **A4 de 80 g/m²**, blanco y negro y simple faz. El equipo debe admitir esa combinación y estar disponible en Centro, la planta asignada."]],
    fields:[
      {key:"equipo",label:"Impresora de la planta Centro",options:[["etiquetas","Etiquetadora de Centro · rollo de 62 mm"],["a4","Láser de Centro disponible · A4 de 80 g/m²"]],correct:"a4",feedback:"El afiche requiere hojas A4. El ancho de la etiquetadora admite únicamente etiquetas."},
      {key:"tirada",label:"Tirada para esta orden",options:[["una","1 copia A4"],["tres","3 copias A4"]],correct:"tres",feedback:"El pedido pide tres copias del mismo archivo, cada una de una carilla."},
    ],permission:"GESTIONAR_PRODUCCION",action:"Simular la tirada de muestra",result:"La tirada ficticia terminó con 3 copias. El trabajo pasó a control de calidad.",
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
    orientation:"Leé **listo para retirar** como una etapa del pedido. Antes de entregar las copias se comprueban el lugar acordado, el saldo y el código de quien se presenta.",
    facts:[["Destino acordado","Sucursal Centro", "El pedido está listo para retirar en **Centro**. Comprobá que se entregue en el lugar acordado."],["Saldo pendiente","$0 ARS", "El **saldo de $0 ARS** indica que el total ya está acreditado. Ahora corresponde verificar quién retira."],["Verificación ficticia","Código de retiro ABCD2345 presentado en mostrador", "En mostrador se comprueba el **código de retiro** y que corresponda al pedido PED-024."]],
    fields:[
      {key:"retiro",label:"Lugar de entrega",options:[["sur","Sucursal Sur"],["centro","Sucursal Centro"]],correct:"centro",feedback:"El pedido figura para retiro en Centro. Comprobá el destino antes de registrar una entrega física."},
      {key:"autorizacion",label:"Verificación del retiro",options:[["soloNombre","Me dijeron el nombre del pedido"],["validada","Validé el código ficticio ABCD2345 para PED-024"]],correct:"validada",feedback:"El nombre solo no alcanza para validar este retiro. Validá el código del pedido. El nombre no lo reemplaza."},
    ],permission:"GESTIONAR_ENTREGAS",action:"Registrar entrega física",result:"Entrega registrada en Centro. El detalle indica la recepción del trabajo y el saldo sigue en cero.",
    readResult:"Buscá **Entrega registrada en Centro**. El detalle deja constancia de la recepción del trabajo y cuánto quedó pendiente de pago.",
    receiver:"Personal de logística y entregas",other:"Personal de diseño",handoff:"El pedido está listo en **Centro** y se presenta el código de retiro. ¿Quién puede verificarlo y registrar que entregó las copias?",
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
    ? "Hoy me toca atender en Centro y esa sucursal no aparece en mi panel. ¿Podés revisar mi asignación? Mara está esperando por el pedido PED-024."
    : !permisos.includes("ACREDITAR_PAGO")
      ? "Mara trajo el comprobante del pedido PED-024 a Centro. Mi cuenta no tiene «Acreditar pagos». ¿Quién lo puede revisar hoy? Esta semana me toca cubrir caja. ¿Voy a necesitar ese permiso?"
      : "En la ficha de impresiones de Centro todavía veo el precio anterior de A4 en blanco y negro. Revisé la variante y es la correcta. ¿Podés mirar la tarifa en Servicios y precios?";

  return <>
    <section className="staff-orientation" {...segment("rol","Tu rol dentro del sistema","Entraste a La Montaña como **empleado**. El Administrador te asigna las sucursales y los permisos que necesitás para tu puesto. Primero vas a ver qué está habilitado en **tu cuenta**. Después vas a practicar con un pedido ficticio.")}>
      <h3>Quién hace qué en la imprenta</h3>
      <p><strong>Cliente.</strong> Prepara su archivo, acepta la cotización y confirma el pedido.</p>
      <p><strong>Empleado.</strong> Desde Operación y cobros, seguís el pedido en tu sucursal. Según tu puesto podés revisar el archivo, cobrar, imprimir, controlar la calidad o entregar.</p>
      <p><strong>Administrador.</strong> Define los servicios y precios de la imprenta y asigna las sucursales y los permisos de cada cuenta.</p>
    </section>
    <section className="staff-orientation" {...segment("alcance","Cómo saber qué podés hacer con tu cuenta","Este panel usa los **permisos reales de la cuenta con la que ingresaste**. En **Operación y cobros** podés consultar los nombres de tus sucursales activas y las tareas habilitadas.")}>
      <h3>Acceso actual de tu cuenta</h3>
      <p><strong>Tus sucursales activas.</strong> {hasBranch ? "Tenés acceso a una o más sucursales. En tu panel podés ver sus nombres y abrir la bandeja de cada una." : "Hoy tu cuenta no tiene una sucursal activa habilitada. Si necesitás operar en una sucursal, hablá con el Administrador para que revise tu asignación."}</p>
      <p><strong>Permisos asignados.</strong> {hasBranch ? (enabled.length ? "Estas son las tareas habilitadas para tu cuenta en esas sucursales." : "Podés abrir la bandeja de tu sucursal. Tu cuenta todavía no tiene permisos operativos adicionales.") : "Las acciones sobre pedidos requieren una sucursal activa asignada. En estos ejercicios vas a identificar quién puede atender cada tarea."}</p>
      {hasBranch && enabled.length > 0 && <ul aria-label="Tareas habilitadas para tu cuenta">{enabled.map(([code,label]) => <li key={code}>{label}</li>)}</ul>}
      <p>Registrar efectivo, acreditar una transferencia y registrar una devolución requieren permisos distintos. Entregar un pedido y cerrarlo también.</p>
    </section>
    <section className="staff-orientation" {...segment("administracion","Cuándo interviene el Administrador","Si un **pedido** necesita atención ahora, podés consultar a un compañero habilitado en esa sucursal. Si lo que necesitás es **un permiso para tu puesto**, hablá con el Administrador para que revise tu cuenta.")}>
      <h3>A quién pedirle ayuda en tu empresa</h3>
      <p><strong>Un pedido puntual.</strong> Si estás en mostrador y falta acreditar una transferencia, decile el número de pedido a un compañero que tenga el permiso «Acreditar pagos» en esa sucursal. Si no sabés quién puede hacerlo, preguntale al Administrador.</p>
      <p><strong>Tu puesto o sucursal.</strong> Si empezás a cubrir caja o a trabajar en otro local, contale al Administrador qué tarea te toca y en qué sucursal. Con esos datos puede revisar tu ficha en Administración → Usuarios.</p>
      <p><strong>Una decisión de la empresa.</strong> Si detectás una tarifa desactualizada o un cambio de horarios o de medios de pago, conversalo con el Administrador. En la vidriera podés preparar las fotos y las fichas. El propietario revisa el borrador y decide cuándo publicarlo.</p>
    </section>
    <section className="staff-orientation" {...segment("consulta-admin","Cómo plantearle una consulta al Administrador","Hablá directamente con el **Administrador**, como acostumbran en tu empresa. Esa conversación ocurre **fuera de La Montaña**. Leé la conversación de ejemplo. Los nombres, los pedidos y los precios de la práctica son ficticios.")}>
      <h3>Ejemplo de conversación con el Administrador</h3>
      <blockquote>{example}</blockquote>
      <p>Si el Administrador cambia tu acceso, volvé a Operación y cobros. En «Tus sucursales activas» y «Permisos asignados» podés comprobar qué quedó habilitado.</p>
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
    <div className="staff-segment" {...segment("contexto",operational ? "Dónde estás y qué vas a revisar" : "Qué necesita saber quien atienda este pedido",task.orientation)}>
      <p className="staff-path">Caso ficticio · {task.path}</p><h3>{operational ? task.title : "El pedido que necesita atención"}</h3><p>{task.intro}</p>
      {operational && task.permission && <p>Con el permiso <strong>{permissionLabels[task.permission]}</strong> podés realizar esta tarea en las sucursales que tenés asignadas.</p>}
    </div>
    <Facts rows={task.facts}/>
    {!operational ? <div className="staff-segment" data-guide-resume={!!elecciones[referral] || undefined} {...segment("derivacion","Reconocé quién puede hacer esta tarea",task.handoff+" Elegí tu respuesta para completar el ejercicio.","accion")}>
      <p>{!hasBranch ? "Tu cuenta no tiene una sucursal activa habilitada. Si necesitás atender pedidos en tu empresa, hablá con el Administrador para que revise tu asignación." : task.permission && <>Tu cuenta no tiene el permiso <strong>{permissionLabels[task.permission]}</strong>. Si esta tarea forma parte de tu puesto, explicale al Administrador por qué necesitás ese permiso.</>}</p>
      <p>En el ejercicio, Mara necesita ayuda con el pedido ficticio <strong>PED-024</strong> en la sucursal Centro. Usá los datos del caso para elegir quién podría atenderla.</p>
      <Select label="¿A quién le corresponde este paso?" options={[["otro",task.other],["responsable",task.receiver]]}
        hint={!referralReady ? "Elegí el equipo autorizado para completar esta tarea." : undefined} value={elecciones[referral]} onChange={v=>onChoice(referral,v)}/>
      {elecciones[referral] === "otro" && <Result>Revisá qué permiso requiere esta tarea y a qué equipo pertenece.</Result>}
      <Proceed disabled={!referralReady} hint={referralReady ? "Ya identificaste quién puede atender este pedido. Completá el ejercicio para continuar." : undefined} onClick={()=>onComplete({[paso]:"explicado"})}>Completar el ejercicio</Proceed>
    </div> : done ? <div className="staff-segment" data-guide-resume {...segment("resultado","Comprobá el resultado del ejercicio",task.readResult)}>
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
          : segment("operacion",task.action,"Completá los campos con los datos del pedido de práctica. Cuando estés conforme, elegí **"+task.action+"**.","accion"))}>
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
  return <section><div className="staff-segment" {...segment("borrador","Tu trabajo queda en un borrador","Vas a preparar la **vidriera ficticia de Imprenta Ejemplo**. La portada presenta la imprenta y cada ficha describe un producto o un servicio. Los cambios de este ejercicio se guardan en tu práctica.")}><p className="staff-path">Operación → Página de la imprenta → Borrador</p><h3>Ficha de práctica de Imprenta Ejemplo</h3><p>Elegí imágenes de muestra para la portada y la ficha de impresiones.</p></div>
    <div className="staff-segment" data-guide-resume={started && photos || undefined} {...segment("fotos","Elegí las dos imágenes",photos ? "Seleccioná una foto de **portada** y otra para la **ficha de impresión**. Podés ver las dos muestras debajo de los campos." : "Ya elegiste la **portada** y la imagen de la **ficha**. Comprobá cuál aparecerá en cada lugar.",photos ? "accion" : "lectura")}>
    <div className="staff-fields">{items.slice(0,2).map(field)}</div>
    <div className="staff-media-pair">{[[choices.portada ?? "taller", "Portada"], [choices.foto ?? "impresos", "Ficha"]].map(([key, label]) =>
      <figure key={label}><img src={photo(key)} alt={label === "Ficha" ? optionLabel(altOptions, choices.alternativo) : optionLabel(coverOptions, choices.portada)}/><figcaption>{label}</figcaption></figure>)}</div></div>
    <div className="staff-fields" data-guide-resume={started && !photos && copy || undefined} {...segment("ficha","Describí el servicio y la imagen","La **descripción breve** explica qué se ofrece. El **texto alternativo** describe lo que se ve en la foto para quien usa un lector de pantalla.",copy ? "accion" : "lectura")}>{items.slice(2,4).map(field)}</div>
    <div className="staff-segment" data-guide-resume={started && !photos && !copy && !choices.referencia || undefined} {...segment("referencia","De dónde sale el precio","Elegí la **tarifa base** que corresponde al servicio. La ficha mostrará ese valor como precio de partida. Sin referencia ofrecerá consultar el precio.",!choices.referencia ? "accion" : "lectura")}>
      {field(items[4])}<p className="staff-note">Precio en la ficha · <strong>{practicePrice(choices.referencia ?? "", undefined)}</strong></p>
      <p>En el ejercicio elegís una tarifa de muestra. Si en tu empresa hace falta cambiar un precio, decile al Administrador qué servicio y qué variante viste. Puede revisar la tarifa en Servicios y precios.</p>
    </div>
    <div className="staff-segment" data-guide-resume={!missing || undefined} {...segment("guardar","Guardá el borrador de práctica","Ya preparaste la ficha. **Guardar borrador de práctica** deja los cambios listos para revisar cómo se verán en escritorio y móvil.","accion")}>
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
  return <section><div className="staff-segment" {...segment("borrador","La vista previa es privada","Estás viendo el **borrador de práctica de Imprenta Ejemplo**, una imprenta ficticia. Compará su portada y sus fichas en escritorio y móvil.")}><p className="staff-path">Página de la imprenta → Vista previa</p><h3>Vista previa de la imprenta ficticia</h3><p>En la vidriera de tu empresa, el propietario revisa el borrador y decide cuándo publicarlo.</p></div>
    <SiteSample choices={elecciones} mobile={mobile} checked={checkedMobile}/>
    <div className="staff-segment" {...(!checkedMobile ? segment("tamano","Probá la pantalla del teléfono","Elegí **Móvil** para ver qué cambia al reducir el ancho de la portada y las fichas.","accion")
      : segment("entregar","Terminá de revisar el borrador","Ya revisaste la portada y las fichas en los dos tamaños. En el trabajo, cuando terminás de revisar el borrador, podés conversar los cambios con el Administrador. El propietario decide cuándo publicarlos. Elegí **Terminar la práctica** para cerrar este ejercicio.","accion"))}>
      {sizes}
      <Proceed disabled={!checkedMobile} hint={checkedMobile ? "La decisión final de publicación queda en manos del propietario." : undefined}
        onClick={() => onComplete({vista: "ambas"})}>Terminar la práctica</Proceed>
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
