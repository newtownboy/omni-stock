package com.omnistock.externalorder.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

/** 상품번호와 옵션은 없으면 빈 문자열이다. */
@Embeddable
public record ExternalOrderLine(
        String itemNo,
        @Column(name = "option_name") String option,
        String itemName,
        int quantity) {

    private static final int ITEM_NO_MAX_LENGTH = 50;
    private static final int OPTION_MAX_LENGTH = 200;
    private static final int ITEM_NAME_MAX_LENGTH = 200;
    private static final int MAX_QUANTITY = 10_000;

    public ExternalOrderLine {
        itemNo = stripToEmpty(itemNo);
        option = stripToEmpty(option);
        itemName = stripToEmpty(itemName);

        if (itemName.isEmpty() || itemName.length() > ITEM_NAME_MAX_LENGTH) {
            throw new InvalidExternalOrderException("상품명은 1~200자여야 합니다. 길이=" + itemName.length());
        }
        if (itemNo.length() > ITEM_NO_MAX_LENGTH) {
            throw new InvalidExternalOrderException("상품번호는 50자 이하여야 합니다. 길이=" + itemNo.length());
        }
        if (option.length() > OPTION_MAX_LENGTH) {
            throw new InvalidExternalOrderException("옵션은 200자 이하여야 합니다. 길이=" + option.length());
        }
        if (quantity < 1 || quantity > MAX_QUANTITY) {
            throw new InvalidExternalOrderException("수량은 1~10,000이어야 합니다. 요청=" + quantity);
        }
    }

    static String stripToEmpty(String value) {
        return value == null ? "" : value.strip();
    }
}
