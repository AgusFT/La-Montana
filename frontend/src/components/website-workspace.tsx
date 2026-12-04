//#region ENCABEZADO · src/components/website-workspace.tsx
/*
 * ========================================================================
 * ARCHIVO: src/components/website-workspace.tsx
 * ========================================================================
 * FUNCIÓN
 * Coordina el asistente del sitio web, contenido, fichas e imágenes, orden de secciones, guardado
 * del borrador, revisión y publicación explícita.
 *
 * ------------------------------------------------------------------------
 * COMPONENTES, FUNCIONES Y MÉTODOS DECLARADOS
 * Incluye funciones nombradas, auxiliares anidadas y callbacks asignados a un nombre. Ámbito ::
 * firma identifica funciones internas; el retorno se muestra cuando está declarado explícitamente.
 * - [async] readState()
 * - [export] WebsiteWorkspace({initial,previewPath}: {initial:SiteState;previewPath?:string})
 *   Componente de interfaz.
 * - [async] WebsiteWorkspace :: loadCatalog()
 * - [async] WebsiteWorkspace :: loadImages()
 * - WebsiteWorkspace :: imported(image: WebImage)
 * - WebsiteWorkspace :: useImage(id: string, target: string)
 * - WebsiteWorkspace :: setBrandImage(target: "logo" | "portada", id: string | null)
 * - WebsiteWorkspace :: changeService(card: SiteCard, service: string)
 * - WebsiteWorkspace :: change<K extends keyof SiteContent>(key: K, value: SiteContent[K])
 * - WebsiteWorkspace :: cardChange(id: string, update: Partial<SiteCard>)
 * - WebsiteWorkspace :: adopt(value: SiteState)
 * - WebsiteWorkspace :: navigate(next: number)
 * - [async] WebsiteWorkspace :: send(next?: Command)
 * - WebsiteWorkspace :: save(next?: number)
 * - [async] WebsiteWorkspace :: consult()
 * - WebsiteWorkspace :: moveSection(index: number, direction: number)
 *
 * ------------------------------------------------------------------------
 * TIPOS DECLARADOS
 * - Command (tipo).
 *
 * ------------------------------------------------------------------------
 * VALORES DE MÓDULO Y REEXPORTACIONES
 * - ownerSteps [const].
 * - help [const].
 * ========================================================================
 */
//#endregion

