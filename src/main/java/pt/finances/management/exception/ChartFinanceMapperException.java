package pt.finances.management.exception;

public class ChartFinanceMapperException extends Exception{
    private static final String m="Não foi possível obter o gráfico: ";
    public ChartFinanceMapperException(String message) {
        super(m + message);
    }
    public ChartFinanceMapperException(String message, Throwable cause) {
        super(m+message, cause);
    }
}
