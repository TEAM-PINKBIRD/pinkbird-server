package com.pinkbird.server.global.apiPayload.handler;

import com.pinkbird.server.global.apiPayload.ApiResponse;
import com.pinkbird.server.global.apiPayload.code.BaseErrorCode;
import com.pinkbird.server.global.apiPayload.code.GeneralErrorCode;
import com.pinkbird.server.global.apiPayload.exception.GeneralException;
import jakarta.validation.ConstraintViolationException;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BindException;
import org.springframework.web.HttpMediaTypeNotAcceptableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/** MVC에서 발생하는 예외를 공통 API 응답으로 변환한다. */
@Slf4j
@RestControllerAdvice
public class GeneralExceptionAdvice {

    /** 도메인에서 명시적으로 지정한 오류 코드와 메시지를 반환한다. */
    @ExceptionHandler(GeneralException.class)
    public ResponseEntity<ApiResponse<?>> handleGeneralException(GeneralException ex) {
        return toResponse(ex.getErrorCode(), List.of(ex.getMessage()));
    }

    /** 요청 DTO의 필드 검증 오류를 반환한다. */
    @ExceptionHandler(BindException.class)
    public ResponseEntity<ApiResponse<?>> handleBindException(BindException ex) {
        List<String> details = ex.getBindingResult().getFieldErrors().stream()
                .map(error -> error.getField() + ": " + error.getDefaultMessage())
                .toList();
        return toResponse(GeneralErrorCode.VALIDATION_ERROR, details);
    }

    /** Bean Validation 위반의 경로와 메시지를 반환한다. */
    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ApiResponse<?>> handleConstraintViolation(ConstraintViolationException ex) {
        List<String> details = ex.getConstraintViolations().stream()
                .map(violation -> violation.getPropertyPath() + ": " + violation.getMessage())
                .toList();
        return toResponse(GeneralErrorCode.VALIDATION_ERROR, details);
    }

    /** MVC 메서드 파라미터 검증 실패를 처리한다. */
    @ExceptionHandler(HandlerMethodValidationException.class)
    public ResponseEntity<ApiResponse<?>> handleMethodValidation(HandlerMethodValidationException ex) {
        if (ex.isForReturnValue()) {
            log.error("응답 값 검증 실패", ex);
            return toResponse(GeneralErrorCode.INTERNAL_SERVER_ERROR, List.of());
        }
        return toResponse(GeneralErrorCode.VALIDATION_ERROR, List.of());
    }

    /** 잘못된 요청 파라미터 타입을 처리한다. */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ApiResponse<?>> handleTypeMismatch(MethodArgumentTypeMismatchException ex) {
        return toResponse(GeneralErrorCode.VALIDATION_ERROR, List.of(ex.getName() + ": 타입이 올바르지 않습니다."));
    }

    /** 필수 파라미터 누락을 처리한다. */
    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ApiResponse<?>> handleMissingParam(MissingServletRequestParameterException ex) {
        return toResponse(GeneralErrorCode.VALIDATION_ERROR, List.of(ex.getParameterName() + ": 필수 파라미터가 누락되었습니다."));
    }

    /** 파싱할 수 없는 JSON 요청을 처리한다. */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiResponse<?>> handleNotReadable(HttpMessageNotReadableException ex) {
        return toResponse(GeneralErrorCode.BAD_REQUEST, List.of("요청 본문(JSON)을 올바르게 작성해 주세요."));
    }

    /** 지원하지 않는 HTTP 메서드를 처리한다. */
    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ApiResponse<?>> handleMethodNotSupported(HttpRequestMethodNotSupportedException ex) {
        return toResponse(GeneralErrorCode.METHOD_NOT_ALLOWED, List.of());
    }

    /** 지원하지 않는 요청 Content-Type을 처리한다. */
    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<ApiResponse<?>> handleMediaTypeNotSupported(HttpMediaTypeNotSupportedException ex) {
        return toResponse(GeneralErrorCode.UNSUPPORTED_MEDIA_TYPE, List.of());
    }

    /** 지원하지 않는 응답 Accept 타입을 처리한다. */
    @ExceptionHandler(HttpMediaTypeNotAcceptableException.class)
    public ResponseEntity<ApiResponse<?>> handleMediaTypeNotAcceptable(HttpMediaTypeNotAcceptableException ex) {
        return toResponse(GeneralErrorCode.NOT_ACCEPTABLE, List.of());
    }

    /** 존재하지 않는 경로 요청을 처리한다. */
    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ApiResponse<?>> handleNoResourceFound(NoResourceFoundException ex) {
        return toResponse(GeneralErrorCode.NOT_FOUND, List.of());
    }

    /** 예상하지 못한 내부 오류는 로그에만 상세 정보를 남긴다. */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<?>> handleException(Exception ex) {
        log.error("Unhandled exception", ex);
        return toResponse(GeneralErrorCode.INTERNAL_SERVER_ERROR, List.of());
    }

    /** HTTP 상태 코드와 응답 본문의 코드를 하나의 BaseErrorCode로 결정한다. */
    private ResponseEntity<ApiResponse<?>> toResponse(BaseErrorCode code, List<String> details) {
        return ResponseEntity.status(code.getHttpStatus())
                .contentType(MediaType.APPLICATION_JSON)
                .body(ApiResponse.onFailure(code, details));
    }
}
