"use client";

import {
  useCallback,
  useEffect,
  useRef,
  useState,
  type FormEvent,
} from "react";
import { secureMutation } from "@/lib/secure-mutation";
import { SoportePanel } from "./soporte-panel";
import "@/app/asistencia.css";

const base = "/api/admin/asistencia";
type Quote = {
  version: number;
  scope: string;
  total: number;
  minimum: number;
  paid: number;
  agreedTotal?: number;
  activeAgreement?: {
    coverage: "covered" | "chargeable";
    version: number;
    scope: string;
    total: number;
    minimum: number;
  } | null;
  obligationCancelled?: boolean;
  status: "pending" | "accepted" | "rejected" | "changes_requested";
};
type Entry = {
  id: string;
  subject: string;
  recordKind: "consultation" | "ticket";
  type: string;
  status: string;
  priority: string;
  origin: string;
  sourceConsultationId?: string;
  coverage?: string;
  scope?: string;
  quote?: Quote | null;
  quoteHistory?: Quote[];
};
type FileEntry = {
  id: string;
  filename: string;
  createdAt: number;
  author?: { kind: string };
  movementId?: string;
};
type Message = {
  id: string;
  body: string;
  createdAt: number;
  author: { kind: string };
  acknowledgedAt?: number;
  attachments?: FileEntry[];
};
type Detail = {
  ticket: Entry;
  related: Entry[];
  messages: Message[];
  receipts: FileEntry[];
  decisions?: {
    version: number;
    decision: string;
    channel?: string;
    signer?: string;
    ownerName?: string;
    acceptedAt?: number;
    at: number;
  }[];
  nextCursor?: string;
};
type Connection = {
  configurada: boolean;
  activada: boolean;
  vencida?: boolean;
  estado?: {
    supportStatus?: string;
    lastValidatedAt?: number;
    validUntil?: number;
  };
};
type Tab = "cases" | "consult" | "access" | "connection";
const titles: Record<Tab, string> = {
  cases: "Mis tickets",
  consult: "Realizar una consulta",
  access: "Acceso técnico",
  connection: "Conexión con YG",
};
const statuses: Record<string, string> = {
  open: "Abierto",
  in_progress: "En atención",
  resolved: "Resuelto",
  pending: "Pendiente de aprobación",
  accepted: "Aceptado",
  rejected: "Rechazado",
  changes_requested: "Cambios solicitados",
};
const priorities: Record<string, string> = {
  low: "Baja",
  normal: "Normal",
  high: "Alta",
  urgent: "Urgente",
};
const channels: Record<string, string> = {
  installation: "La Montaña",
  whatsapp: "WhatsApp",
  email: "Correo",
  intranet: "Intranet YG",
  web: "Web",
};
const money = new Intl.NumberFormat("es-AR", {
  style: "currency",
  currency: "ARS",
});
const time = (value: number) => new Date(value).toLocaleString("es-AR");
const kind = (entry: Entry) =>
  entry.recordKind === "consultation" ? "Consulta" : "Ticket";
const failure = (error: unknown) =>
  error instanceof Error ? error.message : "No pudimos completar la operación.";
const short = (id: string) => (id.length > 15 ? id.slice(0, 12) : id);
async function read<T>(path: string): Promise<T> {
  const response = await fetch(base + path, { cache: "no-store" });
  if (!response.ok) {
    const data = await response.json().catch(() => null);
    throw new Error(
      data?.mensaje || "No se pudo consultar YG. Volvé a intentar.",
    );
  }
  return response.json();
}
function fileLink(file: FileEntry) {
  return (
    <a
      key={file.id}
      href={base + "/attachments/" + encodeURIComponent(file.id)}
      download
     data-action="file">
      {file.filename}
    </a>
  );
}

