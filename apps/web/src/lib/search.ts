/**
 * Text as the search compares it: lower case, without accents and with single
 * spaces, so "Hamburguesa", "hamburguesa" and " HAMBURGUESA " are the same.
 */
export function normalizeSearch(text: string): string {
  return text
    .normalize('NFD')
    .replace(/\p{M}/gu, '')
    .toLowerCase()
    .replace(/\s+/g, ' ')
    .trim();
}

/**
 * Whether a normalized term is in any of the texts.
 *
 * The marketplace passes the name of the dish, of its local and of its
 * category, so "hamburguesa" finds the "Cuarto de libra" (QA de casos de
 * borde, M09).
 */
export function matchesSearch(term: string, ...texts: Array<string | null | undefined>): boolean {
  if (term === '') {
    return true;
  }

  return texts.some(
    (text) => text !== null && text !== undefined && normalizeSearch(text).includes(term),
  );
}
