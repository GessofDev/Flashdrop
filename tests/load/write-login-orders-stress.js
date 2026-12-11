import http from 'k6/http';
import exec from 'k6/execution';
import { check, sleep, fail } from 'k6';

const BASE_URL = globalThis.__ENV?.BASE_URL || 'http://76.13.168.23';
const TEST_EMAIL = globalThis.__ENV?.TEST_EMAIL || 'loadtest.client@flashdrop.local';
const TEST_PASSWORD = globalThis.__ENV?.TEST_PASSWORD || 'LoadTest123!';
const ENV_PRODUCT_ID = globalThis.__ENV?.PRODUCT_ID;

export const options = {
  stages: [
    { duration: '20s', target: 10 },  // Warm-up
    { duration: '30s', target: 25 },
    { duration: '30s', target: 50 },
    { duration: '30s', target: 100 }, // Write + bcrypt stress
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
  const jsonHeaders = { 'Content-Type': 'application/json' };

  const registerRes = http.post(
    `${BASE_URL}/auth/register`,
    JSON.stringify({
      email: TEST_EMAIL,
      password: TEST_PASSWORD,
      name: 'Load',
      lastName: 'Tester',
    }),
    {
      headers: jsonHeaders,
      responseCallback: http.expectedStatuses(201, 409),
    },
  );

  if (registerRes.status !== 201 && registerRes.status !== 409) {
    fail(`Test user registration failed: status=${registerRes.status} body=${registerRes.body}`);
  }

  let productId = ENV_PRODUCT_ID ? Number(ENV_PRODUCT_ID) : null;
  let latitude = -33.4489;
  let longitude = -70.6693;

  const restaurantsRes = http.get(`${BASE_URL}/catalog/restaurants`);
  if (restaurantsRes.status === 200) {
    const restaurants = restaurantsRes.json();
    if (Array.isArray(restaurants) && restaurants.length > 0) {
      const targetRestaurant =
        restaurants.find((r) => r.open !== false && r.latitude != null && r.longitude != null) ||
        restaurants.find((r) => r.latitude != null && r.longitude != null) ||
        restaurants[0];

      if (targetRestaurant.latitude != null && targetRestaurant.longitude != null) {
        latitude = targetRestaurant.latitude;
        longitude = targetRestaurant.longitude;
      }

      if (!productId && targetRestaurant.id != null) {
        const productsRes = http.get(
          `${BASE_URL}/catalog/products?restaurantId=${targetRestaurant.id}`,
        );
        if (productsRes.status === 200) {
          const products = productsRes.json();
          if (Array.isArray(products) && products.length > 0 && products[0]?.id) {
            productId = products[0].id;
          }
        }
      }
    }
  }

  if (!productId) {
    const productsRes = http.get(`${BASE_URL}/catalog/products`);
    if (productsRes.status !== 200) {
      fail(`Failed to fetch catalog products: status=${productsRes.status}`);
    }
    const products = productsRes.json();
    if (!Array.isArray(products) || products.length === 0 || !products[0]?.id) {
      fail('No available products found in /catalog/products to create orders');
    }
    productId = products[0].id;
  }

  return { productId, latitude, longitude };
}

export default function (data) {
  const jsonHeaders = { 'Content-Type': 'application/json' };

  const loginRes = http.post(
    `${BASE_URL}/auth/login`,
    JSON.stringify({
      login: TEST_EMAIL,
      password: TEST_PASSWORD,
    }),
    { headers: jsonHeaders },
  );

  const loginOk = check(loginRes, {
    'login status 200': (r) => r.status === 200,
    'login has accessToken': (r) => Boolean(r.json('accessToken')),
  });

  if (!loginOk) {
    sleep(1);
    return;
  }

  const accessToken = loginRes.json('accessToken');
  const orderRes = http.post(
    `${BASE_URL}/api/orders`,
    JSON.stringify({
      address: 'Av. Providencia 1234, Santiago',
      latitude: data.latitude,
      longitude: data.longitude,
      paymentMethod: 'Tarjeta',
      receptionMode: 'SEGURO',
      items: [{ productId: data.productId, quantity: 1 }],
    }),
    {
      headers: {
        'Content-Type': 'application/json',
        Authorization: `Bearer ${accessToken}`,
        'Idempotency-Key': `load-${exec.vu.idInTest}-${exec.vu.iterationInInstance}-${Date.now()}`,
      },
    },
  );

  const orderOk = check(orderRes, {
    'create order status 201': (r) => r.status === 201,
  });

  if (!orderOk && exec.vu.idInTest === 1 && exec.vu.iterationInInstance === 0) {
    console.error(`create order failed: status=${orderRes.status} body=${orderRes.body}`);
  }

  sleep(1);
}
