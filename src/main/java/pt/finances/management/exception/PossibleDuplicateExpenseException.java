package pt.finances.management.exception;

/**
 * The account already has an expense for the same person, date and amount, and the request didn't confirm that it
 * should be saved anyway (#100, INV-LED-22). A 409 whose body carries {@link #CODE}, so a client can ask the user.
 */
public class PossibleDuplicateExpenseException extends ConflictException {

    public static final String CODE = "POSSIBLE_DUPLICATE_EXPENSE";

    public PossibleDuplicateExpenseException() {
        super("A similar expense is already recorded: same person, date and amount");
    }
}
