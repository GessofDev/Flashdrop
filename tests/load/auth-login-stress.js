import http from 'k6/http';
import { check, sleep, fail } from 'k6';

const BASE_URL = globalThis.__ENV?.BASE_URL || 'http://76.13.168.23';
const TEST_EMAIL = globalThis.__ENV?.TEST_EMAIL || 'loadtest.client@flashdrop.local';
const TEST_PASSWORD = globalThis.__ENV?.TEST_PASSWORD || 'LoadTest123!';

export const options = {
  stages: [
    { duration: '20s', target: 20 },  // Warm-up
    { duration: '30s', target: 50 },
    { duration: '30s', target: 100 },
    { duration: '30s', target: 200 },
    { duration: '30s', target: 300 }, // CPU/bcrypt ceiling push
    { duration: '20s', target: 0 },   // Recovery
  ],
  thresholds: {
    http_req_duration: ['p(95)<1500', 'p(99)<3000'],
    http_req_failed: [
      { threshold: 'rate<0.10', abortOnFail: true, delayAbortEval: '20s' },
    ],
    checks: ['rate>0.95'],
  },
};

export function setup() {
  const registerRes = http.post(
    `${BASE_URL}/auth/register`,
    JSON.stringify({
      email: TEST_EMAIL,
      password: TEST_PASSWORD,
      name: 'Load',
      lastName: 'Tester',
    }),
    {
      headers: { 'Content-Type': 'application/json' },
      responseCallback: http.expectedStatuses(201, 409),
    },
  );

  if (registerRes.status !== 201 && registerRes.status !== 409) {
    fail(`Test user registration failed: status=${registerRes.status} body=${registerRes.body}`);
  }
}

export default function () {
  const loginRes = http.post(
    `${BASE_URL}/auth/login`,
    JSON.stringify({
      login: TEST_EMAIL,
      password: TEST_PASSWORD,
    }),
    { headers: { 'Content-Type': 'application/json' } },
  );

  check(loginRes, {
    'login status 200': (r) => r.status === 200,
    'login has accessToken': (r) => Boolean(r.json('accessToken')),
  });

  sleep(1);
}
