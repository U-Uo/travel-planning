package com.looptrip;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class ApiExceptionHandler {

    public record ApiError(String errorCode, String message) {
    }

    public record ActionError(String errorCode, String message, String reason, String suggestion) { }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiError> badRequest(IllegalArgumentException exception) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(new ApiError("BAD_REQUEST", exception.getMessage()));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiError> invalidBody() {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(new ApiError("BAD_REQUEST", "请求体格式错误"));
    }

    @ExceptionHandler(ModelCallException.class)
    public ResponseEntity<ApiError> modelCallFailed(ModelCallException exception) {
        return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                .body(new ApiError("MODEL_CALL_FAILED", exception.getMessage()));
    }

    @ExceptionHandler(PlanningSessionNotFoundException.class)
    public ResponseEntity<ApiError> sessionNotFound(PlanningSessionNotFoundException exception) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(new ApiError("SESSION_NOT_FOUND", exception.getMessage()));
    }

    @ExceptionHandler(SessionAccessDeniedException.class)
    public ResponseEntity<ApiError> sessionAccessDenied(SessionAccessDeniedException exception) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(new ApiError("SESSION_ACCESS_DENIED", exception.getMessage()));
    }

    @ExceptionHandler(SessionCapacityException.class)
    public ResponseEntity<ActionError> sessionCapacity(SessionCapacityException exception) {
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                .body(new ActionError("SESSION_CAPACITY_REACHED", exception.getMessage(),
                        exception.reason(), exception.suggestion()));
    }
}
