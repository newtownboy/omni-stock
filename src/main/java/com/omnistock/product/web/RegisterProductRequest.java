package com.omnistock.product.web;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record RegisterProductRequest(
        @NotNull
        @Pattern(regexp = "[A-Z0-9-]{1,30}", message = "영문 대문자, 숫자, 하이픈으로 1~30자여야 합니다")
        String code,

        // @NotBlank는 전각 공백을 글자로 본다
        @NotNull
        @Pattern(regexp = "(?sU).*\\S.*", message = "공백일 수 없습니다")
        @Size(max = 100)
        String name) {
}
