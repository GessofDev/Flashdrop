import http from 'k6/http';
import { check, sleep } from 'k6';

const BASE_URL = globalThis.__ENV?.BASE_URL || 'http://76.13.168.23';

export const options = {
  stages: [
    { duration: '30s', target: 20 },  // Warm-up
    { duration: '1m', target: 50 },   // Normal load
    { duration: '1m', target: 150 },  // High load
    { duration: '1m', target: 300 },  // Stress stage
    { duration: '30s', target: 0 },   // Recovery
  ],
  thresholds: {
    http_req_duration: ['p(95)<500', 'p(99)<1500'],
    http_req_failed: ['rate<0.01'],
    checks: ['rate>0.99'],
  },
};

export default function () {
  const healthRes = http.get(`${BASE_URL}/health`);
  check(healthRes, {
    'health status 200': (r) => r.status === 200,
  });

  const categoriesRes = http.get(`${BASE_URL}/catalog/categories`);
  check(categoriesRes, {
    'categories status 200': (r) => r.status === 200,
  });

  const restaurantsRes = http.get(`${BASE_URL}/catalog/restaurants`);
  check(restaurantsRes, {
    'restaurants status 200': (r) => r.status === 200,
  });

  const productsRes = http.get(`${BASE_URL}/catalog/products`);
  check(productsRes, {
    'products status 200': (r) => r.status === 200,
  });

  sleep(1);
}
