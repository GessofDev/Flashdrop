import assert from 'node:assert';
import http from 'node:http';
import { AddressInfo } from 'node:net';
import { describe, it, beforeAll, afterAll } from 'vitest';
import fastify from 'fastify';
import { registerJsonParser, registerRawBodyParsers } from '../../src/server/raw-body-parser.js';

/**
 * QA del comercio, D-02: la app envia DELETE con `Content-Type: application/json` y sin cuerpo (desactivar un
 * producto, quitar la foto). El gateway debe dejarlo pasar sin cambiar el resto del comportamiento.
 */
describe('JSON parser: DELETE without body', () => {
  const app = fastify({ logger: false });
  let baseUrl = '';

  beforeAll(async () => {
    registerRawBodyParsers(app, 1024 * 1024);
    registerJsonParser(app, 1024);
    app.route({
      method: ['DELETE', 'POST', 'PUT'],
      url: '/echo',
      handler: async (request, reply) => {
        await reply.send({ body: request.body ?? null });
      },
    });
    await app.listen({ port: 0, host: '127.0.0.1' });
    baseUrl = `http://127.0.0.1:${(app.server.address() as AddressInfo).port}`;
  });

  afterAll(async () => {
    await app.close();
  });

  // Se usa node:http para poder enviar la cabecera sin cuerpo, igual que el cliente de la app.
  function send(method: string, body?: string): Promise<{ status: number; body: string }> {
    return new Promise((resolve, reject) => {
      const headers: Record<string, string> = { 'content-type': 'application/json' };
      if (body !== undefined) {
        headers['content-length'] = String(Buffer.byteLength(body));
      }
      const request = http.request(`${baseUrl}/echo`, { method, headers }, (response) => {
        let data = '';
        response.on('data', (chunk) => (data += chunk));
        response.on('end', () => resolve({ status: response.statusCode ?? 0, body: data }));
      });
      request.on('error', reject);
      request.end(body);
    });
  }

  it('accepts a DELETE with JSON content type and no body', async () => {
    const response = await send('DELETE');
    assert.strictEqual(response.status, 200);
    assert.deepStrictEqual(JSON.parse(response.body), { body: null });
  });

  it('still parses a DELETE that does send a body', async () => {
    const response = await send('DELETE', '{"password":"x"}');
    assert.deepStrictEqual(JSON.parse(response.body), { body: { password: 'x' } });
  });

  it('keeps rejecting malformed JSON, also on DELETE', async () => {
    assert.strictEqual((await send('DELETE', '{mal')).status, 400);
    assert.strictEqual((await send('POST', '{mal')).status, 400);
  });

  it('keeps rejecting an empty JSON body on POST and PUT', async () => {
    assert.strictEqual((await send('POST')).status, 400);
    assert.strictEqual((await send('PUT')).status, 400);
  });

  it('keeps the body limit', async () => {
    const response = await send('POST', JSON.stringify({ a: 'x'.repeat(2000) }));
    assert.strictEqual(response.status, 413);
  });
});
