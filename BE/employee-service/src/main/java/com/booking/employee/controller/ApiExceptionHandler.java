package com.booking.employee.controller;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

@RestControllerAdvice
@org.springframework.core.annotation.Order(0)
public class ApiExceptionHandler {
    @ExceptionHandler(DataIntegrityViolationException.class)
    ProblemDetail duplicate(DataIntegrityViolationException failure) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, "Mã, email hoặc số điện thoại đã tồn tại hoặc dữ liệu đang được sử dụng.");
    }

    @ExceptionHandler(PessimisticLockingFailureException.class)
    ProblemDetail concurrentUpdate(PessimisticLockingFailureException failure) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, "Dữ liệu vừa được thay đổi. Vui lòng tải lại và thử lại.");
    }
}
