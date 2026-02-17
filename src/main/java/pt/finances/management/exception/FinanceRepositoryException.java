package pt.finances.management.exception;

public class FinanceRepositoryException extends Exception {
    public FinanceRepositoryException(String message) {
        super(message);
    }
    public FinanceRepositoryException(String message, Throwable cause) {
        super(message, cause);
    }
}
