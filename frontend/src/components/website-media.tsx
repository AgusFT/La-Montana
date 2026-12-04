//#region ENCABEZADO · src/components/website-media.tsx
/*
 * ========================================================================
 * ARCHIVO: src/components/website-media.tsx
 * ========================================================================
 * FUNCIÓN
 * Gestiona la biblioteca de la imprenta, las fotos subidas desde el navegador y la importación
 * desde la carpeta del servidor para las cuentas que pueden consultarla.
 *
 * ------------------------------------------------------------------------
 * COMPONENTES, FUNCIONES Y MÉTODOS DECLARADOS
 * Incluye funciones nombradas, auxiliares anidadas y callbacks asignados a un nombre. Ámbito ::
 * firma identifica funciones internas; el retorno se muestra cuando está declarado explícitamente.
 * - CandidateThumbnail({file}: {file:SourceFile})
 *   Componente de interfaz.
 * - [export] WebsiteMedia(props: MediaProps)
 * - [async] WebsiteMedia :: submit(next?: ImportCommand)
 * - WebsiteMedia :: upload(file?: File)
 * - WebsiteMedia :: importFromFolder(file: SourceFile)
 *
 * ------------------------------------------------------------------------
 * TIPOS DECLARADOS
 * - MediaProps e ImportCommand.
 * ========================================================================
 */
//#endregion

"use client";
import {useEffect,useRef,useState} from "react";
import {secureMutation,MutationError} from "@/lib/secure-mutation";
import {useNavigationGuard} from "./navigation-boundary";
import {isImageSource,isWebImage,type ImageSource,type SourceFile,type WebImage} from "@/lib/website-media-types";
import type {SiteCard} from "@/lib/website-types";
function CandidateThumbnail({file}:{file:SourceFile}){const[failed,setFailed]=useState(false);return failed?<p className="web-image-placeholder">Miniatura no disponible. La importación informará si el archivo está dañado.</p>:<img loading="lazy" src={`/api/admin/pagina-web/origen/miniatura?${new URLSearchParams({ruta:file.ruta,sha256:file.sha256!})}`} alt={`Vista previa de ${file.nombre}`} onError={()=>setFailed(true)}/>;}
type MediaProps = {
  folder: string;
  allowFolder: boolean;
  onFolderChange: (folder: string) => void;
  images: WebImage[];
  cards?: SiteCard[];
  onImported: (image: WebImage) => void;
  onUse: (id: string, target: string) => void;
  onLockChange: (locked: boolean) => void;
  logoInput?: React.RefObject<HTMLInputElement|null>;
  compact?: boolean;
  fixedTarget?: string;
  disabled?: boolean;
};
type ImportCommand = {url: string; body: File | string; target: string};

