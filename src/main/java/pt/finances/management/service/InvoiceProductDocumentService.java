package pt.finances.management.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import pt.finances.management.dto.InvoiceProductDocumentFileDTO;
import pt.finances.management.dto.InvoiceProductDocumentResponseDTO;
import pt.finances.management.dto.InvoiceProductLineRequestDTO;
import pt.finances.management.dto.InvoiceProductLineResponseDTO;
import pt.finances.management.dto.UnitResponseDTO;
import pt.finances.management.entity.InvoiceProduct;
import pt.finances.management.entity.InvoiceProductDocument;
import pt.finances.management.entity.Product;
import pt.finances.management.entity.User;
import pt.finances.management.entity.Vendor;
import pt.finances.management.enums.ChangeEntityType;
import pt.finances.management.exception.ConflictException;
import pt.finances.management.exception.ResourceNotFoundException;
import pt.finances.management.repository.ExpenseRepository;
import pt.finances.management.repository.InvoiceProductDocumentRepository;
import pt.finances.management.repository.ProductRepository;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

@Service
public class InvoiceProductDocumentService {

    private static final long MAX_INVOICE_PRODUCT_DOCUMENT_BYTES = 20 * 1024 * 1024;

    private final CurrentUserService currentUserService;
    private final InvoiceProductDocumentRepository documentRepository;
    private static final ZoneId PURCHASE_DATE_ZONE = ZoneId.of("Europe/Lisbon");

    private final UnitService unitService;
    private final VendorService vendorService;
    private final ProductRepository productRepository;
    private final ExpenseRepository expenseRepository;
    private final ChangeHistoryService changeHistoryService;
    private final PurchaseInvoiceDuplicates purchaseInvoiceDuplicates;
    private final ProductLinkService productLinkService;

    public InvoiceProductDocumentService(CurrentUserService currentUserService,
                                         InvoiceProductDocumentRepository documentRepository,
                                         UnitService unitService,
                                         VendorService vendorService,
                                         ProductRepository productRepository,
                                         ExpenseRepository expenseRepository,
                                         ChangeHistoryService changeHistoryService,
                                         PurchaseInvoiceDuplicates purchaseInvoiceDuplicates,
                                         ProductLinkService productLinkService) {
        this.currentUserService = currentUserService;
        this.documentRepository = documentRepository;
        this.unitService = unitService;
        this.vendorService = vendorService;
        this.productRepository = productRepository;
        this.expenseRepository = expenseRepository;
        this.changeHistoryService = changeHistoryService;
        this.purchaseInvoiceDuplicates = purchaseInvoiceDuplicates;
        this.productLinkService = productLinkService;
    }

    @Transactional(readOnly = true)
    public List<InvoiceProductDocumentResponseDTO> getCurrentUserDocuments() {
        User user = currentUserService.getAccountOwner();
        Map<Long, Long> expenseIdsByDocument = new HashMap<>();
        for (Object[] link : expenseRepository.findInvoiceDocumentLinks(user.getId())) {
            expenseIdsByDocument.put((Long) link[0], (Long) link[1]);
        }
        return documentRepository.findAllByUserIdOrderByUploadedAtDescIdDesc(user.getId())
                .stream()
                .map(document -> toResponse(document, expenseIdsByDocument.get(document.getId())))
                .toList();
    }

    @Transactional
    public InvoiceProductDocumentResponseDTO createDocumentForCurrentUser(MultipartFile file,
                                                                          List<InvoiceProductLineRequestDTO> products,
                                                                          Long vendorId,
                                                                          String purchaseDate) {
        return createDocumentForCurrentUser(file, products, vendorId, purchaseDate, null);
    }

    /**
     * Saves a purchase invoice. The same file, or the same ATCUD, can't be saved twice in one account (#17,
     * INV-PUR-8, INV-PUR-9): that is a 409 naming the invoice already saved, checked before the lines.
     */
    @Transactional
    public InvoiceProductDocumentResponseDTO createDocumentForCurrentUser(MultipartFile file,
                                                                          List<InvoiceProductLineRequestDTO> products,
                                                                          Long vendorId,
                                                                          String purchaseDate,
                                                                          String atcud) {
        return createDocumentForCurrentUser(file, products, vendorId, purchaseDate, atcud, null, false, null);
    }

    /**
     * Saves a purchase invoice, as above. When an invoice total is given, the lines must add up to it unless the
     * difference is confirmed with a note (#110, INV-PUR-10); that is a 400 naming both amounts.
     */
    @Transactional
    public InvoiceProductDocumentResponseDTO createDocumentForCurrentUser(MultipartFile file,
                                                                          List<InvoiceProductLineRequestDTO> products,
                                                                          Long vendorId,
                                                                          String purchaseDate,
                                                                          String atcud,
                                                                          String invoiceTotal,
                                                                          boolean acceptTotalMismatch,
                                                                          String totalMismatchNote) {
        return createDocumentForCurrentUser(file, products, vendorId, purchaseDate, atcud, invoiceTotal,
                acceptTotalMismatch, totalMismatchNote, null);
    }

