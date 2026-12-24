package com.omnistock.product.application;

import com.omnistock.product.domain.Product;
import com.omnistock.product.infrastructure.ProductRepository;
import com.omnistock.stock.infrastructure.StockRepository;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.core.retry.RetryPolicy;
import org.springframework.core.retry.RetryTemplate;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.SQLException;
import java.time.Duration;

@Service
public class ProductService {

    private static final String CODE_CONSTRAINT = "uk_product_code";
    private static final int MYSQL_DEADLOCK = 1213;

    private final ProductRepository productRepository;
    private final StockRepository stockRepository;
    private final TransactionTemplate transaction;
    private final RetryTemplate retryOnDeadlock = new RetryTemplate(RetryPolicy.builder()
            .predicate(ProductService::isDeadlock)
            .maxRetries(3)
            .delay(Duration.ofMillis(10))
            .jitter(Duration.ofMillis(10))
            .build());

    public ProductService(
            ProductRepository productRepository, StockRepository stockRepository, TransactionTemplate transaction) {
        this.productRepository = productRepository;
        this.stockRepository = stockRepository;
        this.transaction = transaction;
    }

    /**
     * 상품과 재고 0을 같이 만든다. 코드 중복은 미리 조회하지 않고 유니크 제약으로 막는다.
     * 데드락이 나면 새 트랜잭션에서 다시 시도한다. 바깥 트랜잭션에 묶이면 다시 시도할 수 없어서 NEVER로 막는다.
     */
    @Transactional(propagation = Propagation.NEVER)
    public Product register(String code, String name) {
        return retryOnDeadlock.invoke(() -> transaction.execute(status -> registerOnce(code, name)));
    }

    private Product registerOnce(String code, String name) {
        Product product = save(new Product(code, name));
        stockRepository.insertEmpty(product.id());

        return product;
    }

    @Transactional
    public Product discontinue(long productId) {
        Product product = productRepository.findById(productId)
                .orElseThrow(() -> new ProductNotFoundException("상품이 존재하지 않습니다. productId=" + productId));

        product.discontinue();

        return product;
    }

    private Product save(Product product) {
        try {
            return productRepository.saveAndFlush(product);
        } catch (DataIntegrityViolationException e) {
            if (isDuplicateCode(e)) {
                throw new DuplicateProductCodeException("이미 있는 상품코드입니다. code=" + product.code());
            }
            throw e;
        }
    }

    private static boolean isDeadlock(Throwable e) {
        return NestedExceptionUtils.getMostSpecificCause(e) instanceof SQLException cause
                && cause.getErrorCode() == MYSQL_DEADLOCK;
    }

    // MySQL은 제약 이름을 "product.uk_product_code"처럼 테이블 이름과 함께 준다
    private static boolean isDuplicateCode(DataIntegrityViolationException e) {
        return e.getCause() instanceof ConstraintViolationException violation
                && violation.getConstraintName() != null
                && violation.getConstraintName().endsWith(CODE_CONSTRAINT);
    }
}
