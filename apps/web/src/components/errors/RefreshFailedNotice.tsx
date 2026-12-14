/** Warning of a screen that could not read its data again; it keeps what it shows. */
export function RefreshFailedNotice() {
  return (
    <p role="alert" className="mb-6 text-sm font-medium text-destructive">
      No se pudo actualizar. Se volverá a intentar en 30 segundos.
    </p>
  );
}