    /**
     * Saves a purchase invoice, as above, with the VAT total printed on it when given (#117, INV-PUR-12): at least 0
     * and no more than the invoice total, otherwise a 400 saying so.
     */
    @Transactional
    public InvoiceProductDocumentResponseDTO createDocumentForCurrentUser(MultipartFile file,
                                                                          List<InvoiceProductLineRequestDTO> products,
                                                                          Long vendorId,
                                                                          String purchaseDate,
                                                                          String atcud,
                                                                          String invoiceTotal,
                                                                          boolean acceptTotalMismatch,
                                                                          String totalMismatchNote,
                                                                          String vatTotal) {
        String detectedContentType = validateFile(file);
        String normalizedAtcud = PurchaseInvoiceFingerprints.normalizeAtcud(atcud);
        User user = currentUserService.getAccountOwner();
        byte[] content = readContent(file);
        String fileSha256 = PurchaseInvoiceFingerprints.sha256Hex(content);
        purchaseInvoiceDuplicates.rejectDuplicate(user.getId(), fileSha256, normalizedAtcud);
        Vendor vendor = vendorService.requireCurrentUserVendor(user, vendorId);
        LocalDate normalizedPurchaseDate = parsePurchaseDate(purchaseDate);
        Map<String, String> unitsByNormalizedName = currentUserUnitsByNormalizedName();
        List<InvoiceProductLineRequestDTO> normalizedProducts = validateAndNormalizeProducts(products, unitsByNormalizedName);
        PurchaseInvoiceTotalCheck.Result totalCheck = PurchaseInvoiceTotalCheck.check(invoiceTotal, acceptTotalMismatch,
                totalMismatchNote, normalizedProducts.stream()
                        .map(InvoiceProductLineRequestDTO::getTotalPrice)
                        .reduce(BigDecimal.ZERO, BigDecimal::add));

        BigDecimal checkedVatTotal = PurchaseInvoiceVatTotal.parse(vatTotal, totalCheck.invoiceTotal());

        InvoiceProductDocument document = new InvoiceProductDocument();
        document.setUser(user);
        document.setVendor(vendor);
        document.setPurchaseDate(normalizedPurchaseDate);
        document.setOriginalFilename(normalizeFilename(file.getOriginalFilename()));
        document.setContentType(detectedContentType);
        document.setSizeBytes(file.getSize());
        document.setUploadedAt(Instant.now());
        document.setData(content);
        document.setFileSha256(fileSha256);
        document.setAtcud(normalizedAtcud);
        document.setInvoiceTotal(totalCheck.invoiceTotal());
        document.setTotalMismatchNote(totalCheck.mismatchNote());
        document.setVatTotal(checkedVatTotal);

        List<InvoiceProduct> productEntities = new ArrayList<>();
        for (int index = 0; index < normalizedProducts.size(); index++) {
            InvoiceProductLineRequestDTO request = normalizedProducts.get(index);
            InvoiceProduct product = new InvoiceProduct();
            product.setDocument(document);
            Product catalogProduct = resolveCatalogProduct(user, request);
            product.setProduct(catalogProduct);
            // A draft line linked to the catalog teaches which product its text is at this vendor (#111).
            productLinkService.remember(user, vendor, request.getSourceName(), catalogProduct);
            product.setLineNumber(index + 1);
            product.setName(request.getName());
            product.setQuantity(request.getQuantity());
            product.setUnit(request.getUnit());
            product.setUnitPrice(request.getUnitPrice());
            product.setDiscountAmount(request.getDiscountAmount());
            product.setTotalPrice(request.getTotalPrice());
            product.setNotes(request.getNotes());
            productEntities.add(product);
        }
        document.setProducts(productEntities);

        InvoiceProductDocument saved = documentRepository.save(document);
        changeHistoryService.recordCreated(ChangeEntityType.PURCHASE_INVOICE, saved.getId(),
                ChangeSnapshots.purchaseInvoiceLabel(saved), ChangeSnapshots.purchaseInvoice(saved));
        return toResponse(saved, null);
    }

    private static byte[] readContent(MultipartFile file) {
        try {
            return file.getBytes();
        } catch (IOException exception) {
            throw new IllegalStateException("Could not store invoice product document", exception);
        }
    }

