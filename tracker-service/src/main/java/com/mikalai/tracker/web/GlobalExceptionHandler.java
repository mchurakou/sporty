package com.mikalai.tracker.web;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Central error handling. Client-input errors map to {@code 400} with a structured
 * body; framework exceptions keep their specific statuses (404/405/415/...) via
 * {@link ResponseEntityExceptionHandler}; and any other uncaught exception becomes a
 * uniform {@code 500} carrying a {@code traceId} for log correlation — without
 * leaking stack traces or internals to the caller.
 */
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

  private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

  @Override
  protected ResponseEntity<Object> handleMethodArgumentNotValid(
      MethodArgumentNotValidException ex,
      HttpHeaders headers,
      HttpStatusCode status,
      WebRequest request) {
    Map<String, String> fieldErrors = new HashMap<>();
    for (FieldError fieldError : ex.getBindingResult().getFieldErrors()) {
      fieldErrors.put(fieldError.getField(), fieldError.getDefaultMessage());
    }
    log.warn("Validation failed: {}", fieldErrors);
    return ResponseEntity.badRequest()
        .body(Map.of("error", "validation_failed", "fields", fieldErrors));
  }

  @Override
  protected ResponseEntity<Object> handleHttpMessageNotReadable(
      HttpMessageNotReadableException ex,
      HttpHeaders headers,
      HttpStatusCode status,
      WebRequest request) {
    log.warn("Malformed request body: {}", ex.getMessage());
    Map<String, String> body =
        Map.of("error", "malformed_request", "message", "Request body is missing or invalid");
    return ResponseEntity.badRequest().body(body);
  }

  /** Catch-all for anything not handled above: a uniform 500 with a correlation id. */
  @ExceptionHandler(Exception.class)
  public ResponseEntity<Object> handleUnexpected(Exception ex) {
    String traceId = UUID.randomUUID().toString();
    log.error("Unhandled exception [traceId={}]", traceId, ex);
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("error", "internal_error");
    body.put("message", "An unexpected error occurred");
    body.put("traceId", traceId);
    return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(body);
  }
}
