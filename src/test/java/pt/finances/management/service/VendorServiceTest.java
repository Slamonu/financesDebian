package pt.finances.management.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import pt.finances.management.dto.VendorRequestDTO;
import pt.finances.management.dto.VendorResponseDTO;
import pt.finances.management.entity.User;
import pt.finances.management.entity.Vendor;
import pt.finances.management.exception.ConflictException;
import pt.finances.management.exception.ResourceNotFoundException;
import pt.finances.management.repository.InvoiceProductDocumentRepository;
import pt.finances.management.repository.VendorRepository;

import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import pt.finances.management.enums.ChangeEntityType;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.assertj.core.api.Assertions.from;
import static org.junit.jupiter.api.Named.named;
import static org.junit.jupiter.params.provider.Arguments.arguments;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for vendor validation: NIF normalisation and checksum, text cleanup, duplicates and delete rules.
 */
class VendorServiceTest {

    private static final long USER_ID = 1L;

    private final CurrentUserService currentUserService = mock(CurrentUserService.class);
    private final ChangeHistoryService changeHistoryService = mock(ChangeHistoryService.class);
    private final VendorRepository vendorRepository = mock(VendorRepository.class);
    private final InvoiceProductDocumentRepository documentRepository = mock(InvoiceProductDocumentRepository.class);
    private final VendorService service = new VendorService(currentUserService, vendorRepository, documentRepository,
            changeHistoryService);

    private User user;

    @BeforeEach
    void setUp() {
        user = new User();
        user.setId(USER_ID);
        when(currentUserService.getAccountOwner()).thenReturn(user);
        when(vendorRepository.findByUserIdAndNameIgnoreCase(any(), any())).thenReturn(Optional.empty());
        when(vendorRepository.save(any(Vendor.class))).thenAnswer(invocation -> {
            Vendor vendor = invocation.getArgument(0);
            vendor.setId(5L);
            return vendor;
        });
    }

