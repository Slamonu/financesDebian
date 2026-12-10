package pt.finances.management.service;

import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import pt.finances.management.dto.InvoiceImportDraftDTO;
import pt.finances.management.dto.InvoiceImportLineItemDraftDTO;
import pt.finances.management.dto.InvoiceImportTaxDraftDTO;
import pt.finances.management.invoice.model.Amounts;
import pt.finances.management.invoice.model.ConfidenceSummary;
import pt.finances.management.invoice.model.DocumentData;
import pt.finances.management.invoice.model.ExtractionWarning;
import pt.finances.management.invoice.model.FiscalData;
import pt.finances.management.invoice.model.InvoiceExtractionResult;
import pt.finances.management.invoice.model.LineItem;
import pt.finances.management.invoice.model.PartyData;
import pt.finances.management.invoice.model.ReconciliationCheck;
import pt.finances.management.invoice.model.ReconciliationCheckStatus;
import pt.finances.management.invoice.model.ReviewInfo;
import pt.finances.management.invoice.model.ReviewState;
import pt.finances.management.invoice.model.TaxBreakdown;
import pt.finances.management.invoice.model.ValidationResult;
import pt.finances.management.invoice.processing.FiscalDataExtractionService;
import pt.finances.management.invoice.processing.FiscalExtractionResult;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

@Service
public class InvoiceImportDraftService {

    private static final double LINE_ITEM_REVIEW_CONFIDENCE_THRESHOLD = 0.75;

    private final InvoiceProductListingService invoiceProductListingService;
    private final FiscalDataExtractionService fiscalDataExtractionService;
    private final CurrentUserService currentUserService;
    private final PurchaseInvoiceDuplicates purchaseInvoiceDuplicates;

    public InvoiceImportDraftService(InvoiceProductListingService invoiceProductListingService,
                                     FiscalDataExtractionService fiscalDataExtractionService,
                                     CurrentUserService currentUserService,
                                     PurchaseInvoiceDuplicates purchaseInvoiceDuplicates) {
        this.invoiceProductListingService = invoiceProductListingService;
        this.fiscalDataExtractionService = fiscalDataExtractionService;
        this.currentUserService = currentUserService;
        this.purchaseInvoiceDuplicates = purchaseInvoiceDuplicates;
    }

    /**
     * A draft to review before saving a purchase invoice. It says when the account already has a purchase invoice
     * with the same file or ATCUD (#17), so the user knows before filling in the lines.
     */
    public InvoiceImportDraftDTO createDraft(MultipartFile file) {
        // Hashed before extraction, which copies the upload to a temporary folder.
        String fileSha256 = PurchaseInvoiceFingerprints.sha256Hex(file);
        InvoiceImportDraftDTO draft = draftFor(file);
        Long userId = currentUserService.getAccountOwner().getId();
        return draft.withDuplicateOf(purchaseInvoiceDuplicates.find(userId, fileSha256, draft.atcud()).orElse(null));
    }

    /**
     * The draft of a file, before it is compared with the account's saved invoices: what the receipt says, read with
     * OCR and its fiscal QR code (#109). The draft benchmark measures exactly this (#22).
     */
    public InvoiceImportDraftDTO draftFor(MultipartFile file) {
        InvoiceExtractionResult extraction = invoiceProductListingService.extractProductListing(file);
        // The fiscal QR code's values are exact; they replace what OCR read (#109).
        FiscalExtractionResult fiscal = fiscalDataExtractionService.extract(file, extraction.rawText());
        return toDraft(file, extraction, fiscal);
    }

    InvoiceImportDraftDTO toDraft(MultipartFile file, InvoiceExtractionResult extraction) {
        return toDraft(file, extraction, null);
    }

    /**
     * The draft OCR gives, with the fiscal QR code's values over it (none when {@code fiscal} is null) and its lines
     * checked against the total (#109).
     */
    InvoiceImportDraftDTO toDraft(MultipartFile file, InvoiceExtractionResult extraction, FiscalExtractionResult fiscal) {
        return DraftLineChecks.apply(FiscalQrDraftValues.apply(ocrDraft(file, extraction), fiscal));
    }

