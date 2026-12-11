import { Link } from 'react-router-dom';

import { Card } from '@/components/ui';

import { routePaths } from './routePaths';

/** Screen for an address that does not exist in the app. */
export function NotFoundPage() {
  return (
    <div className="mx-auto w-full max-w-app px-4 py-8 md:px-6 lg:px-8">
      <Card className="flex flex-col gap-2">
        <p className="label-code text-xs text-foreground-muted">FlashDrop</p>
        <h1 className="font-display text-2xl font-bold text-foreground">Página no encontrada</h1>
        <p className="text-sm text-foreground-secondary">
          La dirección que buscas no existe en la aplicación.
        </p>
        <Link to={routePaths.marketplace} className="mt-2 text-sm font-semibold text-primary">
          Volver al inicio
        </Link>
      </Card>
    </div>
  );
}
