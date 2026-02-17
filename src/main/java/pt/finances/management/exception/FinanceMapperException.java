package pt.finances.management.exception;

public class FinanceMapperException extends Exception {

    public FinanceMapperException(Exception message) {
        super(message);
    }

    public FinanceMapperException(String message, Throwable cause) {
        super(message, cause);
    }
}
