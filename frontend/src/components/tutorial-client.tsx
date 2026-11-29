"use client";

import {useState} from "react";
import {money} from "@/lib/quote-types";
import {practicePrice, sampleBaseRates} from "@/lib/tutorial-sample-rates";
import type {ScenarioProps} from "@/lib/tutorial-practice";
import "@/app/tutorial/client.css";


const catalog = [
  {
    id: "impresiones", name: "Impresiones en blanco y negro", type: "Servicio",
    description: "Una carilla en papel A4 de 80 g/m², impresa a simple faz.",
    photo: "papel", alt: "Muestra de papel e impresión del taller", rate: "a4",
  },
  {
    id: "folletos", name: "Folletos", type: "Producto",
    description: "Piezas impresas para difundir tu próximo evento.",
    photo: "impresos", alt: "Selección de piezas gráficas impresas", rate: null,
  },
] as const;
const guide = (active: boolean, hint: string) => active ? {"data-practice-target":"", "data-practice-hint":hint} : {};
const practicePdf = {title: "Encuentro de caminantes", pages: 1, format: "A4"};

function selectedCard(choices: ScenarioProps["elecciones"]) {
  return catalog.find(card => card.id === choices.ficha) ?? catalog[0];
}

function total(choices: ScenarioProps["elecciones"]) {
  return money(String(Number(choices.copias || 1) * practicePdf.pages * sampleBaseRates.a4));
}

function Showroom({disabled, onComplete}: ScenarioProps) {
  const [filter, setFilter] = useState("Todo");
  const [chat, setChat] = useState(false);
  const cards = catalog.filter(card => filter === "Todo" || filter === card.type);
  return <>
    <div className="pc-hero">
      <img src="/tutorial/taller.webp" alt="Trabajo gráfico de la imprenta de práctica"/>
      <div><p>Imprenta de práctica</p><h3>Pliego Sur</h3></div>
    </div>
    <p>En la vidriera, «Desde» es la tarifa para la variante indicada. «Consultá el precio» permite consultar una categoría sin tarifa publicada. Elegí una ficha para continuar en el portal de la imprenta.</p>
    <div className="pc-toolbar">
      <div role="group" aria-label="Filtrar el catálogo" className="pc-pills">
        {([["Todo","Todo"],["Producto","Productos"],["Servicio","Servicios"]] as const)
          .map(([value,label]) => <button type="button" key={value} aria-pressed={filter === value}
            onClick={() => setFilter(value)}>{label}</button>)}
      </div>
      <button type="button" className="pc-link" aria-expanded={chat} aria-controls="pc-chat" onClick={() => setChat(!chat)}>WhatsApp de muestra</button>
    </div>
    {chat && <aside id="pc-chat" className="pc-note"><strong>Conversación con Pliego Sur</strong>
      <p>«¡Hola! ¿Puedo consultar por un folleto?» · «Sí, contanos el tamaño y la cantidad.»</p>
      <p>En una vidriera publicada, el acceso a WhatsApp permite consultar a la imprenta antes de crear una cuenta.</p></aside>}
    <div className="pc-catalog" {...guide(true,"Leé la descripción y el precio de las fichas. Después elegí la que te interese para llevar esa categoría al portal.")}>
      {cards.map(card => <button key={card.id} className="pc-product" type="button"
        disabled={disabled} onClick={() => onComplete({ficha:card.id})}>
        <img src={'/tutorial/' + card.photo + '.webp'} alt={card.alt}/>
        <span className="pc-card-copy"><small>{card.type}</small><strong>{card.name}</strong>
          <span>{card.description}</span>
          <b>{practicePrice(card.rate)} <span aria-hidden="true">→</span></b>
        </span>
      </button>)}
    </div>
  </>;
}

