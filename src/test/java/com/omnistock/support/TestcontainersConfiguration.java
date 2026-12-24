package com.omnistock.support;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.mysql.MySQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * 스프링 컨텍스트가 여러 개여도 MySQL은 하나만 띄워 같이 쓴다. 테스트마다 DB를 비우고, 테스트는 하나씩 돈다.
 * 컨텍스트가 닫히면 컨테이너도 멈추므로 @DirtiesContext를 쓰지 않는다.
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfiguration {

    private static final MySQLContainer MYSQL = new MySQLContainer(DockerImageName.parse("mysql:8.4"));

    @Bean
    @ServiceConnection
    MySQLContainer mysqlContainer() {
        return MYSQL;
    }
}
