package pt.finances.management.exception;

import org.springframework.http.HttpStatus;

public class InvoiceReaderException extends RuntimeException {

    private final HttpStatus status;

    public InvoiceReaderException(HttpStatus status, String message) {
        super(message);
        this.status = status;
    }

    public InvoiceReaderException(HttpStatus status, String message, Throwable cause) {
        super(message, cause);
        this.status = status;
    }

    public HttpStatus getStatus() {
        return status;
    }
}
