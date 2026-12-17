// Código de referencia por solicitud: se devuelve en X-Request-Id, se muestra al ejecutivo cuando algo
// falla y queda en el log del portal. Con ese código desarrollo encuentra el error exacto.
import { AsyncLocalStorage } from "node:async_hooks";
import { randomBytes } from "node:crypto";
import type { NextFunction, Request, Response } from "express";

const context = new AsyncLocalStorage<{ requestId: string }>();

/** 10 caracteres en mayúscula: corto para dictarlo o copiarlo, suficiente para no repetirse en el log. */
export function newRequestId() {
  return randomBytes(5).toString("hex").toUpperCase();
}

/** Código de la solicitud en curso, o undefined fuera de una solicitud (por ejemplo, la sincronización periódica). */
export function currentRequestId() {
  return context.getStore()?.requestId;
}

/** No se acepta un X-Request-Id que venga del navegador: el código lo genera siempre el portal. */
export function requestIdMiddleware(_req: Request, res: Response, next: NextFunction) {
  const requestId = newRequestId();
  res.locals.requestId = requestId;
  res.set("X-Request-Id", requestId);
  context.run({ requestId }, next);
}

export function logWithReference(message: string, requestId = currentRequestId()) {
  console.error((requestId ? "[ref " + requestId + "] " : "") + message);
}
