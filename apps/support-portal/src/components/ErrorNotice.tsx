import React, { useEffect, useRef, useState } from "react";
import { RequestError } from "../v1/api";

export interface ShownError {
  message: string;
  reference?: string;
}

/** Convierte cualquier error de request() en lo que se muestra: mensaje y, si hay, el código para desarrollo. */
export function toShownError(cause: unknown): ShownError {
  const reference = cause instanceof RequestError && typeof cause.data.reference === "string" ? cause.data.reference : undefined;
  return { message: (cause as Error)?.message || "No se pudo completar la solicitud.", reference };
}

/** Error visible con el código de referencia: el ejecutivo lo copia y lo pega al escalar a desarrollo. */
export function ErrorNotice({ error, prefix = "" }: { error: ShownError | null; prefix?: string }) {
  const [copied, setCopied] = useState<"" | "ok" | "manual">("");
  const code = useRef<HTMLElement>(null);
  const timer = useRef<ReturnType<typeof setTimeout> | undefined>(undefined);
  useEffect(() => () => clearTimeout(timer.current), []);
  if (!error) return null;
  async function copy() {
    try {
      await navigator.clipboard.writeText("Portal de soporte · código " + error!.reference + " · " + error!.message);
      setCopied("ok");
      clearTimeout(timer.current);
      timer.current = setTimeout(() => setCopied(""), 2000);
    } catch {
      // Sin permiso de portapapeles: se deja el código seleccionado para copiarlo con Ctrl+C.
      const range = document.createRange();
      if (code.current) range.selectNodeContents(code.current);
      window.getSelection()?.removeAllRanges();
      window.getSelection()?.addRange(range);
      setCopied("manual");
    }
  }
  return (
    <div className="fd-error" role="alert">
      {prefix}
      {error.message}
      {error.reference && (
        <div className="fd-error-ref">
          Código para desarrollo: <code ref={code}>{error.reference}</code>
          <button type="button" className="fd-button" onClick={copy}>
            {copied === "ok" ? "Copiado" : "Copiar para desarrollo"}
          </button>
          {copied === "manual" && <span>El navegador no permitió copiar: el código quedó seleccionado, cópialo con Ctrl+C.</span>}
        </div>
      )}
    </div>
  );
}
