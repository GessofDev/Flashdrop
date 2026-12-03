import { describe, it, expect } from 'vitest';
import { redactUrlCredentials } from '../../../src/config/redact.js';

/**
 * The deploy log is readable by anyone with access to the repository, so the
 * password of a Redis URL must never reach it.
 */
describe('redactUrlCredentials', () => {
  it('removes the password of a Redis URL', () => {
    expect(redactUrlCredentials('redis://:super-secreto@redis-cache:6379')).toBe(
      'redis://***@redis-cache:6379',
    );
  });

  it('removes the user and the password when both are present', () => {
    expect(redactUrlCredentials('redis://usuario:super-secreto@redis-cache:6379')).toBe(
      'redis://***@redis-cache:6379',
    );
  });

  it('leaves a URL without credentials untouched', () => {
    expect(redactUrlCredentials('redis://redis-cache:6379')).toBe('redis://redis-cache:6379');
  });

  it('never leaves the secret in the result', () => {
    const redacted = redactUrlCredentials('redis://:super-secreto@redis-cache:6379');

    expect(redacted).not.toContain('super-secreto');
  });
});