export function AsistenciaYG({ ownerId }: { ownerId: string }) {
  const [tab, setTab] = useState<Tab>("cases"),
    [connection, setConnection] = useState<Connection | null>(null);
  const [list, setList] = useState<Entry[]>([]),
    [cursor, setCursor] = useState(""),
    [id, setId] = useState(""),
    [detail, setDetail] = useState<Detail | null>(null);
  const [notice, setNotice] = useState(""),
    [error, setError] = useState(""),
    [busy, setBusy] = useState(false),
    [loading, setLoading] = useState(true);
  const [checked, setChecked] = useState(0),
    [revision, refresh] = useState(0);
  const [subject, setSubject] = useState(""),
    [body, setBody] = useState(""),
    [impact, setImpact] = useState(""),
    [type, setType] = useState("administrative");
  const [reply, setReply] = useState(""),
    [decision, setDecision] = useState("accepted");
  const lock = useRef(false),
    generation = useRef(0);
  const focusTicket = useRef(""),
    ticketHeading = useRef<HTMLHeadingElement>(null);
  const [draftReady, setDraftReady] = useState(false);
  const storageKey = "lamontana.asistencia." + ownerId + ".";
  const reload = () => refresh((value) => value + 1);
  const select = useCallback((next: string, push = true) => {
    focusTicket.current = next;
    setId(next);
    setDetail(null);
    setReply("");
    setDecision("accepted");
    setError("");
    setTab("cases");
    if (push) {
      const url = new URL(location.href);
      if (next) url.searchParams.set("registro", next);
      else url.searchParams.delete("registro");
      history.pushState(null, "", url);
    }
    refresh((value) => value + 1);
  }, []);
  useEffect(() => {
    if (tab === "cases" && detail && focusTicket.current === detail.ticket.id) {
      focusTicket.current = "";
      ticketHeading.current?.focus();
    }
  }, [detail, tab]);
  useEffect(() => {
    const fromLocation = () =>
      select(new URL(location.href).searchParams.get("registro") || "", false);
    const fromFocus = () => refresh((value) => value + 1);
    fromLocation();
    try {
      const draft = JSON.parse(
        sessionStorage.getItem(storageKey + "consulta") || "null",
      );
      if (draft) {
        setBody(draft.body);
        setSubject(draft.subject);
        setType(draft.type);
        setImpact(draft.impact);
      }
    } catch {}
    setDraftReady(true);
    window.addEventListener("popstate", fromLocation);
    window.addEventListener("focus", fromFocus);
    return () => {
      window.removeEventListener("popstate", fromLocation);
      window.removeEventListener("focus", fromFocus);
    };
  }, [select, storageKey]);
  useEffect(() => {
    if (draftReady)
      sessionStorage.setItem(
        storageKey + "consulta",
        JSON.stringify({ subject, body, type, impact }),
      );
  }, [subject, body, type, impact, storageKey, draftReady]);
  useEffect(() => {
    let current = true;
    generation.current++;
    async function load() {
      setLoading(true);
      setError("");
      try {
        const config = await read<Connection>("/conexion");
        if (!current) return;
        setConnection(config);
        if (!config.activada) return;
        const page = await read<{ items: Entry[]; nextCursor?: string }>(
          "/tickets",
        );
        if (!current) return;
        setList(page.items);
        setCursor(page.nextCursor || "");
        const selected = id || page.items[0]?.id;
        if (selected) {
          const row = await read<Detail>(
            "/tickets/" + encodeURIComponent(selected),
          );
          if (!current) return;
          setDetail(row);
        }
        setChecked(Date.now());
      } catch (e) {
        if (current) setError(failure(e));
      } finally {
        if (current) setLoading(false);
      }
    }
    void load();
    return () => {
      current = false;
    };
  }, [id, revision]);
  async function task(work: () => Promise<void>) {
    if (lock.current) return;
    lock.current = true;
    setBusy(true);
    setError("");
    setNotice("");
    try {
      await work();
    } catch (e) {
      setError(failure(e));
    } finally {
      lock.current = false;
      setBusy(false);
    }
  }
  async function post(path: string, fields: Record<string, unknown>) {
    return (
      await secureMutation(
        base + path,
        JSON.stringify(fields),
        "application/json",
      )
    ).json();
  }
  function operation(action: string, payload: unknown) {
    const key = storageKey + "op." + action,
      contents = JSON.stringify(payload);
    const previous = JSON.parse(sessionStorage.getItem(key) || "null");
    if (previous?.contents === contents)
      return { key, id: previous.id as string };
    const value = { contents, id: crypto.randomUUID() };
    sessionStorage.setItem(key, JSON.stringify(value));
    return { key, id: value.id };
  }
  function create(event: FormEvent) {
    event.preventDefault();
    void task(async () => {
      const data = {
        subject: subject.trim(),
        body: body.trim(),
        type,
        impact: impact.trim(),
      };
      if (!data.subject || !data.body)
        throw Error("Escribí un asunto y describí tu consulta.");
      const op = operation("consulta", data),
        result = await post("/consultas", { ...data, requestId: op.id });
      sessionStorage.removeItem(op.key);
      setSubject("");
      setBody("");
      setImpact("");
      select(result.ticketId);
      setNotice(
        "YG recibió tu consulta. Podés seguir la respuesta en Mis tickets.",
      );
    });
  }
  function replyTo(event: FormEvent) {
    event.preventDefault();
    if (!detail) return;
    const target = detail.ticket.id;
    void task(async () => {
      const text = reply.trim();
      if (!text) throw Error("Escribí un mensaje.");
      const op = operation("respuesta." + target, text);
      await post("/tickets/" + target + "/messages", {
        body: text,
        requestId: op.id,
        kind: detail.ticket.type,
      });
      sessionStorage.removeItem(op.key);
      sessionStorage.removeItem(storageKey + "borrador." + target);
      setReply("");
      setNotice("YG recibió tu mensaje.");
      reload();
    });
  }
  function decide(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!detail?.ticket.quote) return;
    const target = detail.ticket.id,
      version = detail.ticket.quote.version,
      note = String(new FormData(event.currentTarget).get("note") || "");
    void task(async () => {
      const data = { version, decision, note },
        op = operation("decision." + target, data);
      await post("/tickets/" + target + "/decision", {
        ...data,
        requestId: op.id,
      });
      sessionStorage.removeItem(op.key);
      setNotice("YG recibió tu respuesta al presupuesto.");
      reload();
    });
  }
  function upload(event: FormEvent<HTMLFormElement>, messageId?: string) {
    event.preventDefault();
    if (!detail) return;
    const form = event.currentTarget,
      target = detail.ticket.id;
    void task(async () => {
      const data = new FormData(form),
        file = data.get("file");
      if (!(file instanceof File) || !file.size || file.size > 5 * 1024 * 1024)
        throw Error("Elegí un archivo con contenido de hasta 5 MiB.");
      const op = operation("archivo." + target + "." + (messageId || "pago"), [
        file.name,
        file.size,
        file.lastModified,
      ]);
      data.set("requestId", op.id);
      if (messageId) data.set("messageId", messageId);
      await secureMutation(
        base +
          "/tickets/" +
          target +
          (messageId ? "/attachments" : "/receipts"),
        data,
      );
      sessionStorage.removeItem(op.key);
      form.reset();
      setNotice(
        messageId
          ? "Archivo adjuntado al mensaje."
          : "Comprobante recibido. YG revisará el pago en Finanzas.",
      );
      reload();
    });
  }
  async function more(messages = false) {
    const saved = generation.current;
    await task(async () => {
      if (messages && detail?.nextCursor) {
        const row = await read<Detail>(
          "/tickets/" +
            detail.ticket.id +
            "?cursor=" +
            encodeURIComponent(detail.nextCursor),
        );
        if (saved === generation.current)
          setDetail({
            ...row,
            messages: [...detail.messages, ...row.messages],
          });
      } else if (!messages && cursor) {
        const page = await read<{ items: Entry[]; nextCursor?: string }>(
          "/tickets?cursor=" + encodeURIComponent(cursor),
        );
        if (saved === generation.current) {
          setList((items) => [
            ...items,
            ...page.items.filter((i) => !items.some((x) => x.id === i.id)),
          ]);
          setCursor(page.nextCursor || "");
        }
      }
    });
  }
  const record = detail?.ticket,
    quota = record?.quote;
  const agreement =
    quota?.activeAgreement ?? (quota?.status === "accepted" ? quota : null);
  const extension = Boolean(
    agreement && quota && agreement.version !== quota.version,
  );
  const coveredAgreement = quota?.activeAgreement?.coverage === "covered";
  const replyKey = record ? storageKey + "borrador." + record.id : "";
  useEffect(() => {
    setReply(replyKey ? sessionStorage.getItem(replyKey) || "" : "");
  }, [replyKey]);
  function editReply(value: string) {
    setReply(value);
    if (replyKey) sessionStorage.setItem(replyKey, value);
  }
  function connect(event: FormEvent<HTMLFormElement>, path: string) {
    event.preventDefault();
    const form = event.currentTarget,
      data = Object.fromEntries(new FormData(form));
    void task(async () => {
      await post(path, data);
      form.reset();
      setNotice("Se actualizó la conexión de esta instalación.");
      reload();
    });
  }
  const go = (next: Tab) => {
    setError("");
    setNotice("");
    setTab(next);
  };
  return (
    <div className="yg-help">
      <nav className="help-tabs" aria-label="Secciones de asistencia">
        {(Object.entries(titles) as [Tab, string][]).map(([key, label]) => (
          <button
            key={key}
            type="button"
            aria-current={tab === key ? "page" : undefined}
            onClick={() => go(key)}
          >
            {label}
          </button>
        ))}
      </nav>
      {notice && (
        <p className="help-notice" role="status">
          {notice}
        </p>
      )}
      {error && (
        <p className="help-error" role="alert">
          {error}{" "}
          <button type="button" onClick={reload}>
            Actualizar
          </button>
        </p>
      )}
      {!connection && loading && <p role="status">Comprobando la conexión…</p>}
      {connection &&
        !connection.activada &&
        ["consult", "cases"].includes(tab) && (
          <section className="help-box">
            <h2>Conectá esta imprenta con YG</h2>
            <p>
              Usá el serial y la matrícula que te entregó YG para recibir las
              respuestas en esta instalación.
            </p>
            <button onClick={() => go("connection")}>
              Configurar conexión
            </button>
          </section>
        )}
      {tab === "connection" && connection && (
        <section className="help-box">
          <h2>Conexión con YG</h2>
          {!connection.configurada ? (
            <p>
              Configurá la dirección del servicio YG en el servidor de esta
              imprenta.
            </p>
          ) : !connection.activada ? (
            <form onSubmit={(event) => connect(event, "/activar")}>
              <label>
                Serial de la licencia
                <input name="serial" autoComplete="off" required />
              </label>
              <label>
                Matrícula de activación
                <input
                  name="enrollmentToken"
                  type="password"
                  autoComplete="off"
                  required
                />
              </label>
              <button disabled={busy}>Vincular imprenta</button>
            </form>
          ) : (
            <>
              <p>
                La instalación está vinculada. YG valida periódicamente el
                estado de la licencia.
              </p>
              {connection.estado && (
                <p>
                  Última validación:{" "}
                  {connection.estado.lastValidatedAt
                    ? time(connection.estado.lastValidatedAt)
                    : "Pendiente"}
                  . Canal técnico:{" "}
                  {connection.vencida ||
                  connection.estado.supportStatus !== "active"
                    ? "requiere regularización"
                    : "habilitado"}
                  . La consulta administrativa sigue disponible.
                </p>
              )}
              <form onSubmit={(event) => connect(event, "/validar")}>
                <button disabled={busy}>Verificar conexión</button>
              </form>
            </>
          )}
          {connection.configurada && (
            <details>
              <summary data-action="edit">Actualizar credencial de integración</summary>
              <p>
                Usá esta opción si YG rotó la credencial de esta instalación.
              </p>
              <form onSubmit={(event) => connect(event, "/credencial")}>
                <label>
                  Nueva credencial
                  <input
                    type="password"
                    name="credential"
                    autoComplete="off"
                    required
                  />
                </label>
                <button disabled={busy}>Guardar credencial</button>
              </form>
            </details>
          )}
        </section>
      )}
      {tab === "consult" && connection?.activada && (
        <section className="help-box">
          <h2>Realizar una consulta</h2>
          <p>
            Contanos qué necesitás. YG revisa tu plan o te propone un
            presupuesto para una intervención puntual.
          </p>
          <form onSubmit={create}>
            <label>
              Motivo
              <select value={type} onChange={(e) => setType(e.target.value)}>
                <option value="administrative">
                  Cobertura, presupuesto o facturación
                </option>
                <option value="technical">Asistencia técnica</option>
              </select>
            </label>
            <label>
              Asunto
              <input
                required
                maxLength={180}
                value={subject}
                onChange={(e) => setSubject(e.target.value)}
              />
            </label>
            <label>
              Tu consulta
              <textarea
                required
                rows={4}
                maxLength={9000}
                value={body}
                onChange={(e) => setBody(e.target.value)}
              />
            </label>
            <label>
              Impacto en la imprenta (opcional)
              <input
                maxLength={240}
                placeholder="Por ejemplo, no podemos imprimir a color"
                value={impact}
                onChange={(e) => setImpact(e.target.value)}
              />
            </label>
            <button disabled={busy}>Enviar consulta</button>
          </form>
        </section>
      )}
      {tab === "access" && (
        <section className="help-box">
          <h2>Acceso técnico</h2>
          <p>
            Vos elegís cuándo puede entrar el equipo de YG y por cuánto tiempo.
            Podés hacer consultas y aprobar presupuestos con el acceso técnico
            bloqueado.
          </p>
          <SoportePanel />
        </section>
      )}
      {tab === "cases" && connection?.activada && (
        <>
          <div className="help-heading">
            <div>
              <h2>Mis tickets</h2>
              <p>
                Consultas y trabajos de tu imprenta
                {checked ? " · Actualizado " + time(checked) : ""}
              </p>
            </div>
            <button type="button" onClick={reload} disabled={loading}>
              Actualizar
            </button>
          </div>
          <div className="help-columns">
            <section
              className="help-box help-list"
              aria-label="Consultas y tickets"
            >
              {loading && list.length === 0 && (
                <p role="status">Cargando tus consultas y tickets…</p>
              )}
              {list.length === 0 && !loading ? (
                <p>
                  Todavía no hay consultas.{" "}
                  <button onClick={() => go("consult")}>
                    Realizar una consulta
                  </button>
                </p>
              ) : (
                list.map((row) => (
                  <button
                    type="button"
                    key={row.id}
                    aria-current={record?.id === row.id ? "true" : undefined}
                    onClick={() => select(row.id)}
                  >
                    <small>
                      {kind(row)} · {short(row.id)}
                    </small>
                    <strong>{row.subject}</strong>
                    <span>{statuses[row.status]}</span>
                  </button>
                ))
              )}
              {cursor && (
                <button disabled={busy} onClick={() => void more()}>
                  Ver más registros
                </button>
              )}
            </section>
            {record && detail && (
              <article className="help-box help-detail">
                <header>
                  <small>
                    {kind(record)} · {statuses[record.status]}
                  </small>
                  <h2 ref={ticketHeading} tabIndex={-1}>
                    {record.subject}
                  </h2>
                  <p className="record-number">N.º {record.id}</p>
                  <p>
                    Prioridad {priorities[record.priority] || "Normal"} ·{" "}
                    {channels[record.origin] || "YG Soluciones"}
                  </p>
                </header>
                <section>
                  <h3>
                    {record.recordKind === "ticket"
                      ? "Consultas vinculadas"
                      : "Tickets vinculados"}
                  </h3>
                  {record.recordKind === "ticket" &&
                    !record.sourceConsultationId && (
                      <p>Consulta de origen sin registrar.</p>
                    )}
                  {detail.related.map((row) => (
                    <a
                      className="help-related" data-action="view"
                      key={row.id}
                      href={"?registro=" + encodeURIComponent(row.id)}
                      onClick={(e) => {
                        if (
                          !e.ctrlKey &&
                          !e.metaKey &&
                          !e.shiftKey &&
                          !e.altKey
                        ) {
                          e.preventDefault();
                          select(row.id);
                        }
                      }}
                    >
                      <strong>
                        {row.id === record.sourceConsultationId
                          ? "Consulta de origen"
                          : kind(row)}{" "}
                        · {short(row.id)}
                      </strong>{" "}
                      {row.subject} · {statuses[row.status]}
                    </a>
                  ))}
                  {!detail.related.length &&
                    record.recordKind === "consultation" && (
                      <p>
                        YG puede responderte aquí o abrir un ticket si hace
                        falta intervenir.
                      </p>
                    )}
                </section>
                {record.coverage === "covered" && !coveredAgreement && (
                  <section>
                    <h3>Cubierto por el plan</h3>
                    <p>{record.scope}</p>
                  </section>
                )}
                {quota && (
                  <section>
                    <h3>
                      {extension ? "Ampliación" : "Presupuesto"} · versión{" "}
                      {quota.version}
                    </h3>
                    <p>
                      <strong>{statuses[quota.status]}</strong> · {quota.scope}
                    </p>
                    <dl className="help-amounts">
                      {[
                        [
                          extension ? "Total con la ampliación" : "Total",
                          quota.total,
                        ],
                        [
                          extension
                            ? "Mínimo con la ampliación"
                            : "Para empezar",
                          quota.minimum,
                        ],
                        ["Acreditado", quota.paid],
                        ...(agreement &&
                        !coveredAgreement &&
                        !quota.obligationCancelled
                          ? [
                              [
                                "Saldo del acuerdo",
                                Math.max(
                                  0,
                                  (quota.agreedTotal ?? agreement.total) -
                                    quota.paid,
                                ),
                              ],
                            ]
                          : []),
                      ].map(([key, n]) => (
                        <div key={key}>
                          <dt>{key}</dt>
                          <dd>{money.format(Number(n))}</dd>
                        </div>
                      ))}
                    </dl>
                    {record.status === "in_progress" &&
                      agreement &&
                      !coveredAgreement &&
                      !quota.obligationCancelled &&
                      quota.paid < agreement.minimum && (
                        <p>
                          Tu ticket sigue en atención. Faltan acreditar{" "}
                          <strong>
                            {money.format(agreement.minimum - quota.paid)}
                          </strong>{" "}
                          para alcanzar el mínimo del acuerdo vigente.
                        </p>
                      )}
                    {extension && agreement && (
                      <div>
                        <h4>
                          {coveredAgreement
                            ? "Cobertura vigente del plan"
                            : "Acuerdo vigente · versión " + agreement.version}
                        </h4>
                        <p>{agreement.scope}</p>
                        {coveredAgreement ? (
                          <p>
                            Tu plan cubre este trabajo. La ampliación se acuerda
                            por separado.
                          </p>
                        ) : (
                          <p>
                            El total acordado es {money.format(agreement.total)}
                            . Para empezar este trabajo se requieren{" "}
                            {money.format(agreement.minimum)} acreditados.
                          </p>
                        )}
                      </div>
                    )}
                    {quota.obligationCancelled && (
                      <p>
                        YG canceló el pendiente de cobro en Finanzas. Podés
                        consultar el estado del acuerdo.
                      </p>
                    )}
                    {detail.decisions?.map((response, i) => (
                      <p key={i}>
                        Versión {response.version} ·{" "}
                        {statuses[response.decision]} ·{" "}
                        {time(response.acceptedAt || response.at)}
                        {response.signer || response.ownerName
                          ? " · " + (response.signer || response.ownerName)
                          : ""}
                        {response.channel
                          ? " · " +
                            (channels[response.channel] || response.channel)
                          : ""}
                      </p>
                    ))}
                    {!!record.quoteHistory?.length && (
                      <details>
                        <summary data-action="history">Presupuestos anteriores</summary>
                        {record.quoteHistory.map((old) => (
                          <p key={old.version}>
                            <strong>
                              Versión {old.version} · {statuses[old.status]}
                            </strong>
                            {" · "}
                            {old.scope}. Total {money.format(old.total)}. Para
                            comenzar, {money.format(old.minimum)}.
                          </p>
                        ))}
                      </details>
                    )}
                    {quota.status === "pending" &&
                      !quota.obligationCancelled &&
                      record.status !== "resolved" && (
                        <form onSubmit={decide}>
                          <label>
                            Respuesta al presupuesto
                            <select
                              value={decision}
                              onChange={(e) => setDecision(e.target.value)}
                            >
                              <option value="accepted">
                                Aceptar presupuesto
                              </option>
                              <option value="changes_requested">
                                Pedir cambios
                              </option>
                              <option value="rejected">
                                Rechazar presupuesto
                              </option>
                            </select>
                          </label>
                          <label>
                            Comentario (opcional)
                            <textarea name="note" maxLength={2000} rows={2} />
                          </label>
                          <button disabled={busy}>
                            {decision === "accepted"
                              ? "Confirmar aceptación de la versión " +
                                quota.version
                              : "Enviar respuesta"}
                          </button>
                        </form>
                      )}
                  </section>
                )}
                <section>
                  <h3>Conversación</h3>
                  {detail.messages.map((msg) => (
                    <div className="help-message" key={msg.id}>
                      <small>
                        {msg.author.kind === "admin"
                          ? "YG Soluciones"
                          : "Tu imprenta"}{" "}
                        · {time(msg.createdAt)}
                      </small>
                      <p>{msg.body}</p>
                      {msg.attachments?.map(fileLink)}
                      {msg.author.kind === "admin" &&
                        (msg.acknowledgedAt ? (
                          <small>Recibido el {time(msg.acknowledgedAt)}</small>
                        ) : (
                          <button
                            type="button"
                            disabled={busy}
                            onClick={() =>
                              void task(async () => {
                                await post(
                                  "/tickets/" +
                                    record.id +
                                    "/messages/" +
                                    msg.id +
                                    "/ack",
                                  {},
                                );
                                setNotice(
                                  "Se confirmó la recepción del mensaje.",
                                );
                                reload();
                              })
                            }
                          >
                            Confirmar recepción
                          </button>
                        ))}
                      {msg.author.kind === "installation" && (
                        <details>
                          <summary data-action="contact">Adjuntar archivo a este mensaje</summary>
                          <form onSubmit={(e) => upload(e, msg.id)}>
                            <label>
                              Archivo (hasta 5 MiB)
                              <input
                                required
                                name="file"
                                type="file"
                                accept=".pdf,.png,.jpg,.jpeg,.txt"
                              />
                            </label>
                            <button disabled={busy}>Adjuntar archivo</button>
                          </form>
                        </details>
                      )}
                    </div>
                  ))}
                  {detail.nextCursor && (
                    <button disabled={busy} onClick={() => void more(true)}>
                      Ver más mensajes
                    </button>
                  )}
                  <form onSubmit={replyTo}>
                    <label>
                      Responder a YG
                      <textarea
                        rows={2}
                        maxLength={9000}
                        required
                        value={reply}
                        onChange={(e) => editReply(e.target.value)}
                      />
                    </label>
                    <button disabled={busy}>Enviar mensaje</button>
                  </form>
                </section>
                {record.recordKind === "ticket" && (
                  <section>
                    <h3>Comprobantes de pago</h3>
                    <p>
                      Podés enviar un comprobante por cada pago total o parcial.
                      El saldo se actualiza cuando YG acredita el pago.
                    </p>
                    {detail.receipts.map((file) => (
                      <p key={file.id}>
                        {fileLink(file)} · {time(file.createdAt)} ·{" "}
                        {file.author?.kind === "admin"
                          ? "YG Soluciones"
                          : "Tu imprenta"}
                      </p>
                    ))}
                    <form onSubmit={(e) => upload(e)}>
                      <label>
                        Comprobante PDF o PNG (hasta 5 MiB)
                        <input
                          name="file"
                          type="file"
                          accept=".pdf,.png"
                          required
                        />
                      </label>
                      <button disabled={busy}>Adjuntar comprobante</button>
                    </form>
                  </section>
                )}
              </article>
            )}
          </div>
        </>
      )}
    </div>
  );
}
