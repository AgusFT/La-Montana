import type { ReactNode } from "react";
import { ThemeSwitch } from "./theme-switch";
import { PublicCatalog } from "./public-catalog";
import { normalizedWhatsapp, type SiteContent, type SitePrices } from "@/lib/website-types";
import "@/app/web/web.css";

type Props = {
  content: SiteContent | null;
  preview?: boolean;
  unavailable?: "setup" | "publication";
  precios?: SitePrices;
  panel?: string;
};

export function WebsiteView({ content, preview = false, unavailable, precios = {}, panel }: Props) {
  const name = content?.nombre || "Tu imprenta";
  const number = content?.secciones.includes("CONTACTO") ? normalizedWhatsapp(content.whatsapp ?? "") : null;
  const whatsapp = number ? `https://wa.me/${number}` : null;
  const image = (id: string) => `/api/${preview ? "admin" : "publico"}/pagina-web/imagenes/${id}`;
  const action = (href: string, text: string, className: string) => preview
    ? <span className={className} data-action={className === "pr-register" ? "team" : undefined}>{text}</span>
    : <a className={className} data-action={className === "pr-register" ? "team" : undefined} href={href}>{text}</a>;
  const chat = whatsapp && (preview
    ? <span className="pr-chat" role="img" aria-label="WhatsApp configurado"><span aria-hidden="true"></span></span>
    : <a className="pr-chat" href={whatsapp} target="_blank" rel="noopener noreferrer" title="Chateá con la imprenta"
        aria-label={`Chatear con ${name} por WhatsApp (otra pestaña)`}><span aria-hidden="true"></span></a>);
  const sections = content?.secciones ?? ["PORTADA"];
  const cards = (content?.fichas ?? []).filter(f => f.visible).sort((a, b) => a.orden - b.orden || a.codigo.localeCompare(b.codigo));
  const hasCatalog = sections.includes("CATALOGO") && cards.length > 0;
  const hasContact = sections.includes("CONTACTO") && Boolean(content?.correo || content?.direccion || content?.telefono);
  const contact = (icon: string, title: string, info: ReactNode) =>
    <div className="pr-contact-item"><i aria-hidden="true">{icon}</i><div><b>{title}</b><span>{info}</span></div></div>;
  if (unavailable) return <main className="shell"><h1>La imprenta no está disponible en este momento</h1><p role="alert">{unavailable === "setup" ? "No pudimos comprobar el estado de la instalación." : "No pudimos cargar la página publicada."}</p><a href="/" data-action="retry">Volver a intentar</a></main>;
  const heading = content?.titulo || "Tus impresiones en línea";
  return <div className="imprenta" id="inicio">
    {preview && <p className="pr-private" role="status">Vista previa privada del borrador</p>}
    <a className="pr-skip" href="#principal">Saltar al contenido</a>
    <header className="pr-header"><div className="pr-wrap pr-nav">
      <a href="#inicio" className="pr-wordmark">{content?.logo ? <img src={image(content.logo)} alt={content.logoAlt || ""}/> : <span className="pr-mark" aria-hidden="true"><i/><i/><i/></span>}{name}</a>
      <nav aria-label="Navegación principal">{hasCatalog && <a href="#catalogo">Catálogo</a>}{hasContact && <a href="#contacto">Contacto</a>}</nav>
      <div className="pr-actions">{chat}<ThemeSwitch/>{!panel && action("/registro","Crear cuenta","pr-register")}{action(panel || "/acceso",panel ? "Mi panel" : "Ingresar","pr-enter")}</div>
    </div></header>
    <main className="pr-wrap" id="principal">
      {sections.map(section => {
        if (section === "PORTADA") return <section key={section} className="pr-hero" aria-labelledby="pr-title">
          <div className="pr-copy"><p className="pr-kicker">{content?.nombre ? `Imprenta ${name}` : "Imprenta en línea"}</p>
            <h1 id="pr-title">{heading.endsWith(".") ? <>{heading.slice(0, -1)}<span>.</span></> : heading}</h1>
            <p className="pr-intro">{content?.descripcion || "Creá tu cuenta para cotizar tus impresos y seguir cada pedido desde el portal."}</p>
            {action(panel || "/acceso?alta=1",panel ? "Mi panel" : "Creá tu cuenta","pr-cta")}
          </div>
          {content?.portada ? <img className="pr-cover" src={image(content.portada)} alt={content.portadaAlt || ""}/> : <div className="pr-paper" aria-hidden="true"/>}
        </section>;
        if (section === "CONTACTO" && hasContact) return <section key={section} id="contacto" className="pr-contact" aria-label="Contacto de la imprenta">
          {content?.direccion && contact("","Encontranos",content.direccion)}
          {content?.telefono && contact("","Llamanos",content.telefono)}
          {content?.correo && contact("","Escribinos",preview ? content.correo : <a href={`mailto:${content.correo}`} data-action="contact">{content.correo}</a>)}
        </section>;
        if (section === "CATALOGO" && hasCatalog) return <PublicCatalog key={section} cards={cards} preview={preview} precios={precios}/>;
        return null;
      })}
    </main>
    <footer className="pr-footer"><div className="pr-wrap"><div><strong>{name}</strong></div>
      <div className="pr-sign">La Montaña, un producto de <strong><svg aria-hidden="true" viewBox="0 0 40 36"><path d="M2 30 19 4h10L12 30Z m19 0 12-18 7 18Z" fill="currentColor"/></svg> YG SOLUCIONES</strong></div></div></footer>

  </div>;
}