function PracticeAccess({elecciones, disabled, onChoice, onComplete}: ScenarioProps) {
  const access = elecciones.acceso || "registro";
  const register = access === "registro";
  const created = elecciones.alta === "creada";
  const emailOK = elecciones.correoPractica === "mara";
  const hasName = elecciones.nombreMara === "4";
  const hasSurname = elecciones.apellidoPaz === "3";
  const preparing = register && !created;
  const identityOK = !preparing || (hasName && hasSurname);
  const ready = identityOK && emailOK && elecciones.clavePractica === "si";
  const [inputHint,setInputHint] = useState("");
  function fictitiousName(key:string, sample:string, value:string) {
    if (!sample.toLocaleLowerCase("es").startsWith(value.toLocaleLowerCase("es"))) {
      setInputHint("Para esta práctica copiá el dato de la ficha: " + sample + ".");
      return;
    }
    setInputHint("");
    onChoice(key,String(value.length));
  }
  return <>
    <p className="pc-context">Vidriera → Acceso · <strong>{selectedCard(elecciones).name}</strong></p>
    <fieldset className="pc-fieldset" disabled={disabled}>
      <legend>Acceso al portal de clientes</legend>
      <div className="pc-pills">
        <button type="button" aria-pressed={register} onClick={() => onChoice("acceso","registro")}>Crear cuenta</button>
        <button type="button" aria-pressed={!register} onClick={() => onChoice("acceso","ingreso")}>Ya tengo una cuenta</button>
      </div>
      <p {...guide(preparing ? !hasName : !emailOK, preparing ? "Leé la ficha de práctica y copiá el nombre de la clienta en el campo Nombre." : "Buscá el correo de Mara en la ficha y elegilo en Correo electrónico.")}>La ficha de práctica pertenece a <strong>Mara Paz</strong>, con correo <strong>mara@pliegosur.example</strong>. El registro público crea una cuenta de cliente particular. El propietario asigna las cuentas de su personal desde Administración.</p>
      {register && created && <p className="pc-note" role="status" {...guide(ready,"Leé la confirmación del alta. Después elegí «Iniciar sesión y retomar la ficha» para volver al trabajo que seleccionaste.")}><strong>Cuenta de cliente creada.</strong> Iniciá sesión con el mismo correo. En Seguridad de la cuenta podrás verificarlo.</p>}
      <div className="pc-fields">
        {preparing && <><label>Nombre<input autoComplete="off" value={"Mara".slice(0,Number(elecciones.nombreMara || 0))}
          onChange={e=>fictitiousName("nombreMara","Mara",e.target.value)}/></label>
          <label>Apellido<input autoComplete="off" value={"Paz".slice(0,Number(elecciones.apellidoPaz || 0))}
            {...guide(hasName && !hasSurname,"Cargá el apellido de la ficha de práctica: Paz.")} onChange={e=>fictitiousName("apellidoPaz","Paz",e.target.value)}/></label></>}
        <label>Correo electrónico<select value={elecciones.correoPractica ?? ""} onChange={e=>onChoice("correoPractica",e.target.value)}
          {...guide(preparing && identityOK && !emailOK,"Elegí el correo que figura en la ficha de Mara.")}>
          <option value="" disabled>Elegí un correo ficticio</option><option value="taller">taller@pliegosur.example</option><option value="mara">mara@pliegosur.example</option>
        </select></label>
      </div>
      {preparing && inputHint && <p role="status" className="pc-note">{inputHint}</p>}
      {elecciones.correoPractica === "taller" && <p className="pc-note" role="status">Este correo corresponde al taller. Buscá el correo personal de Mara en la ficha.</p>}
      <label className="pc-check"><input type="checkbox" {...guide(identityOK && emailOK && !ready,"Elegí la contraseña ficticia del ejercicio para ensayar el acceso.")} checked={elecciones.clavePractica === "si"} onChange={e=>onChoice("clavePractica",e.target.checked ? "si" : "no")}/>
        {register && !created ? "Usar y repetir la contraseña ficticia del ejercicio" : "Usar la contraseña ficticia del ejercicio"}</label>
      {register && !created ? <><p>En el alta real se completa la contraseña dos veces y debe tener al menos 12 caracteres.</p>
        <button type="button" className="pc-primary" disabled={!ready} {...guide(ready,"Creá la cuenta de Mara y comprobá la indicación para iniciar sesión.")} onClick={()=>onChoice("alta","creada")}>Crear cuenta de cliente</button></>
        : <button type="button" className="pc-primary" disabled={!ready} {...guide(!register && ready,"Ya completaste los datos de acceso. Iniciá sesión para recuperar la ficha elegida.")}
          onClick={() => onComplete({acceso:access})}>Iniciar sesión y retomar la ficha</button>}
    </fieldset>
  </>;
}

