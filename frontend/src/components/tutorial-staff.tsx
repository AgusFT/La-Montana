"use client";

import {useState, type ReactNode} from "react";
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

function Facts({rows, hint}: {rows: readonly Option[]; hint?: string}) {
  return <dl className="staff-facts" {...instruction(hint)}>{rows.map(([label, value]) =>
    <div key={label}><dt>{label}</dt><dd>{value}</dd></div>)}</dl>;
}

function Result({children, hint}: {children: ReactNode; hint?: string}) {
  return <p className="staff-result" role="status" {...instruction(hint)}>{children}</p>;
}

function SiteSample({choices: content, mobile, hint}: {choices: Choices; mobile: boolean; hint: string}) {
  const print = <div className="staff-site-item" key="impresion">
    <img src={photo(content.foto ?? "impresos")} alt={optionLabel(altOptions, content.alternativo)}/>
    <div><small>Servicio</small><strong>Impresiones en blanco y negro</strong><p>{optionLabel(descriptionOptions, content.descripcion)}</p>
      <span>A4 · Blanco y negro · Simple faz</span><b>{practicePrice(content.referencia ?? "a4")}</b></div>
  </div>;
  const leaflets = <div className="staff-site-item" key="folletos"><img src={photo("papel")} alt="Papelería impresa de muestra"/>
    <div><small>Producto</small><strong>Folletos</strong><p>Piezas a color para dar a conocer tu proyecto.</p>
      <b>{practicePrice(null)}</b></div></div>;
  return <div className={`staff-site${mobile ? " staff-site-phone" : ""}`} data-sample-version="borrador" {...instruction(hint)}>
    <div className="staff-site-bar"><strong>Pliego Sur</strong><span>Borrador privado</span></div>
    <div className="staff-site-hero"><div><span>Imprenta Pliego Sur</span><b>Tus ideas, en papel.</b></div>
      <img alt={optionLabel(coverOptions, content.portada)} src={photo(content.portada ?? "papel")}/></div>
    <p className="staff-site-contact">Contacto · Taller Centro · WhatsApp de muestra</p>
    <div className="staff-site-catalog"><h4>Nuestro catálogo</h4>{print}{leaflets}</div>
  </div>;
}

type WorkField = {
  key: string; label: string; options: readonly Option[]; correct: string; feedback: string;
};
type WorkStep = {
  path: string; title: string; intro: string; facts: readonly Option[]; fields: WorkField[];
  action: string; result: string; receiver: string; other: string; handoff: string; permission?: string;
};

