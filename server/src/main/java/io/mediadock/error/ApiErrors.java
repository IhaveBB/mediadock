package io.mediadock.error;

import java.util.Locale;
import org.slf4j.LoggerFactory;
import org.springframework.context.MessageSource;
import org.springframework.http.ResponseEntity;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.beans.TypeMismatchException;
import static io.mediadock.error.Failure.Code.*;

@RestControllerAdvice
public class ApiErrors {
    private final MessageSource messages;

    public ApiErrors(MessageSource messages) {
        this.messages = messages;
    }

    record Problem(String code, String message, int status) {}

    @ExceptionHandler(Exception.class)
    ResponseEntity<Problem> handle(Exception ex, Locale locale) {
        var code = switch (ex) {
            case Failure failure -> failure.code;
            case TypeMismatchException ignored -> INVALID;
            case HttpMessageNotReadableException ignored -> INVALID;
            case ErrorResponse ignored -> HTTP;
            default -> INTERNAL;
        };
        if (code == INTERNAL) {
            LoggerFactory.getLogger(ApiErrors.class).error("请求异常 {}", ex.getClass().getName());
        }
        int status = ex instanceof ErrorResponse error ? error.getStatusCode().value() : code.status;
        var message = messages.getMessage(code.name(), null, locale);
        return ResponseEntity.status(status).varyBy("Accept-Language")
                .body(new Problem(code.name(), message, status));
    }
}
