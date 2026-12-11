import http from 'k6/http';
import { check, sleep, fail } from 'k6';

const BASE_URL = globalThis.__ENV?.BASE_URL || 'http://76.13.168.23';
const TEST_EMAIL = globalThis.__ENV?.TEST_EMAIL || 'loadtest.client@flashdrop.local';
const TEST_PASSWORD = globalThis.__ENV?.TEST_PASSWORD || 'LoadTest123!';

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

export function setup() {
  const jsonHeaders = { 'Content-Type': 'application/json' };

  // Idempotent test-user bootstrap: 201 on first run, 409 if already registered.
  const registerRes = http.post(
    `${BASE_URL}/auth/register`,
    JSON.stringify({
      email: TEST_EMAIL,
      password: TEST_PASSWORD,
      name: 'Load',
      lastName: 'Tester',
    }),
    { headers: jsonHeaders },
  );

  if (registerRes.status !== 201 && registerRes.status !== 409) {
    fail(`Test user registration failed: status=${registerRes.status} body=${registerRes.body}`);
  }

  const loginRes = http.post(
    `${BASE_URL}/auth/login`,
    JSON.stringify({
      login: TEST_EMAIL,
      password: TEST_PASSWORD,
    }),
    { headers: jsonHeaders },
  );

  const accessToken = loginRes.status === 200 ? loginRes.json('accessToken') : null;
  if (!accessToken) {
    fail(`Test user login failed: status=${loginRes.status} body=${loginRes.body}`);
  }

  return { accessToken };
}

export default function (data) {
  const authHeaders = {
    Authorization: `Bearer ${data.accessToken}`,
  };

  const profileRes = http.get(`${BASE_URL}/auth/profile`, { headers: authHeaders });
  check(profileRes, {
    'auth profile status 200': (r) => r.status === 200,
  });

  const restaurantsRes = http.get(`${BASE_URL}/catalog/restaurants`);
  check(restaurantsRes, {
    'catalog restaurants status 200': (r) => r.status === 200,
  });

  const ordersRes = http.get(`${BASE_URL}/api/orders`, { headers: authHeaders });
  check(ordersRes, {
    'orders list status 200': (r) => r.status === 200,
  });

  const reviewsRes = http.get(`${BASE_URL}/api/users/me/reviews`, { headers: authHeaders });
  check(reviewsRes, {
    'my reviews status 200': (r) => r.status === 200,
  });

  sleep(1);
}
