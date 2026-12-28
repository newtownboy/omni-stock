# 007. 외부몰 주문 접수와 상품 연결

- 상태: 확정
- 관련: `docs/specs/002-order.md`, `005-api.md`, `006-stock-lock-strategy.md`

## 목적
외부몰 주문에는 우리 상품코드가 없다. 담당자가 상품명을 보고 상품과 수량을 직접 찾아야 하고, 잘못 고르면 다른 상품이 나간다. 한 번 찾은 결과도 남지 않아 다음 사람이 같은 일을 다시 한다.
외부몰 상품과 우리 상품의 연결을 저장해 두고, 연결이 있는 주문은 바로 만든다. 사람이 봐야 하는 것만 "확인할 일" 하나에 모은다.

이 스펙은 규칙과 사람의 승인만 다룬다. 상품을 추천하는 기능은 넣지 않는다.

## 용어
- 외부 주문: 외부몰에서 받은 주문. 우리 주문(`orders`)과 따로 저장한다.
- 연결: 외부몰 상품 하나가 우리 상품 몇 개인지 적은 것. 예) A몰 1001번 "6병" = 상품 3 × 6개
- 연결 키: 몰 + 상품번호 + 옵션. 상품번호를 주지 않는 몰은 상품번호 대신 상품명을 쓴다.
- 환산 수량: 외부몰에서 1개를 샀을 때 우리 상품이 몇 개 나가는지.
- 확인할 일: 사람이 정해야 넘어가는 것들의 목록.

## 흐름
1. 외부 주문을 `WAITING`으로 저장하고 커밋한다. 같은 몰의 같은 주문번호는 한 번만 저장된다.
2. 모든 라인에 연결이 있으면 주문을 만들고 `ORDERED`로 바꾼다.
3. 연결이 없거나 재고가 모자라면 `WAITING`으로 남고 "확인할 일"에 나온다.
4. 사람이 연결을 승인하면 그 연결을 기다리던 외부 주문마다 2번을 다시 한다.

| 상태 | 뜻 |
|---|---|
| `WAITING` | 아직 주문을 만들지 않음 |
| `ORDERED` | 주문을 만듦. `orderId`가 있음 |
| `REJECTED` | 사람이 반려함 |

## 규칙
아래에서 `연결(A/1001/6병 → 3×6)`은 A몰 1001번 "6병"이 상품 3 여섯 개라는 뜻이다.

