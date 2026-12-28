package com.omnistock.externalorder.application;

import com.omnistock.externalorder.domain.ExternalOrder;

/** @param created 이번에 새로 저장했으면 true, 이미 있던 주문이면 false */
public record ReceivedExternalOrder(ExternalOrder order, boolean created) {
}
