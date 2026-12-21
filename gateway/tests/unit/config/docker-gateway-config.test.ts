import path from 'path';
import { describe, it, expect, beforeAll } from 'vitest';
import { loadConfig } from '../../../src/config/loader.js';
import { RouteRegistry } from '../../../src/routing/registry.js';
import type { GatewayConfig, RouteConfig } from '../../../src/config/types.js';

/**
 * Contrato del config que se hornea en la imagen del gateway (docker/Dockerfile ->
 * /app/config/gateway.yaml). Estos asserts evitan que un cambio de prefijo, target
 * o de politica de autenticacion rompa en silencio el flujo de pagos.
 */
describe('Gateway config desplegado (docker/gateway.yaml)', () => {
  let config: GatewayConfig;

  const routeByPrefix = (prefix: string): RouteConfig => {
    const route = config.routes.find((r) => r.prefix === prefix);
    if (!route) {
      throw new Error(`La ruta "${prefix}" no esta declarada en docker/gateway.yaml`);
    }
    return route;
  };

  beforeAll(() => {
    process.env['CORS_ORIGINS'] = '["http://localhost:3000"]';
    process.env['AUTH_SERVICE_JWKS_URI'] =
      'http://auth-service:8081/auth/.well-known/jwks.json';
    process.env['REDIS_URL'] = 'redis://:redis-password@redis-cache:6379';
    config = loadConfig(path.resolve('docker/gateway.yaml')) as GatewayConfig;
  });

  it('toma la URL de Redis del entorno y no del archivo', () => {
    // Una URL literal en el YAML ignoraria la variable y el gateway
    // conectaria sin credenciales contra un Redis que las exige.
    expect(config.redis.url).toBe('redis://:redis-password@redis-cache:6379');
  });

  it('declara /api/payments/fake contra orders-service conservando el prefijo', () => {
    const route = routeByPrefix('/api/payments/fake');

    expect(route.target).toBe('http://orders-service:8083');
    expect(route.stripPrefix).toBe(false);
    expect(route.backendName).toBe('orders-service');
  });

  it('no declara el prefijo de pagos como ruta publica', () => {
    const route = routeByPrefix('/api/payments/fake');

    expect(route.jwt?.enabled).not.toBe(false);

    const publicOverride = (config.jwtOverrides ?? []).find((o) =>
      o.path.startsWith('/api/payments'),
    );
    expect(publicOverride).toBeUndefined();
  });

  it('resuelve la pantalla de pago contra la ruta de pagos', () => {
    const registry = new RouteRegistry(config);
    const match = registry.match('/api/payments/fake/tx-123/resolve');

    expect(match).not.toBeNull();
    expect(match?.route.prefix).toBe('/api/payments/fake');
    expect(match?.route.target).toBe('http://orders-service:8083');
    expect(match?.route.stripPrefix).toBe(false);
  });

  it('no captura el webhook de pagos, que no se expone por el gateway', () => {
    const registry = new RouteRegistry(config);
    const match = registry.match('/api/payments/webhook');

    expect(match?.route.prefix).not.toBe('/api/payments/fake');
  });

  it('enruta /api/support a orders-service con JWT y sin exponer la API interna', () => {
    const route = routeByPrefix('/api/support');
    expect(route.target).toBe('http://orders-service:8083');
    expect(route.stripPrefix).toBe(false);
    expect(route.jwt?.enabled).not.toBe(false);
    expect((config.jwtOverrides ?? []).find((o) => o.path.startsWith('/api/support'))).toBeUndefined();

    const registry = new RouteRegistry(config);
    expect(registry.match('/api/support/tickets/57/messages')?.route.prefix).toBe('/api/support');
    // El portal habla con orders por la red interna: el gateway no tiene ruta para eso.
    expect(registry.match('/api/internal/support/tickets')?.route.prefix).not.toBe('/api/support');
  });

  it('enruta /api/admin a orders-service con JWT sin tapar el admin de otros servicios', () => {
    const route = routeByPrefix('/api/admin');
    expect(route.target).toBe('http://orders-service:8083');
    expect(route.stripPrefix).toBe(false);
    expect(route.jwt?.enabled).not.toBe(false);
    expect((config.jwtOverrides ?? []).find((o) => o.path.startsWith('/api/admin'))).toBeUndefined();

    const registry = new RouteRegistry(config);
    expect(registry.match('/api/admin/delivery-tariff')?.route.prefix).toBe('/api/admin');
    expect(registry.match('/api/admin/order-policy')?.route.prefix).toBe('/api/admin');
    expect(registry.match('/api/catalog/admin/restaurants')?.route.prefix).toBe('/api/catalog');
    expect(registry.match('/api/delivery/admin/persons')?.route.prefix).toBe('/api/delivery');
  });

  it('no publica ninguna ruta interna de soporte', () => {
    const registry = new RouteRegistry(config);
    for (const resource of [
      '/api/internal/support/restaurants',
      '/api/internal/support/restaurants/1',
      '/api/internal/support/restaurants/1/pause',
      '/api/internal/support/restaurants/1/resume',
      '/api/internal/support/tickets',
      '/api/internal/support/users/1/suspend',
    ]) {
      expect(registry.match(resource)).toBeNull();
    }
  });

  it('deja publico POST /auth/email/confirm para el enlace del correo', () => {
    const override = (config.jwtOverrides ?? []).find(
      (o) => o.path === '/auth/email/confirm',
    );

    expect(override).toBeDefined();
    expect(override?.jwt?.enabled).toBe(false);
  });

  it('deja protegido POST /auth/email/change-request', () => {
    const override = (config.jwtOverrides ?? []).find(
      (o) => o.path === '/auth/email/change-request',
    );

    expect(override).toBeUndefined();
  });
});