### 상품 카탈로그 — PR 1
| ID | Given | When | Then |
|---|---|---|---|
| CAT-1 | - | 코드 `COFFEE-500`, 이름 `원두 500g`으로 등록 | 상품이 `ACTIVE`로 저장되고, 같은 ID로 수량 0인 재고가 생긴다 |
| CAT-2 | 코드 `COFFEE-500` 상품이 있음 | 같은 코드로 등록 | `DuplicateProductCodeException`. 상품과 재고가 늘지 않는다 |
| CAT-3 | - | 같은 코드로 동시에 10번 등록 | 1건만 성공하고 9건은 `DuplicateProductCodeException`. 상품 1건, 재고 1건 |
| CAT-4 | `ACTIVE` 상품 | 단종 처리, 이어서 한 번 더 | 두 번 다 예외 없이 `DISCONTINUED`. 재고 행은 그대로 |
| CAT-5 | - | 없는 상품을 조회하거나 단종 처리 | `ProductNotFoundException` |
| CAT-6 | `원두 500g`, `원두 1kg`, `드립백 500g` | `500g 원두`로 검색 | `원두 500g`만. 띄어 쓴 단어가 순서와 상관없이 모두 들어 있어야 한다 |
| CAT-7 | 코드 `COFFEE-500` | `coffee`로 검색 | 나온다. 이름과 코드를 모두 보고 대소문자는 구분하지 않는다. 단어마다 이름이나 코드 중 한 곳에 있으면 된다 |
| CAT-8 | 단종 상품이 섞여 있음 | 검색 | 단종 상품은 나오지 않는다 |
| CAT-9 | `과즙 100%`, `과즙 1000ml` | `100%`로 검색 | `과즙 100%`만. `%`, `_`, `\`는 글자 그대로 찾는다 |
| CAT-10 | 맞는 상품이 51개 | 검색 | 이름순, 이름이 같으면 ID순으로 50개까지 |
| CAT-11 | `ACTIVE` 상품이 있음 | 검색어 없이, 또는 공백만으로 검색 | `ACTIVE` 상품 전체에서 CAT-10과 같은 순서로 50개까지 |
| CAT-12 | `원두 500g`, `원두 1kg` | 단어 사이를 전각 공백(U+3000)이나 탭으로 띄워 `500g`과 `원두`로 검색 | `원두 500g`만. 전각 공백과 탭도 공백으로 본다 |
| CAT-13 | - | 이름 앞뒤에 전각 공백을 붙여 등록 | 공백을 빼고 저장한다 |
| CAT-14 | 다른 트랜잭션이 코드 `COFFEE-500`을 넣고 아직 커밋하지 않았고, 같은 코드의 등록 5건이 기다리고 있음 | 그 트랜잭션이 롤백 | 1건만 성공하고 4건은 `DuplicateProductCodeException`. 상품 1건, 재고 1건. 데드락 예외가 밖으로 나오지 않는다 |

HTTP
| ID | When | Then |
|---|---|---|
| CAT-W1 | `POST /products` 정상 요청 | 201, 상품 본문 |
| CAT-W2 | 코드가 없거나 `[A-Z0-9-]` 1~30자가 아님 | 400, `errors`에 `code`. 서비스 호출 안 함 |
| CAT-W3 | 이름이 없거나 공백뿐이거나 100자 초과 | 400, `errors`에 `name`. 서비스 호출 안 함 |
| CAT-W4 | 이미 있는 코드 | 409, `detail`은 `이미 있는 상품코드입니다.` |
| CAT-W5 | `GET /products/{id}`, `POST /products/{id}/discontinue` | 200, 상품 본문. 없으면 404 |
| CAT-W6 | `GET /products?keyword=원두` | 200, 상품 본문의 배열. 없으면 빈 배열 |
| CAT-W7 | `keyword`가 100자 초과 | 400. 서비스 호출 안 함 |
| CAT-W8 | `GET /products`를 `keyword` 없이, 또는 빈 값(`?keyword=`)으로 호출 | 200, CAT-11의 결과 |
| CAT-W9 | 이름이 전각 공백뿐 | 400, `errors`에 `name`. 서비스 호출 안 함 |

### 외부 주문 접수 — PR 2
| ID | Given | When | Then |
|---|---|---|---|
| EXT-1 | - | A몰 주문 `A-1` 접수 | 201. 외부 주문과 라인이 받은 순서대로 저장되고 `WAITING` |
| EXT-2 | `A-1`이 접수돼 있음 | 같은 내용으로 다시 접수 | 200, 저장된 외부 주문의 지금 상태. 새로 저장하지 않고 주문도 더 만들지 않는다 |
| EXT-3 | - | `A-1`을 동시에 10번 접수 | 외부 주문 1건, 주문은 많아야 1건. 1개는 201, 9개는 200 |
| EXT-4 | `A-1`이 접수돼 있음 | 주문번호는 같고 라인이 다른 주문 접수 | 409. 저장된 내용은 그대로 |
| EXT-5 | A몰 `100`이 접수돼 있음 | B몰 `100` 접수 | 다른 주문으로 저장 |
| EXT-6 | 상품번호를 주는 몰 | 상품번호 없이 접수 | 400. 저장하지 않는다 |
| EXT-7 | 상품번호를 주지 않는 몰 | 상품명과 옵션만으로 접수 | 201 |
| EXT-8 | - | 라인이 없거나 101개 이상, 수량이 1~10,000 밖 | 400. 저장하지 않는다 |
| EXT-9 | 상품번호를 주는 몰의 `A-1`이 접수돼 있음 | 라인 순서만 바꾸거나 상품명만 바꿔서 다시 접수 | 200. 저장된 라인과 상품명은 처음 받은 그대로 |
| EXT-10 | 상품번호를 주지 않는 몰의 `C-1`이 접수돼 있음 | 상품명을 바꿔서 다시 접수 | 409. 이 몰은 상품명이 연결 키다 |
| EXT-11 | 상품번호를 주지 않는 몰 | 상품번호를 넣어 접수 | 400. 저장하지 않는다 |
| EXT-12 | 다른 트랜잭션이 `A-1`을 넣고 아직 커밋하지 않았고, 같은 `A-1` 접수 5건이 기다리고 있음 | 그 트랜잭션이 롤백 | 외부 주문 1건. 1개는 새로 저장, 4개는 이미 있음. 데드락 예외가 밖으로 나오지 않는다 |
| EXT-13 | - | 이미 시작된 트랜잭션 안에서 접수 | `IllegalTransactionStateException`. 저장하지 않는다 |
| EXT-14 | - | 주문번호, 상품번호, 옵션, 상품명 앞뒤에 공백(전각 포함)을 붙여 접수 | 공백을 빼고 저장한다. 공백 없는 같은 주문을 다시 보내면 200 |
| EXT-15 | A몰 `a-1`이 접수돼 있음 | A몰 `A-1` 접수 | 다른 주문으로 저장. 대소문자를 구분한다 |
| EXT-16 | - | 같은 상품이 두 라인에 나뉜 주문 접수 | 201. 라인 2개를 그대로 저장한다 |
| EXT-17 | `A-1`이 상품 하나, 수량 2인 라인 1개로 접수돼 있음 | 같은 상품을 수량 1인 라인 2개로 나눠 다시 접수. 반대 순서도 같다 | 409. 저장된 내용은 그대로. 수량의 합이 같아도 라인 구성이 다르면 다른 내용이다 |

HTTP
| ID | When | Then |
|---|---|---|
| EXT-W1 | `POST /external-orders` 새 주문 / 이미 있는 주문 | 201 / 200. 본문은 `externalOrderId`, `status`, `orderId` |
| EXT-W2 | `mall`이 없거나 모르는 값 | 400. 서비스 호출 안 함 |
| EXT-W3 | 주문번호가 없거나 공백뿐이거나 50자 초과 | 400, `errors`에 `externalOrderNo`. 서비스 호출 안 함 |
| EXT-W4 | 라인이 없거나 101개 이상, 수량이 없거나 1~10,000 밖, 상품명이 없거나 공백뿐이거나 200자 초과, 상품번호 50자 초과, 옵션 200자 초과 | 400, `errors`에 그 필드(예: `lines[0].quantity`). 서비스 호출 안 함 |
| EXT-W5 | 수량이 `2.5` | 400. 서비스 호출 안 함. `2`로 잘라서 받지 않는다. `POST /orders`도 같다 |
| EXT-W6 | EXT-6, EXT-11 | 400, `detail`에 이유 |
| EXT-W7 | EXT-4, EXT-10 | 409, `detail`은 `같은 주문번호로 내용이 다른 주문이 이미 있습니다.` |
| EXT-W8 | `GET /external-orders/{id}` | 200, 받은 시각과 라인까지. 없으면 404 |
| EXT-W9 | `lines`에 null이 들어 있음(`[null]`) | 400, `errors`에 `lines[0]`. 서비스 호출 안 함 |

### 연결과 주문 생성 — PR 3
| ID | Given | When | Then |
|---|---|---|---|
| LINK-1 | 연결(A/1001/6병 → 3×6), 재고(3:100) | A/1001/6병 2개 접수 | 주문 [상품3 12개], 재고(3:88), `ORDERED` |
| LINK-2 | 위 연결만 있음 | A/1001/12병, B/1001/6병, A/1001 옵션 없음을 각각 접수 | 모두 `WAITING`. 키가 하나라도 다르면 다른 상품이다 |
| LINK-3 | 상품명을 쓰는 몰에 `원두 500g` 연결이 있음 | `[특가] 원두 500g` 접수 | `WAITING`. 앞뒤 공백만 빼고 글자가 모두 같아야 한다. 대소문자도 구분한다 |
| LINK-4 | 연결된 상품과 안 된 상품이 한 주문에 있음 | 접수 | 주문 전체가 `WAITING`. 재고는 줄지 않는다 |
| LINK-5 | 두 라인이 모두 상품 3으로 연결됨 (×1 한 개, ×6 한 개) | 접수 | 주문 [상품3 7개] 라인 하나로 합친다 (ORD-4) |
| LINK-6 | 같은 키를 기다리는 외부 주문 3건, 재고 충분 | 연결 승인 1번 | 3건 모두 `ORDERED`, 주문 3건 |
| LINK-7 | 다른 라인의 연결이 아직 없는 외부 주문 | 한 라인의 연결 승인 | 연결은 저장되고 외부 주문은 `WAITING` |
| LINK-8 | 기다리는 외부 주문 3건(각 5개), 재고 10 | 연결 승인 | 연결은 저장된다. 먼저 받은 2건은 `ORDERED`, 1건은 재고 부족으로 `WAITING`, 재고 0 |
| LINK-9 | 연결이 없는 키 | 두 사람이 서로 다른 상품으로 동시에 승인 | 한 명만 성공, 다른 한 명은 409. 쓰는 중인 연결 1건 |
| LINK-10 | 승인된 연결 | 같은 키를 같은 상품, 같은 환산 수량으로 다시 승인 | 200, 이미 있는 연결. 주문이 더 생기지 않는다 |
| LINK-11 | - | 없는 상품이나 단종 상품으로 승인, 환산 수량이 1~1,000 밖 | 400. 저장하지 않는다 |
| LINK-12 | 연결된 상품이 단종됨 | 접수 | `WAITING`. 연결을 고치라고 "확인할 일"에 나온다 |
| LINK-13 | 접수와 연결 승인이 동시에 일어남 | 둘 다 끝남 | 재고가 있으면 외부 주문은 `ORDERED`. 연결이 있는데 계속 기다리는 주문이 남지 않는다 |
| LINK-14 | `WAITING`이고 연결이 다 있는 외부 주문 | 다시 처리를 동시에 10번 | 주문 1건 |

### 연결 고치기와 되돌리기 — PR 3
| ID | Given | When | Then |
|---|---|---|---|
| FIX-1 | 연결(A/1001/6병 → 3×6) | 4×6으로 수정 | 예전 연결은 종료로 남고 새 연결이 생긴다. 다음 접수부터 상품 4 |
| FIX-2 | 예전 연결로 만든 주문이 2건 있음 | 연결 수정 | 주문과 재고는 그대로. 2건이 "확인할 일"에 나온다 |
| FIX-3 | FIX-2의 외부 주문 | "그대로 둠" | 목록에서 빠진다. 주문과 재고는 그대로 |
| FIX-4 | FIX-2의 외부 주문 | "취소하고 다시 만들기" | 예전 주문은 `CANCELED`이고 재고 복원, 새 연결로 주문을 만든다. 재고가 모자라면 `WAITING` |
| FIX-5 | FIX-2의 외부 주문 | 한 명은 "그대로 둠", 한 명은 "다시 만들기"를 동시에 | 먼저 처리된 것만 반영하고 다른 한 명은 409. 409를 받은 쪽은 주문도 재고도 바꾸지 않는다 |
| FIX-6 | 두 사람이 같은 연결을 보고 있음 | 동시에 서로 다르게 수정 | 한 명만 성공, 다른 한 명은 409 |

### 확인할 일과 기록 — PR 3
| ID | Given | When | Then |
|---|---|---|---|
| TASK-1 | 키 X를 기다리는 외부 주문 3건, 키 Y는 1건 | 목록 조회 | `LINK` 2건. X가 먼저. 기다리는 주문 수가 많은 순, 같으면 오래 기다린 순 |
| TASK-2 | 연결은 다 있는데 재고 부족으로 기다림 | 목록 조회 | `ORDER` 1건, 이유는 재고 부족 |
| TASK-3 | 저장 뒤 처리하다가 서버가 멈춘 외부 주문 | 목록 조회 | `ORDER` 1건, 이유는 처리 안 끝남. "다시 처리"로 이어서 할 수 있다 |
| TASK-4 | `WAITING` 외부 주문 | 이유를 적고 반려 | `REJECTED`. 목록에서 빠지고, 나중에 연결이 생겨도 주문을 만들지 않는다 |
| TASK-5 | `REJECTED` 외부 주문 | 반려 취소 | `WAITING`으로 돌아가 다시 처리한다 |
| TASK-6 | `ORDERED` 외부 주문 | 반려 | 409 |
| TASK-7 | - | 승인, 수정, 반려, 반려 취소, 그대로 둠, 다시 만들기 | 한 번에 기록 한 줄: 언제, 누가, 무엇을, 이전 값과 바꾼 값. 실패한 요청은 남기지 않는다 |

## 설계 결정

### 카탈로그
- 상품을 등록하면 재고 0인 행을 같은 트랜잭션에서 만든다. 그래야 "상품은 있는데 재고 행이 없는" 경우를 따로 다루지 않고 재고 부족 하나로 볼 수 있다.
- 코드 중복은 유니크 제약으로 막는다. 기다리던 등록이 여러 건인데 먼저 넣은 쪽이 롤백되면, 기다리던 쪽끼리 공유 락을 나눠 갖고 서로를 막아 데드락이 난다. 그래서 데드락이면 새 트랜잭션에서 3번까지 다시 시도한다(CAT-14). 바깥 트랜잭션 안에서 부르면 `IllegalTransactionStateException`이다.
- 상품은 지우지 않고 단종으로 바꾼다. 지난 주문과 연결이 그 상품을 가리킨다.
- `stock`에서 `product`로 외래키를 걸지 않는다. 기존 테스트와 부하 테스트가 상품 없이 재고만 넣는다.
- 검색은 `LIKE '%단어%'`로 한다. 인덱스를 타지 못하지만 상품이 수백 개라 전부 읽어도 된다. 수만 개가 되면 전문 검색 인덱스를 본다.

### 접수
- 중복은 먼저 조회해서 막지 않고 `(몰, 외부 주문번호)` 유니크 제약으로 막는다. 동시에 온 요청은 조회할 때 둘 다 "없음"을 본다.
- 받은 주문은 먼저 커밋하고 그다음 주문을 만든다. 한 트랜잭션으로 묶으면 재고가 모자랄 때 받은 기록까지 사라진다.
- 저장한 뒤 주문을 만들다가 예상 못 한 오류가 나도 201과 `WAITING`으로 응답한다. 접수는 끝났고 남은 일은 "확인할 일"에 보인다.
- 기다리던 접수가 여러 건인데 먼저 넣은 쪽이 롤백되면 카탈로그와 같은 데드락이 난다. 같은 방법으로 새 트랜잭션에서 3번까지 다시 시도한다(EXT-12).
- 같은 주문인지는 연결 키(상품번호나 상품명, 옵션)와 수량만 비교하고 라인 순서는 보지 않는다. 외부몰에서 상품명만 고친 뒤 같은 주문을 다시 내려받아도 409가 나지 않게 하려는 것이다.
- 라인을 나눠 담은 방식이 달라지면 수량의 합이 같아도 다른 내용으로 본다(EXT-17). 같은 주문을 다시 내려받았으면 라인 구성도 같아야 하므로, 달라졌으면 사람이 확인한다.
- 상품번호를 주지 않는 몰에 상품번호가 오면 받지 않는다. 몰을 잘못 골랐거나 몰의 형식이 바뀐 것이라, 받아 두면 틀린 키로 연결된다.
- 구매자 이름, 연락처, 주소는 받지 않는다. 이 기능에 필요 없다. 요청에 들어 있으면 저장하지 않고 버린다.
- 몰은 enum으로 둔다. 몰마다 주문 형식이 달라 새 몰을 붙이려면 어차피 코드가 필요하다.

### 주문 생성
- 외부 주문 행을 `FOR UPDATE`로 잠그고, `WAITING`인지 확인하고, 연결을 읽고, 주문을 만들고, `ORDERED`로 바꾸는 것까지 한 트랜잭션으로 한다. 나누면 중간에 멈췄을 때 주문이 두 번 만들어질 수 있다.
- `OrderService`는 바깥 트랜잭션 안에서 부를 수 없다(LOCK-9). 그래서 주문 트랜잭션 안에서 실행할 일을 넘겨받는 메서드를 `OrderService`에 추가한다. 주문 패키지는 외부 주문을 알지 못한다.
- 접수는 커밋한 뒤에, 승인도 커밋한 뒤에 서로의 결과를 읽는다. 늦게 커밋한 쪽이 반드시 상대를 보게 되어 LINK-13이 지켜진다.
- 연결 승인으로 여러 주문을 처리할 때는 주문마다 트랜잭션을 나눈다. 한 건의 재고 부족이 나머지를 되돌리지 않는다.
- 기다리는 동안 재고를 미리 잡아 두지 않는다. 그사이 다른 주문이 재고를 가져갈 수 있다.
- 재고가 들어와도 자동으로 다시 처리하지 않는다. 사람이 "다시 처리"를 누른다.

### 연결
- 새 키의 첫 연결은 항상 사람이 승인한다.
- 연결은 덮어쓰지 않는다. 예전 연결을 종료하고 새로 만든다. 외부 주문 라인에 어떤 연결로 만들었는지 남겨, 틀린 연결로 만든 주문을 찾을 수 있게 한다.
- 쓰는 중인 연결은 키마다 하나다. MySQL에는 조건부 유니크 인덱스가 없어서, 쓰는 중이면 1이고 종료되면 null인 생성 컬럼을 유니크 키에 넣는다.
- 키 컬럼은 대소문자와 악센트를 구분하는 콜레이션을 쓴다. 다른 상품을 같다고 보는 것이 한 번 더 묻는 것보다 나쁘다.
- 틀린 연결로 만든 주문은 자동으로 취소하지 않는다. 이미 출고됐을 수 있고, 시스템은 출고 여부를 모른다.
- 여러 연결을 한꺼번에 승인하는 기능은 만들지 않는다.

### 확인할 일
- 목록을 따로 저장하지 않고 외부 주문과 연결의 상태에서 조회한다. 따로 저장하면 원본과 어긋날 수 있다.
- 로그인은 아직 없다. 요청에 담당자 이름을 받아 기록만 한다. 본인인지는 확인하지 못한다.

## HTTP API
에러 형식은 005와 같다(ProblemDetail).

| 메서드 | 경로 | 성공 | PR |
|---|---|---|---|
| POST | `/products` | 201 | 1 |
| GET | `/products?keyword=` | 200 | 1 |
| GET | `/products/{productId}` | 200 | 1 |
| POST | `/products/{productId}/discontinue` | 200 | 1 |
| POST | `/external-orders` | 201, 이미 있으면 200 | 2 |
| GET | `/external-orders/{id}` | 200 | 2 |
| POST | `/external-orders/{id}/retry`, `/reject`, `/reopen` | 200 | 3 |
| POST | `/external-orders/{id}/wrong-link` | 200 | 3 |
| GET | `/tasks` | 200 | 3 |
| POST | `/product-links` | 201, 같은 내용이 있으면 200 | 3 |
| POST | `/product-links/{id}/replace` | 200 | 3 |

```http
POST /products
{"code": "COFFEE-500", "name": "원두 500g"}

