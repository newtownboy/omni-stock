package com.omnistock.externalorder.web;

import com.omnistock.externalorder.application.ExternalOrderQueryService;
import com.omnistock.externalorder.application.ExternalOrderService;
import com.omnistock.externalorder.application.ReceivedExternalOrder;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/external-orders")
public class ExternalOrderController {

    private final ExternalOrderService externalOrderService;
    private final ExternalOrderQueryService externalOrderQueryService;

    public ExternalOrderController(ExternalOrderService service, ExternalOrderQueryService queryService) {
        this.externalOrderService = service;
        this.externalOrderQueryService = queryService;
    }

    @PostMapping
    public ResponseEntity<ReceiveExternalOrderResponse> receive(
            @Valid @RequestBody ReceiveExternalOrderRequest request) {
        ReceivedExternalOrder received = externalOrderService.receive(
                request.mall(), request.externalOrderNo(), request.toLines());

        return ResponseEntity.status(received.created() ? HttpStatus.CREATED : HttpStatus.OK)
                .body(ReceiveExternalOrderResponse.from(received.order()));
    }

    @GetMapping("/{externalOrderId}")
    public ExternalOrderResponse get(@PathVariable Long externalOrderId) {
        return ExternalOrderResponse.from(externalOrderQueryService.get(externalOrderId));
    }
}
