package com.omnistock.stock.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.omnistock.OmniStockApplication;
import com.omnistock.order.application.OrderService;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.context.TypeExcludeFilter;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.type.classreading.MetadataReader;
import org.springframework.core.type.classreading.MetadataReaderFactory;

/**
 * 스펙: docs/specs/006-stock-lock-strategy.md (LOCK-10)
 * 앱 전체를 DB 접속 없이 띄운다. 올바른 설정으로 뜨는 것을 같이 확인해서, 실패 원인이 이 설정뿐임을 보인다.
 */
class StockLockSettingsTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withInitializer(new ConfigDataApplicationContextInitializer())
            .withInitializer(context -> context.getBeanFactory()
                    .registerSingleton("testConfigurationExcludeFilter", new TestConfigurationExcludeFilter()))
            .withUserConfiguration(OmniStockApplication.class)
            .withPropertyValues(
                    // 접속할 수 없는 주소. 시작할 때 DB에 접속하는 기능을 모두 끈다.
                    "spring.datasource.url=jdbc:mysql://127.0.0.1:1/none",
                    "spring.flyway.enabled=false",
                    "spring.sql.init.mode=never",
                    "spring.jpa.hibernate.ddl-auto=none",
                    "spring.jpa.properties.hibernate.boot.allow_jdbc_metadata_access=false",
                    "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.MySQLDialect");

    @Test
    @DisplayName("LOCK-10: 설정을 넣지 않으면 기본값으로 앱이 뜬다")
    void startWithDefaults() {
        runner.run(context -> assertThat(context).hasNotFailed().hasSingleBean(OrderService.class));
    }

    @ParameterizedTest(name = "strategy = {0}")
    @ValueSource(strings = {"pessimistic", "conditional", "optimistic"})
    @DisplayName("LOCK-10: 있는 방식 이름과 1 이상인 시도 횟수를 넣으면 앱이 뜬다")
    void startWithValidSettings(String strategy) {
        runner.withPropertyValues(
                        "omni-stock.stock-lock.strategy=" + strategy,
                        "omni-stock.stock-lock.max-attempts=1")
                .run(context -> assertThat(context).hasNotFailed().hasSingleBean(OrderService.class));
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "omni-stock.stock-lock.strategy=unknown",
            "omni-stock.stock-lock.max-attempts=0",
            "omni-stock.stock-lock.max-attempts=-1"
    })
    @DisplayName("LOCK-10: 없는 방식 이름이나 1보다 작은 시도 횟수를 넣으면 앱이 뜨지 않는다")
    void failToStartWithInvalidSettings(String property) {
        runner.withPropertyValues(property).run(context -> {
            assertThat(context).hasFailed();

            List<Throwable> causes = causeChain(context.getStartupFailure());
            assertThat(causes).noneMatch(SQLException.class::isInstance);
            assertThat(causes)
                    .as("실패 메시지에 문제의 설정이 나온다")
                    .anyMatch(cause -> String.valueOf(cause.getMessage()).contains("stock-lock"));
        });
    }

    private static List<Throwable> causeChain(Throwable failure) {
        List<Throwable> causes = new ArrayList<>();
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            causes.add(cause);
        }
        return causes;
    }

    /** ApplicationContextRunner에는 @SpringBootTest의 스캔 제외가 없어서 테스트용 설정(Testcontainers)까지 뜬다. 직접 뺀다. */
    static class TestConfigurationExcludeFilter extends TypeExcludeFilter {

        @Override
        public boolean match(MetadataReader metadataReader, MetadataReaderFactory metadataReaderFactory) {
            return metadataReader.getAnnotationMetadata().isAnnotated(TestConfiguration.class.getName());
        }

        @Override
        public boolean equals(Object obj) {
            return obj != null && getClass() == obj.getClass();
        }

        @Override
        public int hashCode() {
            return getClass().hashCode();
        }
    }
}
