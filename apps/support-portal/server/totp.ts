// Segundo factor con TOTP (RFC 6238): código de 6 dígitos que cambia cada 30 segundos en una app
// del celular (Google Authenticator, Microsoft Authenticator, Authy). Solo usa node:crypto.
import { createHmac, randomBytes, timingSafeEqual } from "node:crypto";

const ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
export const TOTP_PERIOD_MS = 30_000;
const DIGITS = 6;
/** Pasos aceptados antes y después del actual, para tolerar relojes de celular desfasados (±30 s). */
const WINDOW = 1;

export function base32Encode(buffer: Buffer) {
  let bits = 0, value = 0, output = "";
  for (const byte of buffer) {
    value = (value << 8) | byte;
    bits += 8;
    while (bits >= 5) {
      output += ALPHABET[(value >>> (bits - 5)) & 31];
      bits -= 5;
    }
  }
  if (bits > 0) output += ALPHABET[(value << (5 - bits)) & 31];
  return output;
}

export function base32Decode(input: string) {
  const clean = input.replace(/[\s=-]/g, "").toUpperCase();
  let bits = 0, value = 0;
  const bytes: number[] = [];
  for (const char of clean) {
    const index = ALPHABET.indexOf(char);
    if (index < 0) throw new Error("Clave TOTP inválida.");
    value = (value << 5) | index;
    bits += 5;
    if (bits >= 8) {
      bytes.push((value >>> (bits - 8)) & 255);
      bits -= 8;
    }
  }
  return Buffer.from(bytes);
}

/** Clave nueva de 160 bits en base32, el formato que leen las apps de autenticación. */
export function generateTotpSecret() {
  return base32Encode(randomBytes(20));
}

export function totpStep(now: number) {
  return Math.floor(now / TOTP_PERIOD_MS);
}

export function totpCode(secret: string, step: number) {
  const counter = Buffer.alloc(8);
  counter.writeBigUInt64BE(BigInt(step));
  const hmac = createHmac("sha1", base32Decode(secret)).update(counter).digest();
  const offset = hmac[hmac.length - 1] & 15;
  const binary = hmac.readUInt32BE(offset) & 0x7fffffff;
  return String(binary % 10 ** DIGITS).padStart(DIGITS, "0");
}

/**
 * Devuelve el paso del código aceptado, o null si no corresponde.
 * Un código de un paso igual o anterior a `lastStep` se rechaza: así no se puede reutilizar.
 */
export function verifyTotp(secret: string, code: unknown, now: number, lastStep = 0): number | null {
  if (typeof code !== "string") return null;
  const clean = code.replace(/\s/g, "");
  if (!/^\d{6}$/.test(clean)) return null;
  const current = totpStep(now);
  let accepted: number | null = null;
  // Se recorren todos los pasos de la ventana para que el tiempo no revele cuál coincidió.
  for (let step = current - WINDOW; step <= current + WINDOW; step++) {
    const matches = timingSafeEqual(Buffer.from(totpCode(secret, step)), Buffer.from(clean));
    if (matches && step > lastStep && accepted === null) accepted = step;
  }
  return accepted;
}

/** URI que se muestra como QR para registrar la cuenta en la app de autenticación. */
export function totpUri(issuer: string, account: string, secret: string) {
  const label = encodeURIComponent(issuer) + ":" + encodeURIComponent(account);
  return "otpauth://totp/" + label + "?secret=" + secret + "&issuer=" + encodeURIComponent(issuer) +
    "&algorithm=SHA1&digits=" + DIGITS + "&period=" + TOTP_PERIOD_MS / 1000;
}

/** Perfiles que deben usar 2FA (FLASHDROP_TOTP_ROLES, separados por coma; "*" = todos). */
export function totpRolesFromEnv(env: NodeJS.ProcessEnv = process.env): string[] {
  return (env.FLASHDROP_TOTP_ROLES ?? "").split(",").map((value) => value.trim().toLowerCase()).filter(Boolean);
}

export function totpRequiredFor(role: string, roles: string[]) {
  return roles.includes("*") || roles.includes(role);
}
