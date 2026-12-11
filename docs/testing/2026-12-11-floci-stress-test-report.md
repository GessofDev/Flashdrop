# Executive Stress Test Report — FlashDrop Backend (FloCI)

- **Date:** 2026-12-10 / 2026-12-11
- **Target:** FloCI dev VPS (`http://76.13.168.23`, Gateway port 80)
- **Tool:** Grafana `k6` v2.4.0 (run externally from developer workstation)
- **Scripts:** `tests/load/*.js`

## 1. Executive Summary

The FlashDrop backend on FloCI handled up to **1,000 concurrent virtual users (VUs)** on read workloads and **100 concurrent VUs** on full login + order-creation workloads with **0.00% business/HTTP errors** across all core endpoints.

- **Comfortable read capacity (SLA `p(95) < 500ms`):** **~300–400 concurrent VUs** (`270 req/s` sustained at `p(95) = 399.52ms`).
- **Maximum tested read throughput:** **483.39 req/s** (`116,632` requests at up to `1,000 VUs`) with `0.00%` errors, though queueing pushes `p(95)` to `2.06s` and `p(99)` to `3.41s`.
- **Primary CPU bottleneck:** `POST /auth/login` (password hashing) saturates around **~35 logins/s** (`p(95) = 5.61s` at `300 VUs`, `0.00%` errors).
- **Order-creation capacity:** **~20 orders/s** (`2,612` orders created in `2m 11s` at up to `100 VUs`, `0.00%` errors, `med = 162.64ms`, `p(95) = 1.6s`).
- **Gateway `/health` behavior:** Under `300 VUs`, `GET /health` accounted for all `42` failures (`0.09%`) because it fans out in parallel to `/actuator/health` on all 5 services with a `2000ms` timeout.

## 2. Test Results Summary

### Smoke Baselines (1 VU, 5s)

| Script | Requests | Throughput | `avg` | `p(95)` | `p(99)` | Error Rate |
| :--- | ---: | ---: | ---: | ---: | ---: | ---: |
| `tests/load/catalog-stress.js` | 16 | 2.82 req/s | 99.43 ms | 176.44 ms | 212.10 ms | 0.00% |
| `tests/load/authenticated-stress.js` | 18 | 2.55 req/s | 162.58 ms | 418.39 ms | 636.61 ms | 0.00% |
| `tests/load/write-login-orders-stress.js` | 11 | 2.01 req/s | 119.68 ms | 166.42 ms | 168.53 ms | 0.00% |

### Full Stress Runs

| Scenario | Script | Max VUs | Duration | Total Requests | Throughput | `med` | `p(95)` | `p(99)` | `max` | Error Rate |
| :--- | :--- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| Catalog + `/health` | `tests/load/catalog-stress.js` | 300 | 4m 00s | 45,616 | 190.02 req/s | 218.95 ms | 936.77 ms | 1.47 s | 4.30 s | 0.09% |
| Authenticated Reads | `tests/load/authenticated-stress.js` | 300 | 4m 01s | 65,194 | 270.27 req/s | 107.64 ms | 399.52 ms | 695.39 ms | 1.91 s | 0.00%* |
| Read Ceiling | `tests/load/read-ceiling.js` | 1,000 | 4m 01s | 116,632 | 483.39 req/s | 818.42 ms | 2.06 s | 3.41 s | 28.74 s | 0.00% |
| Massive Login | `tests/load/auth-login-stress.js` | 300 | 2m 41s | 5,567 | 34.55 req/s | 1.99 s | 5.61 s | 6.16 s | 6.55 s | 0.00% |
| Login + Create Order | `tests/load/write-login-orders-stress.js` | 100 | 2m 11s | 5,227 | 39.78 req/s | 162.64 ms | 1.60 s | 5.14 s | 6.78 s | 0.00% |

*\*`1` of `65,194` HTTP requests was the expected `409 Conflict` from idempotent `POST /auth/register` in `setup()`; all `65,192` iteration checks passed (`100.00%`).*

## 3. Key Findings & Bottlenecks

1. **Read Scalability (`gateway`, `auth`, `catalog`, `orders`, `reviews`):**
   - At `300 VUs` without `/health`, all four services sustained `270.27 req/s` with `p(95) = 399.52ms` and `0` failures.
   - Pushing to `1,000 VUs` (`483.39 req/s`) caused zero crashes or `5xx` responses, but request queueing increased `p(95)` to `2.06s` (worst outlier `28.74s`).
2. **Authentication CPU Ceiling (`auth-service`):**
   - `POST /auth/login` is CPU-bound due to password hashing, capping around `~35 logins/s` on the current VPS (`p(95) = 5.61s` at `300 VUs`).
   - In production traffic, minimizing unnecessary re-logins (relying on JWT lifetimes and refresh tokens) keeps user experience within the fast read envelope.
3. **Order Creation Transactions (`orders-service` + PostgreSQL):**
   - `2,612` sequential `login + POST /api/orders` iterations completed at `~19.88 orders/s` (`100 VUs`) with `0` database deadlocks, `0` idempotency errors, and `med = 162.64ms`.
   - `p(95)` (`1.60s`) and `p(99)` (`5.14s`) reflect the combined cost of `POST /auth/login` hashing plus order validation and persistence.
   - Note: `orders-service` enforces restaurant opening hours (`400 BAD_REQUEST` when closed) and delivery coordinates coverage validation.
4. **Health Aggregation Sensitivity (`gateway`):**
   - `GET /health` queries `/actuator/health` across all 5 downstream services in parallel (`timeoutMs: 2000` in `gateway/docker/gateway.yaml`). Under `300 VUs`, 42 of 11,404 `/health` calls returned non-200 while all `/catalog/*` calls remained `100%` healthy. Load balancers should poll `/health` at low frequency, not at user-traffic rates.

## 4. Scope & Gaps Not Covered

The following endpoints and flows were not exercised in this run:
- `delivery-service` courier workflows (`GET /delivery/routes`, `POST /delivery/claim`, `POST /api/delivery/location` — rate-limited at `30 req / 60s`).
- `POST /api/reviews` (rate-limited at `10 req / 60s`).
- Simulated payment resolution (`POST /api/payments/fake/{providerTxId}/resolve`).

## 5. Re-running the Suite

```bash
# Safe read-only baseline (300 VUs)
k6 run tests/load/authenticated-stress.js

# Read ceiling (up to 1,000 VUs)
k6 run tests/load/read-ceiling.js

# Auth CPU stress (300 VUs)
k6 run tests/load/auth-login-stress.js

# Login + order creation (100 VUs; requires an open restaurant in FloCI)
k6 run tests/load/write-login-orders-stress.js
```
