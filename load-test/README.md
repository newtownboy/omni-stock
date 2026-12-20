# 부하 테스트 (k6)

인기 상품 하나에 주문이 몰릴 때 재고 락 방식별로 처리량과 지연이 어떻게 다른지 재려고 만든 폴더입니다.
같은 시간에 다른 상품의 재고 조회도 보내서, 인기 상품의 락 경합이 다른 조회까지 느리게 만드는지도 봅니다.

## 실행 환경

- 앱: Windows에서 jar로 실행 (`local` 프로필)
- MySQL: WSL2 Docker에서 `compose.yaml`로 실행, 포트는 `127.0.0.1:3306`에만 엽니다
- k6: Windows용 바이너리 (`winget install GrafanaLabs.k6`)

k6를 Windows에 둔 이유: 앱과 같은 쪽에 있어서 `localhost:8080`을 바로 부를 수 있습니다.
WSL 컨테이너의 `grafana/k6`로 Windows 앱을 부르려면 앱 포트를 루프백 밖으로 열어야 할 수 있어서 쓰지 않았습니다.

## 실행 방법

아래 명령은 모두 저장소 루트에서 실행합니다. WSL은 세션이 없으면 멈추니 테스트하는 동안 띄워 둡니다.

```powershell
wsl -e sleep infinity
```

1. MySQL 실행

```powershell
wsl -e bash -c "cd load-test && docker compose up -d --wait"
```

2. 앱 실행 (처음 뜰 때 Flyway가 테이블을 만듭니다)

```powershell
./gradlew bootJar
java -Xms512m -Xmx512m -jar build/libs/omni-stock-0.0.1-SNAPSHOT.jar --spring.profiles.active=local
```

3. 시드 (실행할 때마다 처음 상태로 되돌립니다)

```powershell
wsl -e bash -c "cd load-test && docker compose exec -T mysql mysql -uomni -pomni omnistock < seed.sql"
```

4. k6 실행

```powershell
k6 run -e PROFILE=smoke load-test/stock-contention.js
```

5. 정합성 확인 (`consistent`가 1이어야 합니다)

```powershell
wsl -e bash -c "cd load-test && docker compose exec -T mysql mysql -uomni -pomni omnistock < check.sql"
```

## 시나리오

- 시드: 상품 1(인기 상품) 재고 100,000개, 상품 2~101 재고 각 1,000개
- A `hot_orders`: 상품 1에 1개짜리 주문을 일정 속도로 보냅니다 (`constant-arrival-rate`)
- B `other_reads`: 같은 시간에 상품 2~101 중 하나의 `GET /stocks/{productId}`를 일정 속도로 보냅니다

`constant-arrival-rate`는 응답이 느려져도 초당 요청 수를 유지합니다. 응답을 기다렸다가 다음 요청을 보내는 방식은 서버가 느려지면 요청도 같이 줄어서 지연이 가려집니다.
VU가 모자라 못 보낸 요청은 `dropped_iterations`로 나옵니다.

도착 속도, 지속 시간, VU 수는 스크립트의 `PROFILES`에 고정합니다. 조건을 바꿀 때는 기존 프로필을 고치지 않고 새 프로필을 추가합니다.

## 측정 조건

모든 프로그램을 PC 한 대에서 같이 돌립니다. 숫자는 이 PC에서 방식끼리 비교하는 용도로만 씁니다.

- CPU: Ryzen 5 3500U, 4코어 8스레드
- 메모리: 5.9GB (WSL2에 2.8GB 할당)
- 앱: Java 21, 힙 512MB 고정, HikariCP 최대 풀 10개
- MySQL: 8.4, REPEATABLE READ, `innodb_lock_wait_timeout` 50초, `max_connections` 151, 버퍼 풀 128MB
- k6: v2.4.0
- 데이터: 재고 101행, 주문은 매번 비우고 시작
- 재고 락: 비관적 락 (`SELECT ... FOR UPDATE`, 스펙 004)

## 결과

### smoke (2026-12-20, 비관적 락)

환경과 스크립트가 도는지만 본 실행입니다. 측정값으로 쓰지 않습니다.

- 조건: 30초, 주문 20/s, 조회 20/s
- 주문: 201 601건, 409 0건, 그 밖 0건
- 조회: 200 600건, 그 밖 0건, `dropped_iterations` 없음
- 지연: 주문 p95 160.9ms, p99 652.7ms / 조회 p95 25.8ms, p99 146.0ms
- 정합성: 남은 재고 99,399 + 판매 601 = 100,000