function PracticeFile({elecciones, disabled, onChoice, onComplete}: ScenarioProps) {
  const selected = elecciones.archivo === "pdf-practica";
  return <>
    <p className="pc-context">Mi portal · Nueva cotización · <strong>{selectedCard(elecciones).name}</strong></p>
    <h3>Tus archivos</h3>
    <p>La imprenta calcula la cotización con las carillas del PDF. El taller recibe ese mismo archivo para imprimir.</p>
    {selected ? <>
      <div className="pc-document" {...guide(true,"Revisá el título y los datos de la salida en el afiche A4. Cuando compruebes que se leen completos, elegí «Aceptar la carilla revisada».")}>
        <img src="/tutorial/practica.webp" alt="Página del afiche Encuentro de caminantes. Salida el sábado a las 9 desde el Refugio del Valle."/>
        <div><small>Página 1 de 1 · A4</small><h4>{practicePdf.title}</h4>
          <p>Comprobá que el título y los datos de la salida se lean completos en la carilla.</p>
          <a className="pc-link" href="/tutorial/practica.pdf" download="Encuentro-de-caminantes.pdf">Descargar PDF de práctica</a></div>
      </div>
      <button type="button" disabled={disabled} className="pc-primary" onClick={() => onComplete({archivo:"pdf-practica",lectura:"revisado"})}>Aceptar la carilla revisada</button>
    </> : <div className="pc-file-picker">
      {elecciones.rechazo === "editable" ? <><p role="status" {...guide(true,"Leé el motivo del rechazo y fijate qué formato se necesita. Después elegí «Cargar el PDF de muestra» para probar con el archivo exportado.")}><strong>La carga fue rechazada.</strong> Afiche.docx es un documento editable. Exportalo como PDF de tamaño A4 y volvé a seleccionar el archivo.</p>
        <button type="button" disabled={disabled} className="pc-primary" onClick={() => onChoice("archivo","pdf-practica")}>Cargar el PDF de muestra</button></>
        : <button type="button" disabled={disabled} className="pc-secondary" data-practice-target data-practice-hint="Intentá cargar el archivo editable. El mensaje te indicará qué formato acepta la imprenta."
          onClick={() => onChoice("rechazo","editable")}>Intentar cargar Afiche.docx</button>}
    </div>}
  </>;
}

function PracticeBudget({elecciones, disabled, onChoice, onComplete}: ScenarioProps) {
  const copies = elecciones.copias || "1";
  const sides = elecciones.caras || "simple";
  return <>
    <p className="pc-context">{selectedCard(elecciones).name} · <strong>{practicePdf.title}</strong></p>
    <h3>Detalles de impresión</h3>
    {elecciones.ficha === "folletos" && <p>La ficha de folletos no tiene precio publicado. Para presupuestar este PDF el portal usa el formato, el papel y la impresión que elegís.</p>}
    <fieldset className="pc-fieldset" disabled={disabled}>
      <legend className="pc-legend">A4 · Papel de 80 g/m² · Blanco y negro</legend>
      <div className="pc-fields">
        <div className="pc-field"><label htmlFor="pc-copies">Cantidad de copias</label><select id="pc-copies" value={copies} data-practice-target={copies === "1" ? "" : undefined}
          data-practice-hint="Una copia cuesta $10. Probá con dos o más y compará el subtotal."
          onChange={e => onChoice("copias",e.target.value)}>
          {["1","2","3","5"].map(n => <option value={n} key={n}>{n}</option>)}
        </select></div>
        <div className="pc-field"><label htmlFor="pc-sides">Caras</label><select id="pc-sides" value={sides}
          onChange={e => onChoice("caras",e.target.value)}>
          <option value="simple">Simple faz</option><option value="doble">Doble faz</option>
        </select></div>
      </div>
      {sides === "doble" && <p>Este PDF tiene una sola página. Aun a doble faz, cada copia ocupa una hoja impresa de un solo lado.</p>}
      <p>Una copia de este afiche cuesta {money(String(sampleBaseRates.a4))} ARS. Cambiá la cantidad para comparar la cotización.</p>
      <div className="pc-amount" aria-live="polite" {...guide(copies !== "1","Compará el precio por carilla, la cantidad de copias y el subtotal. Podés cambiar la cantidad otra vez. Cuando el importe sea el que querés, elegí «Aceptar presupuesto».")}><div><strong>Subtotal de impresión</strong><small>{money(String(sampleBaseRates.a4))} ARS por carilla × {copies}</small></div><b>{total(elecciones)} ARS</b></div>
      <button className="pc-primary" type="button"
        disabled={copies === "1"} onClick={() => onComplete({copias:copies,caras:sides})}>Aceptar presupuesto</button>
    </fieldset>
  </>;
}

