package com.omnistock.product.application;

import com.omnistock.common.persistence.ConstraintViolations;
import com.omnistock.common.persistence.RetryingTransaction;
import com.omnistock.product.domain.Product;
import com.omnistock.product.infrastructure.ProductRepository;
import com.omnistock.stock.infrastructure.StockRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ProductService {

    private static final String CODE_CONSTRAINT = "uk_product_code";

    private final ProductRepository productRepository;
    private final StockRepository stockRepository;
    private final RetryingTransaction transaction;

    public ProductService(
            ProductRepository productRepository, StockRepository stockRepository, RetryingTransaction transaction) {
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
        return transaction.execute(() -> registerOnce(code, name));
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
            if (ConstraintViolations.isViolationOf(e, CODE_CONSTRAINT)) {
                throw new DuplicateProductCodeException("이미 있는 상품코드입니다. code=" + product.code());
            }
            throw e;
        }
    }
}