201
{"productId": 3, "code": "COFFEE-500", "name": "원두 500g", "status": "ACTIVE"}
```
```http
POST /external-orders
{"mall": "MALL_A", "externalOrderNo": "A-1",
 "lines": [{"itemNo": "1001", "option": "6병", "itemName": "[특가] 탄산수", "quantity": 2}]}

201
{"externalOrderId": 1, "status": "WAITING", "orderId": null}
```
```http
POST /product-links
{"mall": "MALL_A", "itemNo": "1001", "option": "6병", "productId": 3, "unitsPerItem": 6, "worker": "담당자1"}
```
```http
POST /product-links/7/replace
{"productId": 4, "unitsPerItem": 6, "worker": "담당자1"}
```
```http
POST /external-orders/1/wrong-link
{"orderId": 10, "decision": "KEEP", "worker": "담당자1"}
```
`decision`은 `KEEP`(그대로 둠)이나 `REORDER`(취소하고 다시 만들기)다. `orderId`는 화면에서 보고 있던 주문이고, 그사이 바뀌었으면 409다.

## Java 계약 — PR 1
PR 3의 Java 계약은 그 PR을 시작할 때 이 문서에 추가한다. 규칙과 HTTP API는 여기서 정한 것을 따른다.

### 스키마 (Flyway V3)
| 테이블 | 컬럼 | 제약 |
|---|---|---|
| `product` | `id` bigint auto_increment, `code` varchar(30), `name` varchar(100), `status` varchar(20) | PK `id`, UNIQUE `uk_product_code (code)` |

### `com.omnistock.product.domain`
```java
public enum ProductStatus { ACTIVE, DISCONTINUED }