    @Transactional(readOnly = true)
    public InvoiceProductDocumentFileDTO getDocumentFileForCurrentUser(Long documentId) {
        User user = currentUserService.getAccountOwner();
        InvoiceProductDocument document = documentRepository.findByIdAndUserId(documentId, user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Invoice product document not found"));
        return new InvoiceProductDocumentFileDTO(
                document.getOriginalFilename(),
                document.getContentType(),
                document.getSizeBytes(),
                document.getData()
        );
    }

    @Transactional
    public void deleteDocumentForCurrentUser(Long documentId) {
        User user = currentUserService.getAccountOwner();
        InvoiceProductDocument document = documentRepository.findByIdAndUserId(documentId, user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Invoice product document not found"));
        if (expenseRepository.existsByInvoiceProductDocumentId(document.getId())) {
            throw new ConflictException("This purchase invoice is used by an expense. Delete that expense first.");
        }
        documentRepository.delete(document);
        changeHistoryService.recordDeleted(ChangeEntityType.PURCHASE_INVOICE, document.getId(),
                ChangeSnapshots.purchaseInvoiceLabel(document), ChangeSnapshots.purchaseInvoice(document));
    }

    /**
     * Links a purchase line to a catalog product: the explicit productId when given (must be the user's),
     * otherwise the product whose name matches the line name, ignoring case. Unmatched lines stay unlinked.
     */
    private Product resolveCatalogProduct(User user, InvoiceProductLineRequestDTO line) {
        if (line.getProductId() != null) {
            return productRepository.findByIdAndUserId(line.getProductId(), user.getId())
                    .orElseThrow(() -> new ResourceNotFoundException("Product not found"));
        }
        return productRepository.findByUserIdAndNameIgnoreCase(user.getId(), line.getName()).orElse(null);
    }

    private LocalDate parsePurchaseDate(String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Purchase date is required");
        }
        LocalDate date;
        try {
            date = LocalDate.parse(value.trim());
        } catch (DateTimeParseException exception) {
            throw new IllegalArgumentException("Purchase date must be a valid date (YYYY-MM-DD)");
        }
        if (date.isAfter(LocalDate.now(PURCHASE_DATE_ZONE))) {
            throw new IllegalArgumentException("Purchase date cannot be in the future");
        }
        return date;
    }

    /**
     * @return the type detected from the file's content (#15); the declared type and the name are not trusted
     */
    private String validateFile(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Choose a PDF or image to upload");
        }
        if (file.getSize() > MAX_INVOICE_PRODUCT_DOCUMENT_BYTES) {
            throw new IllegalArgumentException("Invoice product document must be 20 MB or smaller");
        }
        return UploadedFileTypes.detect(file)
                .orElseThrow(() -> new IllegalArgumentException("Only PDF, JPEG, PNG, and WebP files are supported"));
    }

    private List<InvoiceProductLineRequestDTO> validateAndNormalizeProducts(List<InvoiceProductLineRequestDTO> products,
                                                                            Map<String, String> unitsByNormalizedName) {
        if (products == null || products.isEmpty()) {
            throw new IllegalArgumentException("Add at least one product");
        }
        List<InvoiceProductLineRequestDTO> normalizedProducts = new ArrayList<>();
        for (int index = 0; index < products.size(); index++) {
            InvoiceProductLineRequestDTO product = products.get(index);
            if (product == null) {
                continue;
            }
            product.setName(normalizeRequiredText(product.getName(), 255, "Product name is required"));
            product.setUnit(normalizeRequiredUnit(product.getUnit(), unitsByNormalizedName));
            product.setNotes(normalizeOptionalText(product.getNotes(), 255, "Product notes must be 255 characters or fewer"));
            product.setSourceName(normalizeOptionalText(product.getSourceName(), 255,
                    "The text read for a product must be 255 characters or fewer"));
            product.setQuantity(requirePositive(product.getQuantity(), "Product quantity is required", "Product quantity must be greater than zero"));
            product.setUnitPrice(requirePositive(product.getUnitPrice(), "Product unit price is required", "Product unit price must be greater than zero"));
            product.setDiscountAmount(normalizeDiscountAmount(product));
            product.setTotalPrice(normalizeDerivedTotalPrice(product));
            normalizedProducts.add(product);
        }
        if (normalizedProducts.isEmpty()) {
            throw new IllegalArgumentException("Add at least one product");
        }
        return normalizedProducts;
    }

    /**
     * A line discount is an amount (not a percentage) taken off quantity x unit price.
     * Missing or zero means no discount; it may not be negative or larger than the gross line amount.
     */
    private BigDecimal normalizeDiscountAmount(InvoiceProductLineRequestDTO product) {
        BigDecimal discountAmount = product.getDiscountAmount();
        if (discountAmount == null) {
            return null;
        }
        if (discountAmount.signum() < 0) {
            throw new IllegalArgumentException("Product discount cannot be negative");
        }
        BigDecimal normalizedDiscount = discountAmount.setScale(2, RoundingMode.HALF_UP);
        if (normalizedDiscount.signum() == 0) {
            return null;
        }
        if (normalizedDiscount.compareTo(grossLineAmount(product)) > 0) {
            throw new IllegalArgumentException("Product discount cannot be greater than quantity multiplied by unit price");
        }
        return normalizedDiscount;
    }

