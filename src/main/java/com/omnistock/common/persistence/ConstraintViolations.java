package com.omnistock.common.persistence;

import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;

public final class ConstraintViolations {

    private ConstraintViolations() {
    }

    // MySQL은 제약 이름을 "product.uk_product_code"처럼 테이블 이름과 함께 준다
    public static boolean isViolationOf(DataIntegrityViolationException e, String constraintName) {
        return e.getCause() instanceof ConstraintViolationException violation
                && violation.getConstraintName() != null
                && violation.getConstraintName().endsWith(constraintName);
    }
}
