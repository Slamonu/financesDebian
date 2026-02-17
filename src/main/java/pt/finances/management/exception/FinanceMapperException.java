package pt.finances.management.exception;

public class FinanceMapperException extends Exception {

    private static final String m = "Não foi possível mapear o DTO: ";

    public FinanceMapperException(Exception message) {
        super(m + message);
    }

    public FinanceMapperException(String message, Throwable cause) {
        super(m + message, cause);
    }
}
