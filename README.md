# omni-stock

POS, 자사몰, 외부몰이 재고 하나를 같이 쓰는 재고·주문 서버입니다.

판매 채널이 늘어나도 상품의 재고 숫자는 하나입니다. 여러 곳에서 동시에 주문하고 취소해도 재고가 틀어지지 않게 하는 것이 이 프로젝트에서 풀려는 문제입니다.

## 지금 되는 것

- 재고 차감과 복원. 재고는 0 아래로 내려가지 않습니다.
- 여러 상품을 한 번에 주문하기. 한 상품이라도 재고가 모자라면 어떤 재고도 차감하지 않습니다.
- 주문 취소. 그 주문이 차감한 수량만 되돌리고, 취소 요청이 여러 번 와도 한 번만 되돌립니다.
- MySQL 저장. 주문 생성과 취소는 각각 트랜잭션 하나로 처리합니다.

API는 아직 없습니다. 지금은 도메인과 서비스까지 만들었고, 테스트로 동작을 확인합니다.

## 지금 풀고 있는 문제: 동시 요청

락 없이 동시 요청을 재현해 봤습니다. MySQL 8.4, REPEATABLE READ, 커넥션 풀 10개 조건입니다.

- 재고 10개인 상품에 1개짜리 주문 100건을 동시에 넣으면 100건이 모두 성공합니다. 90건이 초과 판매입니다.
  - 최종 재고는 0으로 나옵니다. 여러 요청이 같은 재고 값을 읽고 같은 값을 덮어써서 갱신이 사라지기 때문에, 재고 숫자만 보면 정상처럼 보입니다.
- 같은 주문을 동시에 두 번 취소하면 두 요청 모두 재고를 되돌립니다.
  - 이것도 같은 값을 덮어쓴 덕분에 최종 재고는 맞게 나옵니다. 실행된 SQL 수를 세어서 두 번 되돌린 것을 확인했습니다.

조건부 UPDATE, 비관적 락, 낙관적 락을 비교해서 하나를 고르고, 같은 조건으로 다시 측정할 예정입니다.

## 기술 스택

Java 21, Spring Boot 4.2, Spring Data JPA, MySQL 8.4, Flyway, JUnit 5, Testcontainers, ArchUnit, GitHub Actions

## 패키지 구조

```
com.omnistock
├── stock
│   ├── domain          Stock
│   └── infrastructure  StockRepository
└── order
    ├── domain          Order, OrderLine, OrderStatus
    ├── application     OrderService
    └── infrastructure  OrderRepository
```

재고·주문 규칙은 `domain` 패키지에만 있습니다. `domain`은 Spring과 Hibernate를 import할 수 없고, ArchUnit 테스트가 CI에서 이걸 검사합니다. JPA 표준 애노테이션만 허용했고, 이유는 [ADR-001](docs/adr/001-jpa-mapping-on-domain.md)에 있습니다.

## 진행 방식

기능마다 스펙 문서를 먼저 쓰고, 테스트, 구현 순서로 진행합니다.

1. 스펙: 규칙마다 ID(`STK-1`, `ORD-1` 등)를 붙이고 Given / When / Then과 메서드 계약을 적습니다.
2. 테스트: 규칙 하나에 테스트 하나를 두고, `@DisplayName`에 규칙 ID를 붙입니다.
3. 구현: 구현을 일부러 망가뜨려서 테스트가 실제로 잡아내는지도 확인합니다.
4. 설계 결정: 대안과 트레이드오프를 `docs/adr`에 남깁니다.

AI(Claude Code)도 씁니다. 스펙 006부터는 테스트와 구현을 AI가 쓰고, 기획과 결정, 검수는 제가 합니다. 그 전까지의 도메인과 서비스 구현은 직접 했습니다. 테스트를 쓰는 AI와 구현하는 AI는 서로의 코드를 보지 않습니다. PR마다 AI가 맡은 부분과 검증한 방법을 적습니다.

## 문서

| 문서 | 내용 |
|---|---|
| [001-stock](docs/specs/001-stock.md) | 재고 차감과 복원 (STK-1~6) |
| [002-order](docs/specs/002-order.md) | 주문 생성과 취소 (ORD-1~11) |
| [003-persistence](docs/specs/003-persistence.md) | 저장소와 주문 서비스 (ORD-12, SVC-1~8, DB-1~2) |
| [007-external-order](docs/specs/007-external-order.md) | 외부몰 주문 접수와 상품 연결. 지금은 상품 카탈로그(CAT)까지 구현 |
| [ADR-001](docs/adr/001-jpa-mapping-on-domain.md) | 도메인 클래스에 JPA 애노테이션을 바로 붙인 이유 |

## 실행

```
./gradlew test
```

통합 테스트가 Testcontainers로 MySQL을 띄우므로 Docker가 필요합니다.

## 다음에 할 것

- 동시 주문·동시 취소 해결
- 가상 결제 연동과 결제 상태, 멱등키
- 부하 테스트(k6)로 락 방식별 처리량 비교

## 개발 환경

- Java 21, `./gradlew test`
- 통합 테스트는 Testcontainers(MySQL 8.4)를 쓰므로 Docker가 필요합니다.

### Windows + WSL2 Docker

Docker Engine을 WSL2 Ubuntu에 두고, Windows의 Gradle·IDE에서 TCP로 붙습니다.

1. WSL의 dockerd를 `127.0.0.1`에서만 엽니다. `0.0.0.0`이나 `-H tcp://:2375`로 열면 인증 없이 같은 네트워크에서 Docker를 조작할 수 있으니 쓰지 않습니다.
   ```
   # /etc/systemd/system/docker.service.d/override.conf
   [Service]
   ExecStart=
   ExecStart=/usr/bin/dockerd -H fd:// --containerd=/run/containerd/containerd.sock -H tcp://127.0.0.1:2375
   ```
2. Windows 사용자 환경변수 `DOCKER_HOST=tcp://127.0.0.1:2375`. `localhost`로 쓰면 IPv6(`::1`)로 먼저 붙으려다 실패합니다.
3. WSL은 열린 세션이 없으면 몇 초 뒤 멈추고 포트도 같이 닫힙니다. 테스트할 때는 WSL 터미널을 하나 열어 둡니다.

WSL 안에서 빌드하는 방법도 있지만, IDE에서 테스트를 돌릴 수 없어서 고르지 않았습니다.

CI(GitHub Actions `ubuntu-latest`)에는 Docker가 있어서 따로 설정하지 않습니다.
