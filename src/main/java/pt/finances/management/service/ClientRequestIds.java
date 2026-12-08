package pt.finances.management.service;

import java.util.Locale;

/** Client request ids (#101): UUIDs the client makes for a new record, stored in lower case. */
final class ClientRequestIds {

    private ClientRequestIds() {
    }

    /** The id in lower case, or null when there is none. The request DTOs already checked that it is a UUID. */
    static String normalize(String clientRequestId) {
        if (clientRequestId == null || clientRequestId.isBlank()) {
            return null;
        }
        return clientRequestId.trim().toLowerCase(Locale.ROOT);
    }
}
