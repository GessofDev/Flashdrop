import { randomBytes, scryptSync, scrypt, timingSafeEqual } from "node:crypto";

export class ApiError extends Error {
  status: number;
  constructor(status: number, message: string) {
    super(message);
    this.status = status;
  }
}
export function requireThat(condition: unknown, message: string, status = 400): asserts condition {
  if (!condition) throw new ApiError(status, message);
}
export function text(value: unknown, label: string, min = 3, max = 3000): string {
  requireThat(typeof value === "string" && value.trim().length >= min && value.length <= max, label + " inválido.");
  return value.trim();
}
export function amount(value: unknown, label = "Importe"): number {
  requireThat(typeof value === "number" && Number.isSafeInteger(value) && value >= 0,
    label + " debe ser un entero positivo en CLP.");
  return value;
}

const passwordOptions = { N: 32768, r: 8, p: 3, maxmem: 64 * 1024 * 1024 };
export function hashPassword(value: unknown) {
  requireThat(typeof value === "string" && value.length >= 12 && value.length <= 200,
    "La contraseña requiere entre 12 y 200 caracteres.");
  const salt = randomBytes(16).toString("hex");
  return "$scrypt$32768$8$3$" + salt + "$" + scryptSync(value, salt, 64, passwordOptions).toString("hex");
}

let activePasswordChecks = 0;
export async function checkPassword(value: unknown, stored: string) {
  if (typeof value !== "string" || value.length < 1 || value.length > 200) return false;
  let salt: string, hash: string, options = passwordOptions;
  const modern = /^\$scrypt\$32768\$8\$3\$([0-9a-f]{32})\$([0-9a-f]{128})$/.exec(stored);
  const legacy = /^([0-9a-f]{32}):([0-9a-f]{128})$/.exec(stored);
  if (modern) { [, salt, hash] = modern; }
  else if (legacy) {
    [, salt, hash] = legacy;
    options = { N: 16384, r: 8, p: 1, maxmem: 64 * 1024 * 1024 };
  } else return false;
  requireThat(activePasswordChecks < 2, "Autenticación ocupada. Reintenta en unos segundos.", 429);
  activePasswordChecks++;
  try {
    const candidate = await new Promise<Buffer>((resolve, reject) =>
      scrypt(value, salt, 64, options, (error, buffer) => error ? reject(error) : resolve(buffer))
    );
    const expected = Buffer.from(hash, "hex");
    return candidate.length === expected.length && timingSafeEqual(candidate, expected);
  } finally { activePasswordChecks--; }
}

export function localDate(at: number) {
  return new Intl.DateTimeFormat("en-CA", {timeZone:"America/Santiago",year:"numeric",month:"2-digit",day:"2-digit"}).format(at);
}
export function localTime(at: number) {
  return new Intl.DateTimeFormat("es-CL", {timeZone:"America/Santiago",hour:"2-digit",minute:"2-digit"}).format(at);
}
