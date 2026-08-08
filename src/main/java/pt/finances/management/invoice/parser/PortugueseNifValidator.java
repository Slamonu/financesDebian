package pt.finances.management.invoice.parser;

public class PortugueseNifValidator {

    public boolean hasValidFormat(String value) {
        return digits(value).matches("\\d{9}");
    }

    public boolean hasValidChecksum(String value) {
        String digits = digits(value);
        if (!digits.matches("\\d{9}")) {
            return false;
        }
        int weightedSum = 0;
        for (int index = 0; index < 8; index++) {
            weightedSum += Character.digit(digits.charAt(index), 10) * (9 - index);
        }
        int check = 11 - (weightedSum % 11);
        if (check >= 10) {
            check = 0;
        }
        return check == Character.digit(digits.charAt(8), 10);
    }

    public boolean isValid(String value) {
        return hasValidFormat(value) && hasValidChecksum(value);
    }

    public String digits(String value) {
        return value == null ? "" : value.replaceAll("\\D", "");
    }
}
