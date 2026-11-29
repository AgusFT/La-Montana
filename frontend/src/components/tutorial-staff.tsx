"use client";

import {createContext, useContext, useState, type ReactNode} from "react";
import {money} from "@/lib/quote-types";
import {practicePrice} from "@/lib/tutorial-sample-rates";
import type {ScenarioProps} from "@/lib/tutorial-practice";
import "@/app/tutorial/staff.css";

type Choices = ScenarioProps["elecciones"];
type Option = readonly [string, string];
const ReadOnly = createContext(false);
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
  const readOnly = useContext(ReadOnly);
  return <label className="staff-field"><span>{label}</span>
    <select disabled={readOnly} value={value ?? ""} onChange={event => onChange(event.target.value)} {...instruction(hint)}>
      <option value="" disabled>Elegí una opción</option>
      {options.map(([key, text]) => <option key={key} value={key}>{text}</option>)}
    </select>
  </label>;
}

function Proceed({children, onClick, hint, disabled, reading}: {children: ReactNode; onClick: () => void; hint?: string; disabled?: boolean; reading?: boolean}) {
  const readOnly = useContext(ReadOnly);
  return <button type="button" className="staff-primary" onClick={onClick} disabled={disabled || (readOnly && !reading)} {...instruction(hint)}>{children}</button>;
}

function Facts({rows}: {rows: readonly (readonly [string, string])[]}) {
  return <dl className="staff-facts">{rows.map(([label, value]) =>
    <div key={label}><dt>{label}</dt><dd>{value}</dd></div>)}</dl>;
}

function Result({children}: {children: ReactNode}) {
  return <p className="staff-result" role="status">{children}</p>;
}

function SiteSample({choices, version, mobile = false, empty = false}: {
  choices: Choices; version: "borrador" | "publicada" | "anterior"; mobile?: boolean; empty?: boolean;
}) {
  if (empty) return <div className="staff-site staff-empty-site"><strong>Tu imprenta</strong><p>Tus impresiones en línea</p>
    <p>Antes de la primera publicación, el público encuentra la portada genérica con acceso al portal.</p></div>;
  const previous = version === "anterior";
  const content: Choices = previous ? {portada: "taller", ficha: "retirada", contacto: "sin", referencia: "a4"} : choices;
  const print = <div className="staff-site-item" key="impresion">
    <img src={photo(content.foto ?? "impresos")} alt={optionLabel(altOptions, content.alternativo)}/>
    <div><small>Servicio</small><strong>Impresiones en blanco y negro</strong><p>{optionLabel(descriptionOptions, content.descripcion)}</p>
      <span>A4 · Blanco y negro · Simple faz</span><b>{practicePrice(content.referencia ?? "a4", choices.valor)}</b></div>
  </div>;
  const leaflets = <div className="staff-site-item" key="folletos"><img src={photo("papel")} alt="Papelería impresa de muestra"/>
    <div><small>Producto</small><strong>Folletos</strong><p>Piezas a color para dar a conocer tu proyecto.</p>
      <b>{practicePrice("folletos", choices.valor)}</b></div></div>;
  const cards = content.ficha === "retirada" ? [print] : content.orden === "folletos" ? [leaflets, print] : [print, leaflets];
  return <div className={`staff-site${mobile ? " staff-site-phone" : ""}`} data-sample-version={version}>
    <div className="staff-site-bar"><strong>Pliego Sur</strong><span>{previous ? "Publicación 1" : version === "publicada" ? "Publicación 2" : "Borrador privado"}</span></div>
    <div className="staff-site-hero"><div><span>Imprenta Pliego Sur</span><b>{previous ? "Impresiones a medida." : "Tus ideas, en papel."}</b></div>
      <img alt={optionLabel(coverOptions, content.portada)} src={photo(content.portada ?? "papel")}/></div>
    {content.contacto !== "sin" && <p className="staff-site-contact">Contacto · Taller Centro · WhatsApp de muestra</p>}
    <div className="staff-site-catalog"><h4>Nuestro catálogo</h4>{cards}</div>
  </div>;
}

