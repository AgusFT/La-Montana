"use client";

import {useState} from "react";
import {money} from "@/lib/quote-types";
import {practicePrice, sampleBaseRates} from "@/lib/tutorial-sample-rates";
import {segment} from "@/lib/tutorial-segments";
import type {ScenarioProps} from "@/lib/tutorial-practice";
import "@/app/tutorial/client.css";


const catalog = [
  {
    id: "impresiones", name: "Impresiones en blanco y negro", type: "Servicio",
    description: "Una carilla en papel A4 de 80 g/m², impresa a simple faz.",
    photo: "papel", alt: "Muestra de papel e impresión de la imprenta", rate: "a4",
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
    <div className="pc-hero" {...segment("imprenta","Reconocé la imprenta","Buscá el nombre **Imprenta Ejemplo** sobre la foto. Te indica en qué imprenta vas a cotizar. Estás en su vidriera pública y todavía podés mirar la oferta sin iniciar sesión.")}>
      <img src="/tutorial/taller.webp" alt="Trabajo gráfico de la imprenta de práctica"/>
      <div><p>Imprenta de práctica</p><h3>Imprenta Ejemplo</h3></div>
    </div>
    <p {...segment("precios","Cómo leer el precio antes de elegir","Fijate en las dos leyendas. **Desde** te da un punto de partida para comparar. Si leés **Consultá el precio**, la ficha todavía no muestra un importe. Cuando cotices con tu PDF y la cantidad de copias vas a ver el total de tu trabajo.")}>En la vidriera, <strong>Desde</strong> es la tarifa para la variante indicada. <strong>Consultá el precio</strong> permite consultar una categoría sin tarifa publicada.</p>
    <div className="pc-segment" {...segment("catalogo","Elegí qué querés imprimir","Compará la variante y el precio de las fichas. Elegí **Impresiones en blanco y negro** o **Folletos** para llevar esa categoría al portal. También podés usar los filtros o consultar por WhatsApp.","accion")}>
    <div className="pc-toolbar">
      <div role="group" aria-label="Filtrar el catálogo" className="pc-pills">
        {([["Todo","Todo"],["Producto","Productos"],["Servicio","Servicios"]] as const)
          .map(([value,label]) => <button type="button" key={value} aria-pressed={filter === value}
            onClick={() => setFilter(value)}>{label}</button>)}
      </div>
      <button type="button" className="pc-link" aria-expanded={chat} aria-controls="pc-chat" onClick={() => setChat(!chat)}>WhatsApp de muestra</button>
    </div>
    {chat && <aside id="pc-chat" className="pc-note"><strong>Conversación con Imprenta Ejemplo</strong>
      <p>«¡Hola! ¿Puedo consultar por un folleto?» · «Sí, contanos el tamaño y la cantidad.»</p>
      <p>En una vidriera publicada, el acceso a WhatsApp permite consultar a la imprenta antes de crear una cuenta.</p></aside>}
    <div className="pc-catalog" {...guide(true,"Leé la descripción y el precio de las fichas. Después elegí la que te interese para llevar esa categoría al portal.")}>
      {cards.map(card => <button key={card.id} className="pc-product" type="button" data-guide-control
        disabled={disabled} onClick={() => onComplete({ficha:card.id})}>
        <img src={'/tutorial/' + card.photo + '.webp'} alt={card.alt}/>
        <span className="pc-card-copy"><small>{card.type}</small><strong>{card.name}</strong>
          <span>{card.description}</span>
          <b>{practicePrice(card.rate)} <span aria-hidden="true">→</span></b>
        </span>
      </button>)}
    </div></div>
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
    <p className="pc-context" {...segment("categoria","La ficha viaja con vos","En **Vidriera → Acceso** podés ver qué ficha elegiste. Cuando ingreses, la vas a encontrar en la cotización.")}>Vidriera → Acceso · <strong>{selectedCard(elecciones).name}</strong></p>
    <p {...segment("identidad","Con qué datos vas a practicar","**Mara Paz** es una clienta ficticia. Usá los datos de su ficha para practicar cómo se registra o cómo ingresa alguien que ya tiene cuenta. Tu sesión sigue abierta con tu propia cuenta.")}>Ficha de práctica de <strong>Mara Paz</strong> · <strong>mara@pliegosur.example</strong>. En la imprenta, el registro público es para clientes. El Administrador crea las cuentas del personal desde Administración → Empleados.</p>
    {created && <p className="pc-note" role="status" data-guide-resume {...segment("confirmacion","Completaste el registro de práctica","Con los mismos datos ficticios, practicá ahora el ingreso para recuperar la ficha que elegiste.")}><strong>Alta simulada.</strong> Mara existe solo en el ejercicio. No se creó una cuenta ni se envió un correo.</p>}
    <fieldset className="pc-fieldset" disabled={disabled} data-guide-resume={(!created && (elecciones.acceso || elecciones.nombreMara || elecciones.correoPractica)) ? true : undefined}
      {...(preparing ? segment("registro","Practicá el alta de cliente","Ingresá el nombre, apellido y correo de **Mara Paz** y usá la contraseña de práctica. Para ensayar solo el ingreso, elegí **Ya tengo una cuenta**.","accion")
        : segment("ingreso","Practicá el ingreso al portal","Usá el correo de **Mara** y la contraseña ficticia. Elegí **Iniciar sesión y retomar la ficha** para recuperar el trabajo del ejercicio.","accion"))}>
      <legend>Acceso de práctica al portal de clientes</legend>
      {!created && <div className="pc-pills">
        <button type="button" aria-pressed={register} onClick={() => onChoice("acceso","registro")}>Crear cuenta</button>
        <button type="button" aria-pressed={!register} onClick={() => onChoice("acceso","ingreso")}>Ya tengo una cuenta</button>
      </div>}
      <div className="pc-fields">
        {preparing && <><label>Nombre<input autoComplete="off" {...guide(!hasName,"Copiá el nombre de la ficha de práctica: Mara.")} value={"Mara".slice(0,Number(elecciones.nombreMara || 0))}
          onChange={e=>fictitiousName("nombreMara","Mara",e.target.value)}/></label>
          <label>Apellido<input autoComplete="off" value={"Paz".slice(0,Number(elecciones.apellidoPaz || 0))}
            {...guide(hasName && !hasSurname,"Cargá el apellido de la ficha de práctica: Paz.")} onChange={e=>fictitiousName("apellidoPaz","Paz",e.target.value)}/></label></>}
        <label>Correo electrónico<select value={elecciones.correoPractica ?? ""} onChange={e=>onChoice("correoPractica",e.target.value)}
          {...guide(identityOK && !emailOK,"Elegí **mara@pliegosur.example**, el correo personal de la ficha de Mara.")}>
          <option value="" disabled>Elegí un correo ficticio</option><option value="taller">contacto@pliegosur.example</option><option value="mara">mara@pliegosur.example</option>
        </select></label>
      </div>
      {preparing && inputHint && <p role="status" className="pc-note">{inputHint}</p>}
      {elecciones.correoPractica === "taller" && <p className="pc-note" role="status">Este correo corresponde a la imprenta. Buscá el correo personal de Mara en la ficha.</p>}
      <label className="pc-check"><input type="checkbox" {...guide(identityOK && emailOK && !ready,"Elegí la contraseña ficticia del ejercicio para ensayar el acceso.")} checked={elecciones.clavePractica === "si"} onChange={e=>onChoice("clavePractica",e.target.checked ? "si" : "no")}/>
        {preparing ? "Usar y repetir la contraseña ficticia del ejercicio" : "Usar la contraseña ficticia del ejercicio"}</label>
      {preparing ? <><p>En el registro real, elegís una contraseña de al menos 12 caracteres y la escribís dos veces.</p>
        <button type="button" className="pc-primary" disabled={!ready} {...guide(ready,"Confirmá el alta simulada y leé la indicación para practicar el ingreso.")} onClick={()=>onChoice("alta","creada")}>Crear cuenta de cliente</button></>
        : <button type="button" className="pc-primary" disabled={!ready} {...guide(ready,"Ya completaste los datos de acceso. Iniciá sesión para recuperar la ficha elegida.")}
          onClick={() => onComplete({acceso:access})}>Iniciar sesión y retomar la ficha</button>}
    </fieldset>
  </>;
}

function PracticeFile({elecciones, disabled, onChoice, onComplete}: ScenarioProps) {
  const selected = elecciones.archivo === "pdf-practica";
  return <>
    <p className="pc-context">Mi portal · Nueva cotización · <strong>{selectedCard(elecciones).name}</strong></p>
    <h3>Tus archivos</h3>
    <p {...segment("destino","El archivo que llegará a la imprenta","Revisá el **PDF** antes de seguir. Su tamaño y la cantidad de carillas se usan para calcular el precio.")}>La imprenta usa el mismo PDF para cotizar e imprimir tu trabajo.</p>
    {selected ? <>
      <div className="pc-document" data-guide-resume {...segment("carilla","Revisá la carilla que se va a imprimir","Leé el título y la hora de salida en la imagen. Comprobá que el afiche entra completo en **una carilla A4**.")}>
        <img src="/tutorial/practica.webp" alt="Página del afiche Encuentro de caminantes. Salida el sábado a las 9 desde el Refugio del Valle."/>
        <div><small>Página 1 de 1 · A4</small><h4>{practicePdf.title}</h4>
          <p>Comprobá que el título y los datos de la salida se lean completos en la carilla.</p>
          <a className="pc-link" href="/tutorial/practica.pdf" download="Encuentro-de-caminantes.pdf">Descargar PDF de práctica</a></div>
      </div>
      <button type="button" disabled={disabled} className="pc-primary" data-guide-control {...segment("revisar","Aceptá el PDF revisado","Después de revisar la carilla, elegí **Aceptar la carilla revisada** para pasar a las opciones de impresión.","accion")} onClick={() => onComplete({archivo:"pdf-practica",lectura:"revisado"})}>Aceptar la carilla revisada</button>
    </> : <div className="pc-file-picker">
      {elecciones.rechazo === "editable" ? <><p role="status" data-guide-resume {...segment("rechazo","Por qué falló la carga","**Afiche.docx** es un original editable. Para conservar los márgenes de impresión, exportalo como PDF y volvé a cargarlo.")}><strong>La carga fue rechazada.</strong> Afiche.docx es un documento editable. Exportalo como PDF de tamaño A4 y volvé a seleccionar el archivo.</p>
        <button type="button" disabled={disabled} className="pc-primary" data-guide-control {...segment("cargar","Probá con el archivo exportado","Elegí **Cargar el PDF de muestra**. Podrás revisar cómo llega la página a la imprenta.","accion")} onClick={() => onChoice("archivo","pdf-practica")}>Cargar el PDF de muestra</button></>
        : <button type="button" disabled={disabled} className="pc-secondary" data-guide-control {...segment("editable","Probá qué pasa con un editable","Intentá cargar **Afiche.docx** para conocer el aviso que te ayuda a resolver una carga rechazada.","accion")} data-practice-target data-practice-hint="Intentá cargar el archivo editable. El mensaje te indicará qué formato acepta la imprenta."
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
      <legend className="pc-legend" {...segment("variante","Qué se está presupuestando","El valor por carilla corresponde a esta combinación de **A4, papel de 80 g/m² y blanco y negro**. Una sola copia del afiche tiene una carilla.")}>A4 · Papel de 80 g/m² · Blanco y negro</legend>
      <div className="pc-fields" {...segment("copias","Compará dos cantidades",copies === "1" ? "En **Cantidad de copias** elegí dos o más. Mirá cómo se actualiza el subtotal para el mismo archivo." : "Podés volver a cambiar la **cantidad** o las **caras**. Cuando tengas la combinación que querés comparar, pasá al subtotal.",copies === "1" ? "accion" : "lectura")}>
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
      <div className="pc-amount" aria-live="polite" data-guide-resume={copies !== "1" || undefined} {...(copies !== "1" ? segment("importe","Cómo se obtiene el subtotal",`Multiplicá el precio de una carilla por **${copies} copias**. El subtotal que vas a aceptar es **${total(elecciones)} ARS**.`) : {})}><div><strong>Subtotal de impresión</strong><small>{money(String(sampleBaseRates.a4))} ARS por carilla × {copies}</small></div><b>{total(elecciones)} ARS</b></div>
      <button className="pc-primary" type="button" data-guide-control {...(copies !== "1" ? segment("presupuesto","Elegí el presupuesto para continuar","Si el importe coincide con tu trabajo, elegí **Aceptar presupuesto**. En el paso siguiente vas a organizar la entrega y el pago.","accion") : {})}
        disabled={copies === "1"} onClick={() => onComplete({copias:copies,caras:sides})}>Aceptar presupuesto</button>
    </fieldset>
  </>;
}

function PracticeCheckout({elecciones, disabled, onChoice, onComplete}: ScenarioProps) {
  const delivery = elecciones.entrega || "";
  const payment = elecciones.pago || "";
  const price = Number(elecciones.copias) * sampleBaseRates.a4;
  const deposit = money(String(price * .3));
  const balance = money(String(price * .7));
  return <>
    <p className="pc-context" {...segment("trabajo","De la cotización al pedido","En el **resumen de la cotización** vas a decidir si guardás lo preparado o lo enviás a la imprenta. Primero revisá el importe y sus condiciones.")}>Mi portal · <strong>Resumen de la cotización</strong></p>
    <h3>Entrega y pago</h3>
    <fieldset className="pc-fieldset" disabled={disabled}>
      <legend className="pc-legend">{practicePdf.title} · {elecciones.copias} {elecciones.copias === "1" ? "copia" : "copias"}</legend>
      <dl className="pc-receipt">
        <div {...segment("precio","El precio del trabajo completo","Este es el **precio aceptado** por todas las copias de tu PDF. Sirve de referencia para calcular la seña y el saldo.")}><dt>Precio aceptado</dt><dd>{total(elecciones)} ARS</dd></div>
        <div {...segment("sena","Cuánto adelantar",`Buscá **Seña requerida**. De los ${total(elecciones)} ARS del pedido, esta imprenta pide adelantar **${deposit} ARS**. Ese importe cubre el 30 % del total.`)}><dt>Seña requerida</dt><dd>{deposit} ARS</dd></div>
        <div {...segment("saldo","Cuánto quedará por pagar",`Leé el **saldo**. Cuando la imprenta acredite los ${deposit} ARS de la seña, te quedarán **${balance} ARS** por pagar. Así podés distinguir cuánto adelantar ahora y cuánto reservar para después.`)}><dt>Saldo tras acreditar la seña</dt><dd>{balance} ARS</dd></div>
      </dl>
      <p className="pc-note" {...segment("franja","Cuándo se reserva el retiro o el envío","Una **franja de entrega** combina día y horario. La cotización consulta el cupo y el pedido confirmado reserva esa franja para tu trabajo.")}>La franja queda reservada al elegir <strong>Crear pedido</strong>.</p>
      <div className="pc-segment" data-guide-resume={!!(delivery || payment) || undefined} {...segment("decision","Guardar o enviar a la imprenta","Para confirmar, elegí **entrega, medio de pago y franja**. Revisá las condiciones y creá el pedido. Si preferís decidir más tarde, elegí **Guardar la preparación**.","accion")}>
      <div className="pc-fields">
        <div className="pc-field"><label htmlFor="pc-delivery">Modalidad de entrega</label><select id="pc-delivery" value={delivery} data-practice-target={!delivery ? "" : undefined} data-practice-hint="Elegí retiro o envío si querés confirmar el pedido. También podés guardar la preparación para otro momento." onChange={e => onChoice("entrega",e.target.value)}>
          <option value="" disabled>Elegí la entrega</option><option value="sucursal">Retiro en sucursal</option><option value="domicilio">Envío a domicilio</option>
        </select></div>
        <div className="pc-field"><label htmlFor="pc-payment">Medio de pago</label><select id="pc-payment" value={payment} data-practice-target={delivery && !payment ? "" : undefined} data-practice-hint="Ahora elegí el medio de pago para poder confirmar el pedido de práctica." onChange={e => onChoice("pago",e.target.value)}>
          <option value="" disabled>Elegí el pago</option><option value="efectivo">Efectivo</option><option value="transferencia">Transferencia</option>
        </select></div>
      </div>
      {delivery && <p className="pc-note">{delivery === "domicilio" ? "Destino de muestra · Mara Paz, Calle del Papel 120. El envío del ejercicio está incluido." : "Retiro por mostrador · Sucursal Taller de Imprenta Ejemplo."}</p>}
      <div className="pc-fields"><label>Franja de entrega<select value={elecciones.franja || ""} {...guide(!!delivery && !!payment && !elecciones.franja,"Elegí la franja en que vas a retirar o recibir el trabajo.")} disabled={!delivery} onChange={e=>onChoice("franja",e.target.value)}>
        <option value="" disabled>Elegí una franja</option><option value="manana">Martes · 10 a 12 h</option><option value="tarde">Miércoles · 15 a 17 h</option>
      </select></label></div>
      <label className="pc-check"><input type="checkbox" {...guide(!!delivery && !!payment && !!elecciones.franja && elecciones.acepta !== "si","Comprobá los datos y marcá la casilla cuando estés de acuerdo.")} checked={elecciones.acepta === "si"} onChange={e=>onChoice("acepta",e.target.checked ? "si" : "no")}/>Acepto el PDF, el precio, la franja y las condiciones finales del pedido.</label>
      <p>«Crear pedido» envía el trabajo a la imprenta. «Guardar la preparación» conserva la cotización para más adelante.</p>
      <div className="pc-actions">
        <button className="pc-primary" type="button" {...guide(!!delivery && !!payment && !!elecciones.franja && elecciones.acepta === "si","Elegí si querés crear el pedido o guardar la preparación.")}
          disabled={!delivery || !payment || !elecciones.franja || elecciones.acepta !== "si"}
          onClick={() => onComplete({salida:"confirmar"})}>Crear pedido</button>
        <button className="pc-secondary" type="button" onClick={() => onComplete({salida:"guardar"})}>Guardar la preparación</button>
      </div></div>
    </fieldset>
  </>;
}

function PracticeTracking({elecciones, disabled, onChoice, onComplete}: ScenarioProps) {
  const confirmed = elecciones.salida === "confirmar";
  const expected = confirmed ? "pedido" : "preparacion";
  const opened = elecciones.bandejaCliente;
  return <>
    <p className="pc-context">Mi portal → Inicio</p>
    <p {...segment("definicion","Qué pasó con tu trabajo",confirmed ? "Lo enviaste a la imprenta. En **Mis pedidos** vas a encontrar su identificador y el estado de la revisión." : "Guardaste la preparación. **Mis cotizaciones** conserva tus opciones para retomarlas cuando decidas imprimir.")}>{confirmed ? "Creaste el pedido. Abrí la sección que permite seguir su revisión." : "Guardaste una preparación. Elegí la sección donde podés retomarla antes de confirmar."}</p>
    <div className="pc-segment" data-guide-resume={!!opened && opened !== expected || undefined} {...(opened !== expected ? segment("bandeja","Elegí dónde buscar","Abrí la sección que corresponde a la decisión que tomaste. Un **pedido** ya está confirmado y una **cotización** conserva lo preparado.","accion") : {})}>
    <div className="pc-pills">{[["preparacion","Mis cotizaciones"],["pedido","Mis pedidos"]].map(([id,label]) =>
      <button type="button" key={id} data-guide-control={id === expected || undefined} disabled={disabled} aria-pressed={opened === id} onClick={()=>onChoice("bandejaCliente",id)}>{label}</button>)}</div>
    {opened && opened !== expected && <p role="status" className="pc-note" {...guide(true,"Leé por qué tu trabajo no aparece en esta sección y abrí la otra bandeja.")}>{confirmed ? "En Mis cotizaciones están los presupuestos. El trabajo confirmado tiene un número de pedido." : "En Mis pedidos aparecen los trabajos confirmados. La preparación aún espera tu decisión."}</p>}
    </div>{opened === expected && <>
    <h3>{confirmed ? "Pedido PS-104 recibido" : "Preparación guardada"}</h3>
    <dl className="pc-receipt" data-guide-resume {...segment("trabajo","Reconocé el trabajo",confirmed ? "Revisá **trabajo, importe y entrega**. El número PS-104 identifica este pedido cuando consultás a la imprenta." : "Comprobá el **nombre del archivo y el presupuesto**. Son las opciones de la cotización que guardaste.")} {...guide(true,confirmed
      ? "Revisá los datos del pedido y abrí «Ver etapas del pedido» para ver qué hará la imprenta. Después elegí «Comprobar el trabajo encontrado»."
      : "Revisá el presupuesto y abrí «Revisar opciones guardadas» para comprobar las copias y el papel. Después elegí «Comprobar el trabajo encontrado».")}>
      <div><dt>Trabajo</dt><dd>{practicePdf.title}</dd></div>
      <div><dt>Ficha elegida</dt><dd>{selectedCard(elecciones).name}</dd></div>
      <div><dt>{confirmed ? "Importe del pedido" : "Presupuesto"}</dt><dd>{total(elecciones)} ARS</dd></div>
      {confirmed && <><div><dt>Entrega</dt><dd>{elecciones.entrega === "domicilio" ? "Envío a domicilio" : "Retiro en sucursal"}</dd></div>
        <div><dt>Pago elegido</dt><dd>{elecciones.pago === "efectivo" ? "Efectivo" : "Transferencia"}</dd></div></>}
    </dl>
    <details className="pc-tracking" {...segment("etapas",confirmed ? "Las próximas etapas del pedido" : "Las opciones guardadas",confirmed ? "Desplegá **Ver etapas del pedido**. Primero la imprenta revisa el archivo y el pago, luego produce y controla la calidad antes de entregar." : "Desplegá **Revisar opciones guardadas**. Ahí podés comprobar el papel, las copias y las caras antes de decidir si vas a confirmar.")}>
      <summary>{confirmed ? "Ver etapas del pedido" : "Revisar opciones guardadas"}</summary>
      {confirmed ? <ol>
        <li><strong>Pedido recibido</strong> · Confirmado por Mara Paz</li>
        <li><strong>Revisión del archivo y del pago</strong> · Pendiente en la sucursal</li>
        <li><strong>Producción y control de calidad</strong> · A la espera de la revisión</li>
        <li><strong>Entrega</strong> · Se habilita al terminar el trabajo</li>
      </ol> : <p>{practicePdf.title} · {elecciones.copias} {elecciones.copias === "1" ? "copia" : "copias"}
        {" · "}{elecciones.caras === "doble" ? "Doble faz" : "Simple faz"} · A4 de 80 g/m², en blanco y negro.</p>}
    </details>
    <div className="pc-segment" {...segment("comprobar","Terminaste de localizar tu trabajo","Ya sabés dónde encontrarlo y qué datos revisar. Continuá para practicar cómo responder si la imprenta pide una corrección.")}>
      <p className="pc-note">{confirmed
        ? "La imprenta revisa el archivo y el pago. Desde el detalle podés seguir el trabajo hasta que esté listo para entregar."
        : "La preparación sigue en Mis cotizaciones con el PDF y las opciones que elegiste. Cuando decidas confirmarla aparecerá en Mis pedidos."}</p>
      <button type="button" className="pc-primary" disabled={disabled} data-guide-next
      onClick={() => onComplete({revisionCliente:confirmed ? "pedido" : "preparacion"})}>Comprobar el trabajo encontrado</button></div>
    </>}
  </>;
}

function PracticeCorrection({elecciones, disabled, onChoice, onComplete}: ScenarioProps) {
  const replacement = elecciones.reemplazo === "margen";
  const sent = elecciones.respuestaCliente === "enviada";
  return <fieldset className="pc-fieldset" disabled={disabled}>
    <legend>Mis pedidos → Detalle del pedido → Correcciones</legend>
    <p {...segment("pedido","Un pedido espera tu respuesta","Abriste las correcciones del **PED-024**. La imprenta detectó un problema en el archivo y está esperando que le respondas antes de imprimir.")}>La imprenta preparó el pedido ficticio <strong>PED-024</strong> para este capítulo. Su PDF tiene parte del título fuera del margen. El pedido espera tu respuesta antes de pasar a impresión.</p>
    <blockquote className="pc-note" {...segment("mensaje","Qué te pide la imprenta","Fijate en la indicación concreta: el **título** debe entrar en el área imprimible de la carilla. Es lo que tenés que verificar en el reemplazo.")} {...guide(!elecciones.reemplazo && !sent,"Leé qué corrección pide la imprenta. Después elegí el PDF que resuelve el problema del título.")}><strong>Mensaje de la imprenta</strong><p>¿Podés enviar el afiche con el título completo dentro del área imprimible?</p></blockquote>
    <div className="pc-segment" data-guide-resume={elecciones.reemplazo==="original" || undefined} {...(!sent && !replacement ? segment("archivo","Elegí el archivo de reemplazo","Elegí el **PDF corregido**. Podrás revisar su imagen y las condiciones antes de enviarlo a la imprenta.","accion") : {})}>
    <label className="pc-field">Archivo para la cotización de reemplazo<select value={elecciones.reemplazo ?? ""} disabled={sent} onChange={e=>onChoice("reemplazo",e.target.value)}>
      <option disabled value="">Seleccioná un PDF del ejercicio</option><option value="original">Afiche-original.pdf</option><option value="margen">Afiche-corregido.pdf</option>
    </select></label>
    {elecciones.reemplazo === "original" && <p role="status" className="pc-note" {...guide(!sent,"Compará el aviso con el pedido de la imprenta y elegí el archivo corregido.")}>Este es el archivo observado. Elegí la versión exportada con el título dentro del margen.</p>}
    </div>
    {replacement && <><div className="pc-document" data-guide-resume={!sent && elecciones.revisoCorreccion !== "si" || undefined} {...segment("carilla","Mirá el margen corregido","Seguí el borde del título **Encuentro de caminantes**. Comprobá en la vista del afiche que todas las letras queden dentro del A4.")}><img src="/tutorial/practica.webp" alt="Afiche corregido con el título Encuentro de caminantes completo"/><div><h4>Afiche corregido</h4><p>El título quedó completo en el archivo de reemplazo.</p></div></div>
      <p {...segment("condiciones","Compará precio y entrega","Verificá la **diferencia de precio** y la franja de retiro antes de aceptar la corrección. En este ejemplo las condiciones se mantienen.")}>Se conservan las tres copias A4. El importe anterior y el nuevo son $30 ARS. La diferencia es <strong>$0 ARS</strong>. Se mantiene el retiro del martes.</p></>}
    {!sent && replacement && <div className="pc-segment" data-guide-resume={elecciones.revisoCorreccion === "si" || undefined} {...segment("responder","Enviá la respuesta a la imprenta","Marcá que revisaste **archivo, precio y entrega**. Leé el mensaje de muestra y enviá la respuesta para que la imprenta revise el nuevo PDF.","accion")}><label className="pc-check"><input type="checkbox" data-guide-control={elecciones.revisoCorreccion !== "si" || undefined} checked={elecciones.revisoCorreccion === "si"} onChange={e=>onChoice("revisoCorreccion",e.target.checked ? "si" : "no")}/>
      Revisé el PDF propuesto, el importe y las condiciones de entrega.</label>
      <p {...guide(elecciones.revisoCorreccion === "si","Leé la respuesta que recibirá la imprenta. Después elegí «Enviar respuesta de corrección».")}>Respuesta de muestra para la imprenta: «Reemplacé el afiche y revisé el título completo».</p>
      <button type="button" className="pc-primary" data-guide-control={elecciones.revisoCorreccion === "si" || undefined} disabled={elecciones.revisoCorreccion !== "si"} onClick={()=>onChoice("respuestaCliente","enviada")}>Enviar respuesta de corrección</button></div>}
    {sent && <div className="pc-segment" data-guide-resume {...segment("resultado","El pedido volvió a revisión","**Pendiente de revisión** significa que la imprenta recibió tu respuesta y puede comprobar el PDF corregido. Podés seguir el pedido desde su detalle.")}><p className="pc-note" role="status" {...guide(true,"Fijate en el nuevo estado del pedido y quién lo revisará. Después elegí «Comprobar regreso a revisión».")}><strong>Respuesta enviada · Pendiente de revisión.</strong> La persona que revisa los pedidos verá tu mensaje y el PDF corregido. Podés volver al detalle para seguir el estado.</p>
      <button className="pc-primary" type="button" data-guide-next onClick={()=>onComplete()}>Comprobar regreso a revisión</button></div>}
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
