package pt.finances.management.exception;

/** The caller is signed in but may not do this (403), e.g. a Member managing invites (#94). */
public class ForbiddenException extends RuntimeException {

    public ForbiddenException(String message) {
        super(message);
    }
}