type WorkStep = {
  title: string; intro: string; details: readonly (readonly [string, string])[];
  action: string; result: string; handoff: string; permission?: string;
};
const workSteps: Record<string, WorkStep> = {
  sucursal: {title: "Sucursal Centro", intro: "El cliente confirmó su cotización y eligió retirar en el taller. Abrí su pedido en la bandeja de esta sucursal.",
    details: [["Pedido", "PS-024"], ["Trabajo", "Afiche Encuentro de caminantes"], ["Estado", "Pendiente de revisión"]],
    action: "Abrir pedido PS-024", result: "Abriste la ficha del pedido PS-024.", handoff: "El equipo de la sucursal recibe el pedido en su bandeja."},
  archivo: {title: "Archivo del pedido", intro: "Abrí el PDF de muestra y comprobá el tamaño y las caras que aceptó el cliente.",
    details: [["Archivo", "Afiche de práctica.pdf"], ["Formato", "A4 · Simple faz"], ["Copias", "3"]],
    permission: "GESTIONAR_PEDIDOS", action: "Aprobar archivo de muestra", result: "El archivo quedó revisado y listo para producir.", handoff: "Quien revisa los pedidos comprueba el PDF y sus opciones."},
  cobro: {title: "Cobro en mostrador", intro: "Compará el efectivo recibido con el importe del pedido antes de registrar el cobro.",
    details: [["Importe del pedido", money("30.00") + " ARS"], ["Efectivo recibido", money("30.00") + " ARS"], ["Pedido", "PS-024"]],
    permission: "REGISTRAR_COBRO", action: "Registrar cobro de muestra", result: "Se registró un cobro de $30 ARS en el ejercicio.", handoff: "La persona con permiso para registrar cobros comprueba el importe recibido."},
  produccion: {title: "Orden de impresión", intro: "Contrastá la orden con el PDF aprobado. El taller completó la tirada de práctica.",
    details: [["Equipo", "Impresora del taller Centro"], ["Orden", "3 copias · Simple faz"], ["Papel", "A4 · 80 g/m²"]],
    permission: "GESTIONAR_PRODUCCION", action: "Registrar tirada terminada", result: "Las 3 copias esperan el control de calidad.", handoff: "Producción registra la tirada y avisa al equipo de calidad."},
  calidad: {title: "Control de calidad", intro: "Las tres hojas de muestra tienen el texto legible, el tamaño correcto y los márgenes completos.",
    details: [["Cantidad", "3 de 3 copias"], ["Muestra", "Texto legible y sin recortes"], ["Destino", "Retiro en sucursal Centro"]],
    permission: "CONTROLAR_CALIDAD", action: "Aprobar calidad de muestra", result: "El pedido PS-024 quedó listo para entregar.", handoff: "La persona encargada de calidad aprueba las copias antes del retiro."},
  entrega: {title: "Retiro en sucursal", intro: "La persona autorizada se presentó en el taller. Comprobá el pedido, la sucursal y el saldo.",
    details: [["Pedido", "PS-024 · Listo para retirar"], ["Verificación de retiro", "Autorización comprobada en el ejemplo"], ["Saldo", money("0.00") + " ARS"]],
    permission: "GESTIONAR_ENTREGAS", action: "Registrar entrega de muestra", result: "El retiro quedó registrado en el pedido de práctica.", handoff: "El equipo de entregas comprueba la autorización y registra quién retira las copias."},
};

function DocumentSample() {
  return <figure className="staff-pdf"><img src="/tutorial/practica.webp" alt="Página 1 del afiche Encuentro de caminantes"/>
    <figcaption>Página 1 de 1 · A4 <a href="/tutorial/practica.pdf" download>Descargar PDF de muestra</a></figcaption></figure>;
}

