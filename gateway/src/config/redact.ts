/**
 * Removes the credentials from a URL so it can be written to a log.
 *
 * A Redis URL can carry the password: `redis://:password@host:6379`. The
 * deploy log is readable by anyone with access to the repository, so the
 * password must never reach it.
 *
 * @param url The URL to redact.
 * @returns The same URL with the userinfo replaced by `***`.
 */
export function redactUrlCredentials(url: string): string {
  return url.replace(/\/\/[^@/]*@/, '//***@');
}