export function WebsiteMedia({folder,allowFolder,onFolderChange,images,cards=[],onImported,onUse,onLockChange,logoInput,compact=false,fixedTarget,disabled=false}:MediaProps){
  const [source,setSource] = useState<ImageSource|null>(null);
  const [loading,setLoading] = useState(false);
  const [sourceError,setSourceError] = useState("");
  const [epoch,setEpoch] = useState(0);
  const [target,setTarget] = useState(fixedTarget ?? "biblioteca");
  const [busy,setBusy] = useState(false);
  const [uncertain,setUncertain] = useState(false);
  const [result,setResult] = useState<{ok:boolean;text:string}|null>(null);
  const command = useRef<ImportCommand|null>(null);
  const inFlight = useRef(false);
  const operationLocked = busy || uncertain;
  const locked = operationLocked || disabled;
  const destination = fixedTarget ?? target;

  useNavigationGuard({blocked:operationLocked});
  useEffect(()=>{onLockChange(operationLocked);return()=>onLockChange(false);},[operationLocked,onLockChange]);
  useEffect(()=>{
    if (!allowFolder) return;
    const abort=new AbortController();
    setLoading(true); setSourceError(""); setSource(null);
    const timer=setTimeout(async()=>{
      try {
        const response=await fetch(`/api/admin/pagina-web/origen?${new URLSearchParams({carpeta:folder})}`,{cache:"no-store",signal:abort.signal});
        const value:unknown=await response.json();
        if(!response.ok || !isImageSource(value)) throw new Error("No pudimos consultar la carpeta de entrada. Revisá la subcarpeta y volvé a intentar.");
        if(!abort.signal.aborted) setSource(value);
      } catch(error) {
        if(!abort.signal.aborted) setSourceError(error instanceof Error?error.message:"No pudimos consultar la carpeta.");
      } finally {
        if(!abort.signal.aborted) setLoading(false);
      }
    },250);
    return()=>{clearTimeout(timer);abort.abort();};
  },[allowFolder,folder,epoch]);

  async function submit(next?:ImportCommand) {
    if (inFlight.current || disabled || next && uncertain) return;
    if (next) command.current=next;
    const request=command.current;
    if (!request) return;
    inFlight.current=true; setBusy(true); setResult(null);
    try {
      const contentType=typeof request.body==="string"?"application/json":"application/octet-stream";
      const response=await secureMutation(request.url,request.body,contentType);
      const data:unknown=await response.json();
      if(!data||typeof data!=="object"||!("imagen" in data)||!isWebImage(data.imagen)||!("existente" in data)||typeof data.existente!=="boolean") {
        throw new Error("No pudimos comprobar el resultado de la importación.");
      }
      onImported(data.imagen);
      if(request.target!=="biblioteca") onUse(data.imagen.codigo,request.target);
      setResult({ok:true,text:`${data.imagen.nombre}: ${data.existente?"se reutilizó la copia de la biblioteca.":"imagen agregada a la biblioteca."}`});
      command.current=null; setUncertain(false);
    } catch(error) {
      setResult({ok:false,text:error instanceof Error?error.message:"No se pudo importar la imagen."});
      const retry=!(error instanceof MutationError) || error.uncertain;
      setUncertain(retry);
      if(!retry) command.current=null;
    } finally { inFlight.current=false; setBusy(false); }
  }
  function upload(file?:File,uso=destination) {
    if(!file) return;
    if(file.size<1 || file.size>10*1024*1024) {
      setResult({ok:false,text:"Elegí una imagen JPEG, PNG o WebP de hasta 10 MB que tenga contenido."});
      return;
    }
    const query=new URLSearchParams({operacion:crypto.randomUUID(),nombre:file.name});
    if (uso==="logo") query.set("logo","true");
    void submit({url:`/api/admin/pagina-web/imagenes/subir?${query}`,body:file,target:uso});
  }
  function importFromFolder(file:SourceFile) {
    if(!allowFolder || !file.sha256) return;
    void submit({url:"/api/admin/pagina-web/imagenes/importar",body:JSON.stringify({operacion:crypto.randomUUID(),ruta:file.ruta,sha256:file.sha256,logo:destination==="logo"}),target:destination});
  }
  return <section className="admin-card web-media">
    {logoInput && <input hidden type="file" ref={logoInput} accept="image/jpeg,image/png,image/webp" onChange={e=>{const file=e.currentTarget.files?.[0];e.currentTarget.value="";upload(file,"logo");}}/>}
    {!compact && <>
      <h3>{fixedTarget==="logo"?"Elegir logotipo":fixedTarget==="portada"?"Elegir imagen de portada":fixedTarget?"Elegir fotos de la ficha":"Biblioteca de imágenes"}</h3>
      <p>Elegí una foto guardada o subí un archivo JPEG, PNG o WebP de hasta 10 MB.</p>
      {!fixedTarget && <label className="web-image-target">Usar imagen como
        <select aria-label="Usar imagen como" disabled={locked} value={target} onChange={e=>setTarget(e.target.value)}>
          <option value="biblioteca">Sólo guardar en biblioteca</option><option value="logo">Logotipo de la imprenta</option><option value="portada">Imagen de portada</option>
          {cards.map((c,i)=><option key={c.codigo} value={c.codigo}>Ficha {i+1} · {c.nombre||"sin nombre"}</option>)}
        </select>
      </label>}
      <label className="admin-form">Subir desde este equipo
        <input type="file" aria-label="Subir imagen desde este equipo" accept="image/jpeg,image/png,image/webp,.jpg,.jpeg,.png,.webp" disabled={locked}
          onChange={e=>{const file=e.currentTarget.files?.[0];e.currentTarget.value="";upload(file);}}/>
      </label>
      {busy && <p role="status">Comprobando la imagen y guardando la copia…</p>}
      {result && <p className={result.ok?"admin-info":"admin-warning"} role={result.ok?"status":"alert"}>{result.text}</p>}
      {uncertain && <div className="admin-warning"><p>No pudimos confirmar si se guardó la imagen. Podés consultar el resultado reenviando la misma operación.</p>
        <button type="button" className="admin-button" disabled={busy} onClick={()=>void submit()}>Reintentar importación</button></div>}
      <h4>Imágenes guardadas</h4>
      {!images.length && <p className="admin-empty">Todavía no hay imágenes en la biblioteca.</p>}
      <div className="web-image-grid">{images.map(image=><article className="web-image-tile" key={image.codigo}>
        <img src={`/api/admin/pagina-web/imagenes/${image.codigo}/miniatura`} alt="" loading="lazy"/>
        <h5>{image.nombre}</h5><small>{image.ancho} × {image.alto} píxeles</small>
        <button type="button" className="admin-button secondary" disabled={locked||destination==="biblioteca"} onClick={()=>onUse(image.codigo,destination)}>Usar {image.nombre}</button>
      </article>)}</div>
    </>}
    {allowFolder && <>
      <div className="resource-toolbar"><h3>Carpeta de entrada del servidor</h3>
        <button type="button" className="admin-button secondary" disabled={locked||loading} onClick={()=>setEpoch(v=>v+1)}>Actualizar carpeta</button></div>
      {loading && <p role="status">Comprobando la carpeta…</p>}
      {sourceError && <p className="admin-warning" role="alert">{sourceError}</p>}
      {source && <>
        <p>Ruta en el servidor: <code className="web-host-path">{source.rutaHost}</code></p>
        <p className={source.legible?"admin-info":"admin-warning"} role={source.legible?"status":"alert"}>{source.mensaje}</p>
        <p>Subcarpeta consultada: <strong>{source.carpeta||"Raíz de la entrada"}</strong></p>
        <div className="configuration-actions">{folder&&<button className="admin-button secondary" disabled={locked} onClick={()=>onFolderChange(folder.split('/').slice(0,-1).join('/'))}>Subir a carpeta anterior</button>}
          {source.subcarpetas.map(s=><button className="admin-button secondary" disabled={locked} key={s} onClick={()=>onFolderChange(s)}>Abrir {s.split('/').pop()}</button>)}</div>
        {source.limitada && <p className="admin-warning">Se muestran hasta 100 entradas por carpeta.</p>}
        {logoInput && <input hidden type="file" ref={logoInput} accept="image/jpeg,image/png,image/webp" onChange={e=>{const file=e.currentTarget.files?.[0];e.currentTarget.value="";upload(file,"logo");}}/>}
    {!compact && <>
          <h4>Archivos de la carpeta</h4>
          {source.legible&&!source.archivos.length&&<p className="admin-empty">No hay archivos en esta subcarpeta.</p>}
          <div className="web-image-grid">{source.archivos.map(file=><article key={file.ruta} className="web-image-tile">
            {file.estado==="CANDIDATA"&&file.sha256 ? <CandidateThumbnail file={file}/> : <div className="web-image-placeholder">Archivo no admitido</div>}
            <h5>{file.nombre}</h5><p>{file.mensaje}</p>{file.bytes>0&&<small>{(file.bytes/1024/1024).toFixed(2)} MiB</small>}
            <button type="button" className="admin-button secondary" disabled={locked||file.estado!=="CANDIDATA"||!file.sha256} onClick={()=>importFromFolder(file)}>Importar {file.nombre}</button>
          </article>)}</div>
        </>}
      </>}
    </>}
  </section>;
}
