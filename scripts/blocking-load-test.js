/**
 * k6 Load Test — Módulo 2 Lab
 * Endpoint: /api/v1/orders/blocking/{id}
 *
 * Uso:
 *   k6 run scripts/blocking-load-test.js
 *
 * Instalar k6:
 *   brew install k6          (macOS)
 *   choco install k6         (Windows)
 *   sudo apt install k6      (Ubuntu)
 *   https://k6.io/docs/get-started/installation/
 *
 * Qué observar en Grafana (localhost:3000):
 *   1. JVM Thread Count — se queda en ~200 (Platform Threads) o sube libre (Virtual)
 *   2. p99 Latency       — sube dramáticamente con Platform Threads bajo carga
 *   3. Error Rate        — 5xx con Platform Threads saturados
 *   4. Throughput        — mucho mayor con Virtual Threads
 */

import http from 'k6/http';
import {check, sleep} from 'k6';
import {Rate, Trend, Counter} from 'k6/metrics';

// ── Métricas custom ───────────────────────────────────────────────────────────
const errorRate = new Rate('errors');
const latencyTrend = new Trend('order_latency_ms', true);
const successCount = new Counter('successful_orders');

// ── Configuración del test ────────────────────────────────────────────────────
export const options = {
    summaryTrendStats: ['p(50)', 'p(95)', 'p(99)', 'avg', 'min', 'max'],
    stages: [
        {duration: '10s', target: 50},   // Ramp up a 50 VU
        {duration: '10s', target: 200},   // Ramp up a 200 VU (límite del pool)
        {duration: '30s', target: 1000},   // 🔥 Stress: 1000 VU — aquí se ve la diferencia
        {duration: '10s', target: 0},   // Ramp down
    ],
    thresholds: {
        // Con Platform Threads: estas metas probablemente FALLEN
        // Con Virtual Threads: estas metas deberían PASAR
        'http_req_duration': ['p(95)<2000'],   // p95 < 2 segundos
        'errors': ['rate<0.05'],    // Menos de 5% errores
    },
};
const BASE_URL = __ENV.BASE_URL || 'http://localhost:8080';

// ── Test principal ────────────────────────────────────────────────────────────
export default function () {
    const orderId = Math.floor(Math.random() * 1000) + 1;
    const url = `${BASE_URL}/api/v1/orders/blocking/${orderId}`;

    const res = http.get(url, {
        tags: {endpoint: 'blocking'},
        timeout: '15s',
    });

    // Intentar parsear el JSON de forma segura
    let body = null;
    try {
        // Solo intentamos parsear si el estatus es 200 y hay contenido
        if (res.status === 200 && res.body) {
            body = res.json();
        }
    } catch (e) {
        // Si falla el parseo, body se queda como null y el script no "truena"
        console.warn(`No se pudo parsear JSON para la orden ${orderId}. Status: ${res.status}`, e);
    }

    // ── Validaciones robustas ──────────────────────────────────────────────────
    const success = check(res, {
        'status 200': (r) => r.status === 200,
        'has body': (r) => r.body !== null && r.body.length > 0,
        'has orderId': (r) => body !== null && body.orderId !== undefined,
        'latency < 2000ms': (r) => r.timings.duration < 2000,
    });

    // ── Registro de métricas ──────────────────────────────────────────────────
    errorRate.add(!success);
    latencyTrend.add(res.timings.duration);
    if (success) successCount.add(1);

    // Log periódico solo si tenemos datos válidos
    if (Math.random() < 0.05 && body !== null) {
        console.log(`Thread: ${body.threadName} | isVirtual: ${body.threadName?.includes('tomcat') || body.threadName?.startsWith('VT')}`);
    }

    sleep(0.1);
}

// ── Resumen final ─────────────────────────────────────────────────────────────
export function handleSummary(data) {
    const p50 = data.metrics.http_req_duration?.values['p(50)']?.toFixed(0) || 'N/A';
    const p95 = data.metrics.http_req_duration?.values['p(95)']?.toFixed(0) || 'N/A';
    const p99 = data.metrics.http_req_duration?.values['p(99)']?.toFixed(0) || 'N/A';
    const rps = data.metrics.http_reqs?.values['rate']?.toFixed(1) || 'N/A';
    const errs = (data.metrics.errors?.values['rate'] * 100)?.toFixed(2) || 'N/A';

    console.log('\n╔════════════════════════════════════════════════════════╗');
    console.log('║        RESULTADOS DEL TEST — MÓDULO 2 LAB              ║');
    console.log('╠════════════════════════════════════════════════════════╣');
    console.log(`║  Throughput:      ${rps.padEnd(8)} req/s                        ║`);
    console.log(`║  Latencia p50:    ${p50.padEnd(8)} ms                           ║`);
    console.log(`║  Latencia p95:    ${p95.padEnd(8)} ms                           ║`);
    console.log(`║  Latencia p99:    ${p99.padEnd(8)} ms                           ║`);
    console.log(`║  Error rate:      ${errs.padEnd(8)} %                           ║`);
    console.log('╠════════════════════════════════════════════════════════╣');
    console.log('║  Compara estos números con Virtual Threads activos:    ║');
    console.log('║  spring.threads.virtual.enabled=true → restart app     ║');
    console.log('╚════════════════════════════════════════════════════════╝\n');

    return {};
}