function PracticeCheckout({elecciones, disabled, onChoice, onComplete}: ScenarioProps) {
  const delivery = elecciones.entrega || "";
  const payment = elecciones.pago || "";
  return <>
    <p className="pc-context">Mi portal · <strong>Resumen de la cotización</strong></p>
    <h3>Entrega y pago</h3>
    <fieldset className="pc-fieldset" disabled={disabled}>
      <legend className="pc-legend">{practicePdf.title} · {elecciones.copias} {elecciones.copias === "1" ? "copia" : "copias"}</legend>
      <div className="pc-fields">
        <div className="pc-field"><label htmlFor="pc-delivery">Modalidad de entrega</label><select id="pc-delivery" value={delivery} data-practice-target={!delivery ? "" : undefined} data-practice-hint="Elegí retiro o envío si querés confirmar el pedido. También podés guardar la preparación para otro momento." onChange={e => onChoice("entrega",e.target.value)}>
          <option value="" disabled>Elegí la entrega</option><option value="sucursal">Retiro en sucursal</option><option value="domicilio">Envío a domicilio</option>
        </select></div>
        <div className="pc-field"><label htmlFor="pc-payment">Medio de pago</label><select id="pc-payment" value={payment} data-practice-target={delivery && !payment ? "" : undefined} data-practice-hint="Ahora elegí el medio de pago para poder confirmar el pedido de práctica." onChange={e => onChoice("pago",e.target.value)}>
          <option value="" disabled>Elegí el pago</option><option value="efectivo">Efectivo</option><option value="transferencia">Transferencia</option>
        </select></div>
      </div>
      {delivery && <p className="pc-note">{delivery === "domicilio" ? "Destino de muestra · Mara Paz, Calle del Papel 120. El envío del ejercicio está incluido." : "Retiro por mostrador · Sucursal Taller de Pliego Sur."}</p>}
      <div className="pc-fields"><label>Franja de entrega<select value={elecciones.franja || ""} {...guide(!!delivery && !!payment && !elecciones.franja,"Elegí la franja en que vas a retirar o recibir el trabajo.")} disabled={!delivery} onChange={e=>onChoice("franja",e.target.value)}>
        <option value="" disabled>Elegí una franja</option><option value="manana">Martes · 10 a 12 h</option><option value="tarde">Miércoles · 15 a 17 h</option>
      </select></label></div>
      <h4>Revisión final</h4>
      <p>El PDF tiene 1 carilla A4. Esta imprenta de ejemplo pide una seña del 30 %. La cotización muestra el cupo consultado y la franja se reserva al crear el pedido.</p>
      <dl className="pc-receipt" {...guide(!!delivery && !!payment && !!elecciones.franja && elecciones.acepta !== "si","Revisá el precio total, cuánto se pide de seña y qué saldo queda. Comprobá también la franja elegida y después marcá la casilla de aceptación.")}>
        <div><dt>Precio aceptado</dt><dd>{total(elecciones)} ARS</dd></div>
        <div><dt>Seña requerida</dt><dd>{money(String(Number(elecciones.copias) * sampleBaseRates.a4 * .3))} ARS</dd></div>
        <div><dt>Saldo tras acreditar la seña</dt><dd>{money(String(Number(elecciones.copias) * sampleBaseRates.a4 * .7))} ARS</dd></div>
      </dl>
      <label className="pc-check"><input type="checkbox" checked={elecciones.acepta === "si"} onChange={e=>onChoice("acepta",e.target.checked ? "si" : "no")}/>Acepto el PDF, el precio, la franja y las condiciones finales del pedido.</label>
      <p {...guide(!!delivery && !!payment && !!elecciones.franja && elecciones.acepta === "si","Leé qué pasa en cada caso y elegí si querés enviar el trabajo al taller o conservarlo en tus cotizaciones.")}>«Crear pedido» envía el trabajo al taller y reserva la franja. «Guardar la preparación» conserva la cotización para más adelante.</p>
      <div className="pc-actions">
        <button className="pc-primary" type="button"
          disabled={!delivery || !payment || !elecciones.franja || elecciones.acepta !== "si"}
          onClick={() => onComplete({salida:"confirmar"})}>Crear pedido</button>
        <button className="pc-secondary" type="button" onClick={() => onComplete({salida:"guardar"})}>Guardar la preparación</button>
      </div>
    </fieldset>
  </>;
}

