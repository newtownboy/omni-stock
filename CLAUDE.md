# 기술 규칙

- 도메인 패키지(`com.omnistock.**.domain`)는 Spring에 의존하지 않는다.
- 테스트 없이 구현하지 않는다. 실패하는 테스트를 먼저 쓴다.
- 커밋 메시지는 Conventional Commits를 따른다 (`feat:`, `fix:`, `test:`, `chore:` ...).
- 빌드·테스트: `./gradlew test`
