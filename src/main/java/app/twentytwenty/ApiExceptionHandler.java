package app.twentytwenty;

import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.TransactionException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class ApiExceptionHandler {
    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    @ExceptionHandler(ParameterValidator.InvalidParameters.class)
    public ResponseEntity<?> parameters(ParameterValidator.InvalidParameters exception) {
        return ResponseEntity.badRequest().body(Map.of("message", exception.getMessage(), "errors", exception.errors()));
    }

    @ExceptionHandler({DataAccessException.class, TransactionException.class})
    public ResponseEntity<?> database(RuntimeException exception) {
        log.warn("Database operation failed ({})", exception.getClass().getSimpleName());
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(Map.of(
                "message", "The database operation failed or timed out. Contact an administrator."));
    }

}