function EmployeeWork({paso, elecciones, permisos, onChoice, onComplete, readOnly}: ScenarioProps) {
  const [opened, setOpened] = useState(false);
  const task = workSteps[paso];
  const operational = permisos.includes("SUCURSAL_ACTIVA") && (!task.permission || permisos.includes(task.permission));
  const needsPdf = paso === "archivo" && !opened && elecciones[paso] !== "hecho";
  return <section className="staff-work"><h3>{task.title}</h3>
    <p>{operational ? task.intro : task.handoff}</p>
    <Facts rows={task.details}/>
    {!operational ? <><p>En tu cuenta esta etapa es de lectura. El siguiente ejercicio ya tiene preparado el resultado.</p>
      <Proceed hint="Leé qué hace la persona autorizada y continuá con tu recorrido." onClick={() => onComplete({[paso]: "explicado"})}>Entendí esta etapa</Proceed></>
    : elecciones[paso] === "hecho" ? <><Result>{task.result}</Result>{readOnly && paso === "archivo" && <DocumentSample/>}
      <Proceed hint="Ya podés continuar con el próximo paso." onClick={() => onComplete({[paso]: "hecho"})}>Continuar</Proceed></>
    : <>{paso === "archivo" && <>{!opened && <Proceed hint="Abrí el PDF de muestra y revisá qué se va a imprimir." onClick={() => setOpened(true)}>Abrir PDF de muestra</Proceed>}
      {opened && <DocumentSample/>}</>}
      {!needsPdf && <Proceed hint={task.intro} onClick={() => onChoice(paso, "hecho")}>{task.action}</Proceed>}</>}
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
  return <section><h3>Editar la ficha de impresiones</h3><p>Usá los materiales de la biblioteca del taller para preparar la portada y la ficha.</p>
    <div className="staff-fields">{items.map(({key, label, options}) => <Select key={key} label={label} value={choices[key]} options={options}
      hint={missing?.key === key ? `Elegí una opción en «${label}».` : undefined} onChange={value => onChoice(key, value)}/>)}</div>
    <div className="staff-media-pair">{[[choices.portada ?? "taller", "Portada"], [choices.foto ?? "impresos", "Ficha"]].map(([key, label]) =>
      <figure key={label}><img src={photo(key)} alt={label === "Ficha" ? optionLabel(altOptions, choices.alternativo) : optionLabel(coverOptions, choices.portada)}/><figcaption>{label}</figcaption></figure>)}</div>
    <p className="staff-note">Precio en la ficha · <strong>{practicePrice(choices.referencia ?? "", undefined)}</strong></p>
    <Proceed hint={missing ? undefined : "Guardá el borrador. El público seguirá viendo la última publicación."} disabled={!!missing} onClick={() => onComplete()}>Guardar borrador de práctica</Proceed>
  </section>;
}

function EmployeePreview({elecciones, onComplete}: ScenarioProps) {
  const [mobile, setMobile] = useState(false);
  const [checkedMobile, setCheckedMobile] = useState(elecciones.vista === "ambas");
  return <section><h3>Vista previa privada</h3><p>El borrador guardado ya está disponible para el propietario. Comprobá la presentación en ambos tamaños antes de terminar.</p>
    <div className="staff-tabs" role="group" aria-label="Tamaño de vista previa">
      <button type="button" aria-pressed={!mobile} onClick={() => setMobile(false)}>Escritorio</button>
      <button type="button" aria-pressed={mobile} {...instruction(!checkedMobile ? "Abrí la vista móvil para comprobar que la ficha se lea completa." : undefined)}
        onClick={() => {setMobile(true); setCheckedMobile(true);}}>Móvil</button></div>
    <SiteSample choices={elecciones} version="borrador" mobile={mobile}/>
    <Proceed disabled={!checkedMobile} hint={checkedMobile ? "Dejá el borrador listo para que lo revise el propietario." : undefined}
      onClick={() => onComplete({vista: "ambas"})}>Dejar listo para el propietario</Proceed>
  </section>;
}

