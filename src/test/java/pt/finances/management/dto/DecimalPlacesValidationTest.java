package pt.finances.management.dto;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for #54: amounts take at most 2 decimal places, quantities and unit prices at most 4. A value with more
 * decimals is rejected by validation instead of being rounded by the database.
 */
class DecimalPlacesValidationTest {

    private static ValidatorFactory factory;
    private static Validator validator;

    @BeforeAll
    static void createValidator() {
        factory = Validation.buildDefaultValidatorFactory();
        validator = factory.getValidator();
    }

    @AfterAll
    static void closeValidator() {
        factory.close();
    }

    @ParameterizedTest
    @ValueSource(strings = {"10.005", "0.001", "45.999"})
    void expenseAmountWithMoreThanTwoDecimalsIsRejected(String amount) {
        CreateExpenseRequestDTO request = new CreateExpenseRequestDTO();
        request.setAmount(new BigDecimal(amount));

        assertThat(invalidFields(request)).contains("amount");
    }

    @ParameterizedTest
    @ValueSource(strings = {"10.05", "10.5", "10", "99999999999999999.99"})
    void expenseAmountWithAtMostTwoDecimalsIsAccepted(String amount) {
        CreateExpenseRequestDTO request = new CreateExpenseRequestDTO();
        request.setAmount(new BigDecimal(amount));

        assertThat(invalidFields(request)).doesNotContain("amount");
    }

    @ParameterizedTest
    @ValueSource(strings = {"10.005", "0.001"})
    void incomeAmountWithMoreThanTwoDecimalsIsRejected(String amount) {
        CreateProfitRequestDTO request = new CreateProfitRequestDTO();
        request.setAmount(new BigDecimal(amount));

        assertThat(invalidFields(request)).contains("amount");
    }

    @ParameterizedTest
    @ValueSource(strings = {"1.23456", "0.00001"})
    void productDefaultUnitPriceWithMoreThanFourDecimalsIsRejected(String price) {
        ProductRequestDTO request = new ProductRequestDTO();
        request.setDefaultUnitPrice(new BigDecimal(price));

        assertThat(invalidFields(request)).contains("defaultUnitPrice");
    }

    @ParameterizedTest
    @ValueSource(strings = {"1.2345", "0.0001", "3"})
    void productDefaultUnitPriceWithAtMostFourDecimalsIsAccepted(String price) {
        ProductRequestDTO request = new ProductRequestDTO();
        request.setDefaultUnitPrice(new BigDecimal(price));

        assertThat(invalidFields(request)).doesNotContain("defaultUnitPrice");
    }

    @ParameterizedTest
    @ValueSource(strings = {"1.23456", "0.00001"})
    void purchaseLineQuantityWithMoreThanFourDecimalsIsRejected(String quantity) {
        InvoiceProductLineRequestDTO line = new InvoiceProductLineRequestDTO();
        line.setQuantity(new BigDecimal(quantity));

        assertThat(invalidFields(line)).contains("quantity");
    }

    @ParameterizedTest
    @ValueSource(strings = {"1.23456", "0.00001"})
    void purchaseLineUnitPriceWithMoreThanFourDecimalsIsRejected(String unitPrice) {
        InvoiceProductLineRequestDTO line = new InvoiceProductLineRequestDTO();
        line.setUnitPrice(new BigDecimal(unitPrice));

        assertThat(invalidFields(line)).contains("unitPrice");
    }

    @ParameterizedTest
    @ValueSource(strings = {"0.005", "1.001"})
    void purchaseLineDiscountWithMoreThanTwoDecimalsIsRejected(String discount) {
        InvoiceProductLineRequestDTO line = new InvoiceProductLineRequestDTO();
        line.setDiscountAmount(new BigDecimal(discount));

        assertThat(invalidFields(line)).contains("discountAmount");
    }

    @ParameterizedTest
    @ValueSource(strings = {"1.005", "12.345"})
    void purchaseLineTotalWithMoreThanTwoDecimalsIsRejected(String total) {
        InvoiceProductLineRequestDTO line = new InvoiceProductLineRequestDTO();
        line.setTotalPrice(new BigDecimal(total));

        assertThat(invalidFields(line)).contains("totalPrice");
    }

    @ParameterizedTest
    @ValueSource(strings = {"0.4325", "2.5", "1"})
    void purchaseLineQuantityWithAtMostFourDecimalsIsAccepted(String quantity) {
        InvoiceProductLineRequestDTO line = new InvoiceProductLineRequestDTO();
        line.setQuantity(new BigDecimal(quantity));

        assertThat(invalidFields(line)).doesNotContain("quantity");
    }

    private static List<String> invalidFields(Object request) {
        return validator.validate(request).stream()
                .map(ConstraintViolation::getPropertyPath)
                .map(Object::toString)
                .toList();
    }
}
