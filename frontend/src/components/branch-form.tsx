//#region ENCABEZADO · src/components/branch-form.tsx
/*
 * ========================================================================
 * ARCHIVO: src/components/branch-form.tsx
 * ========================================================================
 * FUNCIÓN
 * Gestiona alta y edición de sucursales, ubicación argentina, zona horaria derivada y semana de
 * atención. Permite copiar un horario al resto de días habilitados y envía los cambios con
 * protección CSRF.
 *
 * ------------------------------------------------------------------------
 * COMPONENTES, FUNCIONES Y MÉTODOS DECLARADOS
 * Incluye funciones nombradas, auxiliares anidadas y callbacks asignados a un nombre. Ámbito ::
 * firma identifica funciones internas; el retorno se muestra cuando está declarado explícitamente.
 * - normalize(s: string)
 * - week(branch?: Branch): BranchDay[]
 * - [export] BranchForm({ branch, locations }: { branch?: Branch; locations: BranchLocation[] |
 *   null })
 *   Componente de interfaz.
 * - BranchForm :: dayChange(day: number, changes: Partial<BranchDay>)
 * - BranchForm :: canApplyHours(source: BranchDay)
 * - BranchForm :: applyHours(source: BranchDay)
 * - [async] BranchForm :: submit(event: FormEvent<HTMLFormElement>)
 * - BranchForm :: field([key, label, maxLength]: typeof fields[number])
 *
 * ------------------------------------------------------------------------
 * TIPOS DECLARADOS
 * - No declara tipos con nombre.
 *
 * ------------------------------------------------------------------------
 * VALORES DE MÓDULO Y REEXPORTACIONES
 * - fields [const].
 * ========================================================================
 */
//#endregion

"use client";
import { useCreationFeedback } from "./creation-feedback";
import {SaveNotice} from "./save-notice";
import {useInstallation} from "./installation-guide";

import { useId, useState, type FormEvent } from "react";
import { useRouter } from "next/navigation";
import { BranchCodeField } from "./branch-code-field";
import { secureMutation } from "@/lib/secure-mutation";
import { weekDays, type Branch, type BranchDay, type BranchLocation } from "@/lib/organization-types";

const fields = [["codigo", "Código", 40], ["nombre", "Nombre", 140], ["calle", "Calle", 160], ["numero", "Número", 20],
  ["codigoPostal", "Código postal", 12], ["correo", "Correo (opcional)", 254], ["telefono", "Teléfono (opcional)", 40]] as const;
const normalize = (s: string) => s.normalize("NFD").replace(/\p{M}/gu, "").toLowerCase().replace(/[^a-z0-9]/g, "");
const week = (branch?: Branch): BranchDay[] => weekDays.map((_, i) => branch?.horarioAtencion.find(d => d.dia === i + 1)
  ?? { dia: i + 1, habilitado: false, apertura: null, cierre: null });

