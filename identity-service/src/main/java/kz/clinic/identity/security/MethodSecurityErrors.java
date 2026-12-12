package kz.clinic.identity.security;
import kz.clinic.common.error.ApiError;
import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.*;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import java.util.List;
@RestControllerAdvice @Order(-100)
public class MethodSecurityErrors {
    @ExceptionHandler(AccessDeniedException.class)
    ResponseEntity<ApiError> denied(AccessDeniedException ex, HttpServletRequest req) {
        return ResponseEntity.status(403).body(new ApiError(Instant.now(),403,"ACCESS_DENIED","Access denied",req.getRequestURI(),List.of()));
    }
}
