package com.xuelian.edumate.common;

import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Lazy;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BindException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.time.LocalDateTime;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);
    private final AuditService auditService;

    public GlobalExceptionHandler(@Lazy AuditService auditService) {
        this.auditService = auditService;
    }

    @ExceptionHandler(BizException.class)
    public ResponseEntity<ApiResult> handleBiz(BizException e) {
        if (e.status().is5xxServerError()) {
            log.warn("业务异常 {} {}", e.errorCode(), e.getMessage());
        }
        return ResponseEntity.status(e.status())
                .body(ApiResult.fail(e.errorCode(), e.getMessage(), e.status().value()));
    }

    @ExceptionHandler({MethodArgumentNotValidException.class, BindException.class})
    public ResponseEntity<ApiResult> handleValidation(BindException e) {
        String message = e.getBindingResult().getFieldErrors().stream()
                .findFirst()
                .map(err -> err.getField() + " " + err.getDefaultMessage())
                .orElse("参数校验失败");
        return badRequest("E-PARAM-001", message);
    }

    @ExceptionHandler({HttpMessageNotReadableException.class,
            MissingServletRequestParameterException.class,
            MethodArgumentTypeMismatchException.class,
            IllegalArgumentException.class})
    public ResponseEntity<ApiResult> handleBadRequest(Exception e) {
        return badRequest("E-PARAM-002", "请求参数不合法：" + rootMessage(e));
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ApiResult> handleTooLarge(MaxUploadSizeExceededException e) {
        return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE)
                .body(ApiResult.fail("E-ETL-003", "上传文件超过大小限制", 413));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResult> handleOther(Exception e, HttpServletRequest request) {
        log.error("未处理异常 {} {}: {}", request.getMethod(), request.getRequestURI(), e.getMessage(), e);
        try {
            auditService.log("SYSTEM_ERROR", request.getRequestURI(), truncate(e.getClass().getSimpleName() + ": " + e.getMessage()));
        } catch (Exception ignored) {
            // 审计失败不影响主流程
        }
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(ApiResult.fail(ErrorCodes.SYS_ERROR, "服务暂时不可用，请稍后重试", 500));
    }

    /** 接口路径不存在时回 404，避免前端写错地址时日志里出现一整段 500 堆栈。 */
    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ApiResult> handleNoResource(NoResourceFoundException e, HttpServletRequest request) {
        log.warn("路径不存在 {} {}: {}", request.getMethod(), request.getRequestURI(), e.getMessage());
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(ApiResult.fail("E-NOT-FOUND", "接口不存在：" + request.getRequestURI(), 404));
    }

    private ResponseEntity<ApiResult> badRequest(String code, String message) {
        return ResponseEntity.badRequest().body(ApiResult.fail(code, message, 400));
    }

    private static String rootMessage(Throwable e) {
        Throwable t = e;
        while (t.getCause() != null && t.getCause() != t) {
            t = t.getCause();
        }
        return t.getMessage() == null ? e.getClass().getSimpleName() : t.getMessage();
    }

    static String truncate(String text) {
        if (text == null) {
            return null;
        }
        return text.length() > 950 ? text.substring(0, 950) + "..." : text;
    }

    static LocalDateTime now() {
        return LocalDateTime.now();
    }
}