public class Product {
    public Product(String code, String name); // ACTIVE로 시작
    public void discontinue();                // 이미 단종이면 아무 일도 하지 않음
    public Long id();                         // 저장 전에는 null
    public String code();
    public String name();
    public ProductStatus status();
}
```
- 생성자는 코드가 `[A-Z0-9-]` 1~30자가 아니거나, 이름이 null이거나, 앞뒤 공백을 뺀 이름이 1~100자가 아니면 `IllegalArgumentException`을 던진다.
- 이름은 앞뒤 공백을 빼고 저장한다.

### `com.omnistock.product.application`
```java
@Service
public class ProductService {
    public Product register(String code, String name); // CAT-1~3
    public Product discontinue(long productId);        // CAT-4, 5
}

@Service
public class ProductQueryService {
    public Product get(long productId);                // CAT-5
    public List<Product> search(String keyword);       // CAT-6~11. null이면 검색어 없음
}
```
| 예외 | 상속 | HTTP |
|---|---|---|
| `DuplicateProductCodeException(String message)` | `RuntimeException` | 409 |
| `ProductNotFoundException(String message)` | `NoSuchElementException` | 404 |

- 코드 중복이 아닌 다른 제약 위반은 `DuplicateProductCodeException`으로 바꾸지 않는다.

### `com.omnistock.product.web`
```java
public class ProductController {
    public ProductController(ProductService productService, ProductQueryService productQueryService);
}
public record RegisterProductRequest(String code, String name) {}
public record ProductResponse(Long productId, String code, String name, ProductStatus status) {}
```
- 이름의 100자 제한은 HTTP에서는 받은 그대로 센다.

## Java 계약 — PR 2
이 PR에는 연결이 없어 접수한 주문은 모두 `WAITING`이다. `receive`가 끝나면 접수는 이미 커밋돼 있고, 주문 생성은 PR 3에서 그 뒤에 별도 트랜잭션으로 붙인다.

### 스키마 (Flyway V4)
| 테이블 | 컬럼 | 제약 |
|---|---|---|
| `external_order` | `id` bigint auto_increment, `mall` varchar(20), `external_order_no` varchar(50), `status` varchar(20), `order_id` bigint null, `received_at` datetime(6) | PK `id`, UNIQUE `uk_external_order_no (mall, external_order_no)` |
| `external_order_line` | `external_order_id` bigint, `line_no` int, `item_no` varchar(50), `option_name` varchar(200), `item_name` varchar(200), `quantity` int | PK `(external_order_id, line_no)`, FK `external_order_id`, CHECK `ck_external_order_line_quantity` 1~10,000 |

- `order_id`만 null이 될 수 있다. 상품번호나 옵션이 없으면 빈 문자열로 저장한다. null이면 유니크 키에서 서로 다른 값으로 보기 때문이다.
- 외부몰에서 받은 문자열 컬럼은 `utf8mb4_0900_bin`을 쓴다. 글자가 하나라도 다르면 다른 값이다.
- `option`은 MySQL 예약어라 컬럼 이름은 `option_name`이다.
- `received_at`은 UTC로 저장한다.
- `line_no`는 0부터 받은 순서대로 매긴다.

### `com.omnistock.externalorder.domain`
```java
public enum Mall {
    MALL_A, MALL_B, MALL_C;
    public boolean providesItemNo();          // A, B는 true, C는 false
}
public enum ExternalOrderStatus { WAITING, ORDERED, REJECTED }

