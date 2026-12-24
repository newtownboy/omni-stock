package com.omnistock.product.web;

import com.omnistock.product.application.ProductQueryService;
import com.omnistock.product.application.ProductService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/products")
public class ProductController {

    private final ProductService productService;
    private final ProductQueryService productQueryService;

    public ProductController(ProductService productService, ProductQueryService productQueryService) {
        this.productService = productService;
        this.productQueryService = productQueryService;
    }

    @PostMapping
    public ResponseEntity<ProductResponse> register(@Valid @RequestBody RegisterProductRequest request) {
        ProductResponse response = ProductResponse.from(productService.register(request.code(), request.name()));

        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping
    public List<ProductResponse> search(@RequestParam(required = false) @Size(max = 100) String keyword) {
        return productQueryService.search(keyword).stream()
                .map(ProductResponse::from)
                .toList();
    }

    @GetMapping("/{productId}")
    public ProductResponse get(@PathVariable Long productId) {
        return ProductResponse.from(productQueryService.get(productId));
    }

    @PostMapping("/{productId}/discontinue")
    public ProductResponse discontinue(@PathVariable Long productId) {
        return ProductResponse.from(productService.discontinue(productId));
    }
}
