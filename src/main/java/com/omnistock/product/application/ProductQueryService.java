package com.omnistock.product.application;

import com.omnistock.product.domain.Product;
import com.omnistock.product.domain.ProductStatus;
import com.omnistock.product.infrastructure.ProductRepository;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

@Service
public class ProductQueryService {

    private static final int SEARCH_LIMIT = 50;
    private static final Pattern WHITESPACE = Pattern.compile("\\s+", Pattern.UNICODE_CHARACTER_CLASS);
    private static final char ESCAPE = '!';

    private final ProductRepository productRepository;

    public ProductQueryService(ProductRepository productRepository) {
        this.productRepository = productRepository;
    }

    @Transactional(readOnly = true)
    public Product get(long productId) {
        return productRepository.findById(productId)
                .orElseThrow(() -> new ProductNotFoundException("상품이 존재하지 않습니다. productId=" + productId));
    }

    /** 단종이 아닌 상품 중 띄어 쓴 단어가 모두 이름이나 코드에 있는 것을 찾는다. */
    @Transactional(readOnly = true)
    public List<Product> search(String keyword) {
        return productRepository.findBy(activeAndContainsAll(words(keyword)),
                query -> query.sortBy(Sort.by("name", "id")).limit(SEARCH_LIMIT).all());
    }

    private static List<String> words(String keyword) {
        if (keyword == null) {
            return List.of();
        }

        return WHITESPACE.splitAsStream(keyword)
                .filter(word -> !word.isEmpty())
                .toList();
    }

    private static Specification<Product> activeAndContainsAll(List<String> words) {
        return (product, query, cb) -> {
            List<Predicate> conditions = new ArrayList<>();
            conditions.add(cb.equal(product.get("status"), ProductStatus.ACTIVE));

            for (String word : words) {
                String pattern = "%" + escapeLike(word) + "%";
                conditions.add(cb.or(
                        cb.like(product.get("name"), pattern, ESCAPE),
                        cb.like(product.get("code"), pattern, ESCAPE)));
            }

            return cb.and(conditions.toArray(Predicate[]::new));
        };
    }

    // %와 _를 글자 그대로 찾는다. 이스케이프 문자를 !로 정하면 \도 보통 글자가 된다
    private static String escapeLike(String word) {
        return word.replace("!", "!!").replace("%", "!%").replace("_", "!_");
    }
}