const workSteps: Record<string, WorkStep> = {
  sucursal: {
    path: "Operación → Tus sucursales activas → Ver sucursal", title: "Encontrá el pedido de Mara",
    intro: "Atendés el mostrador de Centro. Mara consulta por el afiche del pedido PED-024. Abrí esa sucursal y buscá el número y el estado que corresponden.",
    facts: [["Sucursal asignada en el ejemplo", "Centro"], ["Trabajo", "Encuentro de caminantes"]],
    fields: [
      {key:"sede",label:"Tus sucursales activas",options:[["centro","Centro · Ver sucursal"],["sur","Sur · Ver sucursal"]],correct:"centro",feedback:"El ejercicio transcurre en Centro. En la app tu cuenta muestra las sucursales que te asignaron."},
      {key:"pedidoBandeja",label:"Pedidos de esta sucursal",options:[["025","PED-025 · En producción · Talonarios"],["024","PED-024 · Pendiente de revisión · Afiche"]],correct:"024",feedback:"Comprobá el número y el título. Los talonarios ya están en producción."},
    ],
    action:"Abrir pedido",result:"Pedido PED-024 abierto · Pendiente de revisión. En el detalle podés consultar los archivos, pagos y estado.",
    receiver:"Personal asignado a Centro",other:"Visitante de la vidriera",handoff:"Derivá el número PED-024 y el nombre del cliente al equipo habilitado en Centro.",
  },
  archivo: {
    path: "Operación → Pedido PED-024 → Correcciones", title:"Revisá el afiche original",
    intro:"El borde derecho del PDF corta el título del encuentro. Comprobá la vista de la carilla y prepará una solicitud que Mara pueda resolver.",
    facts:[["Trabajo cotizado","3 copias · A4 de 80 g/m² · Simple faz"],["Tipo de corrección","Archivo PDF"]],
    fields:[
      {key:"adjunto",label:"PDF que se debe corregir",options:[["orden","Orden de retiro"],["afiche","Afiche-original.pdf"]],correct:"afiche",feedback:"La corrección se vincula al PDF afectado. La orden de retiro corresponde a la entrega."},
      {key:"mensaje",label:"Mensaje para el cliente",options:[["interno","Dejar en bandeja de preimpresión"],["margen","¿Podés exportar el afiche con el título completo dentro del margen?"]],correct:"margen",feedback:"Mara necesita saber qué cambiar en su archivo. La bandeja es un dato del taller."},
      {key:"motivo",label:"Motivo interno",options:[["preimpresion","Preimpresión detectó texto fuera del área imprimible"],["entrega","Destinatario ausente en la entrega"]],correct:"preimpresion",feedback:"Dejá constancia del defecto observado en el PDF para quien continúe la revisión."},
    ],permission:"GESTIONAR_PEDIDOS",action:"Solicitar corrección",result:"Corrección solicitada. Mara ve el mensaje y el archivo observado. El motivo interno queda para el personal.",
    receiver:"Personal que gestiona pedidos",other:"Personal de entrega",handoff:"Enviá el número y el PDF observado a quien revisa los archivos, para que pueda solicitar la corrección.",
  },
  respuesta: {
    path:"Operación → Pedido PED-024 → Correcciones",title:"Decidí si el archivo ya puede aprobarse",
    intro:"Mara respondió en este ejemplo independiente. Reemplazó el PDF y confirmó el mismo precio y retiro. El pedido volvió a revisión humana.",
    facts:[["Respuesta del cliente","Reexporté el afiche con el título completo"],["Muestra corregida","Las tres copias conservan el tamaño A4 solicitado"]],
    fields:[
      {key:"versionPdf",label:"Versión que vas a revisar",options:[["original","Afiche-original.pdf · observado"],["corregido","Afiche-corregido.pdf · respuesta del cliente"]],correct:"corregido",feedback:"Abrí la versión enviada en respuesta y verificá que resolvió la observación."},
      {key:"decisionPdf",label:"Decisión de revisión",options:[["retener","Volver a pedir el mismo cambio"],["aprobar","Aprobar el pedido con el PDF corregido"]],correct:"aprobar",feedback:"El título se ve completo y los datos coinciden. Revisá el nuevo PDF antes de aprobar."},
    ],permission:"GESTIONAR_PEDIDOS",action:"Guardar revisión del pedido",result:"Pedido aprobado con el archivo corregido. Ahora puede prepararse el trabajo de producción.",
    receiver:"Personal que gestiona pedidos",other:"Responsable de reparto",handoff:"Avisá a revisión que llegó el PDF corregido y qué problema se había observado.",
  },
  cobro: {
    path:"Operación → Pedido PED-024 → Pagos",title:"Registrá el efectivo recibido",
    intro:"Una seña ya está acreditada por transferencia. Mara acaba de entregar el resto en efectivo. Registrá el importe de esta nueva operación.",
    facts:[["Total del pedido",money("30")+" ARS"],["Seña acreditada",money("9")+" ARS"],["Efectivo recibido hoy",money("21")+" ARS"]],
    fields:[
      {key:"medioCobro",label:"Medio de este cobro",options:[["transferencia","Transferencia"],["efectivo","Efectivo"]],correct:"efectivo",feedback:"La transferencia está acreditada. Hoy recibiste efectivo."},
      {key:"importeCobro",label:"Importe recibido",options:[["30","$30 ARS"],["9","$9 ARS"],["21","$21 ARS"]],correct:"21",feedback:"Restá la seña ya acreditada al total. El nuevo cobro corresponde a los $21 que recibiste."},
    ],permission:"REGISTRAR_COBRO",action:"Registrar efectivo",result:"Se acreditaron $21 ARS en efectivo. Pagos acreditados $30 ARS · saldo $0 ARS. El pedido conserva su estado operativo.",
    receiver:"Personal con permiso de registrar cobros",other:"Cliente del pedido",handoff:"Indicá el pedido, la seña acreditada, el medio y el efectivo recibido a quien registra los cobros.",
  },
  produccion: {
    path:"Operación → Pedido PED-024 → Producción",title:"Prepará la tirada del afiche",
    intro:"El PDF corregido está aprobado. Contrastá la orden con las capacidades de las impresoras y elegí el equipo y la cantidad.",
    facts:[["Archivo","Afiche-corregido.pdf"],["Orden","3 copias · B/N · A4 de 80 g/m² · Simple faz"]],
    fields:[
      {key:"equipo",label:"Impresora o recurso manual",options:[["etiquetas","Etiquetadora · rollo de 62 mm"],["a4","Láser del taller · A4 de 80 g/m²"]],correct:"a4",feedback:"El afiche requiere hojas A4. El ancho de la etiquetadora admite únicamente etiquetas."},
      {key:"tirada",label:"Tirada para esta orden",options:[["una","1 copia A4"],["tres","3 copias A4"]],correct:"tres",feedback:"El pedido pide tres copias del mismo archivo, cada una de una carilla."},
    ],permission:"GESTIONAR_PRODUCCION",action:"Imprimir y registrar la tirada de muestra",result:"La tirada ficticia terminó con 3 copias. El trabajo pasó a control de calidad.",
    receiver:"Personal de producción",other:"Cliente del pedido",handoff:"Derivá la orden aprobada con papel, tamaño y cantidad al equipo que puede comenzar la impresión.",
  },
  calidad: {
    path:"Operación → Pedido PED-024 → Control de calidad",title:"Inspeccioná las tres copias",
    intro:"El PDF aprobado se ve completo. Dos copias salieron limpias y la tercera tiene una banda de tinta que tapa el título. Elegí cómo registrar el hallazgo.",
    facts:[["Archivo aprobado","Título completo y legible"],["Defecto en papel","Banda de tinta en la tercera copia"]],
    fields:[
      {key:"accionCalidad",label:"Resultado de calidad",options:[["aprobar","Aprobar calidad"],["cliente","Pedir al cliente que cambie el PDF"],["reimpresion","Registrar incidencia para repetir el trabajo"]],correct:"reimpresion",feedback:"La banda apareció al imprimir. Repetí el trabajo afectado y revisá la nueva tirada antes de habilitar su entrega."},
      {key:"controlNuevo",label:"Resultado de la nueva inspección",options:[["antes","Aprobar basándome en la primera tirada"],["conforme","Comprobé cantidad, márgenes y legibilidad en la nueva tirada"]],correct:"conforme",feedback:"Compará la tirada nueva con la orden antes de aprobar la calidad."},
    ],permission:"CONTROLAR_CALIDAD",action:"Aprobar calidad de la nueva tirada",result:"Calidad aprobada. El pedido queda listo para entrega en Centro y conserva el registro de la incidencia.",
    receiver:"Personal de control de calidad",other:"Cliente del pedido",handoff:"Informá qué copia tiene la banda y que el PDF aprobado se ve bien al responsable del control.",
  },
  entrega: {
    path:"Operación → Pedido PED-024 → Logística y entrega",title:"Verificá el retiro de Mara",
    intro:"El pedido está listo para retiro. Comprobá el lugar, la identidad o autorización requerida y el estado del saldo antes de registrar que se entregaron las copias.",
    facts:[["Destino acordado","Sucursal Centro"],["Saldo pendiente","$0 ARS"],["Verificación ficticia","Autorización de retiro disponible en mostrador"]],
    fields:[
      {key:"retiro",label:"Lugar de entrega",options:[["sur","Sucursal Sur"],["centro","Sucursal Centro"]],correct:"centro",feedback:"El pedido figura para retiro en Centro. Comprobá el destino antes de registrar una entrega física."},
      {key:"autorizacion",label:"Verificación del retiro",options:[["soloNombre","Me dijeron el nombre del pedido"],["validada","Verifiqué la autorización ficticia y que corresponde a PED-024"]],correct:"validada",feedback:"El nombre solo no alcanza para validar este retiro. Contrastá la autorización con el pedido."},
    ],permission:"GESTIONAR_ENTREGAS",action:"Registrar entrega física",result:"Entrega registrada en Centro. El detalle indica quién recibió el trabajo y el saldo sigue en cero.",
    receiver:"Personal de logística y entregas",other:"Personal de diseño",handoff:"Derivá el número de pedido, el punto de retiro y la autorización a quien puede registrar la entrega.",
  },
};

