package pt.finances.management.exception;

public class FinanceRepositoryException extends Exception {
    private static final String m = "Erro ao aceder/utilizar o repositório: ";

    public FinanceRepositoryException(String message) {
        super(m + message);
    }

    public FinanceRepositoryException(String message, Throwable cause) {
        super(m + message, cause);
    }
}