    @ParameterizedTest(name = "\"{0}\" -> 503340855")
    @ValueSource(strings = {"503340855", "PT503340855", "pt503340855", "PT 503 340 855", "503.340.855", "503-340-855", "  503340855  "})
    void nifIsStoredAsNineDigits(String nif) {
        assertThat(create("Lidl Penafiel", nif, null).nif()).isEqualTo("503340855");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   "})
    void nifIsOptional(String nif) {
        assertThat(create("KIKO Milano", nif, null).nif()).isNull();
    }

    @ParameterizedTest(name = "\"{0}\" -> {1}")
    @MethodSource("invalidNifs")
    void invalidNifsAreRejected(String nif, String message) {
        assertThatThrownBy(() -> create("Lidl", nif, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(message);
    }

    @ParameterizedTest(name = "\"{0}\"")
    @MethodSource("invalidNifValues")
    void invalidNifsAreNotSaved(String nif) {
        catchThrowable(() -> create("Lidl", nif, null));

        verify(vendorRepository, never()).save(any());
    }

    @Test
    void nameAndLocationAreTrimmedAndBlankLocationBecomesNull() {
        VendorResponseDTO response = create("  Mercadona Paços de Ferreira  ", null, "   ");

        assertThat(response)
                .returns(5L, from(VendorResponseDTO::id))
                .returns("Mercadona Paços de Ferreira", from(VendorResponseDTO::name))
                .returns(null, from(VendorResponseDTO::location))
                .returns(0L, from(VendorResponseDTO::purchaseInvoiceCount));
    }

    @Test
    void nameIsRequired() {
        assertThatThrownBy(() -> create("   ", null, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Vendor name is required");
    }

    @Test
    void locationLongerThan255CharactersIsRejected() {
        assertThatThrownBy(() -> create("Lidl", null, "x".repeat(256)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Vendor location must be 255 characters or fewer");
    }

    @Test
    void duplicateNameIgnoringCaseIsAConflict() {
        when(vendorRepository.findByUserIdAndNameIgnoreCase(USER_ID, "LIDL")).thenReturn(Optional.of(vendor(9L, "Lidl")));

        assertThatThrownBy(() -> create("LIDL", null, null))
                .isInstanceOf(ConflictException.class)
                .hasMessage("Vendor already exists");
    }

    @Test
    void updateMayKeepTheSameNameButNotTakeAnotherVendorsName() {
        givenLidlAndContinenteWithFourLidlPurchaseInvoices();

        VendorResponseDTO renamed = service.updateVendorForCurrentUser(9L, request("lidl", "PT 503 340 855", "Penafiel"));

        assertThat(renamed)
                .returns("lidl", from(VendorResponseDTO::name))
                .returns("503340855", from(VendorResponseDTO::nif))
                .returns(4L, from(VendorResponseDTO::purchaseInvoiceCount));
    }

    @Test
    void updateCannotTakeAnotherVendorsName() {
        givenLidlAndContinenteWithFourLidlPurchaseInvoices();

        assertThatThrownBy(() -> service.updateVendorForCurrentUser(9L, request("Continente", null, null)))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void vendorUsedByPurchaseInvoicesCannotBeDeleted() {
        givenLidlWithPurchaseInvoices(1L);

        assertThatThrownBy(() -> service.deleteVendorForCurrentUser(9L))
                .isInstanceOf(ConflictException.class)
                .hasMessage("Vendor is used by purchase invoices and cannot be deleted");
    }

    @Test
    void vendorUsedByPurchaseInvoicesIsNotDeletedFromTheRepository() {
        givenLidlWithPurchaseInvoices(1L);

        catchThrowable(() -> service.deleteVendorForCurrentUser(9L));

        verify(vendorRepository, never()).delete(any());
    }

    @Test
    void unusedVendorIsDeleted() {
        Vendor lidl = givenLidlWithPurchaseInvoices(0L);

        service.deleteVendorForCurrentUser(9L);

        verify(vendorRepository).delete(lidl);
    }

    @ParameterizedTest(name = "{0}: {2}")
    @MethodSource("invalidVendorIds")
    void requireCurrentUserVendorNeedsAnIdOwnedByTheUser(Long vendorId, Class<? extends Exception> exceptionType,
                                                         String message) {
        when(vendorRepository.findByIdAndUserId(42L, USER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.requireCurrentUserVendor(user, vendorId))
                .isInstanceOf(exceptionType)
                .hasMessage(message);
    }

    @Test
    void listingAddsThePurchaseInvoiceCountPerVendor() {
        when(vendorRepository.findAllByUserIdOrderByNameAsc(USER_ID))
                .thenReturn(List.of(vendor(9L, "Lidl"), vendor(10L, "Mercadona")));
        when(documentRepository.countDocumentsByVendor(USER_ID)).thenReturn(List.<Object[]>of(new Object[]{10L, 3L}));

        assertThat(service.getCurrentUserVendors())
                .extracting(VendorResponseDTO::name, VendorResponseDTO::purchaseInvoiceCount)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("Lidl", 0L),
                        org.assertj.core.groups.Tuple.tuple("Mercadona", 3L));
    }

    static Stream<Arguments> invalidNifs() {
        return Stream.of(
                arguments("50334085", "Vendor NIF must be 9 digits"),
                arguments("5033408550", "Vendor NIF must be 9 digits"),
                arguments("PTABC", "Vendor NIF must be 9 digits"),
                arguments("503340855X", "Vendor NIF must be 9 digits"),
                arguments("503340856", "Vendor NIF is not a valid Portuguese NIF"),
                arguments("PT 503340856", "Vendor NIF is not a valid Portuguese NIF"),
                arguments("123456789012345678901", "Vendor NIF must be 9 digits"));
    }

    static Stream<Object> invalidNifValues() {
        return invalidNifs().map(arguments -> arguments.get()[0]);
    }

    static Stream<Arguments> invalidVendorIds() {
        return Stream.of(
                arguments(named("no vendor", null), IllegalArgumentException.class, "Vendor is required"),
                arguments(named("another user's vendor", 42L), ResourceNotFoundException.class, "Vendor not found"));
    }

    private void givenLidlAndContinenteWithFourLidlPurchaseInvoices() {
        Vendor lidl = givenLidlWithPurchaseInvoices(4L);
        when(vendorRepository.findByUserIdAndNameIgnoreCase(USER_ID, "lidl")).thenReturn(Optional.of(lidl));
        when(vendorRepository.findByUserIdAndNameIgnoreCase(USER_ID, "Continente")).thenReturn(Optional.of(vendor(10L, "Continente")));
    }

    private Vendor givenLidlWithPurchaseInvoices(long purchaseInvoiceCount) {
        Vendor lidl = vendor(9L, "Lidl");
        when(vendorRepository.findByIdAndUserId(9L, USER_ID)).thenReturn(Optional.of(lidl));
        when(documentRepository.countByVendorId(9L)).thenReturn(purchaseInvoiceCount);
        return lidl;
    }

    private VendorResponseDTO create(String name, String nif, String location) {
        return service.createVendorForCurrentUser(request(name, nif, location));
    }

    private static VendorRequestDTO request(String name, String nif, String location) {
        VendorRequestDTO request = new VendorRequestDTO();
        request.setName(name);
        request.setNif(nif);
        request.setLocation(location);
        return request;
    }

    private Vendor vendor(long id, String name) {
        Vendor vendor = new Vendor();
        vendor.setId(id);
        vendor.setName(name);
        vendor.setUser(user);
        return vendor;
    }

    @Test
    void aDeletedVendorIsInTheHistory() {
        givenLidlWithPurchaseInvoices(0L);

        service.deleteVendorForCurrentUser(9L);

        verify(changeHistoryService).recordDeleted(org.mockito.ArgumentMatchers.eq(ChangeEntityType.VENDOR),
                org.mockito.ArgumentMatchers.eq(9L), org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyMap());
    }
}
