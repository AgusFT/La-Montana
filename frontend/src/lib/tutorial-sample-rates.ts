import {money} from "./quote-types";

// Tarifa del catálogo ficticio que comparten la vidriera y el presupuesto del PDF.
export const sampleBaseRates = {a4: 10};
export function practicePrice(reference: string | null, revision?: string) {
  if (reference !== "a4" || revision === "ausente") return "Consultá el precio";
  const amount = revision === "12" ? 12 : sampleBaseRates.a4;
  return `Desde ${money(String(amount))} ARS / carilla`;
}
