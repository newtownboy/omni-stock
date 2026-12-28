package com.omnistock.common.web;

import com.omnistock.externalorder.application.ExternalOrderMismatchException;
import com.omnistock.externalorder.application.ExternalOrderNotFoundException;
import com.omnistock.externalorder.domain.InvalidExternalOrderException;
import com.omnistock.order.application.OrderNotFoundException;
import com.omnistock.order.domain.InvalidOrderException;
import com.omnistock.product.application.DuplicateProductCodeException;
import com.omnistock.product.application.ProductNotFoundException;
import com.omnistock.stock.application.StockConflictException;
import com.omnistock.stock.application.StockNotFoundException;
import com.omnistock.stock.domain.InsufficientStockException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import java.util.List;
import java.util.NoSuchElementException;

@RestControllerAdvice
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    @ExceptionHandler(value = {InvalidOrderException.class, InvalidExternalOrderException.class})
    public ProblemDetail handleInvalidOrder(IllegalArgumentException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, ex.getMessage());
    }

    @ExceptionHandler(value = {
            OrderNotFoundException.class, StockNotFoundException.class, ProductNotFoundException.class,
            ExternalOrderNotFoundException.class})
    public ProblemDetail handleNotFound(NoSuchElementException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, ex.getMessage());
    }

    @ExceptionHandler(value = InsufficientStockException.class)
    public ProblemDetail handleInsufficientStock(InsufficientStockException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, "재고가 부족합니다.");
    }

    @ExceptionHandler(value = DuplicateProductCodeException.class)
    public ProblemDetail handleDuplicateProductCode(DuplicateProductCodeException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, "이미 있는 상품코드입니다.");
    }

    @ExceptionHandler(value = ExternalOrderMismatchException.class)
    public ProblemDetail handleExternalOrderMismatch(ExternalOrderMismatchException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, "같은 주문번호로 내용이 다른 주문이 이미 있습니다.");
    }

    @ExceptionHandler(value = StockConflictException.class)
    public ProblemDetail handleStockConflict(StockConflictException ex) {
        return ProblemDetail.forStatusAndDetail(
                HttpStatus.SERVICE_UNAVAILABLE, "주문이 몰려 처리하지 못했습니다. 잠시 후 다시 시도해 주세요.");
    }

    @ExceptionHandler(Exception.class)
    public ProblemDetail handleUnexpected(Exception ex) {
        log.error("처리하지 못한 예외", ex);

        return ProblemDetail.forStatusAndDetail(HttpStatus.INTERNAL_SERVER_ERROR, "서버 오류가 발생했습니다.");
    }

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        ProblemDetail problemDetail = ProblemDetail.forStatusAndDetail(status, "요청 값이 올바르지 않습니다.");

        List<FieldErrorDetail> errors = ex.getBindingResult().getFieldErrors().stream()
                .map(fieldError -> new FieldErrorDetail(fieldError.getField(), fieldError.getDefaultMessage()))
                .toList();
        problemDetail.setProperty("errors", errors);

        return handleExceptionInternal(ex, problemDetail, headers, status, request);
    }

    public record FieldErrorDetail(String field, String message) {
    }
}
