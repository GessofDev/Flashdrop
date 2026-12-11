import { Link } from 'react-router-dom';

import { routePaths } from '@/app/routePaths';
import { FlashDropMark } from '@/components/shell/FlashDropMark';

export type LegalDocument = 'terms' | 'privacy';

interface LegalSection {
  title: string;
  body: string[];
}

const TERMS: LegalSection[] = [
  {
    title: '1. Qué es FlashDrop',
    body: [
      'FlashDrop es una plataforma que conecta a clientes, locales de comida y repartidores para pedir y recibir productos a domicilio.',
      'Al crear una cuenta o usar la aplicación aceptas estos términos.',
    ],
  },
  {
    title: '2. Tu cuenta',
    body: [
      'Debes entregar datos verdaderos y mantener tu contraseña en reserva. Eres responsable de lo que se haga con tu cuenta.',
      'Puedes pedir la eliminación de tu cuenta en cualquier momento desde tu perfil.',
    ],
  },
  {
    title: '3. Pedidos y pagos',
    body: [
      'El precio, el costo de despacho y el total se muestran antes de confirmar el pedido. Un pedido queda confirmado cuando el pago es aprobado.',
      'Puedes cancelar un pedido mientras el local no haya empezado a prepararlo. Un local puede rechazar un pedido indicando el motivo.',
    ],
  },
  {
    title: '4. Entrega',
    body: [
      'El repartidor entrega el pedido en la dirección indicada. Para recibirlo puede pedirse un código de entrega que solo conoce quien hizo el pedido.',
    ],
  },
  {
    title: '5. Cambios',
    body: ['Podemos actualizar estos términos. Cuando haya cambios importantes te lo avisaremos en la aplicación.'],
  },
];

const PRIVACY: LegalSection[] = [
  {
    title: '1. Quién trata tus datos',
    body: [
      'FlashDrop SpA es responsable del tratamiento de los datos personales que entregas al usar la plataforma, de acuerdo con la normativa chilena de protección de datos personales (Ley N° 19.628 y Ley N° 21.719).',
    ],
  },
  {
    title: '2. Qué datos usamos',
    body: [
      'Datos de cuenta (nombre, correo, teléfono), direcciones de entrega, historial de pedidos y, si lo autorizas, tu ubicación para calcular el despacho o seguir tu pedido.',
    ],
  },
  {
    title: '3. Para qué los usamos',
    body: [
      'Para crear tu cuenta, procesar y entregar tus pedidos, calcular el despacho, darte soporte y cumplir obligaciones legales. No vendemos tus datos.',
    ],
  },
  {
    title: '4. Tus derechos',
    body: [
      'Puedes pedir acceso, rectificación, supresión, oposición y portabilidad de tus datos, y retirar tu consentimiento cuando quieras. Puedes eliminar tu cuenta desde tu perfil.',
    ],
  },
  {
    title: '5. Seguridad y conservación',
    body: [
      'Protegemos tus datos con medidas técnicas y de organización, y los conservamos solo el tiempo necesario para las finalidades indicadas o el que exija la ley.',
    ],
  },
];

const CONTENT: Record<LegalDocument, { title: string; sections: LegalSection[] }> = {
  terms: { title: 'Términos y Condiciones', sections: TERMS },
  privacy: { title: 'Política de Privacidad', sections: PRIVACY },
};

export interface LegalPageProps {
  /** Which document to show. */
  document: LegalDocument;
}

/**
 * Public legal page (no session needed).
 *
 * The text is a basic first version; the legal team has to review and replace
 * it before the public launch.
 */
export function LegalPage({ document }: LegalPageProps) {
  const { title, sections } = CONTENT[document];

  return (
    <div className="min-h-screen bg-canvas">
      <header className="border-b border-border bg-surface">
        <div className="mx-auto flex w-full max-w-3xl items-center justify-between gap-4 px-4 py-4">
          <Link to={routePaths.login} className="flex items-center gap-2">
            <span className="flex h-9 w-9 items-center justify-center rounded-control bg-primary text-white">
              <FlashDropMark className="h-5 w-5" />
            </span>
            <span className="font-display text-sm font-bold text-foreground">
              Flash<span className="text-primary">Drop</span>
            </span>
          </Link>
          <Link to={routePaths.login} className="text-sm font-semibold text-primary">
            Volver
          </Link>
        </div>
      </header>

      <main className="mx-auto w-full max-w-3xl px-4 py-8">
        <h1 className="font-display text-2xl font-bold text-foreground">{title}</h1>
        <p className="mt-1 text-sm text-foreground-secondary">
          Versión inicial. Será reemplazada por el texto revisado por el equipo legal.
        </p>

        <div className="mt-6 flex flex-col gap-6">
          {sections.map((section) => (
            <section key={section.title} className="flex flex-col gap-2">
              <h2 className="font-display text-lg font-bold text-foreground">{section.title}</h2>
              {section.body.map((paragraph) => (
                <p key={paragraph} className="text-sm leading-relaxed text-foreground-secondary">
                  {paragraph}
                </p>
              ))}
            </section>
          ))}
        </div>
      </main>
    </div>
  );
}
