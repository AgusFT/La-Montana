"use client";

import {useState} from "react";
import {money} from "@/lib/quote-types";
import {cardPath} from "@/lib/storefront-card";
import type {SiteCard, SitePrice} from "@/lib/website-types";

const filters = [
  {label: "Todo", type: ""},
  {label: "Productos", type: "PRODUCTO"},
  {label: "Servicios", type: "SERVICIO"},
] as const;

export function PublicCatalog({cards, precios, preview}: {
  cards: SiteCard[];
  precios: Record<string, SitePrice>;
  preview: boolean;
}) {
  const [filter, setFilter] = useState("");
  const visible = cards.filter(card => !filter || card.tipo === filter);
  const images = preview ? "/api/admin/pagina-web/imagenes/" : "/api/publico/pagina-web/imagenes/";

  return <section id="catalogo" className="pr-catalog" aria-labelledby="pr-catalog-title">
    <div className="pr-catalog-head">
      <div><h2 id="pr-catalog-title">Nuestro catálogo</h2><p>Elegí una categoría para cotizar tu trabajo desde el portal.</p></div>
      <div className="pr-filters" role="group" aria-label="Filtrar catálogo">
        {filters.filter(f => !f.type || cards.some(card => card.tipo === f.type)).map(f =>
          <button key={f.label} type="button" aria-pressed={filter === f.type} onClick={() => setFilter(f.type)}>{f.label}</button>
        )}
      </div>
    </div>
    <div className="pr-grid">{visible.map(card => {
      const price = precios[card.codigo];
      const gallery = card.imagenes.length > 1;
      return <article key={card.codigo} className="pr-card">
        {card.imagenes.length ? <div className={gallery ? "pr-photos gallery" : "pr-photos"}
          tabIndex={gallery ? 0 : undefined} role={gallery ? "region" : undefined}
          aria-label={gallery ? `Galería de ${card.nombre}. Usá las flechas para recorrer las fotos.` : undefined}>
          {card.imagenes.map(img => <img key={img.codigo} src={images + img.codigo} alt={img.alternativo} loading="lazy"/>)}
        </div> : <div className="pr-paper" aria-hidden="true"/>}
        <div className="pr-card-copy">
          <small>{card.tipo === "PRODUCTO" ? "Producto" : "Servicio"}</small>
          <h3>{preview ? card.nombre : <a href={cardPath("/acceso", card.codigo)}>{card.nombre}</a>}</h3>
          <p>{card.descripcion}</p>
          {gallery && <small className="pr-gallery-hint">{card.imagenes.length} fotos · Deslizá para verlas</small>}
          <div className="pr-price">
            {price ? <div><span>Desde <strong>{money(price.importe)}</strong> ARS / {price.unidad}</span>
              <span className="pr-variant">{price.variante}</span></div> : <b>Consultá el precio</b>}
            {!preview && <span aria-hidden="true">→</span>}
          </div>
        </div>
      </article>;
    })}</div>
  </section>;
}
