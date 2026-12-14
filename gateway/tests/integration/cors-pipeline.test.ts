import { describe, it, expect, beforeAll, afterAll, afterEach } from 'vitest';
import { FastifyInstance } from 'fastify';
import http from 'http';
import type { AddressInfo } from 'net';
import pino from 'pino';
import { buildServer } from '../../src/server.js';
import { MiddlewarePipeline } from '../../src/middleware/pipeline.js';
import { CorsPlugin } from '../../src/middleware/cors/plugin.js';
import { JwtAuthPlugin } from '../../src/middleware/jwt-auth/plugin.js';
import { createCircuitBreakerPlugin } from '../../src/middleware/circuit-breaker/index.js';
import type { GatewayConfig } from '../../src/config/types.js';

// Pipeline como en producción: CORS junto a otros plugins que también responden
// o registran lifecycle hooks. Con CORS solo, estos casos no se detectan.
describe('CORS con el pipeline completo', () => {
  const ORIGIN = 'https://app.flashdrop.cl';
  const logger = pino({ level: 'silent' });
  let backend: http.Server;
  let backendUrl: string;
  let server: FastifyInstance;

  beforeAll(async () => {
    // /with-cors simula un servicio que pone su propia cabecera; el resto, uno que no
    backend = http.createServer((req, res) => {
      if (req.url?.includes('with-cors')) {
        res.setHeader('Access-Control-Allow-Origin', ORIGIN);
        res.setHeader('Access-Control-Allow-Credentials', 'true');
      }
      res.writeHead(200, { 'Content-Type': 'application/json' });
      res.end('{"ok":true}');
    });
    await new Promise<void>((resolve) => backend.listen(0, '127.0.0.1', resolve));
    backendUrl = `http://127.0.0.1:${(backend.address() as AddressInfo).port}`;
  });

  afterAll(async () => {
    await new Promise((resolve) => backend.close(resolve));
  });

  afterEach(async () => {
    await server.close();
  });

  function mount(): void {
    const config = {
      server: { port: 3000, host: '127.0.0.1' },
      redis: { url: 'redis://localhost:6379' },
      logging: { level: 'info' },
      metrics: { enabled: false, path: '/metrics', defaultLabels: {} },
      cors: {
        enabled: true,
        origins: [ORIGIN],
        methods: ['GET', 'POST'],
        allowedHeaders: ['Authorization'],
        exposedHeaders: [],
        credentials: false,
        maxAge: 60,
      },
      routes: [
        { prefix: '/open', target: backendUrl },
        {
          prefix: '/private',
          target: backendUrl,
          jwt: {
            enabled: true,
            secret: 'integration-test-secret-key-32-chars!!!',
            algorithm: 'HS256',
            forwardClaims: ['sub'],
          },
        },
      ],
    } as unknown as GatewayConfig;

    const pipeline = new MiddlewarePipeline([
      new CorsPlugin(logger),
      new JwtAuthPlugin(logger),
      createCircuitBreakerPlugin(logger),
    ]);
    server = buildServer(config, pipeline, logger);
  }

  const get = (url: string, origin = ORIGIN) =>
    server.inject({ method: 'GET', url, headers: { origin } });

  it('agrega CORS al 401 que genera el gateway, para que la web pueda renovar la sesión', async () => {
    mount();
    const res = await get('/private/x');

    expect(res.statusCode).toBe(401);
    expect(res.headers['access-control-allow-origin']).toBe(ORIGIN);
  });

  it('agrega CORS a la respuesta de un backend que no lo pone', async () => {
    mount();
    const res = await get('/open/reviews');

    expect(res.statusCode).toBe(200);
    expect(res.headers['access-control-allow-origin']).toBe(ORIGIN);
  });

  it('no toca ni duplica la cabecera que ya trae el backend', async () => {
    mount();
    const res = await get('/open/with-cors');

    expect(res.headers['access-control-allow-origin']).toBe(ORIGIN);
    expect(res.headers['access-control-allow-credentials']).toBe('true');
    expect(res.headers['access-control-allow-methods']).toBeUndefined();
  });

  it('no agrega CORS a un origen no permitido', async () => {
    mount();
    const res = await get('/private/x', 'https://evil.example');

    expect(res.statusCode).toBe(401);
    expect(res.headers['access-control-allow-origin']).toBeUndefined();
  });
});
