package com.anam3.common;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    private final com.anam3.ops.ErrorLogService errorLog;

    public GlobalExceptionHandler(com.anam3.ops.ErrorLogService errorLog) {
        this.errorLog = errorLog;
    }

    @ExceptionHandler(ApiException.class)
    public ResponseEntity<ErrorResponse> handleApi(ApiException e) {
        return ResponseEntity.status(e.getStatus()).body(new ErrorResponse(e.getCode(), e.getMessage()));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleValidation(MethodArgumentNotValidException e) {
        String message = e.getBindingResult().getFieldErrors().stream()
                .findFirst()
                .map(FieldError::getDefaultMessage)
                .orElse("입력값을 확인해 주세요");
        return ResponseEntity.badRequest().body(new ErrorResponse("VALIDATION_FAILED", message));
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class})
    public ResponseEntity<ErrorResponse> handleUnreadable(Exception e) {
        return ResponseEntity.badRequest().body(new ErrorResponse("BAD_REQUEST", "요청 형식이 올바르지 않아요"));
    }

    /** 잠금 대기가 길어짐 (같은 3교시에 참여가 몰릴 때) */
    @ExceptionHandler({CannotAcquireLockException.class, PessimisticLockingFailureException.class})
    public ResponseEntity<ErrorResponse> handleBusy(Exception e) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(new ErrorResponse("BUSY", "요청이 몰렸어요. 잠시 후 다시 시도해 주세요"));
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ErrorResponse> handleMethod(HttpRequestMethodNotSupportedException e) {
        return ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED)
                .body(new ErrorResponse("METHOD_NOT_ALLOWED", "지원하지 않는 요청이에요"));
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ErrorResponse> handleNoResource(NoResourceFoundException e) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(new ErrorResponse("NOT_FOUND", "찾을 수 없어요"));
    }

    /**
     * 화면이 먼저 연결을 끊음 (실시간 연결을 닫거나 앱을 내림 · 응답을 다 받기 전에 다른 화면으로).
     * 오류가 아니라 흔한 일이라 기록하지 않는다 — 응답을 쓸 곳도 없다
     */
    @ExceptionHandler(org.springframework.web.context.request.async.AsyncRequestNotUsableException.class)
    public void handleClientGone(Exception e) {
        log.debug("화면이 연결을 끊었습니다: {}", e.getMessage());
    }

    /** 그 밖의 예상 못 한 오류: 화면에 빈 오류가 뜨지 않게 같은 모양으로 (자세한 건 로그에) */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleUnexpected(Exception e, jakarta.servlet.http.HttpServletRequest request) {
        // 스프링이 상태 코드를 정해 둔 오류(빠진 요청 값 등)는 그 코드 그대로
        if (e instanceof org.springframework.web.ErrorResponse spring && !spring.getStatusCode().is5xxServerError()) {
            return ResponseEntity.status(spring.getStatusCode())
                    .body(new ErrorResponse("BAD_REQUEST", "요청을 처리하지 못했어요. 다시 시도해 주세요"));
        }
        if (isClientGone(e)) {
            log.debug("화면이 연결을 끊었습니다: {}", e.getMessage());
            return null;
        }
        log.error("처리하지 못한 오류", e);
        errorLog.recordServer(e, request.getMethod() + " " + request.getRequestURI());
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(new ErrorResponse("INTERNAL", "문제가 생겼어요. 잠시 후 다시 시도해 주세요"));
    }

    /** 연결이 끊긴 것 (Broken pipe · Connection reset · 톰캣 ClientAbortException) */
    public static boolean isClientGone(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause() == t ? null : t.getCause()) {
            String name = t.getClass().getSimpleName();
            String message = t.getMessage() == null ? "" : t.getMessage();
            if (name.equals("ClientAbortException") || name.equals("AsyncRequestNotUsableException")
                    || message.contains("Broken pipe") || message.contains("Connection reset")) {
                return true;
            }
        }
        return false;
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ErrorResponse> handleConflict(DataIntegrityViolationException e) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(new ErrorResponse("CONFLICT", "다른 요청과 겹쳤어요. 잠시 후 다시 시도해 주세요"));
    }
}
