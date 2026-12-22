// Textos de la ficha del restaurante. Sin React: se prueba con node --test (server/restaurants.test.ts).
import type { PauseDuration, Restaurant, RestaurantSummary } from "../../server/restaurants.ts";
import { CANCEL_REASON } from "./orderStory.ts";

export const RESTAURANT_STATUS: Record<RestaurantSummary["status"], { text: string; badge: string }> = {
  ABIERTO: { text: "Abierto", badge: "green" },
  CERRADO: { text: "Cerrado", badge: "amber" },
  PAUSADO: { text: "Pausado", badge: "red" },
};
export const DURATION: Record<PauseDuration, string> = { ONE_HOUR: "1 hora", UNTIL_CLOSE: "Hasta el cierre", INDEFINITE: "Sin plazo, hasta que soporte lo reanude" };
const DAYS = ["Lunes", "Martes", "Miércoles", "Jueves", "Viernes", "Sábado", "Domingo"];

const when = (value: string) => new Date(value).toLocaleString("es-CL", { timeZone: "America/Santiago", dateStyle: "short", timeStyle: "short" });
export const pauseLimit = (until: string | null) => (until ? "hasta el " + when(until) : "sin plazo");

/** Una fila por día, con todos sus tramos; un día sin tramos está cerrado. */
export function weekHours(hours: Restaurant["hours"]) {
  return DAYS.map((name, index) => {
    const slots = hours.filter((item) => item.day === index + 1).sort((a, b) => a.opensAt.localeCompare(b.opensAt));
    return { name, text: slots.length ? slots.map((item) => item.opensAt.slice(0, 5) + " a " + item.closesAt.slice(0, 5)).join(" y ") : "Cerrado" };
  });
}
/** Motivo de rechazo o cancelación en palabras, con mayúscula inicial. */
export function reasonLabel(code: string) {
  const text = code === "SIN_MOTIVO" ? "sin motivo indicado" : CANCEL_REASON[code] ?? code.replaceAll("_", " ").toLowerCase();
  return text.charAt(0).toUpperCase() + text.slice(1);
}
export const percent = (rate: number) => new Intl.NumberFormat("es-CL", { style: "percent", maximumFractionDigits: 1 }).format(rate);

export function pauseTitle(item: Restaurant["history"][number]) {
  const by = item.actor ? " por " + item.actor : "";
  return item.action === "RESUME" ? "Reanudado" + by : "Pausado " + pauseLimit(item.pausedUntil) + by;
}