function DocumentSample({cropped = false, hint}: {cropped?: boolean; hint?: string}) {
  return <figure className="staff-pdf" {...instruction(hint)}>
    <div className={cropped ? "staff-pdf-crop" : undefined}><img src="/tutorial/practica.webp" alt={cropped ? "Afiche de muestra con el borde derecho del título recortado" : "Afiche corregido con el título Encuentro de caminantes completo"}/></div>
    <figcaption>{cropped ? "Original observado · página 1 de 1 · el borde derecho quedó afuera al exportar" : "Versión corregida · página 1 de 1 · A4"}</figcaption></figure>;
}

function EmployeeWork({paso, elecciones, permisos, onChoice, onComplete}: ScenarioProps) {
  const task = workSteps[paso];
  const operational = permisos.includes("SUCURSAL_ACTIVA") && (!task.permission || permisos.includes(task.permission));
  const referral = "deriva-" + paso;
  const done = elecciones[paso] === "hecho";
  const incident = elecciones.incidencia === "registrada";
  const firstMissing = task.fields.find(field => elecciones[field.key] !== field.correct);
  const ready = !firstMissing;
  // En la primera elección se lee la fuente. Si hace falta corregirla, la pista acompaña al campo.
  const reading = operational && !done && firstMissing && !elecciones[firstMissing.key] ? firstMissing.key : undefined;
  const readFacts = reading === task.fields[0].key && paso !== "archivo";
  const readPdf = reading === "adjunto" || reading === "decisionPdf";
  const readInspection = reading === "controlNuevo" && incident;
  const referralReady = elecciones[referral] === "responsable";
  const choose = (field: WorkField) => <div className="staff-work-field" key={field.key}>
    <Select label={field.label} value={elecciones[field.key]} options={field.options}
      hint={firstMissing === field && !readFacts && !readPdf && !readInspection
        ? elecciones[field.key] ? field.feedback : "Usá los datos del pedido para completar «"+field.label+"»." : undefined}
      onChange={value => onChoice(field.key, value)}/>
    {elecciones[field.key] && elecciones[field.key] !== field.correct && <p role="status" className="staff-note">{field.feedback}</p>}
  </div>;
  return <section className="staff-work"><p className="staff-path">{task.path}</p><h3>{task.title}</h3>
    <p {...instruction(!operational && referralReady ? "Revisá qué datos vas a comunicar al equipo elegido. Después elegí «Confirmar derivación»." : undefined)}>{operational ? task.intro : task.handoff}</p>
    <Facts rows={task.facts} hint={readFacts ? "Leé los datos del pedido. Con esa información, completá «"+task.fields[0].label+"»." :
      !operational && !elecciones[referral] ? "Leé los datos que vas a derivar y elegí quién puede hacerse cargo de este paso." : undefined}/>
    {!operational ? <>
      <p>Tu cuenta puede reconocer esta situación y derivarla a la persona autorizada. El capítulo siguiente incluye la respuesta de ese equipo.</p>
      <Select label="¿A quién le corresponde este paso?" options={[["otro",task.other],["responsable",task.receiver]]}
        value={elecciones[referral]} onChange={v=>onChoice(referral,v)}/>
      {elecciones[referral] === "otro" && <Result hint={"Revisá a quién le corresponde la tarea. En este caso, elegí «"+task.receiver+"»."}>Revisá qué permiso requiere esta tarea y a qué equipo pertenece.</Result>}
      <Proceed disabled={!referralReady} onClick={()=>onComplete({[paso]:"explicado"})}>Confirmar derivación</Proceed>
    </> : done ? <><Result hint="Leé el resultado para comprobar qué quedó registrado en el pedido. Después elegí «Continuar».">{task.result}</Result>
      <Proceed onClick={() => onComplete()}>Continuar</Proceed></>
    : <>
      {paso === "archivo" && <DocumentSample cropped hint={readPdf ? "Mirá el borde derecho del título del afiche. Después elegí el PDF afectado en «PDF que se debe corregir»." : undefined}/>}
      {paso === "respuesta" && elecciones.versionPdf === "corregido" && <DocumentSample hint={readPdf ? "Comprobá en el afiche corregido que el título se vea completo. Después elegí la decisión de revisión." : undefined}/>}
      {task.fields.map((field, index) => {
        if (paso === "sucursal" && index === 1 && elecciones.sede !== "centro") return null;
        if (paso === "respuesta" && index === 1 && elecciones.versionPdf !== "corregido") return null;
        if (paso === "calidad" && index === 1 && !incident) return null;
        if (paso === "calidad" && index === 0 && incident) return <Result key={field.key} hint={readInspection ? "Compará la cantidad y la legibilidad de la nueva tirada con la orden. Después elegí el resultado de la inspección." : undefined}>Incidencia registrada. Producción repitió la tirada del ejemplo. La nueva muestra tiene tres afiches sin bandas, con el título completo.</Result>;
        return choose(field);
      })}
      {paso === "calidad" && !incident
        ? <Proceed disabled={elecciones.accionCalidad !== "reimpresion"} hint={elecciones.accionCalidad === "reimpresion" ? "Registrá el defecto observado para comenzar la repetición." : undefined} onClick={()=>onChoice("incidencia","registrada")}>Registrar incidencia y repetir la tirada</Proceed>
        : <Proceed disabled={!ready} hint={ready ? "Ya completaste los datos. Elegí «"+task.action+"» para registrar la operación." : undefined}
          onClick={() => onChoice(paso, "hecho")}>{task.action}</Proceed>}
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
  return <section><p className="staff-path">Operación → Página de la imprenta → Borrador</p><h3>Editar la ficha de impresiones</h3><p>Usá los materiales de la biblioteca del taller para preparar la portada y la ficha.</p>
    <div className="staff-fields">{items.map(({key, label, options}) => <Select key={key} label={label} value={choices[key]} options={options}
      hint={missing?.key === key ? `Elegí una opción en «${label}».` : undefined} onChange={value => onChoice(key, value)}/>)}</div>
    <div className="staff-media-pair">{[[choices.portada ?? "taller", "Portada"], [choices.foto ?? "impresos", "Ficha"]].map(([key, label]) =>
      <figure key={label}><img src={photo(key)} alt={label === "Ficha" ? optionLabel(altOptions, choices.alternativo) : optionLabel(coverOptions, choices.portada)}/><figcaption>{label}</figcaption></figure>)}</div>
    <p className="staff-note" {...instruction(!missing ? "Revisá las imágenes y el precio que muestra la ficha con la tarifa elegida. Después elegí «Guardar borrador de práctica»." : undefined)}>Precio en la ficha · <strong>{practicePrice(choices.referencia ?? "", undefined)}</strong></p>
    <Proceed disabled={!!missing} onClick={() => onComplete()}>Guardar borrador de práctica</Proceed>
  </section>;
}

function EmployeePreview({elecciones, onComplete}: ScenarioProps) {
  const [mobile, setMobile] = useState(false);
  const [checkedMobile, setCheckedMobile] = useState(elecciones.vista === "ambas");
  return <section><p className="staff-path">Página de la imprenta → Vista previa</p><h3>Vista previa privada</h3><p>El borrador guardado ya está disponible para el propietario. Comprobá la presentación en ambos tamaños antes de terminar.</p>
    <div className="staff-tabs" role="group" aria-label="Tamaño de vista previa">
      <button type="button" aria-pressed={!mobile} onClick={() => setMobile(false)}>Escritorio</button>
      <button type="button" aria-pressed={mobile}
        onClick={() => {setMobile(true); setCheckedMobile(true);}}>Móvil</button></div>
    <SiteSample choices={elecciones} mobile={mobile} hint={checkedMobile
      ? "Comprobá que se lean la descripción y el precio, y que se vean las fotos. Después elegí «Dejar listo para el propietario»."
      : "Revisá la portada, la descripción y el precio en escritorio. Después elegí «Móvil» para comparar cómo se ve la misma ficha."}/>
    <Proceed disabled={!checkedMobile}
      onClick={() => onComplete({vista: "ambas"})}>Dejar listo para el propietario</Proceed>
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
