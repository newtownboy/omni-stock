# omni-stock

POS·자사몰·외부몰이 하나의 재고를 함께 쓰는 멀티 채널 통합 재고·주문 플랫폼.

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
