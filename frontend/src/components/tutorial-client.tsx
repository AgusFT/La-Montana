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
    <div className="pc-catalog">
      {cards.map((card, index) => <button key={card.id} className="pc-product" type="button"
        data-practice-target={index === 0 ? "" : undefined}
        data-practice-hint="Elegí una de las fichas para retomar esa categoría al entrar al portal. Podés explorar los filtros o probar WhatsApp antes de ingresar." disabled={disabled} onClick={() => onComplete({ficha:card.id})}>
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
  return <>
    <p className="pc-context">Ficha elegida · <strong>{selectedCard(elecciones).name}</strong></p>
    <fieldset className="pc-fieldset" disabled={disabled}>
      <legend>Acceso al portal de clientes</legend>
      <div className="pc-pills">
        <button type="button" aria-pressed={register} onClick={() => onChoice("acceso","registro")}>Crear cuenta</button>
        <button type="button" aria-pressed={!register} onClick={() => onChoice("acceso","ingreso")}>Ya tengo una cuenta</button>
      </div>
      <div className="pc-fields">
        {register && <label>Nombre y apellido<input value="Mara Paz" readOnly/></label>}
        <label>Correo de ejemplo<input value="mara@pliegosur.example" type="text" readOnly/></label>
      </div>
      <p>La identidad ya está preparada para ensayar el acceso. Al entrar vas a retomar tu ficha en el portal.</p>
      <button type="button" className="pc-primary" data-practice-target data-practice-hint="Elegí crear una cuenta o ingresar con la identidad de muestra. Este botón abre el portal ficticio con tu ficha." onClick={() => onComplete({acceso:access})}>
        {register ? "Crear cuenta de práctica y entrar" : "Ingresar con la cuenta de práctica"}
      </button>
    </fieldset>
  </>;
}

function PracticeFile({elecciones, disabled, onChoice, onComplete}: ScenarioProps) {
  const selected = elecciones.archivo === "pdf-practica";
  return <>
    <p className="pc-context">Mi portal · Nueva cotización · <strong>{selectedCard(elecciones).name}</strong></p>
    <h3>Tus archivos</h3>
    {selected ? <>
      <div className="pc-document">
        <img src="/tutorial/practica.webp" alt="Página del afiche Encuentro de caminantes. Salida el sábado a las 9 desde el Refugio del Valle."/>
        <div><small>Página 1 de 1 · A4</small><h4>{practicePdf.title}</h4>
          <p>Comprobá que el título y los datos de la salida se lean completos en la carilla.</p>
          <a className="pc-link" href="/tutorial/practica.pdf" download="Encuentro-de-caminantes.pdf">Descargar PDF de práctica</a></div>
      </div>
      <button type="button" disabled={disabled} className="pc-primary" data-practice-target data-practice-hint="Revisá el afiche antes de aceptarlo. Su única carilla es la que se va a presupuestar." onClick={() => onComplete({archivo:"pdf-practica",lectura:"revisado"})}>Aceptar la carilla revisada</button>
    </> : <div className="pc-file-picker"><p>Usá el afiche de práctica para preparar tu impresión. Tiene una carilla A4.</p>
      <button type="button" disabled={disabled} className="pc-primary" data-practice-target data-practice-hint="Cargá el afiche del ejercicio. Aparecerá una vista de su única carilla para revisarla." onClick={() => onChoice("archivo","pdf-practica")}>Cargar el PDF de muestra</button>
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
        <div className="pc-field"><label htmlFor="pc-copies">Cantidad de copias</label><select id="pc-copies" value={copies} data-practice-target={!elecciones.copias ? "" : undefined}
          data-practice-hint="Podés cambiar las copias. Con tres, el subtotal será el precio de tres carillas. También podés aceptar el presupuesto de una copia."
          onChange={e => onChoice("copias",e.target.value)}>
          {["1","2","3","5"].map(n => <option value={n} key={n}>{n}</option>)}
        </select></div>
        <div className="pc-field"><label htmlFor="pc-sides">Caras</label><select id="pc-sides" value={sides} data-practice-target={elecciones.copias && !elecciones.caras ? "" : undefined}
          data-practice-hint="Dejá simple faz o probá doble faz. El afiche tiene una sola página por copia."
          onChange={e => onChoice("caras",e.target.value)}>
          <option value="simple">Simple faz</option><option value="doble">Doble faz</option>
        </select></div>
      </div>
      {sides === "doble" && <p>Este PDF tiene una sola página. Aun a doble faz, cada copia ocupa una hoja impresa de un solo lado.</p>}
      <div className="pc-amount" aria-live="polite"><div><strong>Subtotal de impresión</strong><small>{money(String(sampleBaseRates.a4))} ARS por carilla × {copies}</small></div><b>{total(elecciones)} ARS</b></div>
      <button className="pc-primary" type="button" data-practice-target={elecciones.copias && elecciones.caras ? "" : undefined}
        data-practice-hint="Compará el subtotal con el precio de la carilla y aceptá el presupuesto que querés usar."
        onClick={() => onComplete({copias:copies,caras:sides})}>Aceptar presupuesto</button>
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
      <div className="pc-amount"><span>Total de práctica</span><b>{total(elecciones)} ARS</b></div>
      <div className="pc-actions">
        <button className="pc-primary" type="button" data-practice-target={delivery && payment ? "" : undefined} data-practice-hint="Revisá el total, el destino y el pago. Confirmá para seguir tu pedido o conservá el trabajo en Mis cotizaciones." disabled={!delivery || !payment}
          onClick={() => onComplete({salida:"confirmar",entrega:delivery,pago:payment})}>Confirmar pedido de práctica</button>
        <button className="pc-secondary" type="button" onClick={() => onComplete({salida:"guardar"})}>Guardar la preparación</button>
      </div>
      <p>Guardar conserva el trabajo para más adelante. Confirmar lo envía a la bandeja ficticia del taller.</p>
    </fieldset>
  </>;
}

function PracticeTracking({elecciones, disabled, onComplete}: ScenarioProps) {
  const confirmed = elecciones.salida === "confirmar";
  return <>
    <p className="pc-context">Mi portal · <strong>{confirmed ? "Mis pedidos" : "Mis cotizaciones"}</strong></p>
    <h3>{confirmed ? "Pedido PS-104 recibido" : "Preparación guardada"}</h3>
    <dl className="pc-receipt">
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
    <button type="button" className="pc-primary" data-practice-target data-practice-hint="Comprobá en qué parte del portal quedó tu trabajo y finalizá este recorrido." disabled={disabled}
      onClick={() => onComplete({revisionCliente:confirmed ? "pedido" : "preparacion"})}>Finalizar recorrido de cliente</button>
  </>;
}

const scenes = {
  vidriera: Showroom, acceso: PracticeAccess, archivo: PracticeFile,
  presupuesto: PracticeBudget, pedido: PracticeCheckout, seguimiento: PracticeTracking,
};

export function ClientScenario(props: ScenarioProps) {
  const Scene = Object.hasOwn(scenes, props.paso) ? scenes[props.paso as keyof typeof scenes] : null;
  return Scene && <section className="practice-customer" aria-label="Escenario de cliente"><Scene {...props}/></section>;
}
