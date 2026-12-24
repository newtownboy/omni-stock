package com.omnistock.externalorder.domain;

public enum Mall {
    MALL_A(true),
    MALL_B(true),
    MALL_C(false);

    private final boolean providesItemNo;

    Mall(boolean providesItemNo) {
        this.providesItemNo = providesItemNo;
    }

    public boolean providesItemNo() {
        return providesItemNo;
    }
}