"use client";
import {useEffect,useRef,useState} from "react";
import {useStepNavigation} from "./use-step-navigation";
import {WebsiteMedia} from "./website-media";
import {isWebImage,type WebImage} from "@/lib/website-media-types";
import {useNavigationGuard,useConfirmNavigation} from "./navigation-boundary";
import {secureMutation,MutationError} from "@/lib/secure-mutation";
import {catalogDate} from "@/lib/catalog-types";
import {isSiteState,isSiteReview,isSitePublication,isSiteOptions,normalizedWhatsapp,differingSiteFields,sectionLabels,type SiteOptions,type SiteState,type SiteContent,type SiteCard,type SiteReview,type SiteSection} from "@/lib/website-types";
const ownerSteps=["Identidad de la imprenta","Funcionamiento local y carpeta","Biblioteca de imágenes","Productos y servicios","Contenido y vista previa","Revisar y publicar"];
const help=[
 "Elegí el nombre y el mensaje con los que se presentará tu imprenta. Estos datos serán públicos al publicar; no ingreses contraseñas ni datos de acceso personales. El logotipo y la portada son opcionales y se eligen desde la biblioteca.",
 "Desde esta instalación podés consultar la dirección de la vidriera.",
 "Elegí las imágenes que representan a la imprenta. Las fotos subidas quedan en la biblioteca y podés reutilizarlas en las fichas.",
 "Cada ficha presenta una categoría del catálogo. Elegí una variante y cantidad para mostrar su tarifa vigente. Las fichas sin tarifa muestran «Consultá el precio».",
 "Elegí las secciones y su orden. Guardá el borrador para revisar su versión en escritorio y móvil. Esta vista previa es privada; la página pública conserva la última publicación hasta que confirmes otra.",
 "Revisá los datos que verá cualquier visitante. Publicar cambia la página pública de una sola vez; no modifica pedidos, precios ni reglas operativas. Si falta algo, volvé al paso indicado y guardá la corrección.",
];
type Command={kind:"save"|"publish";body:string;next?:number};
async function readState(){const r=await fetch("/api/admin/pagina-web",{cache:"no-store"});const v:unknown=await r.json();if(!r.ok||!isSiteState(v))throw new Error("No pudimos consultar la versión guardada del sitio.");return v;}
export function WebsiteWorkspace({initial,previewPath="/administracion/pagina-web/vista-previa"}:{initial:SiteState;previewPath?:string}){
 const[state,setState]=useState(initial),[content,setContent]=useState<SiteContent>(initial.borrador.contenido),[folder,setFolder]=useState(initial.borrador.carpeta);
 const[phase,setPhase]=useState(1),[reached,setReached]=useState(initial.borrador.version>1?6:1),[localUrl,setLocalUrl]=useState(""),[catalog,setCatalog]=useState<SiteOptions|null>(null);
 const [catalogError,setCatalogError]=useState("");
 const {publicar:canPublish,carpeta:canManageFolder}=state.permisos;
 const steps=ownerSteps.map((label,i)=>i===1&&!canManageFolder?"Dirección de la página":i===5&&!canPublish?"Revisar borrador":label);
 const[busy,setBusy]=useState(false),[uncertain,setUncertain]=useState(false),[error,setError]=useState(""),[message,setMessage]=useState(""),[conflict,setConflict]=useState(false),[latest,setLatest]=useState<SiteState|null>(null);
 const[review,setReview]=useState<SiteReview|null>(null),[reviewLoading,setReviewLoading]=useState(false),[reviewEpoch,setReviewEpoch]=useState(0),[confirmed,setConfirmed]=useState(false),[mobile,setMobile]=useState(false);
 const[images,setImages]=useState<WebImage[]>([]),[libraryError,setLibraryError]=useState(""),[imageLocked,setImageLocked]=useState(false),[mediaCard,setMediaCard]=useState<string|null>(null);
 const logoInput=useRef<HTMLInputElement>(null);
 const differences=latest?differingSiteFields(content,latest.borrador.contenido):[];
 if(latest&&canManageFolder&&folder!==latest.borrador.carpeta) differences.push("Carpeta de entrada");
 const stepNavigation=useStepNavigation(phase);
 const command=useRef<Command|null>(null),locked=busy||uncertain||imageLocked;
 const dirty=JSON.stringify(content)!==JSON.stringify(state.borrador.contenido)||folder!==state.borrador.carpeta;
 useNavigationGuard({dirty,blocked:locked});const confirmNavigation=useConfirmNavigation();
 useEffect(()=>{void loadImages();setLocalUrl(location.origin+"/web");void loadCatalog();},[]);
 async function loadCatalog(){
   setCatalogError("");
   try{
     const response=await fetch("/api/admin/pagina-web/opciones",{cache:"no-store"});
     const value:unknown=await response.json();
     if(!response.ok||!isSiteOptions(value)) throw new Error("No pudimos consultar las opciones de tarifas y servicios.");
     setCatalog(value);
   }catch(error){setCatalog(null);setCatalogError(error instanceof Error?error.message:"No pudimos consultar las tarifas.");}
 }
 useEffect(()=>{if(phase!==6)return;let disposed=false;setReviewLoading(true);setReview(null);setConfirmed(false);void fetch("/api/admin/pagina-web/revision",{cache:"no-store"}).then(async r=>{const v:unknown=await r.json();if(!r.ok||!isSiteReview(v))throw new Error("No pudimos comprobar los requisitos de publicación.");if(!disposed)setReview(v);}).catch(e=>{if(!disposed)setError(e.message);}).finally(()=>{if(!disposed)setReviewLoading(false);});return()=>{disposed=true};},[phase,state.borrador.version,reviewEpoch]);
 async function loadImages(){setLibraryError("");try{const r=await fetch("/api/admin/pagina-web/imagenes",{cache:"no-store"}),v:unknown=await r.json();if(!r.ok||!Array.isArray(v)||!v.every(isWebImage))throw new Error("No pudimos consultar la biblioteca de imágenes.");setImages(v);}catch(e){setLibraryError(e instanceof Error?e.message:"No pudimos consultar las imágenes.");}}
 function imported(image:WebImage){setImages(previous=>[image,...previous.filter(i=>i.codigo!==image.codigo)]);}
 function useImage(id:string,target:string){if(target==="logo"||target==="portada"){setBrandImage(target,id);return;}const ficha=content.fichas.find(f=>f.codigo===target);if(!ficha){setError("Elegí una ficha existente para asociar la imagen.");return;}if(ficha.imagenes.some(i=>i.codigo===id)){setMessage("Esa imagen ya está asociada a la ficha.");return;}if(ficha.imagenes.length>=8){setError("Cada ficha admite hasta ocho imágenes. Quitá una asociación antes de agregar otra.");return;}cardChange(target,{imagenes:[...ficha.imagenes,{codigo:id,alternativo:""}]});}
 function setBrandImage(target:"logo"|"portada",id:string|null){
   const imagen=images.find(i=>i.codigo===id);
   if(target==="logo" && id!==state.borrador.contenido.logo && imagen && imagen.ancho*imagen.alto>4_000_000) {
     setError("Reducí la resolución del logotipo a 4 millones de píxeles o menos.");return;
   }
   setError("");setContent(c=>c[target]===id?c:{...c,[target]:id,[target==="logo"?"logoAlt":"portadaAlt"]:""});
   setMessage("");setConfirmed(false);
 }
 function change<K extends keyof SiteContent>(key:K,value:SiteContent[K]){setContent(c=>({...c,[key]:value}));setMessage("");setConfirmed(false);}
 function cardChange(id:string,update:Partial<SiteCard>){change("fichas",content.fichas.map(c=>c.codigo===id?{...c,...update}:c));}
 function changeService(card:SiteCard,service:string) {
   const reference=catalog?.tarifas.find(t=>t.referencia===card.referenciaPrecio);
   if(service&&card.referenciaPrecio&&reference?.servicio!==service){
     cardChange(card.codigo,{servicio:service,referenciaPrecio:"",cantidadReferencia:null});
     setMessage("Elegí una tarifa para el servicio que acabás de vincular.");
   }else cardChange(card.codigo,{servicio:service||null});
 }
 function adopt(value:SiteState){setState(value);setContent(value.borrador.contenido);setFolder(value.borrador.carpeta);setLatest(null);setConflict(false);setConfirmed(false);}
 function navigate(next:number){if(next===phase)return;if(!confirmNavigation())return;if(dirty){setContent(state.borrador.contenido);setFolder(state.borrador.carpeta);}setError("");setMessage("");setPhase(next);setMediaCard(null);}
 async function send(next?:Command){if(busy||next?.kind==="publish"&&!canPublish)return;if(next)command.current=next;const c=command.current;if(!c)return;setBusy(true);setError("");setMessage("");try{
  const r=await secureMutation(c.kind==="save"?"/api/admin/pagina-web/borrador":"/api/admin/pagina-web/publicar",c.body,"application/json",c.kind==="save"?"PUT":"POST"),v:unknown=await r.json();
  if(c.kind==="save"){if(!isSiteState(v))throw new Error("No pudimos verificar el borrador guardado.");adopt(v);setMessage("Borrador guardado. La página pública todavía conserva su última publicación.");if(c.next){setPhase(c.next);setReached(n=>Math.max(n,c.next!));}}
  else{if(!isSitePublication(v))throw new Error("No pudimos verificar la publicación.");setState(s=>({...s,publicada:v}));setConfirmed(false);setMessage(`Página publicada · versión ${v.numero}. Ya podés abrir la página pública.`);}
  command.current=null;setUncertain(false);
 }catch(e){setError(e instanceof Error?e.message:"No pudimos completar la operación.");if(e instanceof MutationError&&!e.uncertain){command.current=null;setUncertain(false);setConflict(e.status===409);}else setUncertain(true);}finally{setBusy(false);}}
 function save(next?:number){if(locked||conflict)return;
  const whatsapp=normalizedWhatsapp(content.whatsapp??"");
  if(whatsapp===null){setError("Revisá el WhatsApp en Identidad. Incluí el código de país o dejá el número vacío.");return;}
  if(content.fichas.some(f=>f.referenciaPrecio&&(!Number.isInteger(f.cantidadReferencia??1)||(f.cantidadReferencia??1)<1||(f.cantidadReferencia??1)>10000))){
    setError("La cantidad de referencia debe ser un entero entre 1 y 10.000.");return;
  }
  if(next===2&&(!content.nombre.trim()||!content.titulo.trim())){setError("Para continuar, completá el nombre público y el título de portada. Podés guardar el borrador incompleto y retomarlo después.");return;}void send({kind:"save",body:JSON.stringify({operacion:crypto.randomUUID(),version:state.borrador.version,contenido:{...content,whatsapp},carpeta:canManageFolder?folder:""}),next});}
 async function consult(){setBusy(true);setError("");try{setLatest(await readState());}catch(e){setError(e instanceof Error?e.message:"No pudimos consultar.");}finally{setBusy(false);}}
 function moveSection(index:number,direction:number){const list=[...content.secciones],target=index+direction;if(target<0||target>=list.length)return;[list[index],list[target]]=[list[target],list[index]];change("secciones",list);}
 return <><div className="admin-info"><strong>Un borrador web es tu página en preparación.</strong><p>Guardar conserva el avance. Sólo Publicar cambia lo que ve el público. Este borrador es independiente del configurador operativo y de las configuraciones de precios.</p><p>{state.publicada?`Página pública V${state.publicada.numero} · publicada por ${state.publicada.autor} el ${catalogDate(state.publicada.publicadaEn)}.`:"Todavía no hay una página publicada. El público ve la portada predeterminada."} <a href="/web" target="_blank" rel="noopener noreferrer" data-action="view">Ver página pública</a></p></div>
 <div className="configuration-layout website-configuration"><aside className="configuration-steps"><h2>Preparar la página web</h2><p>Paso {phase} de 6</p><nav ref={stepNavigation} aria-label="Pasos de página web">{steps.map((label,i)=><button key={label} disabled={locked||i+1>reached} aria-current={phase===i+1?"step":undefined} onClick={()=>navigate(i+1)}><span>{i+1}</span><span>{label}</span></button>)}</nav></aside><div className="configuration-body">
 <section className="configuration-help"><h2>{phase}. {steps[phase-1]}</h2><p>{phase===6&&!canPublish?"Guardá el borrador y revisá los datos que verá el público. El propietario puede publicarlo desde su cuenta.":help[phase-1]}</p><p><strong>Tu avance:</strong> edición {state.borrador.version}{dirty?" · hay cambios sin guardar":" · cambios guardados"}.</p></section>
 <fieldset className="admin-fieldset" disabled={locked}>
 {phase===1&&<div className="admin-card admin-form"><div className="admin-form-grid"><label>Nombre público de la imprenta<input aria-label="Nombre público de la imprenta" aria-describedby="web-name-help" maxLength={160} value={content.nombre} onChange={e=>change("nombre",e.target.value)}/><small id="web-name-help">Identifica al negocio; puede diferir del nombre personal del propietario.</small></label><label>Título de portada<input aria-label="Título de portada" aria-describedby="web-title-help" maxLength={200} value={content.titulo} onChange={e=>change("titulo",e.target.value)}/><small id="web-title-help">La frase principal que verá el visitante.</small></label></div><label>Descripción de portada<textarea aria-label="Descripción de portada" maxLength={3000} value={content.descripcion} onChange={e=>change("descripcion",e.target.value)}/></label><h3>Contacto público · opcional</h3><div className="admin-form-grid"><label>Correo de contacto<input aria-label="Correo de contacto" type="email" maxLength={254} value={content.correo} onChange={e=>change("correo",e.target.value)}/></label><label>Teléfono de contacto<input aria-label="Teléfono de contacto" maxLength={60} value={content.telefono} onChange={e=>change("telefono",e.target.value)}/></label></div>
 <label>WhatsApp público de la imprenta
   <input aria-label="WhatsApp público de la imprenta" type="tel" maxLength={40} placeholder="+54 9 221 555 0100" value={content.whatsapp??""}
     aria-describedby="web-whatsapp-help" aria-invalid={normalizedWhatsapp(content.whatsapp??"")===null} onChange={e=>change("whatsapp",e.target.value)}/>
   <small id="web-whatsapp-help">Incluí el código de país. Con la sección Contacto visible, los visitantes podrán abrir una conversación desde el botón flotante. Dejalo vacío para quitarlo.</small>
 </label>
 <label>Dirección o información de contacto<textarea aria-label="Dirección o información de contacto" maxLength={600} value={content.direccion} onChange={e=>change("direccion",e.target.value)}/></label><p className="admin-note">Elegí el logo y la portada en Biblioteca de imágenes.</p></div>}
 {phase===2&&<section className="admin-card admin-form">
   <h3>Esta instalación</h3>
   <p>Dirección de la página: <a href={localUrl||"/web"} target="_blank" rel="noopener noreferrer" data-action="view">{localUrl||"/web"}</a></p>
   <p>Una dirección de localhost abre esta computadora. Para que la vidriera se vea desde otros equipos, la instalación debe estar disponible en su red.</p>
   {canPublish&&<p><a href="/estado" data-action="view">Ver estado técnico de la instalación</a></p>}
   {canManageFolder&&<>
     <label>Subcarpeta de entrada<input aria-label="Subcarpeta de entrada" maxLength={500} value={folder} onChange={e=>setFolder(e.target.value)}/>
       <small>Ruta relativa dentro de la carpeta de imágenes autorizada. Vacía utiliza su raíz.</small>
     </label>
     <WebsiteMedia compact allowFolder folder={folder} onFolderChange={setFolder} images={images} onImported={imported} onUse={useImage} onLockChange={setImageLocked}/>
   </>}
 </section>}
 {phase===2&&canManageFolder&&<section className="admin-card web-remote"><h3>Dominio y alojamiento remoto</h3><p className="configuration-badge">implementacion en desarrollo</p><p>Estos campos muestran los datos que se necesitarán en una futura versión. La demo utiliza únicamente el alojamiento local.</p><fieldset disabled className="admin-fieldset admin-form"><label>Dominio propio o privado<input placeholder="Nombre del dominio"/><small>Nombre por el que se publicaría el sitio fuera de esta computadora.</small></label><div className="admin-form-grid"><label>Esquema público<select><option>Elegir HTTP o HTTPS</option></select><small>Protocolo con el que el visitante accedería al sitio.</small></label><label>Puerto público<input placeholder="Puerto de entrada"/><small>Puerto que recibiría las visitas en el servidor frontal.</small></label><label>Dirección de destino del proxy<input placeholder="Servidor interno de la aplicación"/></label><label>Ruta de destino del proxy<input placeholder="Ruta interna del sitio"/></label></div><label>Reglas de proxy<textarea placeholder="Origen, destino y rutas"/><small>Permitirían dirigir peticiones de un servidor frontal hacia la aplicación.</small></label><div className="admin-form-grid"><label>Host o IP del servidor remoto<input placeholder="Servidor de destino"/></label><label>Puerto del servidor remoto<input placeholder="Puerto de conexión"/></label><label>Usuario del host remoto<input placeholder="Cuenta del servidor"/></label><label>Directorio del sitio remoto<input placeholder="Ruta de despliegue"/></label></div></fieldset></section>}
 {phase===3&&<section className="admin-card admin-form"><h3>Imágenes de identidad · opcionales</h3><p className="admin-note">Elegí una imagen de la biblioteca o subila desde tu equipo. Describí lo que muestra para quienes utilizan lectores de pantalla.</p>{([['logo','Logotipo'],['portada','Imagen de portada']] as const).map(([key,label])=><div className="web-brand-image" key={key}><label>{label}<select aria-label={label} value={content[key]??""} onChange={e=>setBrandImage(key,e.target.value||null)}><option value="">Sin imagen</option>{images.map(i=><option key={i.codigo} value={i.codigo}>{i.nombre}</option>)}</select></label>
 {key==="logo"?<button type="button" className="admin-button secondary" disabled={locked} onClick={()=>logoInput.current?.click()}>Subir logotipo</button>:<button type="button" className="admin-button secondary" onClick={()=>setMediaCard(key)}>Elegir o subir {label.toLowerCase()}</button>}
 {content[key]&&<><img src={`/api/admin/pagina-web/imagenes/${content[key]}/miniatura`} alt={content[key==='logo'?'logoAlt':'portadaAlt']||label}/><label>Texto alternativo de {label.toLowerCase()}<input aria-label={`Texto alternativo de ${label.toLowerCase()}`} maxLength={250} value={content[key==='logo'?'logoAlt':'portadaAlt']} onChange={e=>change(key==='logo'?'logoAlt':'portadaAlt',e.target.value)}/></label></>}</div>)}</section>}
 {phase===4&&<section className="admin-card admin-form"><div className="resource-toolbar"><h3>Fichas del catálogo público</h3><button type="button" className="admin-button" disabled={content.fichas.length>=100} onClick={()=>change("fichas",[...content.fichas,{codigo:crypto.randomUUID(),tipo:"PRODUCTO",nombre:"",descripcion:"",servicio:null,imagenes:[],orden:content.fichas.length,visible:false}])}>Agregar ficha</button></div>{!content.fichas.length&&<p className="admin-empty">Todavía no hay fichas. Podés publicar la identidad de tu negocio y agregarlas después.</p>}{content.fichas.map((f,i)=><section className="web-card-editor" key={f.codigo}><h4>Ficha {i+1}{f.nombre&&` · ${f.nombre}`}</h4><div className="admin-form-grid"><label>Tipo de ficha {i+1}<select aria-label={`Tipo de ficha ${i+1}`} value={f.tipo} onChange={e=>cardChange(f.codigo,{tipo:e.target.value as SiteCard["tipo"],servicio:null})}><option value="PRODUCTO">Producto</option><option value="SERVICIO">Servicio</option></select></label><label>Nombre de ficha {i+1}<input aria-label={`Nombre de ficha ${i+1}`} maxLength={160} value={f.nombre} onChange={e=>cardChange(f.codigo,{nombre:e.target.value})}/></label></div><label>Descripción de ficha {i+1}<textarea aria-label={`Descripción de ficha ${i+1}`} maxLength={3000} value={f.descripcion} onChange={e=>cardChange(f.codigo,{descripcion:e.target.value})}/></label>{f.tipo==="SERVICIO"&&<label>Servicio operativo de ficha {i+1}<select aria-label={`Servicio operativo de ficha ${i+1}`} value={f.servicio??""} onChange={e=>changeService(f,e.target.value)}><option value="">Sin vincular</option>{f.servicio&&!catalog?.servicios.some(s=>s.codigoPublico===f.servicio)&&<option value={f.servicio}>Servicio guardado</option>}{catalog?.servicios.map(s=><option value={s.codigoPublico} key={s.codigoPublico}>{s.nombre}</option>)}</select><small>{catalog?"Esta referencia no modifica las tarifas operativas.":"La referencia guardada se conserva al editar otros campos."}</small></label>}
 <div className="admin-form-grid">
   <label>Tarifa de referencia de ficha {i+1}
     <select aria-label={`Tarifa de referencia de ficha ${i+1}`} value={f.referenciaPrecio??""}
       onChange={e=>cardChange(f.codigo,{referenciaPrecio:e.target.value,cantidadReferencia:e.target.value?f.cantidadReferencia||1:null})}>
       <option value="">Consultá el precio</option>
       {f.referenciaPrecio&&!catalog?.tarifas.some(t=>t.referencia===f.referenciaPrecio)&&<option value={f.referenciaPrecio}>{catalog?"Referencia guardada sin tarifa vigente":"Referencia guardada"}</option>}
       {catalog?.tarifas.filter(t=>!f.servicio||t.servicio===f.servicio).map(t=><option value={t.referencia} key={t.referencia}>{t.variante} · {t.importe} ARS / {t.unidad}</option>)}
     </select>
     <small>La vidriera consulta el importe vigente. Si la tarifa deja de estar disponible, mostrará «Consultá el precio».</small>
   </label>
   {f.referenciaPrecio&&<label>Cantidad de referencia de ficha {i+1}
     <input type="number" min={1} max={10000} step={1} aria-label={`Cantidad de referencia de ficha ${i+1}`} value={f.cantidadReferencia===0?"":f.cantidadReferencia??1}
       onChange={e=>cardChange(f.codigo,{cantidadReferencia:Number(e.target.value)})}/>
     <small>Unidades incluidas en el precio de la ficha, de 1 a 10.000.</small>
   </label>}
 </div>
 <div className="admin-form-grid"><label>Orden de ficha {i+1}<input aria-label={`Orden de ficha ${i+1}`} type="number" min={0} max={10000} value={f.orden} onChange={e=>cardChange(f.codigo,{orden:Number(e.target.value)})}/><small>Los números menores aparecen primero.</small></label><label className="admin-check"><input type="checkbox" checked={f.visible} onChange={e=>cardChange(f.codigo,{visible:e.target.checked})}/>Mostrar ficha {i+1} al publicar</label></div><section className="web-card-assets"><h5>Imágenes de ficha {i+1}</h5><label>Agregar imagen de biblioteca<select aria-label={`Agregar imagen de biblioteca a ficha ${i+1}`} value="" disabled={f.imagenes.length>=8} onChange={e=>{if(e.target.value)useImage(e.target.value,f.codigo);}}><option value="">Elegir imagen importada</option>{images.filter(image=>!f.imagenes.some(v=>v.codigo===image.codigo)).map(image=><option key={image.codigo} value={image.codigo}>{image.nombre}</option>)}</select></label>{f.imagenes.map((image,j)=><div className="web-associated-image" key={image.codigo}><img src={`/api/admin/pagina-web/imagenes/${image.codigo}/miniatura`} alt={image.alternativo||`Imagen ${j+1} seleccionada`}/><label>Texto alternativo de imagen {j+1} en ficha {i+1}<input aria-label={`Texto alternativo de imagen ${j+1} en ficha ${i+1}`} maxLength={250} value={image.alternativo} onChange={e=>cardChange(f.codigo,{imagenes:f.imagenes.map(v=>v.codigo===image.codigo?{...v,alternativo:e.target.value}:v)})}/></label><button type="button" className="admin-button secondary" onClick={()=>cardChange(f.codigo,{imagenes:f.imagenes.filter(v=>v.codigo!==image.codigo)})}>Quitar asociación de imagen {j+1}</button></div>)}<p className="admin-note">Quitar la asociación sólo cambia el borrador; conserva la copia en biblioteca y la página publicada.</p><button type="button" className="admin-button secondary" onClick={()=>setMediaCard(f.codigo)} disabled={f.imagenes.length>=8}>Elegir o subir fotos para ficha {i+1}</button></section><button type="button" className="admin-button secondary" onClick={()=>{if(window.confirm("¿Quitar esta ficha del borrador? La publicación actual no cambiará hasta que publiques de nuevo."))change("fichas",content.fichas.filter(v=>v.codigo!==f.codigo));}}>Quitar ficha {i+1}</button></section>)}</section>}
 {phase===5&&<><section className="admin-card"><h3>Secciones de la página</h3><p className="admin-note">Portada es obligatoria. Las secciones sin fichas o datos de contacto se ocultan al publicar.</p>{(["PORTADA","CATALOGO","CONTACTO"] as SiteSection[]).map(s=><label className="admin-check" key={s}><input type="checkbox" disabled={s==="PORTADA"} checked={content.secciones.includes(s)} onChange={e=>change("secciones",e.target.checked?[...content.secciones,s]:content.secciones.filter(k=>k!==s))}/>{sectionLabels[s]}</label>)}<ol className="web-section-order">{content.secciones.map((s,i)=><li key={s}><span>{sectionLabels[s]}</span><button type="button" className="admin-button secondary" disabled={i===0} aria-label={`Subir ${sectionLabels[s]}`} onClick={()=>moveSection(i,-1)}>↑</button><button type="button" className="admin-button secondary" disabled={i===content.secciones.length-1} aria-label={`Bajar ${sectionLabels[s]}`} onClick={()=>moveSection(i,1)}>↓</button></li>)}</ol></section><section className="admin-card"><div className="resource-toolbar"><h3>Vista previa privada</h3><div className="configuration-actions"><button className="admin-button secondary" aria-pressed={!mobile} onClick={()=>setMobile(false)}>Escritorio</button><button className="admin-button secondary" aria-pressed={mobile} onClick={()=>setMobile(true)}>Móvil</button></div></div>{dirty?<p className="admin-warning">Guardá los cambios para revisar la versión actual del borrador.</p>:<div className="web-preview-scroll" tabIndex={0} aria-label="Vista previa con desplazamiento horizontal"><iframe className={mobile?"web-preview mobile":"web-preview"} title={`Vista previa privada ${mobile?"móvil":"escritorio"}`} src={`${previewPath}?version=${state.borrador.version}`} referrerPolicy="no-referrer"/></div>}<p className="admin-note">La vista de escritorio mantiene su ancho; en una pantalla pequeña podés desplazarla horizontalmente. Podés probar los filtros y cambiar entre modo claro y oscuro. Los accesos de clientes y los enlaces de contacto se habilitan en la web pública.</p></section></>}
 {phase===6&&<section className="admin-card"><h3>Tu próxima publicación</h3><dl className="web-review-summary"><dt>Imprenta</dt><dd>{content.nombre||"Sin completar"}</dd><dt>Portada</dt><dd>{content.titulo||"Sin completar"}</dd><dt>Fichas visibles</dt><dd>{content.fichas.filter(f=>f.visible).length}</dd><dt>Contacto</dt><dd>{[content.correo,content.telefono,content.direccion,content.whatsapp].filter(Boolean).join(" · ")||"Sin datos públicos de contacto"}</dd></dl>{dirty&&<p className="admin-warning">Hay cambios sin guardar. Guardalos antes de revisar y publicar.</p>}{reviewLoading?<p role="status">Comprobando los requisitos…</p>:review?<><p className={review.publicable?"admin-info":"admin-warning"}>{review.publicable?"El borrador guardado cumple los requisitos de publicación.":"Falta completar el borrador:"}</p>{review.pendientes.length>0&&<ul>{review.pendientes.map((p,i)=><li key={i}>{p}</li>)}</ul>}</>:<p className="admin-warning">La revisión no está disponible.</p>}<button className="admin-button secondary" disabled={reviewLoading} onClick={()=>setReviewEpoch(v=>v+1)}>Actualizar revisión</button>{canPublish?<><label className="admin-check web-publish-confirm"><input type="checkbox" checked={confirmed} disabled={dirty||!review?.publicable||review.version!==state.borrador.version} onChange={e=>setConfirmed(e.target.checked)}/>Revisé el contenido y quiero publicarlo para todos los visitantes.</label><button className="admin-button" disabled={dirty||conflict||!confirmed||!review?.publicable||review.version!==state.borrador.version} onClick={()=>void send({kind:"publish",body:JSON.stringify({operacion:crypto.randomUUID(),version:state.borrador.version,confirmado:true})})}>Publicar página web</button></>:<p className="admin-note">La publicación final corresponde al propietario de la imprenta.</p>}</section>}
 </fieldset>
 {phase===4&&catalogError&&<p className="admin-warning" role="alert">{catalogError} <button type="button" className="admin-button secondary" disabled={locked} onClick={()=>void loadCatalog()}>Reintentar la consulta de tarifas</button></p>}
 {libraryError&&<p className="admin-warning" role="alert">{libraryError} <button className="admin-button secondary" disabled={locked} onClick={()=>void loadImages()}>Actualizar biblioteca</button></p>}
 {(phase===3||phase===4&&mediaCard)&&<><WebsiteMedia logoInput={phase===3?logoInput:undefined} key={mediaCard??"biblioteca"} allowFolder={canManageFolder} folder={folder} onFolderChange={setFolder} images={images} cards={content.fichas} onImported={imported} onUse={useImage} onLockChange={setImageLocked} disabled={busy||uncertain} fixedTarget={mediaCard??undefined}/>{mediaCard&&<button className="admin-button secondary" disabled={locked} onClick={()=>setMediaCard(null)}>Cerrar selección de imágenes</button>}</>}
 {error&&<p className="admin-warning" role="alert">{error}</p>}{message&&<p className="admin-info" role="status">{message}</p>}{uncertain&&<div className="admin-warning"><p>No pudimos confirmar el resultado. Conservamos la misma operación para reintentar sin duplicarla.</p><button className="admin-button" disabled={busy} onClick={()=>void send()}>Reintentar la misma operación</button></div>}{conflict&&<div className="admin-warning"><p>Tus campos se conservaron. Consultá la versión guardada para decidir cómo continuar.</p><button className="admin-button secondary" disabled={locked} onClick={()=>void consult()}>Consultar versión guardada</button></div>}{latest&&<section className="admin-card"><h3>Versión guardada {latest.borrador.version}</h3><p>{latest.borrador.contenido.nombre} · {latest.borrador.contenido.titulo}</p>{differences.length>0?<details><summary data-action="list">Campos distintos entre tus cambios y la versión guardada</summary><ul>{differences.map((label,index)=><li key={index}>{label}</li>)}</ul></details>:<p>El contenido coincide con tu edición.</p>}
 <p>Al cargar la versión guardada se descartan tus cambios locales. Conservar tus campos te permite revisarlos y volver a guardarlos.</p><div className="configuration-actions"><button className="admin-button secondary" disabled={locked} onClick={()=>{if(confirmNavigation())adopt(latest);}}>Cargar versión guardada</button><button className="admin-button secondary" disabled={locked} onClick={()=>{setState(latest);setLatest(null);setConflict(false);setReview(null);setConfirmed(false);}}>Conservar mis campos sobre esta versión</button></div></section>}
 <div className="configuration-actions">{phase>1&&<button className="admin-button secondary" disabled={locked} onClick={()=>navigate(phase-1)}>Paso anterior</button>}<button className="admin-button secondary" disabled={locked||conflict} onClick={()=>save()}>Guardar borrador web</button>{phase<6&&<button className="admin-button" disabled={locked||conflict} onClick={()=>save(phase+1)}>Guardar y continuar</button>}</div>
 </div></div></>;
}