public record ExternalOrderLine(String itemNo, String option, String itemName, int quantity) {}

public class ExternalOrder {
    public ExternalOrder(Mall mall, String externalOrderNo, List<ExternalOrderLine> lines, Instant receivedAt);
    public boolean hasSameContent(ExternalOrder other); // 라인의 연결 키와 수량이 같은지. 순서는 보지 않음
    public Long id();                         // 저장 전에는 null
    public Mall mall();
    public String externalOrderNo();
    public ExternalOrderStatus status();      // WAITING으로 시작
    public Long orderId();                    // 주문을 만들기 전에는 null
    public Instant receivedAt();
    public List<ExternalOrderLine> lines();   // 받은 순서. 수정하면 UnsupportedOperationException
}
```
- 문자열은 앞뒤 공백(전각 포함)을 빼고 보관한다. 상품번호와 옵션이 null이거나 공백뿐이면 `""`이다.
- 길이는 공백을 뺀 뒤에 센다. HTTP에서는 PR 1과 같이 받은 그대로 센다.
- 라인 목록이 null이면 라인이 0개인 것과 같다. null 라인은 HTTP에서 막는다(EXT-W9).
- `hasSameContent`는 라인만 비교한다. 몰과 주문번호가 같은지는 부르는 쪽이 보장한다.
- `ExternalOrderLine`은 상품명이 1~200자, 상품번호가 50자 이하, 옵션이 200자 이하, 수량이 1~10,000이 아니면 `InvalidExternalOrderException`을 던진다.
- `ExternalOrder`는 몰이 null, 주문번호가 1~50자가 아님, 라인이 1~100개가 아님, 몰과 상품번호가 맞지 않음(EXT-6, EXT-11) 순서로 검사하고 `InvalidExternalOrderException`을 던진다.

### `com.omnistock.externalorder.application`
```java
@Service
public class ExternalOrderService {
    public ReceivedExternalOrder receive(Mall mall, String externalOrderNo, List<ExternalOrderLine> lines);
}
public record ReceivedExternalOrder(ExternalOrder order, boolean created) {}

