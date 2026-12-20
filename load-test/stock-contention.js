// 인기 상품 주문(A)과 다른 상품 재고 조회(B)를 동시에 일정 속도로 보낸다.
// 실행: k6 run load-test/stock-contention.js            (기본 smoke)
//       k6 run -e PROFILE=smoke load-test/stock-contention.js
// 조건은 아래 PROFILES에 고정한다. 조건을 바꿀 때는 기존 값을 고치지 말고 새 프로필을 추가한다.
import http from 'k6/http';
import { check } from 'k6';
import { Counter } from 'k6/metrics';

const BASE_URL = __ENV.BASE_URL || 'http://localhost:8080';
const HOT_PRODUCT_ID = 1;
const NORMAL_PRODUCT_IDS = { from: 2, to: 101 }; // seed.sql과 같아야 한다

const PROFILES = {
  // 스크립트와 환경이 도는지만 보는 짧은 실행
  smoke: {
    duration: '30s',
    orderRate: 20, // 초당 주문 수 (상품 1, 수량 1)
    readRate: 20, // 초당 재고 조회 수 (상품 2~101 중 무작위)
    preAllocatedVUs: 20,
    maxVUs: 50,
  },
};

const profileName = __ENV.PROFILE || 'smoke';
const profile = PROFILES[profileName];
if (!profile) {
  throw new Error(`없는 프로필: ${profileName}`);
}

// 상태 코드별 개수. 201 수 = 판매 수량(주문당 1개)이라 DB 정합성 확인에 쓴다
const orderStatus = {
  201: new Counter('orders_201'),
  409: new Counter('orders_409'),
  other: new Counter('orders_other'),
};
const readStatus = {
  200: new Counter('reads_200'),
  other: new Counter('reads_other'),
};

export const options = {
  scenarios: {
    hot_orders: {
      executor: 'constant-arrival-rate',
      exec: 'placeHotOrder',
      rate: profile.orderRate,
      timeUnit: '1s',
      duration: profile.duration,
      preAllocatedVUs: profile.preAllocatedVUs,
      maxVUs: profile.maxVUs,
    },
    other_reads: {
      executor: 'constant-arrival-rate',
      exec: 'readOtherStock',
      rate: profile.readRate,
      timeUnit: '1s',
      duration: profile.duration,
      preAllocatedVUs: profile.preAllocatedVUs,
      maxVUs: profile.maxVUs,
    },
  },
  // 시나리오별 지연을 결과 요약에 따로 보이게 하려고 건다. 기준값은 넉넉하게 둔다
  thresholds: {
    'http_req_duration{scenario:hot_orders}': ['p(99)<5000'],
    'http_req_duration{scenario:other_reads}': ['p(99)<5000'],
    http_req_failed: ['rate<0.01'],
  },
  summaryTrendStats: ['avg', 'med', 'p(95)', 'p(99)', 'max'],
};

const jsonHeaders = { headers: { 'Content-Type': 'application/json' } };

export function setup() {
  const res = http.get(`${BASE_URL}/stocks/${HOT_PRODUCT_ID}`);
  if (res.status !== 200) {
    throw new Error(`앱이나 시드를 확인하세요. GET /stocks/${HOT_PRODUCT_ID} -> ${res.status}`);
  }
  const initial = res.json('quantity');
  console.log(`profile=${profileName} 인기 상품 시작 재고=${initial}`);
  return { initial };
}

export function placeHotOrder() {
  const body = JSON.stringify({ lines: [{ productId: HOT_PRODUCT_ID, quantity: 1 }] });
  const res = http.post(`${BASE_URL}/orders`, body, {
    ...jsonHeaders,
    tags: { name: 'POST /orders' },
    // 재고 부족 409는 이 테스트에서 정상 응답으로 본다
    responseCallback: http.expectedStatuses(201, 409),
  });
  (orderStatus[res.status] || orderStatus.other).add(1);
  check(res, { 'order 201 or 409': (r) => r.status === 201 || r.status === 409 });
}

export function readOtherStock() {
  const span = NORMAL_PRODUCT_IDS.to - NORMAL_PRODUCT_IDS.from + 1;
  const productId = NORMAL_PRODUCT_IDS.from + Math.floor(Math.random() * span);
  const res = http.get(`${BASE_URL}/stocks/${productId}`, { tags: { name: 'GET /stocks/{id}' } });
  (readStatus[res.status] || readStatus.other).add(1);
  check(res, { 'read 200': (r) => r.status === 200 });
}

export function teardown(data) {
  const res = http.get(`${BASE_URL}/stocks/${HOT_PRODUCT_ID}`);
  const remaining = res.json('quantity');
  console.log(`인기 상품 남은 재고=${remaining}, 줄어든 수량=${data.initial - remaining} (orders_201과 같아야 함)`);
}