    private BigDecimal normalizeDerivedTotalPrice(InvoiceProductLineRequestDTO product) {
        BigDecimal expectedTotalPrice = grossLineAmount(product);
        if (product.getDiscountAmount() != null) {
            expectedTotalPrice = expectedTotalPrice.subtract(product.getDiscountAmount());
        }
        if (product.getTotalPrice() != null) {
            BigDecimal submittedTotalPrice = product.getTotalPrice().setScale(2, RoundingMode.HALF_UP);
            if (submittedTotalPrice.compareTo(expectedTotalPrice) != 0) {
                throw new IllegalArgumentException(product.getDiscountAmount() == null
                        ? "Product total price must equal quantity multiplied by unit price"
                        : "Product total price must equal quantity multiplied by unit price minus discount");
            }
        }
        return expectedTotalPrice;
    }

    private BigDecimal grossLineAmount(InvoiceProductLineRequestDTO product) {
        return product.getQuantity()
                .multiply(product.getUnitPrice())
                .setScale(2, RoundingMode.HALF_UP);
    }

    private Map<String, String> currentUserUnitsByNormalizedName() {
        return unitService.getCurrentUserUnits().stream()
                .collect(Collectors.toMap(
                        unit -> normalizeUnitLookup(unit.name()),
                        UnitResponseDTO::name,
                        (first, second) -> first
                ));
    }

    private String normalizeRequiredUnit(String value, Map<String, String> unitsByNormalizedName) {
        String normalized = normalizeOptionalText(value, 50, "Product unit must be 50 characters or fewer");
        if (normalized == null) {
            throw new IllegalArgumentException("Product unit is required");
        }
        String unit = unitsByNormalizedName.get(normalizeUnitLookup(normalized));
        if (unit == null) {
            throw new IllegalArgumentException("Product unit must be one of your configured units");
        }
        return unit;
    }

    private String normalizeUnitLookup(String value) {
        return String.valueOf(value).trim().toLowerCase(Locale.ROOT);
    }

    private void validatePositive(BigDecimal value, String message) {
        if (value != null && value.signum() <= 0) {
            throw new IllegalArgumentException(message);
        }
    }

    private BigDecimal requirePositive(BigDecimal value, String requiredMessage, String positiveMessage) {
        if (value == null) {
            throw new IllegalArgumentException(requiredMessage);
        }
        validatePositive(value, positiveMessage);
        return value;
    }

    private String normalizeRequiredText(String value, int maxLength, String blankMessage) {
        String normalized = normalizeOptionalText(value, maxLength, blankMessage);
        if (normalized == null) {
            throw new IllegalArgumentException(blankMessage);
        }
        return normalized;
    }

    private String normalizeOptionalText(String value, int maxLength, String lengthMessage) {
        if (value == null) {
            return null;
        }
        String normalized = value.trim();
        if (normalized.isBlank()) {
            return null;
        }
        if (normalized.length() > maxLength) {
            throw new IllegalArgumentException(lengthMessage);
        }
        return normalized;
    }

    private String normalizeFilename(String filename) {
        if (filename == null || filename.isBlank()) {
            return "invoice-products";
        }
        return filename.replaceAll("[\\\\/]+", "_").trim();
    }

    /** {@code expenseId} is the expense created from this invoice, or null when there is none yet. */
    private InvoiceProductDocumentResponseDTO toResponse(InvoiceProductDocument document, Long expenseId) {
        List<InvoiceProductLineResponseDTO> products = document.getProducts() == null
                ? List.of()
                : document.getProducts().stream().map(this::toResponse).toList();
        BigDecimal total = PurchaseInvoiceDetails.total(products);
        return new InvoiceProductDocumentResponseDTO(
                document.getId(),
                document.getOriginalFilename(),
                document.getContentType(),
                document.getSizeBytes(),
                document.getUploadedAt(),
                document.getVendor() == null ? null : document.getVendor().getId(),
                document.getVendor() == null ? null : document.getVendor().getName(),
                document.getPurchaseDate(),
                products.size(),
                products,
                total,
                expenseId,
                document.getInvoiceTotal(),
                document.getTotalMismatchNote(),
                document.getVatTotal()
        );
    }

    private InvoiceProductLineResponseDTO toResponse(InvoiceProduct product) {
        return new InvoiceProductLineResponseDTO(
                product.getId(),
                product.getProduct() == null ? null : product.getProduct().getId(),
                product.getName(),
                product.getQuantity(),
                product.getUnit(),
                product.getUnitPrice(),
                product.getDiscountAmount(),
                product.getTotalPrice(),
                product.getNotes()
        );
    }
}