    private InvoiceImportDraftDTO ocrDraft(MultipartFile file, InvoiceExtractionResult extraction) {
        DocumentData document = extraction.document();
        PartyData merchant = extraction.merchant();
        PartyData customer = extraction.customer();
        FiscalData fiscal = extraction.fiscal();
        Amounts amounts = extraction.amounts();
        ReviewInfo review = extraction.review();
        ValidationResult validation = extraction.validation();

        List<String> reviewReasons = reviewReasons(review, validation, extraction);
        List<String> validationMessages = validationMessages(validation);
        List<String> warnings = warnings(extraction.warnings());

        return new InvoiceImportDraftDTO(
                file == null ? null : file.getOriginalFilename(),
                UploadedFileTypes.detect(file).orElse(null),
                sourceType(extraction),
                value(merchant, PartyData::name),
                firstNonBlank(value(merchant, PartyData::nif), value(fiscal, FiscalData::issuerNif)),
                value(customer, PartyData::name),
                firstNonBlank(value(customer, PartyData::nif), value(fiscal, FiscalData::customerNif)),
                value(document, DocumentData::number),
                firstNonBlank(value(document, DocumentData::issueDate), extraction.invoiceDate()),
                value(document, DocumentData::transactionDate),
                firstNonBlank(value(document, DocumentData::currency), extraction.currency(), "EUR"),
                firstAmount(extraction.subtotal(), value(amounts, Amounts::subtotal), value(amounts, Amounts::netTotal)),
                value(amounts, Amounts::discountTotal),
                firstAmount(extraction.taxTotal(), value(amounts, Amounts::taxTotal)),
                firstAmount(extraction.total(), value(amounts, Amounts::grossTotal), value(amounts, Amounts::amountPaid)),
                value(amounts, Amounts::amountPaid),
                taxes(extraction.taxes()),
                lineItems(extraction.lineItems()),
                reviewRequired(review, validation, extraction),
                reviewReasons,
                validationMessages,
                warnings,
                overallConfidence(extraction.confidence()),
                extraction.rawText(),
                PurchaseInvoiceFingerprints.atcudOrNull(value(fiscal, FiscalData::atcud)),
                null
        );
    }

    private List<InvoiceImportTaxDraftDTO> taxes(List<TaxBreakdown> taxes) {
        if (taxes == null) {
            return List.of();
        }
        return taxes.stream()
                .filter(Objects::nonNull)
                .map(tax -> new InvoiceImportTaxDraftDTO(
                        tax.rate() == null ? firstNonBlank(tax.rateType(), tax.jurisdiction(), "VAT") : "VAT " + tax.rate().stripTrailingZeros().toPlainString() + "%",
                        tax.rate(),
                        tax.taxableBase(),
                        tax.taxAmount(),
                        tax.confidence()
                ))
                .toList();
    }

    private List<InvoiceImportLineItemDraftDTO> lineItems(List<LineItem> lineItems) {
        if (lineItems == null) {
            return List.of();
        }
        return lineItems.stream()
                .filter(Objects::nonNull)
                .map(this::lineItem)
                .toList();
    }

    private InvoiceImportLineItemDraftDTO lineItem(LineItem item) {
        BigDecimal finalAmount = firstAmount(item.finalAmount(), item.grossAmount(), item.printedLineTotal(), item.netAmount());
        BigDecimal unitPrice = firstAmount(item.unitPrice(), derivedUnitPrice(item.quantity(), finalAmount));
        List<String> reasons = new ArrayList<>(item.reconstructionReasons());
        if (item.confidence() < LINE_ITEM_REVIEW_CONFIDENCE_THRESHOLD) {
            reasons.add("Low extraction confidence");
        }
        if (finalAmount == null) {
            reasons.add("Missing final line amount");
        }
        if (item.quantity() == null) {
            reasons.add("Missing quantity");
        }
        return new InvoiceImportLineItemDraftDTO(
                item.id(),
                firstNonBlank(item.displayName(), item.name(), item.rawDescription()),
                null,
                item.quantity(),
                item.unit(),
                unitPrice,
                firstAmount(item.preDiscountAmount(), item.printedLineTotal(), item.netAmount()),
                item.discountAmount(),
                finalAmount,
                item.taxRate(),
                item.confidence(),
                !reasons.isEmpty(),
                reasons
        );
    }

