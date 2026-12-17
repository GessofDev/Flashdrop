/**
 * Problem with a phone typed by the person, or null when it is fine.
 *
 * Any country is accepted, as the international standard writes it: an
 * optional "+", the code of the country and up to 15 digits in all. A
 * 19-digit number was saved without a word (QA de casos de borde, N09).
 */
export function phoneProblem(value: string): string | null {
  const text = value.trim();

  if (text.length === 0) {
    return null;
  }

  if (!/^\+?[\d\s().-]+$/.test(text)) {
    return 'Teléfono inválido: usa solo números, con el código del país.';
  }

  const digits = text.replace(/\D/g, '').length;

  if (digits < 8 || digits > 15) {
    return 'Teléfono inválido: debe tener entre 8 y 15 dígitos, con el código del país.';
  }

  return null;
}
