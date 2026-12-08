package pt.finances.management.controller;

import org.junit.jupiter.api.Test;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import pt.finances.management.dto.ErrorResponseDTO;
import pt.finances.management.enums.CategoryType;
import pt.finances.management.exception.PossibleDuplicateExpenseException;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * #95: a query parameter or path variable that cannot be converted to its type is a client error (400),
 * not an unexpected server error (500).
 */
class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    void unknownEnumValueOnAnApiRequestIsABadRequest() throws Exception {
        Object result = handler.handleArgumentTypeMismatch(unknownCategoryType(), new ExtendedModelMap(),
                request("/api/categories"));

        assertThat(((ResponseEntity<?>) result).getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void unknownEnumValueMessageListsTheAcceptedValues() throws Exception {
        Object result = handler.handleArgumentTypeMismatch(unknownCategoryType(), new ExtendedModelMap(),
                request("/api/categories"));

        assertThat(body(result).message()).isEqualTo("Invalid value for type: must be one of EXPENSE, INCOME");
    }

    @Test
    void nonNumericIdMessageNamesOnlyTheParameter() throws Exception {
        Object result = handler.handleArgumentTypeMismatch(nonNumericCategoryId(), new ExtendedModelMap(),
                request("/api/categories/abc"));

        assertThat(body(result).message()).isEqualTo("Invalid value for categoryId");
    }

    @Test
    void typeMismatchOnAPageRequestRendersTheErrorPage() throws Exception {
        Object result = handler.handleArgumentTypeMismatch(unknownCategoryType(), new ExtendedModelMap(),
                request("/categories"));

        assertThat(result).isEqualTo("error");
    }

    @Test
    void aPossibleDuplicateExpenseIsAConflict() {
        ResponseEntity<ErrorResponseDTO> result = handler.handlePossibleDuplicateExpense(
                new PossibleDuplicateExpenseException(), request("/api/expenses"));

        assertThat(result.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
    }

    @Test
    void aPossibleDuplicateExpenseCarriesItsCode() {
        ResponseEntity<ErrorResponseDTO> result = handler.handlePossibleDuplicateExpense(
                new PossibleDuplicateExpenseException(), request("/api/expenses"));

        assertThat(result.getBody().code()).isEqualTo("POSSIBLE_DUPLICATE_EXPENSE");
    }

    @Test
    void otherErrorsCarryNoCode() throws Exception {
        Object result = handler.handleArgumentTypeMismatch(unknownCategoryType(), new ExtendedModelMap(),
                request("/api/categories"));

        assertThat(body(result).code()).isNull();
    }

    private static MethodArgumentTypeMismatchException unknownCategoryType() throws NoSuchMethodException {
        MethodParameter parameter = new MethodParameter(
                CategoryController.class.getMethod("getCategories", CategoryType.class), 0);
        return new MethodArgumentTypeMismatchException("PROFIT", CategoryType.class, "type", parameter,
                new IllegalArgumentException("No enum constant PROFIT"));
    }

    private static MethodArgumentTypeMismatchException nonNumericCategoryId() throws NoSuchMethodException {
        MethodParameter parameter = new MethodParameter(
                CategoryController.class.getMethod("deleteCategory", Long.class), 0);
        return new MethodArgumentTypeMismatchException("abc", Long.class, "categoryId", parameter,
                new NumberFormatException("For input string: \"abc\""));
    }

    private static MockHttpServletRequest request(String uri) {
        return new MockHttpServletRequest("GET", uri);
    }

    @SuppressWarnings("unchecked")
    private static ErrorResponseDTO body(Object result) {
        return ((ResponseEntity<ErrorResponseDTO>) result).getBody();
    }
}