export function BranchForm({ branch, locations }: { branch?: Branch; locations: BranchLocation[] | null }) {
  const creation = useCreationFeedback("sucursal");
  const guide=useInstallation();
  const [busy, setBusy] = useState(false), [message, setMessage] = useState(""), [saved, setSaved] = useState(false);
  type Impacto={version:number;huella:string;vinculos:{grupo:string;nombre:string;destino:string;bloquea:boolean;revision:string}[]};
  const [impacto,setImpacto]=useState<Impacto|null>(null),[manual,setManual]=useState(false);
  const [confirmDelete,setConfirmDelete]=useState(false),[deleteCode,setDeleteCode]=useState(""),[deleting,setDeleting]=useState(false),[deleteMessage,setDeleteMessage]=useState("");
  const [province, setProvince] = useState(() => locations?.find(p => [p.provincia, ...p.alias].some(a => normalize(a) === normalize(branch?.provincia ?? "")))?.provincia ?? "");
  const [locality, setLocality] = useState(branch?.localidad ?? ""), [hours, setHours] = useState(() => week(branch));
  const [copyNotice, setCopyNotice] = useState("");
  const [proposedMain,setProposedMain]=useState(branch?.propuestaMatriz??false);
  const id = useId(), router = useRouter();
  const location = locations?.find(p => p.provincia === province);
  function dayChange(day: number, changes: Partial<BranchDay>) {
    setHours(rows => rows.map(row => row.dia === day ? { ...row, ...changes } : row));
    setSaved(false); setMessage(""); setCopyNotice("");
  }
  function canApplyHours(source: BranchDay) {
    return source.habilitado && !!source.apertura && !!source.cierre && source.apertura < source.cierre
      && hours.some(d => d.habilitado && d.dia !== source.dia);
  }
  function applyHours(source: BranchDay) {
    if (busy || !canApplyHours(source)) return;
    const targets = hours.filter(d => d.habilitado && d.dia !== source.dia);
    setHours(rows => rows.map(d => d.habilitado && d.dia !== source.dia
      ? { ...d, apertura: source.apertura, cierre: source.cierre } : d));
    setSaved(false); setMessage("");
    setCopyNotice(`Horario de ${weekDays[source.dia - 1]} aplicado a ${targets.map(d => weekDays[d.dia - 1]).join(", ")}. Podés ajustar cada día antes de guardar.`);
  }
  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (busy) return;
    setSaved(false); setMessage(""); setCopyNotice("");
    const form = event.currentTarget, data = new FormData(form);
    function fail(reason: string, field?: HTMLElement | null) {
      if (branch) setMessage(reason);
      else creation.fail(reason, field);
    }
    if (!branch) {
      creation.clear();
      const field = form.querySelector<HTMLInputElement | HTMLSelectElement>("input:invalid, select:invalid");
      if (field) {
        const label = field.getAttribute("aria-label") ?? field.labels?.[0]?.firstChild?.textContent?.trim() ?? field.name;
        const reason = field.validity.valueMissing ? `Completá el campo «${label}».` :
          field.name === "codigo" ? "Usá letras sin tilde, números, guion o guion bajo para el código." :
          field.name === "correo" ? "Escribí una dirección de correo con el formato usuario@dominio." : field.validationMessage;
        fail(reason, field);
        return;
      }
    }
    if (!location) { fail("Seleccioná la provincia o Ciudad Autónoma de Buenos Aires.", form.querySelector<HTMLSelectElement>('[name="provincia"]')); return; }
    if (!hours.some(d => d.habilitado)) { fail("Seleccioná al menos un día de atención.", form.querySelector<HTMLInputElement>(".branch-day-toggle input")); return; }
    const invalid = hours.find(d => d.habilitado && (!d.apertura || !d.cierre || d.apertura >= d.cierre));
    if (invalid) { fail(`Revisá el horario del ${weekDays[invalid.dia - 1]}. La apertura debe ser anterior al cierre, dentro del mismo día.`, document.getElementById(`${id}-${invalid.dia}-from`)); return; }
    const values = { ...Object.fromEntries(fields.map(([key]) => [key, String(data.get(key) ?? "").trim()])),
      provincia: province, localidad: locality.trim(), horarioAtencion: hours, propuestaMatriz:proposedMain };
    const payload = branch ? { ...values, codigo: branch.codigo, estado: data.get("estado"), version: branch.version } : values;
    setBusy(true);
    try {
      const response = await secureMutation(`/api/admin/sucursales${branch ? `/${branch.codigoPublico}` : ""}`, JSON.stringify(payload), "application/json", branch ? "PUT" : "POST");
      if (!branch) {
        form.reset(); setProvince(""); setLocality(""); setHours(week()); setProposedMain(false);
        await creation.success(response, String(data.get("nombre") ?? "").trim());
      } else {
        setSaved(true); router.refresh();
      }
    } catch (error) {
      const reason = error instanceof Error ? error.message : "No pudimos guardar la sucursal.";
      fail(reason, reason === "Ya existe una sucursal con ese código." ? form.querySelector<HTMLInputElement>('[name="codigo"]') : null);
    }
    finally { setBusy(false); }
  }
  async function consultarImpacto() {
    if(!branch)return;
    setDeleting(true);setDeleteMessage("");setImpacto(null);setConfirmDelete(true);setDeleteCode("");
    try {
      const response=await fetch("/api/admin/sucursales/"+branch.codigoPublico+"/eliminar",{cache:"no-store"});
      const data=await response.json();
      if(!response.ok) throw new Error(data.mensaje||"No pudimos consultar los vínculos.");
      setImpacto(data);
    } catch(error){setDeleteMessage(error instanceof Error?error.message:"No pudimos consultar la sucursal.");}
    finally{setDeleting(false);}
  }
  async function remove(){
    if(!branch||!impacto||busy||deleting||deleteCode.trim()!==branch.codigo)return;
    setDeleting(true);setDeleteMessage("");
    try{
      await secureMutation(`/api/admin/sucursales/${branch.codigoPublico}/eliminar`,JSON.stringify({version:impacto.version,huella:impacto.huella}),"application/json");
      setConfirmDelete(false);router.refresh();
    }catch(error){await consultarImpacto();setDeleteMessage(error instanceof Error?error.message:"No pudimos eliminar la sucursal.");}
    finally{setDeleting(false);}
  }
  function field([key, label, maxLength]: typeof fields[number]) {
    if (key === "codigo") return <BranchCodeField key={key} code={branch?.codigo} />;
    return <label key={key}>{label}<input name={key} required={key !== "correo" && key !== "telefono"} maxLength={maxLength}
      type={key === "correo" ? "email" : key === "telefono" ? "tel" : "text"} defaultValue={branch?.[key] ?? ""}
      /></label>;
  }
  return <><form className="identity-form branch-form" noValidate={!branch} onChange={creation.clear} onSubmit={submit}>
    <h2>{branch ? "Editar sucursal" : "Nueva sucursal"}</h2>
    {creation.error}
    <p className="empty-note">Completá la dirección y después elegí qué días abre y en qué horario atiende.</p>
    {!locations && <p className="form-message error-message" role="alert">No pudimos cargar las provincias. <a href="/administracion/sucursales" data-action="retry">Volver a intentar</a>.</p>}
    <fieldset className="plain-fieldset" disabled={busy || deleting || !locations}>
      <fieldset id={!branch?"branch-create-location":undefined} className="choice-fieldset branch-form-section"><legend>1. Ubicación y contacto</legend>
        <p className="empty-note">País: Argentina. La zona horaria se calcula sin conexión a Internet.</p>
        <div className="form-columns">{fields.slice(0, 4).map(field)}
          <label>Provincia / Ciudad Autónoma<select name="provincia" required value={province} onChange={e => {
            setProvince(e.target.value); setSaved(false);
            if (!locality && e.target.value === "Ciudad Autónoma de Buenos Aires") setLocality("Ciudad Autónoma de Buenos Aires");
          }}><option value="">Seleccionar provincia o CABA</option>{locations?.map(p => <option key={p.provincia} value={p.provincia}>{p.provincia === "Ciudad Autónoma de Buenos Aires" ? "CABA · Ciudad Autónoma de Buenos Aires" : p.provincia}</option>)}</select></label>
          <label>Localidad<input name="localidad" required maxLength={120} value={locality} onChange={e => { setLocality(e.target.value); setSaved(false); }} /></label>
          {fields.slice(4).map(field)}
        </div>
        {branch && !province && <p className="empty-note">Provincia guardada: {branch.provincia}. Seleccionala en el listado para actualizar la ubicación.</p>}
        <p className="branch-timezone" role="status">{location ? <>Zona horaria automática: <strong>{location.desfase}</strong>. Los horarios se interpretan en la hora local de la sucursal.</> : "Seleccioná la provincia para detectar la zona horaria."}</p>
      </fieldset>
      <fieldset id={!branch?"branch-create-hours":undefined} className="choice-fieldset branch-form-section"><legend>2. Días y horario de atención</legend>
        <p className="empty-note">Marcá los días abiertos y elegí Desde y Hasta. Para repetir un horario, habilitá al menos dos días, completá uno y aplicalo al resto: reemplaza sus horarios y después podés editar cada uno. Los días sin marcar quedan cerrados. Se admite un horario continuo por día, sin cruzar la medianoche.</p>
        <div className="branch-week">{hours.map(d => <div className={`branch-day${d.habilitado ? " is-open" : ""}`} key={d.dia}>
          <label className="checkbox-label branch-day-toggle"><input type="checkbox" checked={d.habilitado} aria-label={`Abierto ${weekDays[d.dia - 1]}`} onChange={e => dayChange(d.dia, { habilitado: e.target.checked, ...(e.target.checked ? {} : { apertura: null, cierre: null }) })} /><span>{weekDays[d.dia - 1]}<small>{d.habilitado ? "Abierto" : "Cerrado"}</small></span></label>
          <label htmlFor={`${id}-${d.dia}-from`}>Desde<input id={`${id}-${d.dia}-from`} aria-label={`Desde ${weekDays[d.dia - 1]}`} type="time" step="60" required={d.habilitado} disabled={!d.habilitado} value={d.apertura ?? ""} onChange={e => dayChange(d.dia, { apertura: e.target.value || null })} /></label>
          <label htmlFor={`${id}-${d.dia}-to`}>Hasta<input id={`${id}-${d.dia}-to`} aria-label={`Hasta ${weekDays[d.dia - 1]}`} type="time" step="60" required={d.habilitado} disabled={!d.habilitado} value={d.cierre ?? ""} onChange={e => dayChange(d.dia, { cierre: e.target.value || null })} /></label>
          {d.habilitado && <button type="button" className="admin-button secondary branch-copy-hours" aria-label={`Aplicar horario de ${weekDays[d.dia - 1]} al resto de días habilitados`} disabled={!canApplyHours(d)} onClick={() => applyHours(d)}>Aplicar al resto de días habilitados</button>}
        </div>)}</div>
        <p className="branch-copy-notice" role="status" aria-live="polite" aria-atomic="true">{copyNotice}</p>
        <p className="empty-note">Este horario queda guardado en la ficha. En Configurador → Horarios y entregas podés copiarlo al calendario, completar los cupos y activar la configuración. Guardar esta ficha no cambia los pedidos ni los calendarios ya activos.</p>
      </fieldset>
      <fieldset className="choice-fieldset branch-form-section"><legend>Casa matriz</legend>
        {branch?.casaMatrizVigente&&<p className="admin-info">Esta es la casa matriz de la configuración vigente. Para cambiarla, elegí y confirmá otra en Fase 5 y activá esa nueva versión.</p>}
        <label className="checkbox-label"><input type="checkbox" checked={proposedMain} onChange={e=>{setProposedMain(e.target.checked);setSaved(false);}}/>Proponer esta sucursal como casa matriz</label>
        <p className="empty-note">La propuesta ayuda a preparar un borrador, pero no cambia la matriz vigente. Siempre deberás seleccionarla y confirmarla en Fase 5 del motor. Solo puede haber una propuesta activa.</p>
      </fieldset>
      {branch && <label>Estado<select name="estado" defaultValue={branch.estado}><option value="ACTIVA">Activa</option><option value="DESACTIVADA">Desactivada</option></select></label>}
    </fieldset>
    {branch && <p className="empty-note">El código permanece fijo. No se puede desactivar la casa matriz vigente o programada ni la última sucursal activa asignada a un empleado activo.</p>}
    {message && <p className="form-message error-message" role="alert">{message}</p>}
    {saved && <SaveNotice>{guide.enabled&&!guide.data?.activa?"Sucursal guardada con su horario de atención. Podés continuar con el catálogo base desde la guía de instalación.":"Sucursal guardada con su horario de atención. Podés reutilizarlo en el configurador."}</SaveNotice>}
    <button className="refresh" disabled={busy || deleting || !locations}>{busy ? "Guardando…" : branch ? "Guardar sucursal" : "Crear sucursal"}</button>
    {branch && <section className="branch-delete" aria-label="Eliminar sucursal">
      {!confirmDelete ? <button type="button" className="admin-button branch-delete-button" disabled={busy} onClick={()=>{setManual(false);void consultarImpacto();}}>Eliminar sucursal…</button> :
        <div className="branch-delete-confirm" role="group" aria-label="Confirmar eliminación">
          <h3>Eliminar {branch.nombre}</h3><p>Se conservarán los pedidos históricos, los cobros y los movimientos de caja.</p>
          {impacto && <>
            {impacto.vinculos.length===0 ? <p>La sucursal no tiene vínculos pendientes.</p> :
              Array.from(new Set(impacto.vinculos.map(v=>v.grupo))).map(grupo=>{
                const filas=impacto.vinculos.filter(v=>v.grupo===grupo);
                return <section key={grupo}><h4>{grupo} ({filas.length})</h4><ul>{filas.map((v,i)=><li key={i}>
                  {manual?<a href={v.destino} target="_blank" rel="noreferrer" data-action="branch">{v.nombre} · Abrir gestión</a>:v.nombre}
                  {v.bloquea && (grupo==="Personal"?" · Reasigná o desactivá al empleado.":grupo==="Casa matriz"?" · Elegí otra matriz o cancelá la programación.":" · Resolvé el pedido antes de continuar.")}
                </li>)}</ul></section>;})}
            {!!impacto.vinculos.length && <button type="button" className="admin-button secondary" onClick={()=>setManual(true)}>Desvincular manualmente</button>}
            <label>Escribí el código <strong>{branch.codigo}</strong> para confirmar<input value={deleteCode} onChange={e=>setDeleteCode(e.target.value)} onKeyDown={e=>{if(e.key==="Enter")e.preventDefault();}} autoComplete="off"/></label>
            <button type="button" className="admin-button branch-delete-button" disabled={deleting||busy||deleteCode.trim()!==branch.codigo||impacto.vinculos.some(v=>v.bloquea)} onClick={()=>void remove()}>
              {impacto.vinculos.length?"Eliminar sucursal y quitar vínculos":"Eliminar sucursal"}</button>
          </>}
          <button type="button" className="admin-button secondary" disabled={deleting} onClick={()=>void consultarImpacto()}>{deleting?"Consultando…":"Volver a consultar vínculos"}</button>
          <button type="button" className="admin-button secondary" disabled={deleting} onClick={()=>{setConfirmDelete(false);setDeleteMessage("");}}>Cancelar</button>
        </div>}
      {deleteMessage && <p role="alert">{deleteMessage}</p>}
    </section>}
  </form>{creation.modal}</>;
}