function OwnerDashboard({onComplete}: ScenarioProps) {
  return <section><h3>Tablero de Pliego Sur</h3><p>La sucursal Centro espera una revisión de horario y la imprenta tiene un borrador de su página web.</p>
    <Facts rows={[["Borradores", "1 de configuración y 1 de vidriera"], ["Servicios y precios", "Impresiones A4 · $10 por carilla"], ["Pedidos", "1 en la sucursal Centro"]]}/>
    <Proceed hint="Abrí el borrador operativo del taller para revisar sus condiciones." onClick={() => onComplete({tablero: "revisado"})}>Abrir configuración de muestra</Proceed>
  </section>;
}

function OwnerConfiguration({elecciones, onChoice, onComplete}: ScenarioProps) {
  const [simulated, setSimulated] = useState(false);
  const hours = elecciones.horario === "manana" ? "9 a 13 h" : "14 a 18 h";
  return <section><h3>Configuración del taller</h3><p>Revisá con qué recursos se acepta un pedido, elegí la franja de retiro y simulá el resultado.</p>
    <Facts rows={[["Sucursal de retiro", "Centro"], ["Recurso disponible", "Una impresora A4"], ["Pago admitido", "Efectivo al retirar"]]}/>
    <Select label="Horario de retiro en sucursal" value={elecciones.horario} options={[["manana", "Mañana · 9 a 13 h"], ["tarde", "Tarde · 14 a 18 h"]]}
      hint={!elecciones.horario ? "Elegí una franja para el retiro de las copias de prueba." : undefined}
      onChange={value => {setSimulated(false); onChoice("horario", value);}}/>
    {!simulated ? <Proceed reading disabled={!elecciones.horario} hint={elecciones.horario ? "Simulá el retiro para ver cómo se aplicaría el horario." : undefined} onClick={() => setSimulated(true)}>Simular retiro</Proceed>
    : <><Result>La simulación permite retirar en Centro de {hours} y pagar en efectivo. La impresora A4 está disponible.</Result>
      <Proceed hint="Confirmá el horario que usará tu escenario de práctica." onClick={() => onComplete()}>Aplicar horario de práctica</Proceed></>}
  </section>;
}

function OwnerIdentity({elecciones, onChoice, onComplete}: ScenarioProps) {
  return <section><h3>Identidad y contacto de la imprenta</h3><p>El borrador se llama Pliego Sur. Elegí su imagen principal y qué datos de contacto se verán al publicarlo.</p>
    <div className="staff-fields"><Select label="Imagen de portada" value={elecciones.portada} options={coverOptions} hint={!elecciones.portada ? "Elegí la foto que acompañará al nombre de la imprenta." : undefined} onChange={v => onChoice("portada", v)}/>
      <Select label="Contacto y WhatsApp" value={elecciones.contacto} options={[["con", "Mostrar sucursal y WhatsApp de muestra"], ["sin", "Ocultar la sección de contacto"]]}
        hint={elecciones.portada && !elecciones.contacto ? "Decidí si la portada ofrecerá contacto sin tener una cuenta." : undefined} onChange={v => onChoice("contacto", v)}/></div>
    {elecciones.portada && <figure className="staff-cover-choice"><img src={photo(elecciones.portada)} alt={optionLabel(coverOptions, elecciones.portada)}/></figure>}
    <Proceed disabled={!elecciones.portada || !elecciones.contacto} hint={elecciones.portada && elecciones.contacto ? "Conservá estos datos en el borrador de tu ejercicio." : undefined}
      onClick={() => onComplete()}>Guardar identidad y contacto</Proceed>
  </section>;
}

function OwnerCatalog({elecciones, onChoice, onComplete}: ScenarioProps) {
  return <section><h3>Fichas del catálogo</h3><p>Impresiones tiene una referencia a la tarifa A4. Folletos permite consultas. Elegí en qué orden aparecerán y si Folletos estará visible.</p>
    <Facts rows={[["Impresiones en blanco y negro", practicePrice("a4")], ["Folletos", practicePrice("folletos")]]}/>
    <div className="staff-fields"><Select label="Primera ficha" options={[["impresion", "Impresiones en blanco y negro"], ["folletos", "Folletos"]]} value={elecciones.orden}
      hint={!elecciones.orden ? "Elegí qué ficha verá primero el visitante." : undefined} onChange={v => onChoice("orden", v)}/>
      <Select label="Visibilidad de Folletos" options={[["visible", "Mostrar ficha"], ["retirada", "Retirar de la vidriera"]]} value={elecciones.ficha}
        hint={elecciones.orden && !elecciones.ficha ? "Indicá si los visitantes podrán ver Folletos." : undefined} onChange={v => onChoice("ficha", v)}/></div>
    <Proceed disabled={!elecciones.orden || !elecciones.ficha} hint={elecciones.orden && elecciones.ficha ? "Guardá el catálogo para compararlo con la última publicación." : undefined} onClick={() => onComplete()}>Guardar catálogo del borrador</Proceed>
  </section>;
}