@Service
public class ExternalOrderQueryService {
    public ExternalOrder get(long externalOrderId); // lines()까지 읽을 수 있는 상태로 반환
}
```
`receive`
| 구분 | 내용 |
|---|---|
| 순서 | 값 검사 → 새 트랜잭션에서 INSERT하고 커밋 → 유니크 제약에 걸리면 그 트랜잭션을 롤백하고, 새 트랜잭션에서 저장된 주문을 읽어 내용 비교 |
| 사후 조건 | 새 주문이면 `created`가 true이고 커밋돼 있다. 이미 있으면 false이고 저장된 주문을 돌려준다. 저장된 값은 바꾸지 않는다 |
| 받은 시각 | 마이크로초까지만 담고 그 아래는 버린다. 처음 돌려준 `receivedAt`과 나중에 조회한 값이 같다 |
| 트랜잭션 | 바깥 트랜잭션이 있으면 `IllegalTransactionStateException` |
| 예외 | 아래 표. `uk_external_order_no`가 아닌 다른 제약 위반은 바꾸지 않고 그대로 던진다 |

| 예외 | 상속 | HTTP |
|---|---|---|
| `InvalidExternalOrderException(String message)` (domain) | `IllegalArgumentException` | 400 |
| `ExternalOrderMismatchException(String message)` | `RuntimeException` | 409 |
| `ExternalOrderNotFoundException(String message)` | `NoSuchElementException` | 404 |

### `com.omnistock.externalorder.web`
```java
public class ExternalOrderController {
    public ExternalOrderController(ExternalOrderService service, ExternalOrderQueryService queryService);
}
```
```http
GET /external-orders/1

