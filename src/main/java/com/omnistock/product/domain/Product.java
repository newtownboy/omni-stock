package com.omnistock.product.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.regex.Pattern;

@Entity
@Table(name = "product")
public class Product {

    private static final Pattern CODE = Pattern.compile("[A-Z0-9-]{1,30}");
    private static final int NAME_MAX_LENGTH = 100;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String code;

    private String name;

    @Enumerated(EnumType.STRING)
    private ProductStatus status;

    protected Product() {

    }

    public Product(String code, String name) {
        if (code == null || !CODE.matcher(code).matches()) {
            throw new IllegalArgumentException("상품코드는 영문 대문자, 숫자, 하이픈으로 1~30자여야 합니다. 요청=" + code);
        }

        String strippedName = name == null ? "" : name.strip();
        if (strippedName.isEmpty() || strippedName.length() > NAME_MAX_LENGTH) {
            throw new IllegalArgumentException("상품명은 앞뒤 공백을 빼고 1~100자여야 합니다. 길이=" + strippedName.length());
        }

        this.code = code;
        this.name = strippedName;
        this.status = ProductStatus.ACTIVE;
    }

    public void discontinue() {
        this.status = ProductStatus.DISCONTINUED;
    }

    public Long id() {
        return id;
    }

    public String code() {
        return code;
    }

    public String name() {
        return name;
    }

    public ProductStatus status() {
        return status;
    }
}