function OwnerReview({elecciones, onComplete}: ScenarioProps) {
  const [tab, setTab] = useState<"anterior" | "borrador" | "inicial">("anterior");
  const [compared, setCompared] = useState(elecciones.revision === "comparada");
  return <section><h3>Comparar la página web</h3><p>Esta es la versión que encuentra un visitante. Abrí el borrador y revisá qué cambiaría en la portada, el contacto y las fichas.</p>
    <div className="staff-tabs" role="group" aria-label="Versión para comparar">
      <button type="button" aria-pressed={tab === "anterior"} onClick={() => setTab("anterior")}>Última publicación</button>
      <button type="button" aria-pressed={tab === "borrador"} {...instruction(!compared ? "Compará la versión pública con el borrador que preparaste." : undefined)}
        onClick={() => {setTab("borrador"); setCompared(true);}}>Borrador</button>
      <button type="button" aria-pressed={tab === "inicial"} onClick={() => setTab("inicial")}>Sin publicación</button></div>
    <SiteSample version={tab === "borrador" ? "borrador" : "anterior"} choices={elecciones} empty={tab === "inicial"}/>
    <Proceed disabled={!compared} hint={compared ? "Continuá cuando hayas comprobado las diferencias entre las versiones." : undefined}
      onClick={() => onComplete({revision: "comparada"})}>Terminar comparación</Proceed>
  </section>;
}

function OwnerPublication({elecciones, onChoice, onComplete}: ScenarioProps) {
  const [confirmed, setConfirmed] = useState(false);
  const [opened, setOpened] = useState(false);
  const published = elecciones.publicacion === "publicada";
  return <section><h3>Publicar el borrador</h3><p>La próxima publicación reemplaza la portada anterior en esta imprenta de práctica. En tu imprenta, esta decisión corresponde al propietario.</p>
    <Facts rows={[["Versión del borrador", "2"], ["Fichas visibles", elecciones.ficha === "retirada" ? "1" : "2"], ["Contacto", elecciones.contacto === "con" ? "WhatsApp habilitado" : "Oculto"]]}/>
    {published ? <><Result>Publicación 2 disponible en la vidriera de práctica.</Result>
      {!opened ? <Proceed reading hint="Abrí la publicación para ver el resultado desde el lado del visitante." onClick={() => setOpened(true)}>Abrir vidriera de práctica</Proceed>
      : <><SiteSample choices={elecciones} version="publicada"/><Proceed hint="Ahora podés probar qué sucede cuando cambia la tarifa base." onClick={() => onComplete()}>Continuar a tarifas</Proceed></>}</>
    : <><label className="staff-check"><input type="checkbox" checked={confirmed} onChange={e => setConfirmed(e.target.checked)}
        {...instruction(!confirmed ? "Marcá la confirmación después de revisar qué datos quedarán publicados." : undefined)}/>
        Revisé el borrador y quiero publicarlo en mi práctica.</label>
      <Proceed disabled={!confirmed} hint={confirmed ? "Publicá el borrador en tu ejercicio." : undefined} onClick={() => onChoice("publicacion", "publicada")}>Publicar vidriera de práctica</Proceed></>}
  </section>;
}

