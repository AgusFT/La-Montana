/** Marca el bloque del escenario al que pertenece una indicación de lectura o práctica. */
export function segment(id: string, title: string, explanation: string, kind: "lectura" | "accion" = "lectura") {
  return {
    "data-guide-segment": id,
    "data-guide-title": title,
    "data-guide-text": explanation,
    "data-guide-kind": kind,
  };
}
