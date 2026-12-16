import React, { useEffect, useState } from "react";
import { QRCodeSVG } from "qrcode.react";
import { Activity, ArrowRight, LogOut, ShieldCheck } from "lucide-react";
import { request, type RequestError } from "../v1/api";

/**
 * Activación del segundo factor (TOTP): muestra el QR para la app de autenticación del celular
 * y confirma con el primer código. `required`: el perfil lo exige y no se puede omitir.
 */
export function TotpSetup({
  required,
  onDone,
  onCancel,
  onLogout,
}: {
  required: boolean;
  onDone: () => void;
  onCancel: () => void;
  onLogout: () => Promise<void>;
}) {
  const [setup, setSetup] = useState<{ secret: string; uri: string } | null>(null),
    [error, setError] = useState(""),
    [busy, setBusy] = useState(false),
    // Falló la generación del QR: se ofrece reintentar en vez de dejar la pantalla esperando.
    [setupFailed, setSetupFailed] = useState(false);

  async function generate() {
    setError("");
    setSetupFailed(false);
    try {
      setSetup(await request<{ secret: string; uri: string }>("/api/totp/setup", "POST", {}));
    } catch (error) {
      setSetupFailed(true);
      setError((error as Error).message);
    }
  }
  async function logout() {
    setError("");
    try {
      await onLogout();
    } catch (error) {
      setError("No se pudo cerrar sesión: " + (error as Error).message);
    }
  }
  useEffect(() => {
    generate();
  }, []);

  async function submit(event: React.FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setBusy(true);
    setError("");
    const code = String(new FormData(event.currentTarget).get("code") || "");
    try {
      await request("/api/totp/enable", "POST", { code });
      onDone();
    } catch (error) {
      // La sesión se cerró mientras tanto (p. ej. se activó el 2FA desde otra sesión): volver al acceso.
      if ((error as RequestError).status === 401) return logout();
      setError((error as Error).message);
    } finally {
      setBusy(false);
    }
  }

  // Clave en grupos de 4 para escribirla a mano si no se puede escanear.
  const manual = setup?.secret.match(/.{1,4}/g)?.join(" ") ?? "";
  return (
    <div className="fd-login">
      <div className="fd-login-story">
        <div className="fd-logo">
          <Activity /> FlashDrop <span>OPS</span>
        </div>
        <span className="fd-eyebrow">SEGUNDO FACTOR · 2FA</span>
        <h1>
          Tu contraseña
          <br />
          más un código
          <br />
          <em>de tu celular.</em>
        </h1>
        <p>
          Aunque alguien conozca tu contraseña, no podrá entrar sin el código de 6 dígitos que tu
          app de autenticación genera cada 30 segundos.
        </p>
        <div className="fd-login-tags">
          <span>Google Authenticator</span>
          <span>Microsoft Authenticator</span>
          <span>Authy</span>
        </div>
      </div>
      <form className="fd-login-card" onSubmit={submit}>
        <span className="fd-eyebrow">FLASHDROP / ACTIVAR 2FA</span>
        <h2>{required ? "Activa el segundo factor" : "Protege tu cuenta"}</h2>
        <p>
          {required
            ? "Tu perfil requiere 2FA. Actívalo una vez para continuar."
            : "Al activarlo, cada vez que entres se te pedirá el código de tu app."}
        </p>
        <ol className="fd-totp-steps">
          <li>Abre tu app de autenticación y elige agregar una cuenta.</li>
          <li>Escanea este código QR.</li>
          <li>Escribe el código de 6 dígitos que aparece en la app.</li>
        </ol>
        <div className="fd-totp-qr">
          {setup ? (
            <QRCodeSVG value={setup.uri} size={176} level="M" marginSize={2} title="Código QR para tu app de autenticación" />
          ) : setupFailed ? (
            <button type="button" className="fd-button" onClick={generate}>
              Reintentar
            </button>
          ) : (
            <span>Generando código…</span>
          )}
        </div>
        {setup && (
          <p className="fd-totp-manual">
            ¿No puedes escanearlo? Ingresa esta clave a mano: <code>{manual}</code>
          </p>
        )}
        <label className="fd-field">
          <span>Código de verificación</span>
          <input
            name="code"
            required
            autoFocus
            inputMode="numeric"
            pattern="[0-9 ]{6,7}"
            maxLength={7}
            autoComplete="one-time-code"
            disabled={!setup}
          />
        </label>
        {error && (
          <p className="fd-error" role="alert">
            {error}
          </p>
        )}
        <button className="fd-button primary" disabled={busy || !setup}>
          {busy ? "Verificando…" : "Activar 2FA"}
          <ArrowRight size={17} />
        </button>
        <div className="fd-totp-actions">
          {required ? (
            <button type="button" className="fd-button" onClick={logout}>
              <LogOut size={16} /> Cerrar sesión
            </button>
          ) : (
            <button type="button" className="fd-button" onClick={onCancel}>
              Ahora no
            </button>
          )}
        </div>
        <div className="fd-local-note">
          <ShieldCheck size={18} />
          <span>
            Si pierdes el celular, pide a Administración que reinicie tu 2FA desde Personal y accesos.
          </span>
        </div>
      </form>
    </div>
  );
}