function OwnerRate({elecciones, onChoice, onComplete}: ScenarioProps) {
  const [displayed, setDisplayed] = useState(elecciones.valor);
  const stale = displayed !== elecciones.valor;
  const rate = elecciones.valor;
  return <section><h3>Tarifas base de la imprenta</h3>
    <p>La ficha consulta la tarifa vigente para una carilla A4 en blanco y negro a simple faz. Cambiá la tarifa y volvé a abrir la publicación 2.</p>
    <Facts rows={[["Tarifa base del catálogo", rate === "ausente" ? "Sin tarifa vigente" : money(rate ?? "10.00") + " ARS"], ["Unidad", "1 carilla · A4 · Simple faz"]]}/>
    {!rate && <Proceed hint="Aplicá la nueva tarifa de $12 al catálogo de práctica." onClick={() => onChoice("valor", "12")}>Aplicar tarifa de $12</Proceed>}
    {stale && <Proceed hint="Volvé a abrir la misma publicación para consultar el precio actualizado." onClick={() => setDisplayed(rate)}>Volver a abrir la vidriera</Proceed>}
    <div className="staff-quote-preview" aria-live="polite"><span>Publicación 2 · Impresiones en blanco y negro</span>
      <strong>{practicePrice("a4", displayed)}</strong></div>
    {!stale && rate === "12" && <><p>La misma publicación ya muestra $12 por carilla. Ahora probá qué ve el cliente si esa tarifa deja de estar vigente.</p>
      <Proceed hint="Retirá la tarifa del catálogo de muestra." onClick={() => onChoice("valor", "ausente")}>Retirar tarifa de muestra</Proceed></>}
    {!stale && rate === "ausente" && <><Result>La ficha conserva su foto y su descripción. El cliente ahora puede consultar el precio.</Result>
      <Proceed hint="Revisá el historial del ejercicio para ver qué cambió." onClick={() => onComplete()}>Revisar historial</Proceed></>}
  </section>;
}

function OwnerHistory({elecciones, onComplete}: ScenarioProps) {
  const rows = [
    ["Configuración aplicada", "Franja de retiro " + (elecciones.horario === "manana" ? "de 9 a 13 h" : "de 14 a 18 h")],
    ["Vidriera", "Versión 2 publicada"],
    ["Tarifa A4", "$10 → $12 → Sin tarifa vigente"],
  ] as const;
  return <section><h3>Historial de tu práctica</h3><p>El historial conserva por separado la configuración operativa, las versiones de la vidriera y los cambios comerciales.</p>
    <Facts rows={rows}/>
    <Proceed hint="Terminá tu recorrido al comprobar la publicación y las dos modificaciones de la tarifa." onClick={() => onComplete({historial: "revisado"})}>Terminar práctica de propietario</Proceed>
  </section>;
}

export function StaffScenario(props: ScenarioProps) {
  let scenario: ReactNode;
  if (props.recorrido === "empleado") {
    if (props.paso === "edicion") scenario = <EmployeeEditing {...props}/>;
    else if (props.paso === "vista") scenario = <EmployeePreview {...props}/>;
    else if (Object.hasOwn(workSteps, props.paso)) scenario = <EmployeeWork {...props}/>;
  }
  if (props.recorrido === "propietario") {
    switch (props.paso) {
      case "tablero": scenario = <OwnerDashboard {...props}/>; break;
      case "configuracion": scenario = <OwnerConfiguration {...props}/>; break;
      case "identidad": scenario = <OwnerIdentity {...props}/>; break;
      case "catalogo": scenario = <OwnerCatalog {...props}/>; break;
      case "revision": scenario = <OwnerReview {...props}/>; break;
      case "publicacion": scenario = <OwnerPublication {...props}/>; break;
      case "tarifa": scenario = <OwnerRate {...props}/>; break;
      case "historial": scenario = <OwnerHistory {...props}/>; break;
    }
  }
  return <ReadOnly.Provider value={!!props.readOnly}><fieldset key={props.recorrido + "/" + props.paso} className="staff-scenario" disabled={props.disabled && !props.readOnly} aria-label="Práctica del personal">
    {scenario ?? <p>No se pudo abrir esta etapa del tutorial.</p>}
  </fieldset></ReadOnly.Provider>;
}