    private BigDecimal derivedUnitPrice(BigDecimal quantity, BigDecimal finalAmount) {
        if (quantity == null || finalAmount == null || quantity.signum() == 0) {
            return null;
        }
        return finalAmount.divide(quantity, 4, RoundingMode.HALF_UP);
    }

    private boolean reviewRequired(ReviewInfo review, ValidationResult validation, InvoiceExtractionResult extraction) {
        if (review != null && (review.required() || review.state() == ReviewState.NEEDS_REVIEW)) {
            return true;
        }
        if (validation != null && validation.checks().stream().anyMatch(check -> check.status() == ReconciliationCheckStatus.FAILED)) {
            return true;
        }
        return extraction.lineItems().stream().anyMatch(item -> item.confidence() < LINE_ITEM_REVIEW_CONFIDENCE_THRESHOLD);
    }

    private List<String> reviewReasons(ReviewInfo review, ValidationResult validation, InvoiceExtractionResult extraction) {
        List<String> reasons = new ArrayList<>();
        if (review != null) {
            reasons.addAll(review.reasons());
        }
        if (validation != null) {
            reasons.addAll(validation.failedRules());
            reasons.addAll(validation.conflictingFields().stream()
                    .map(field -> "Conflicting field: " + field)
                    .toList());
        }
        long lowConfidenceItems = extraction.lineItems().stream()
                .filter(item -> item.confidence() < LINE_ITEM_REVIEW_CONFIDENCE_THRESHOLD)
                .count();
        if (lowConfidenceItems > 0) {
            reasons.add(lowConfidenceItems + " line item(s) need review");
        }
        return reasons.stream().filter(reason -> reason != null && !reason.isBlank()).distinct().toList();
    }

    private List<String> validationMessages(ValidationResult validation) {
        if (validation == null) {
            return List.of();
        }
        List<String> messages = new ArrayList<>();
        for (ReconciliationCheck check : validation.checks()) {
            if (check.status() == ReconciliationCheckStatus.FAILED) {
                messages.add(check.code() + " failed"
                        + (check.difference() == null ? "" : " by " + check.difference())
                        + (check.reasons().isEmpty() ? "" : ": " + String.join("; ", check.reasons())));
            }
        }
        messages.addAll(validation.failedRules());
        return messages.stream().filter(message -> message != null && !message.isBlank()).distinct().toList();
    }

    private List<String> warnings(List<ExtractionWarning> warnings) {
        if (warnings == null) {
            return List.of();
        }
        return warnings.stream()
                .filter(Objects::nonNull)
                .map(warning -> warning.message())
                .filter(message -> message != null && !message.isBlank())
                .distinct()
                .toList();
    }

    private String sourceType(InvoiceExtractionResult extraction) {
        return extraction.extraction() == null ? null : String.join(", ", extraction.extraction().sources());
    }

    private double overallConfidence(ConfidenceSummary confidence) {
        return confidence == null || confidence.overall() == null ? 0.0 : confidence.overall().confidence();
    }

    private BigDecimal firstAmount(BigDecimal... amounts) {
        for (BigDecimal amount : amounts) {
            if (amount != null) {
                return amount;
            }
        }
        return null;
    }

    private String firstNonBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value;
            }
        }
        return null;
    }

    private <T, R> R value(T value, java.util.function.Function<T, R> mapper) {
        return value == null ? null : mapper.apply(value);
    }
}
