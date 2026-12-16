let csrf = "";
export function setCsrf(value: string) {
  csrf = value || "";
}
export class RequestError extends Error {
  constructor(
    public status: number,
    message: string,
    /** Cuerpo de la respuesta, por ejemplo { totpRequired: true }. */
    public data: Record<string, unknown> = {},
  ) {
    super(message);
  }
}
export async function request<T>(
  url: string,
  method = "GET",
  body?: unknown,
  key?: string,
): Promise<T> {
  let response: Response;
  try {
    response = await fetch(url, {
      method,
      credentials: "same-origin",
      headers: {
        ...(method === "GET"
          ? {}
          : { "Content-Type": "application/json", "X-FlashDrop-CSRF": csrf }),
        ...(key ? { "Idempotency-Key": key } : {}),
      },
      body: body === undefined ? undefined : JSON.stringify(body),
    });
  } catch {
    throw new RequestError(
      0,
      "No se pudo confirmar el resultado. Reintenta la misma operación para consultar su referencia.",
    );
  }
  const data = await response.json();
  if (!response.ok)
    throw new RequestError(
      response.status,
      data.error || "No se pudo completar la solicitud.",
      data,
    );
  return data;
}
