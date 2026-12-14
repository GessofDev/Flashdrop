import type { Logger } from 'pino';
import type { GatewayPlugin, RequestContext } from '../pipeline.js';
import type { FastifyReply, FastifyRequest } from 'fastify';
import { extractOrigin, matchOrigin } from './origins.js';
import {
  buildActualResponseHeaders,
  buildPreflightHeaders,
  extractRequestedHeaders,
  extractRequestedMethod,
} from './headers.js';
import { recordCorsDecision, recordCorsDecisionDuration } from './metrics.js';
import type { CorsDecision } from './types.js';

/**
 * Plugin CORS para el Gateway.
 *
 * Decisiones tomadas en onRequest, aplicadas al enviar la respuesta.
 *
 * - Preflights (OPTIONS con Origin permitido) se responden 204 sin pasar al backend.
 * - Requests normales desde origins permitidos pasan al backend; los headers CORS
 *   se agregan en el `onSend` de Fastify (ver applyCorsResponseHeaders).
 * - Origins no permitidos pasan al backend sin headers CORS.
 * - Requests sin Origin (server-to-server) no son afectados.
 *
 * Es el PRIMER plugin en el pipeline (ver src/index.ts) para que preflights no
 * consuman rate-limit, auth ni circuit breaker.
 */
export class CorsPlugin implements GatewayPlugin {
  public readonly name = 'cors';

  // Flag para evitar spam de logs por múltiples headers Origin (A12)
  private multiOriginWarningLogged = false;

  constructor(private readonly logger: Logger) {}

  /**
   * Hook ejecutado antes del proxy. Aquí se toman las decisiones CORS.
   */
  public async onRequest(ctx: RequestContext): Promise<void> {
    const { request, reply, routeMatch } = ctx;
    const headers = request.headers as Record<string, string | string[] | undefined>;

    // Capturar timestamp de inicio para métrica de duración
    const startTimeMs = Date.now();

    // 1. Extraer el origin (A11: null si vacío/ausente/"null")
    const origin = extractOrigin(headers);
    if (origin === null) {
      // No hay Origin → server-to-server, no hacemos nada (Escenario 8)
      recordCorsDecision('no_origin');
      recordCorsDecisionDuration('no_origin', startTimeMs);
      return;
    }

    // 1b. Detectar múltiples headers Origin (A12) y loguear warning una sola vez
    const originHeader = headers['origin'] ?? headers['Origin'];
    if (
      Array.isArray(originHeader) &&
      originHeader.length > 1 &&
      !this.multiOriginWarningLogged
    ) {
      this.logger.warn(
        { count: originHeader.length },
        'cors: multiple Origin headers detected, using first value',
      );
      this.multiOriginWarningLogged = true;
    }

    // 2. Resolver la config efectiva (puede ser null si no hay cors configurado)
    const effectiveCors = routeMatch.effectiveCors;
    if (!effectiveCors || !effectiveCors.enabled) {
      // CORS deshabilitado para esta ruta → pasar al backend sin tocar nada
      recordCorsDecision('no_origin');
      recordCorsDecisionDuration('no_origin', startTimeMs);
      return;
    }

    // 3. Verificar si el origin está permitido
    const match = matchOrigin(origin, effectiveCors.origins ?? []);

    if (match === 'blocked') {
      // Origin no permitido → pasar al backend sin agregar headers CORS (Escenario 2)
      this.logger.debug(
        { origin, prefix: routeMatch.route.prefix, decision: 'blocked' },
        `cors: blocked origin ${origin} for route ${routeMatch.route.prefix}`,
      );
      recordCorsDecision('blocked');
      recordCorsDecisionDuration('blocked', startTimeMs);
      return;
    }

    // 4. Origin permitido → decidir si es preflight o request normal
    const allowedOrigin = match === 'wildcard' ? '*' : origin;

    if (request.method === 'OPTIONS') {
      // Preflight (Escenario 3): responder 204 con headers CORS, sin pasar al backend
      const requestedMethod = extractRequestedMethod(headers);
      const requestedHeaders = extractRequestedHeaders(headers);

      const decision: CorsDecision = {
        kind: 'preflight',
        origin,
        allowedOrigin,
        effectiveCors,
        requestedMethod,
        requestedHeaders,
      };

      const corsHeaders = buildPreflightHeaders(decision);
      for (const [name, value] of Object.entries(corsHeaders)) {
        reply.header(name, value);
      }

      this.logger.debug(
        { origin, prefix: routeMatch.route.prefix, decision: 'preflight', requestedMethod },
        `cors: preflight ${origin} → 204`,
      );

      recordCorsDecision('preflight');
      recordCorsDecisionDuration('preflight', startTimeMs);
      reply.status(204).send();
      return;
    }

    // 5. Request normal con origin permitido → guardar decisión para el onSend
    const decision: CorsDecision = {
      kind: 'allowed',
      origin,
      allowedOrigin,
      effectiveCors,
      startTimeMs,
    };

    if (request.gatewayContext) {
      request.gatewayContext.corsDecision = decision;
    }

    this.logger.debug(
      { origin, prefix: routeMatch.route.prefix, decision: 'allowed' },
      `cors: allowed origin ${origin} for route ${routeMatch.route.prefix}`,
    );

    recordCorsDecision('allowed');
    // NO enviar respuesta: el pipeline continúa hacia rate-limit, jwt-auth y el proxy
  }
}

/**
 * Agrega las cabeceras CORS a una respuesta real (no preflight). Se llama desde
 * el hook `onSend` de Fastify, así cubre lo que se reenvía desde un backend y
 * lo que genera el propio gateway (401, 429, 502, 503, 504).
 *
 * Si la respuesta ya trae `Access-Control-Allow-Origin` (el backend la puso),
 * no se toca: así nunca hay dos valores ni se cambia lo que ya funciona.
 */
export function applyCorsResponseHeaders(request: FastifyRequest, reply: FastifyReply): void {
  const decision = request.gatewayContext?.corsDecision;
  if (!decision || decision.kind !== 'allowed') {
    return;
  }

  // Métrica de duración: desde inicio de onRequest hasta el envío
  if (decision.startTimeMs !== undefined) {
    recordCorsDecisionDuration('allowed', decision.startTimeMs);
  }

  if (reply.getHeader('access-control-allow-origin') !== undefined) {
    return;
  }

  for (const [name, value] of Object.entries(buildActualResponseHeaders(decision))) {
    // Vary se suma al que ya traiga la respuesta en lugar de reemplazarlo
    const previousVary = name === 'Vary' ? reply.getHeader('vary') : undefined;
    if (previousVary === undefined) {
      reply.header(name, value);
    } else if (!String(previousVary).toLowerCase().includes(value.toLowerCase())) {
      reply.header(name, `${String(previousVary)}, ${value}`);
    }
  }
}