function PracticeTracking({elecciones, disabled, onChoice, onComplete}: ScenarioProps) {
  const confirmed = elecciones.salida === "confirmar";
  const expected = confirmed ? "pedido" : "preparacion";
  const opened = elecciones.bandejaCliente;
  return <>
    <p className="pc-context">Mi portal → Inicio</p>
    <p {...guide(!opened,"Leé qué pasó con tu trabajo. Elegí «Mis pedidos» si lo confirmaste o «Mis cotizaciones» si lo guardaste.")}>{confirmed ? "Creaste el pedido. Abrí la sección que permite seguir su revisión." : "Guardaste una preparación. Elegí la sección donde podés retomarla antes de confirmar."}</p>
    <div className="pc-pills">{[["preparacion","Mis cotizaciones"],["pedido","Mis pedidos"]].map(([id,label]) =>
      <button type="button" key={id} disabled={disabled} aria-pressed={opened === id} onClick={()=>onChoice("bandejaCliente",id)}>{label}</button>)}</div>
    {opened && opened !== expected && <p role="status" className="pc-note" {...guide(true,"Leé por qué tu trabajo no aparece en esta sección y abrí la otra bandeja.")}>{confirmed ? "En Mis cotizaciones están los presupuestos. El trabajo confirmado tiene un número de pedido." : "En Mis pedidos aparecen los trabajos confirmados. La preparación aún espera tu decisión."}</p>}
    {opened === expected && <>
    <h3>{confirmed ? "Pedido PS-104 recibido" : "Preparación guardada"}</h3>
    <dl className="pc-receipt" {...guide(true,confirmed
      ? "Revisá los datos del pedido y abrí «Ver etapas del pedido» para ver qué hará el taller. Después elegí «Comprobar el trabajo encontrado»."
      : "Revisá el presupuesto y abrí «Revisar opciones guardadas» para comprobar las copias y el papel. Después elegí «Comprobar el trabajo encontrado».")}>
      <div><dt>Trabajo</dt><dd>{practicePdf.title}</dd></div>
      <div><dt>Ficha elegida</dt><dd>{selectedCard(elecciones).name}</dd></div>
      <div><dt>{confirmed ? "Importe del pedido" : "Presupuesto"}</dt><dd>{total(elecciones)} ARS</dd></div>
      {confirmed && <><div><dt>Entrega</dt><dd>{elecciones.entrega === "domicilio" ? "Envío a domicilio" : "Retiro en sucursal"}</dd></div>
        <div><dt>Pago elegido</dt><dd>{elecciones.pago === "efectivo" ? "Efectivo" : "Transferencia"}</dd></div></>}
    </dl>
    <p className="pc-note">{confirmed
      ? "El personal del taller revisa el archivo y el pago. Después registra la producción, controla la calidad y prepara la entrega. Podés consultar aquí el estado de cada etapa."
      : "La preparación sigue en Mis cotizaciones, con el PDF y las opciones que elegiste. Cuando decidas confirmarla, aparecerá en Mis pedidos."}</p>
    <details className="pc-tracking">
      <summary>{confirmed ? "Ver etapas del pedido" : "Revisar opciones guardadas"}</summary>
      {confirmed ? <ol>
        <li><strong>Pedido recibido</strong> · Confirmado por Mara Paz</li>
        <li><strong>Revisión del archivo y del pago</strong> · Pendiente en la sucursal</li>
        <li><strong>Producción y control de calidad</strong> · A la espera de la revisión</li>
        <li><strong>Entrega</strong> · Se habilita al terminar el trabajo</li>
      </ol> : <p>{practicePdf.title} · {elecciones.copias} {elecciones.copias === "1" ? "copia" : "copias"}
        {" · "}{elecciones.caras === "doble" ? "Doble faz" : "Simple faz"} · A4 de 80 g/m², en blanco y negro.</p>}
    </details>
    <button type="button" className="pc-primary" disabled={disabled}
      onClick={() => onComplete({revisionCliente:confirmed ? "pedido" : "preparacion"})}>Comprobar el trabajo encontrado</button>
    </>}
  </>;
}

