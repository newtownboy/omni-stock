package com.omnistock.product.application;

import com.omnistock.product.domain.Product;
import com.omnistock.product.infrastructure.ProductRepository;
import com.omnistock.stock.infrastructure.StockRepository;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ProductService {

    private static final String CODE_CONSTRAINT = "uk_product_code";

    private final ProductRepository productRepository;
    private final StockRepository stockRepository;

    public ProductService(ProductRepository productRepository, StockRepository stockRepository) {
        this.productRepository = productRepository;
        this.stockRepository = stockRepository;
    }

    /** 상품과 재고 0을 같이 만든다. 코드 중복은 미리 조회하지 않고 유니크 제약으로 막는다. */
    @Transactional
    public Product register(String code, String name) {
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

    // MySQL은 제약 이름을 "product.uk_product_code"처럼 테이블 이름과 함께 준다
    private static boolean isDuplicateCode(DataIntegrityViolationException e) {
        return e.getCause() instanceof ConstraintViolationException violation
                && violation.getConstraintName() != null
                && violation.getConstraintName().endsWith(CODE_CONSTRAINT);
    }
}