200
{"externalOrderId": 1, "mall": "MALL_A", "externalOrderNo": "A-1", "status": "WAITING", "orderId": null,
 "receivedAt": "2026-12-25T00:30:00Z",
 "lines": [{"itemNo": "1001", "option": "6병", "itemName": "[특가] 탄산수", "quantity": 2}]}
```

## 테스트 검증 기록 — PR 1
구현을 일부러 망가뜨려 테스트가 실패하는지 봤다(2026-12-24).

| 망가뜨린 것 | 실패한 테스트 |
|---|---|
| 코드 중복을 `DuplicateProductCodeException`으로 바꾸지 않음 | CAT-2, CAT-3 |
| 재고를 INSERT 대신 `save`로 저장 (이미 있는 재고를 덮어씀) | 재고 PK 충돌 테스트 |
| `register`의 트랜잭션 제거 | CAT-1~3, 재고 PK 충돌 테스트 |
| 데드락 재시도 제거 | CAT-14 |
| 단종 처리 안 함 | CAT-4 |
| 검색에서 코드를 보지 않음 | CAT-7 |
| 단종 상품을 거르지 않음 | CAT-8 |
| `%`, `_` 이스케이프 제거 | CAT-9 |
| 이름이 같을 때 ID 대신 코드로 정렬 | CAT-10, CAT-11 |
| 50개 제한 제거 | CAT-10, CAT-11 |
| 409 `detail`에 예외 메시지 | CAT-W4 |
| `keyword` 길이 제한 제거 | CAT-W7 |

## 테스트 검증 기록 — PR 2
같은 방법으로 봤다(2026-12-25, 2026-12-28).

| 망가뜨린 것 | 실패한 테스트 |
|---|---|
| 데드락 재시도 제거 | EXT-12, CAT-14 |
| 같은 내용인지 볼 때 라인 순서까지 비교 | EXT-9 |
| 같은 내용인지 볼 때 수량을 비교하지 않음 | EXT-4 |
| 같은 내용인지 비교하지 않음 | EXT-4, EXT-10 |
| 같은 상품의 수량을 더해서 비교 | EXT-17 |
| 주문번호 콜레이션을 대소문자 구분 없는 것으로 변경 | EXT-15 |
| 상품번호를 주는 몰의 상품번호 검사 제거 | EXT-6 |
| 상품번호를 주지 않는 몰의 상품번호 검사 제거 | EXT-11 |
| `strip` 대신 `trim` (전각 공백을 못 뺌) | EXT-14 |
| 바깥 트랜잭션을 막지 않음 | EXT-13 |
| 이미 있는 주문도 `created`를 true로 반환 | EXT-2, EXT-3, EXT-9, EXT-12 |
| 다른 제약 위반도 주문번호 중복으로 처리 | 라인 PK 충돌 테스트 |
| 조회할 때 라인을 같이 읽지 않음 | 조회 테스트 |
| 받은 시각을 마이크로초로 자르지 않음 | 받은 시각 비교 테스트 |
| 라인 번호를 1부터 매김 | 라인 번호 테스트 |
| 라인 목록이 null인지 보지 않음 | null 라인 목록 테스트 |
| 소수 수량을 잘라서 받음 | EXT-W5 |
| 숫자를 몰 순서로 읽음 | EXT-W2 |
| 409 `detail`에 예외 메시지 | EXT-W7 |
| HTTP의 수량 한도를 10,001로 변경 | EXT-W4 |
| HTTP의 상품번호 길이 한도를 51자로 변경 | EXT-W4, 공백 포함 길이 테스트 |
| null 라인을 막지 않음 | EXT-W9 |

## PR 나누기
1. 이 스펙과 상품 카탈로그
2. 외부 주문 접수와 중복 차단. 연결이 아직 없으므로 모두 `WAITING`
3. 연결, 승인, 확인할 일 API
4. 확인할 일 화면 (React + TypeScript)

## 잴 것
화면까지 끝나면 사람이 외부 주문 30건을 처리해 건당 시간과 잘못 연결한 건수를 잰다. 이후 기능의 효과는 이 값과 비교한다.

- 연결이 있는 상품: 사람이 하는 일 없음
- 새 상품의 첫 연결: 건당 1분 이하를 목표로 하고, 30건을 재 본 뒤 다시 정한다

## 범위 밖
- 상품 추천, 행사 전에 미리 연결하기
- 외부몰에서 주문을 직접 가져오기. 접수 API로 받는 것까지만 한다
- 외부몰에서 온 취소와 변경. EXT-4는 막기만 한다
- `POST /orders/{id}/cancel`로 주문만 취소했을 때 외부 주문 상태를 맞추는 것
- 단종 상품을 `POST /orders`로 직접 주문하는 것을 막기
- 로그인과 권한, 재고 등록과 입고
