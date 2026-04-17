# 🧪 Lab — Módulo 2: Concurrencia y Procesamiento Asíncrono en Java

> **Bootcamp Arquitecturas Backend a Gran Escala · Código Facilito**
>
> Lab práctico: mide la diferencia de rendimiento entre Platform Threads,
> Virtual Threads (Java 21) y Reactive (WebFlux + R2DBC).

---

## 📋 Contenido

- [Pre-requisitos](#pre-requisitos)
- [Setup rápido](#setup-rápido)
- [Arquitectura del Lab](#arquitectura-del-lab)
- [Endpoints disponibles](#endpoints-disponibles)
- [Pasos del Lab](#pasos-del-lab)
- [Interpretar los resultados](#interpretar-los-resultados)
- [Conceptos clave](#conceptos-clave)
- [Referencias](#referencias)

---

## Pre-requisitos

| Herramienta | Versión mínima | Instalación |
|---|---|---|
| Java | 21 GA | [adoptium.net](https://adoptium.net/) |
| Maven | 3.9+ | incluido con `./mvnw` |
| Docker Desktop | 4.x | [docker.com](https://www.docker.com/products/docker-desktop/) |
| k6 | 0.50+ | `brew install k6` / [k6.io](https://k6.io/docs/get-started/installation/) |

---

## Setup rápido

```bash
# 1. Clonar el repositorio
git clone https://github.com/codigofacilito/java-concurrency-lab
cd java-concurrency-lab

# 2. Levantar infraestructura (PostgreSQL, WireMock, Prometheus, Grafana)
docker-compose up -d

# 3. Verificar que todos los servicios estén UP
docker-compose ps
# Deberías ver: lab-postgres, lab-wiremock, lab-prometheus, lab-grafana — Up (healthy)

# 4. Compilar y ejecutar la app
./mvnw spring-boot:run

# 5. Verificar que la app responde
curl http://localhost:8080/api/v1/orders/info
# Respuesta esperada (Platform Threads):
# {"isVirtual":false, "threadName":"http-nio-8080-exec-1", ...}

# 6. Abrir Grafana
open http://localhost:3000
# Usuario: admin | Contraseña: admin
# El dashboard "Módulo 2 Lab" ya está preconfigurado.
```

---

## Arquitectura del Lab

```
┌─────────────────────────────────────────────────────────┐
│                    Spring Boot App                       │
│                    localhost:8080                        │
│                                                          │
│  ┌─────────────────┐    ┌─────────────────────────────┐ │
│  │  Spring MVC     │    │       Spring WebFlux        │ │
│  │  (Tomcat)       │    │       (Netty — reactive)    │ │
│  │                 │    │                             │ │
│  │ /blocking       │    │ /reactive                   │ │
│  │ /completable-   │    │ /stream                     │ │
│  │  future         │    │                             │ │
│  │ /structured     │    │                             │ │
│  └────────┬────────┘    └──────────┬──────────────────┘ │
│           │                        │                     │
│    JDBC (blocking)          R2DBC (non-blocking)        │
└───────────┼────────────────────────┼────────────────────┘
            │                        │
            ▼                        ▼
    ┌───────────────┐      ┌──────────────────────┐
    │  PostgreSQL   │      │  WireMock (port 9090) │
    │  port 5432    │      │  300ms delay simulado │
    │  ~100ms delay │      │  (External API mock)  │
    └───────────────┘      └──────────────────────┘
            │
            ▼
    ┌───────────────────────────────────┐
    │  Prometheus (9091) → Grafana (3000) │
    │  Métricas: latency, throughput,   │
    │  thread count, connection pool    │
    └───────────────────────────────────┘
```

---

## Endpoints disponibles

| Endpoint | Modo | Thread type | DB Driver |
|---|---|---|---|
| `GET /api/v1/orders/info` | Info | actual thread | — |
| `GET /api/v1/orders/blocking/{id}` | **Bloqueante** | Platform / Virtual* | JDBC |
| `GET /api/v1/orders/completable-future/{id}` | **Async** | Platform / Virtual* | JDBC |
| `GET /api/v1/orders/structured/{id}` | **Structured** | Virtual Thread | JDBC |
| `GET /api/v1/orders/reactive/{id}` | **Reactive** | Netty event loop | R2DBC |
| `GET /api/v1/orders/stream/{customerId}` | **SSE Stream** | Netty event loop | R2DBC |
| `GET /actuator/prometheus` | Métricas | — | — |

> *\* Depende de `spring.threads.virtual.enabled` en `application.properties`*

---

## Pasos del Lab

### ⚡ Paso 1 — Verificar el entorno

```bash
# Verificar thread type en modo Platform Threads
curl -s http://localhost:8080/api/v1/orders/info | python3 -m json.tool
# isVirtual debe ser: false
```

---

### 🔴 Paso 2 — Test de carga con Platform Threads (modo bloqueante)

```bash
# Ejecutar test k6 — observa cómo se satura con 200 threads
k6 run scripts/blocking-load-test.js
```

**Qué observar en Grafana:**
- 📈 JVM Thread Count: se queda fijo en ~200
- ⏱ p99 Latency: sube a varios segundos bajo carga alta
- ❌ Error Rate: aparecen 5xx cuando el pool se satura
- 📉 Throughput: se estanca, no escala con los VU

---

### 🟢 Paso 3 — Activar Virtual Threads

```bash
# Editar application.properties — cambiar esta línea:
# spring.threads.virtual.enabled=false
# Por:
# spring.threads.virtual.enabled=true

# Reiniciar la app
# Ctrl+C → ./mvnw spring-boot:run

# Verificar que ahora usa Virtual Threads
curl -s http://localhost:8080/api/v1/orders/info | python3 -m json.tool
# isVirtual debe ser: true
# threadName debe empezar con: VirtualThread-...
```

---

### 🚀 Paso 4 — Repetir el test de carga

```bash
# El mismo test, la misma app, solo una línea diferente
k6 run scripts/blocking-load-test.js
```

**Resultados típicos esperados:**

| Métrica | Platform Threads | Virtual Threads | Mejora |
|---|---|---|---|
| Throughput | ~180 req/s | ~950 req/s | ~5x |
| p50 Latency | ~280ms | ~320ms | similar |
| p99 Latency | ~8,000ms | ~420ms | ~19x |
| Error rate | ~30% | <0.1% | ∞ |
| Thread count | 200 (fijo) | ~12 carriers | — |

> ⚠️ Los valores exactos varían según tu hardware. Lo importante es el **patrón** de diferencia.

---

### 🔵 Paso 5 — Comparar los tres modos

```bash
# Comparación directa de los tres endpoints
k6 run scripts/compare-all.js
```

---

### 💬 Paso 6 — Discusión

Responde estas preguntas antes de continuar al Módulo 3:

1. ¿En cuál de tus servicios actuales aplicarías Virtual Threads primero?
2. ¿Cuándo elegirías WebFlux sobre Virtual Threads?
3. ¿Qué limitación tiene el Connection Pool de HikariCP aunque uses Virtual Threads?
4. ¿Por qué el p50 es similar entre modos pero el p99 es tan diferente?

---

## Interpretar los resultados

### ¿Por qué mejora tanto el p99 y no el p50?

El **p50** es el tiempo de una sola operación: ~100ms (DB) + ~300ms (API) = ~400ms.
Este tiempo no cambia con Virtual Threads porque el I/O sigue tardando lo mismo.

El **p99** bajo Platform Threads explota porque los requests en cola esperan que un thread
se libere. Con 1000 usuarios y 200 threads, algunos requests esperan 5+ turnos = 2,000ms+.

Con Virtual Threads, no hay queue por falta de threads, entonces el p99 se mantiene
cercano al p50.

### ¿Por qué HikariCP sigue siendo un cuello de botella?

Aunque Virtual Threads resuelven el límite de OS threads, el **connection pool de JDBC**
sigue siendo limitado (20 conexiones por defecto en este lab). Si 1000 VTs intentan
acceder a BD simultáneamente, 980 esperan una conexión.

Soluciones:
- Aumentar `spring.datasource.hikari.maximum-pool-size` (con cuidado — BD tiene límite)
- Usar R2DBC (connection pool reactivo más eficiente)
- Usar read replicas para distribuir la carga

---

## Conceptos clave

### Virtual Threads (JEP 444 — Java 21 GA)

```java
// Crear un Virtual Thread
Thread vt = Thread.ofVirtual().start(() -> doWork());

// Executor recomendado para I/O-bound
ExecutorService ex = Executors.newVirtualThreadPerTaskExecutor();

// Spring Boot 3.2+ — activar con una línea:
// spring.threads.virtual.enabled=true
```

**Fuente:** [openjdk.org/jeps/444](https://openjdk.org/jeps/444)

### CompletableFuture — composición asíncrona

```java
CompletableFuture<Summary> result = fetchUser(id)
    .thenCompose(user -> fetchOrders(user.id()))
    .thenCombine(fetchPrices(), (orders, prices) -> buildSummary(orders, prices))
    .exceptionally(ex -> Summary.empty());
```

**Fuente:** [Java SE 21 — CompletableFuture API](https://docs.oracle.com/en/java/docs/api/java.base/java/util/concurrent/CompletableFuture.html)

### Structured Concurrency (JEP 453 — Java 21 Preview)

```java
try (var scope = new StructuredTaskScope.ShutdownOnFailure()) {
    Subtask<User>  user  = scope.fork(this::fetchUser);
    Subtask<Order> order = scope.fork(this::fetchOrder);
    scope.join().throwIfFailed();
    return new Response(user.get(), order.get());
}
```

**Fuente:** [openjdk.org/jeps/453](https://openjdk.org/jeps/453)

### Project Reactor — Mono y Flux

```java
// Mono: 0 ó 1 elemento
Mono<Order> order = reactiveRepo.findById(id);

// Flux: 0..N elementos
Flux<Order> orders = reactiveRepo.findByCustomerId(customerId);

// Composición reactiva
Mono<Summary> summary = Mono.zip(findUser(id), findOrders(id), Summary::new);
```

**Fuente:** [projectreactor.io/docs](https://projectreactor.io/docs/core/release/reference/)

---

## Referencias

| Recurso | URL |
|---|---|
| JEP 444 — Virtual Threads | https://openjdk.org/jeps/444 |
| JEP 453 — Structured Concurrency | https://openjdk.org/jeps/453 |
| Spring Boot 3.2 Virtual Threads | https://spring.io/blog/2023/09/09/all-together-now-spring-boot-3-2-graalvm-native-images-java-21-and-virtual |
| Project Reactor Reference | https://projectreactor.io/docs/core/release/reference/ |
| Reactive Streams Spec | https://www.reactive-streams.org/ |
| Java Concurrency in Practice | Goetz et al. — Addison-Wesley, 2006 |
| Modern Java in Action | Urma, Fusco, Mycroft — Manning, 2018 |
| k6 Documentation | https://k6.io/docs/ |

---

> **Licencia:** MIT — libre para uso educativo.
> **Bootcamp:** Arquitecturas Backend a Gran Escala con Java — Código Facilito
