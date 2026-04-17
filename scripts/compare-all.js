/**
 * k6 Comparison Test — Módulo 2 Lab
 * Prueba los tres endpoints en paralelo para comparar directamente.
 *
 * Uso:
 *   k6 run scripts/compare-all.js
 *
 * NOTA: Corre este script DESPUÉS de activar Virtual Threads
 *       para ver la diferencia entre /blocking (con VT), /completable-future y /reactive.
 */

import http from 'k6/http';
import { check, group, sleep } from 'k6';
import { Trend } from 'k6/metrics';

// Métricas separadas por modo
const blockingLatency  = new Trend('blocking_latency_ms',  true);
const cfLatency        = new Trend('cf_latency_ms',        true);
const reactiveLatency  = new Trend('reactive_latency_ms',  true);

export const options = {
  summaryTrendStats: ['p(50)', 'p(95)', 'p(99)', 'avg', 'min', 'max'],
  vus: 200,
  duration: '60s',
  thresholds: {
    'blocking_latency_ms':  ['p(99)<6000'],  // HikariCP queuing under 200 VUs
    'cf_latency_ms':        ['p(99)<5000'],  // VT executor, still sequential ops
    'reactive_latency_ms':  ['p(99)<3000'],  // Non-blocking, lower tail latency
  },
};

const BASE_URL = __ENV.BASE_URL || 'http://localhost:8080';

export default function () {
  const id = Math.floor(Math.random() * 1000) + 1;

  group('Blocking (Platform/Virtual Thread)', () => {
    const res = http.get(`${BASE_URL}/api/v1/orders/blocking/${id}`, { timeout: '15s' });
    check(res, { 'blocking: status 200': (r) => r.status === 200 });
    blockingLatency.add(res.timings.duration);
  });

  group('CompletableFuture', () => {
    const res = http.get(`${BASE_URL}/api/v1/orders/completable-future/${id}`, { timeout: '15s' });
    check(res, { 'cf: status 200': (r) => r.status === 200 });
    cfLatency.add(res.timings.duration);
  });

  group('Reactive (WebFlux + R2DBC)', () => {
    const res = http.get(`${BASE_URL}/api/v1/orders/reactive/${id}`, { timeout: '15s' });
    check(res, { 'reactive: status 200': (r) => r.status === 200 });
    reactiveLatency.add(res.timings.duration);
  });

  sleep(0.5);
}

export function handleSummary(data) {
  const fmt = (key, metric) => {
    const p50 = data.metrics[metric]?.values['p(50)']?.toFixed(0) || 'N/A';
    const p99 = data.metrics[metric]?.values['p(99)']?.toFixed(0) || 'N/A';
    return `${key.padEnd(28)} p50=${p50.padEnd(8)}ms  p99=${p99}ms`;
  };

  console.log('\n╔══════════════════════════════════════════════════════════════╗');
  console.log('║         COMPARACIÓN COMPLETA — MÓDULO 2 LAB                 ║');
  console.log('╠══════════════════════════════════════════════════════════════╣');
  console.log(`║  ${fmt('Blocking (VT=true)', 'blocking_latency_ms')}  ║`);
  console.log(`║  ${fmt('CompletableFuture', 'cf_latency_ms')}  ║`);
  console.log(`║  ${fmt('Reactive (WebFlux)', 'reactive_latency_ms')}  ║`);
  console.log('╚══════════════════════════════════════════════════════════════╝\n');
  return {};
}
