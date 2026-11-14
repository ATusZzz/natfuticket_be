package nhom03.natfuticket.exception;

import jakarta.servlet.http.HttpServletRequest;

import lombok.extern.slf4j.Slf4j;

import nhom03.natfuticket.controller.*;
import nhom03.natfuticket.dto.response.ErrorResponse;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.ServletRequestBindingException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import java.time.Instant;

// Reuse all existing handlers, scope additional mappings to the new controllers.
@Slf4j
@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(
        assignableTypes = {
            AdminUserController.class,
            AdminEventController.class,
            AdminSettingsController.class,
            AdminBannerController.class,
            AdminTransactionController.class,
            AdminReportController.class,
            BannerController.class,
            BannerImageController.class,
            PlatformConfigController.class
        })
public class AdminExceptionHandler extends GlobalExceptionHandler {
    @ExceptionHandler({
        ServletRequestBindingException.class,
        HandlerMethodValidationException.class
    })
    public ResponseEntity<ErrorResponse> missingParameter(
            Exception ex, HttpServletRequest request) {
        return error(HttpStatus.BAD_REQUEST, "Tham số yêu cầu thiếu hoặc không hợp lệ.", request);
    }

    @Override
    @ExceptionHandler({
        org.springframework.web.multipart.MultipartException.class,
        org.springframework.web.multipart.support.MissingServletRequestPartException.class,
        HttpMediaTypeNotSupportedException.class
    })
    public ResponseEntity<ErrorResponse> handleUploadRequest(
            Exception ex, HttpServletRequest request) {
        if (ex instanceof MaxUploadSizeExceededException) {
            return error(HttpStatus.PAYLOAD_TOO_LARGE, "Dung lượng ảnh tối đa 5 MB.", request);
        }
        if (ex instanceof HttpMediaTypeNotSupportedException) {
            return error(
                    HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                    "Định dạng nội dung yêu cầu không được hỗ trợ.",
                    request);
        }
        return error(
                HttpStatus.BAD_REQUEST, "Dữ liệu tải lên không hợp lệ hoặc thiếu ảnh.", request);
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ErrorResponse> unsupportedMethod(
            Exception ex, HttpServletRequest request) {
        return error(
                HttpStatus.METHOD_NOT_ALLOWED, "Phương thức yêu cầu không được hỗ trợ.", request);
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ErrorResponse> badParameter(
            MethodArgumentTypeMismatchException ex, HttpServletRequest request) {
        return error(
                HttpStatus.BAD_REQUEST, "Tham số không đúng định dạng: " + ex.getName(), request);
    }

    @ExceptionHandler({
        OptimisticLockingFailureException.class,
        DataIntegrityViolationException.class
    })
    public ResponseEntity<ErrorResponse> conflict(Exception ex, HttpServletRequest request) {
        return error(
                HttpStatus.CONFLICT,
                "Dữ liệu đã thay đổi hoặc không còn thỏa điều kiện. Vui lòng tải lại.",
                request);
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ErrorResponse> forbidden(
            AccessDeniedException ex, HttpServletRequest request) {
        return error(HttpStatus.FORBIDDEN, "Bạn không có quyền thực hiện thao tác này.", request);
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ErrorResponse> uploadTooLarge(
            MaxUploadSizeExceededException ex, HttpServletRequest request) {
        return error(HttpStatus.PAYLOAD_TOO_LARGE, "Dung lượng ảnh tối đa 5 MB.", request);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> unexpected(Exception ex, HttpServletRequest request) {
        log.error("Admin error {} at {}", ex.getClass().getSimpleName(), request.getRequestURI());
        return error(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "Không thể xử lý yêu cầu. Vui lòng thử lại sau.",
                request);
    }

    private ResponseEntity<ErrorResponse> error(
            HttpStatus status, String message, HttpServletRequest request) {
        return ResponseEntity.status(status)
                .body(
                        new ErrorResponse(
                                Instant.now(),
                                status.value(),
                                status.getReasonPhrase(),
                                message,
                                request.getRequestURI(),
                                null));
    }
}
