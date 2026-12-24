package com.omnistock.support;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Pattern;
import org.hibernate.cfg.JdbcSettings;
import org.hibernate.resource.jdbc.spi.StatementInspector;
import org.springframework.boot.hibernate.autoconfigure.HibernatePropertiesCustomizer;

/**
 * Hibernate가 DB로 보내는 SQL을 기록한다. 스펙 006의 검사 기준(재고 UPDATE 문의 수)에 쓴다.
 * JdbcTemplate으로 보낸 SQL(DbFixture 등)은 잡히지 않는다.
 */
public class SqlRecorder implements StatementInspector, HibernatePropertiesCustomizer {

    private static final Pattern STOCK_UPDATE = Pattern.compile("^update\\s+`?stock`?\\s.*", Pattern.DOTALL);
    private static final Pattern STOCK_SELECT =
            Pattern.compile("^select\\s.*\\sfrom\\s+`?stock`?(\\s.*)?$", Pattern.DOTALL);

    private final List<String> statements = new CopyOnWriteArrayList<>();
    private final AtomicReference<Runnable> beforeNextStockUpdate = new AtomicReference<>();

    @Override
    public void customize(Map<String, Object> hibernateProperties) {
        hibernateProperties.put(JdbcSettings.STATEMENT_INSPECTOR, this);
    }

    @Override
    public String inspect(String sql) {
        String statement = sql.strip().toLowerCase(Locale.ROOT);
        statements.add(statement);

        if (STOCK_UPDATE.matcher(statement).matches()) {
            Runnable action = beforeNextStockUpdate.getAndSet(null);
            if (action != null) {
                action.run();
            }
        }
        return sql;
    }

    public void clear() {
        statements.clear();
        beforeNextStockUpdate.set(null);
    }

    /** 다음 재고 UPDATE 문이 DB로 나가기 직전에 같은 스레드에서 한 번 실행한다. */
    public void beforeNextStockUpdate(Runnable action) {
        beforeNextStockUpdate.set(action);
    }

    /** 실행된 재고 UPDATE 문. 소문자로 바꿔 반환한다. */
    public List<String> stockUpdates() {
        return statements.stream().filter(sql -> STOCK_UPDATE.matcher(sql).matches()).toList();
    }

    /** 실행된 재고 SELECT 문. 소문자로 바꿔 반환한다. */
    public List<String> stockSelects() {
        return statements.stream().filter(sql -> STOCK_SELECT.matcher(sql).matches()).toList();
    }
}
