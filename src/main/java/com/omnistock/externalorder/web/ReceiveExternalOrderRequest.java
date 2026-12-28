package com.omnistock.externalorder.web;

import com.omnistock.externalorder.domain.ExternalOrderLine;
import com.omnistock.externalorder.domain.Mall;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;

public record ReceiveExternalOrderRequest(
        @NotNull Mall mall,
        @NotNull @Pattern(regexp = NOT_BLANK, message = "공백일 수 없습니다") @Size(max = 50) String externalOrderNo,
        @NotEmpty @Size(max = 100) List<@NotNull @Valid Line> lines) {

    // @NotBlank는 전각 공백을 글자로 본다
    private static final String NOT_BLANK = "(?sU).*\\S.*";

    public record Line(
            @Size(max = 50) String itemNo,
            @Size(max = 200) String option,
            @NotNull @Pattern(regexp = NOT_BLANK, message = "공백일 수 없습니다") @Size(max = 200) String itemName,
            @NotNull @Min(1) @Max(10_000) Integer quantity) {
    }

    public List<ExternalOrderLine> toLines() {
        return lines.stream()
                .map(line -> new ExternalOrderLine(line.itemNo(), line.option(), line.itemName(), line.quantity()))
                .toList();
    }
}