function PracticeCorrection({elecciones, disabled, onChoice, onComplete}: ScenarioProps) {
  const replacement = elecciones.reemplazo === "margen";
  const sent = elecciones.respuestaCliente === "enviada";
  return <fieldset className="pc-fieldset" disabled={disabled}>
    <legend>Mis pedidos → Detalle del pedido → Correcciones</legend>
    <p>El taller preparó el pedido ficticio PED-024 para este capítulo. Su PDF tiene parte del título fuera del margen. El pedido espera tu respuesta antes de pasar a impresión.</p>
    <blockquote className="pc-note" {...guide(!elecciones.reemplazo && !sent,"Leé qué corrección pide la imprenta. Después elegí el PDF que resuelve el problema del título.")}><strong>Mensaje de la imprenta</strong><p>¿Podés enviar el afiche con el título completo dentro del área imprimible?</p></blockquote>
    <label className="pc-field">Archivo para la cotización de reemplazo<select value={elecciones.reemplazo ?? ""} disabled={sent} onChange={e=>onChoice("reemplazo",e.target.value)}>
      <option disabled value="">Seleccioná un PDF del ejercicio</option><option value="original">Afiche-original.pdf</option><option value="margen">Afiche-corregido.pdf</option>
    </select></label>
    {elecciones.reemplazo === "original" && <p role="status" className="pc-note" {...guide(!sent,"Compará el aviso con el pedido de la imprenta y elegí el archivo corregido.")}>Este es el archivo observado. Elegí la versión exportada con el título dentro del margen.</p>}
    {replacement && <div className="pc-document" {...guide(!sent && elecciones.revisoCorreccion !== "si","Revisá el título en el afiche y compará el importe y la franja con los del pedido. Después marcá la casilla de revisión.")}><img src="/tutorial/practica.webp" alt="Afiche corregido con el título Encuentro de caminantes completo"/><div><h4>Afiche corregido</h4>
      <p>El nuevo PDF conserva sus tres copias A4 y el título quedó completo. Importe anterior y nuevo del pedido de ejemplo: $30 ARS. La diferencia es $0 ARS. Se mantiene la franja de retiro del martes.</p></div></div>}
    {!sent && replacement && <><label className="pc-check"><input type="checkbox" checked={elecciones.revisoCorreccion === "si"} onChange={e=>onChoice("revisoCorreccion",e.target.checked ? "si" : "no")}/>
      Revisé el PDF propuesto, el importe y las condiciones de entrega.</label>
      <p {...guide(elecciones.revisoCorreccion === "si","Leé la respuesta que recibirá el taller. Después elegí «Enviar respuesta de corrección».")}>Respuesta de muestra para la imprenta: «Reemplacé el afiche y revisé el título completo».</p>
      <button type="button" className="pc-primary" disabled={elecciones.revisoCorreccion !== "si"} onClick={()=>onChoice("respuestaCliente","enviada")}>Enviar respuesta de corrección</button></>}
    {sent && <><p className="pc-note" role="status" {...guide(true,"Fijate en el nuevo estado del pedido y quién lo revisará. Después elegí «Comprobar regreso a revisión».")}><strong>Respuesta enviada · Pendiente de revisión.</strong> La persona que revisa los pedidos verá tu mensaje y el PDF corregido. Podés volver al detalle para seguir el estado.</p>
      <button className="pc-primary" type="button" onClick={()=>onComplete()}>Comprobar regreso a revisión</button></>}
  </fieldset>;
}

const scenes = {
  vidriera: Showroom, acceso: PracticeAccess, archivo: PracticeFile,
  presupuesto: PracticeBudget, pedido: PracticeCheckout, seguimiento: PracticeTracking, "correccion-cliente": PracticeCorrection,
};

export function ClientScenario(props: ScenarioProps) {
  const Scene = Object.hasOwn(scenes, props.paso) ? scenes[props.paso as keyof typeof scenes] : null;
  return Scene && <section className="practice-customer" aria-label="Escenario de cliente"><Scene {...props}/></section>;
}
