package pt.finances.management.invoice.parser;

import pt.finances.management.invoice.model.Amounts;
import pt.finances.management.invoice.model.ArithmeticStatus;
import pt.finances.management.invoice.model.ConfidenceSummary;
import pt.finances.management.invoice.model.DocumentEvidence;
import pt.finances.management.invoice.model.EvidenceSource;
import pt.finances.management.invoice.model.ExtractionWarning;
import pt.finances.management.invoice.model.InvoiceExtractionResult;
import pt.finances.management.invoice.model.LegacyProduct;
import pt.finances.management.invoice.model.LineItem;
import pt.finances.management.invoice.model.ReconciliationCheckStatus;
import pt.finances.management.invoice.model.ReconstructedRow;
import pt.finances.management.invoice.model.ReviewInfo;
import pt.finances.management.invoice.model.RowClassification;
import pt.finances.management.invoice.model.RowRole;
import pt.finances.management.invoice.model.ValidationResult;
import pt.finances.management.invoice.model.WarningCode;
import pt.finances.management.invoice.model.WarningSeverity;
import pt.finances.management.invoice.ocr.OcrAttemptEvidence;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

public class InvoiceExtractionParser {

    public static final String SCHEMA_VERSION = "2026-08-05.v1";

    private final RowReconstructor rowReconstructor;
    private final RowRoleClassifier rowRoleClassifier;
    private final LineItemExtractor lineItemExtractor;
    private final LineItemFinancialReconstructor lineItemFinancialReconstructor;
    private final InvoiceFieldExtractor fieldExtractor;
    private final ReconciliationService reconciliationService;
    private final ConfidenceEngine confidenceEngine;
    private final ReviewPolicy reviewPolicy;
    private final ReviewSuggestionService reviewSuggestionService;

    public InvoiceExtractionParser() {
        PortugueseNumberParser numberParser = new PortugueseNumberParser();
        PortugueseDateParser dateParser = new PortugueseDateParser();
        this.rowReconstructor = new RowReconstructor();
        this.rowRoleClassifier = new RowRoleClassifier(numberParser, RowScoringConfig.defaults());
        this.lineItemExtractor = new LineItemExtractor(numberParser);
        this.lineItemFinancialReconstructor = new LineItemFinancialReconstructor();
        this.fieldExtractor = new InvoiceFieldExtractor(numberParser, dateParser);
        this.reconciliationService = new ReconciliationService();
        this.confidenceEngine = new ConfidenceEngine();
        this.reviewPolicy = new ReviewPolicy();
        this.reviewSuggestionService = new ReviewSuggestionService();
    }

    public InvoiceExtractionResult parse(ExtractionInput input) {
        String rawText = input.rawText() == null ? "" : input.rawText();
        String normalizedText = TextNormalizer.normalize(rawText);
        List<ExtractionWarning> warnings = new ArrayList<>(input.warnings());
        List<ReconstructedRow> rows = rowReconstructor.reconstruct(rawText, input.visualLines());
        List<RowClassification> classifications = rowRoleClassifier.classify(rows);
        List<LineItem> lineItems = lineItemExtractor.extract(rows, classifications);
        List<FieldExtractionSource> fieldSources = fieldSources(input, rows, classifications, rawText);
        FieldExtractionResult fields = fieldExtractor.extract(rows, classifications, rawText, input.documentLanguage(), fieldSources);
        LineItemFinancialReconstructionResult reconstructedFinancials = lineItemFinancialReconstructor.reconstruct(
                lineItems,
                fields.adjustments(),
                fields.amounts(),
                fieldSources
        );
        lineItems = reconstructedFinancials.lineItems();
        List<pt.finances.management.invoice.model.Adjustment> adjustments = reconstructedFinancials.adjustments();
        List<pt.finances.management.invoice.model.CandidateValue> candidates = new ArrayList<>(fields.candidates());
        candidates.addAll(reconstructedFinancials.candidates());
        ValidationResult validation = reconciliationService.validate(fields.amounts(), lineItems, adjustments, fields.payments());

        addParserWarnings(warnings, rows, classifications, lineItems, fields, validation, input);

        ConfidenceSummary confidence = confidenceEngine.summarize(
                fields.document(),
                fields.merchant(),
                fields.fiscal(),
                fields.amounts(),
                lineItems,
                fields.payments(),
                classifications,
                validation,
                warnings,
                candidates
        );
        ReviewSuggestionResult reviewSuggestions = reviewSuggestionService.suggest(
                lineItems,
                adjustments,
                fields.amounts(),
                candidates,
                validation
        );
        ReviewInfo review = withSuggestions(reviewPolicy.review(confidence, validation, warnings), reviewSuggestions);

        Map<String, RowClassification> byRowId = classifications.stream()
                .collect(Collectors.toMap(RowClassification::rowId, Function.identity()));
        List<ReconstructedRow> unclassifiedRows = rows.stream()
                .filter(row -> byRowId.get(row.id()) != null && byRowId.get(row.id()).role() == RowRole.UNKNOWN)
                .toList();

        DocumentEvidence evidence = new DocumentEvidence(
                rawText,
                normalizedText,
                input.pages(),
                input.tokens(),
                input.visualLines(),
                rows,
                classifications,
                fields.fieldEvidence(),
                candidates
        );

        Amounts amounts = fields.amounts();
        List<LegacyProduct> legacyProducts = lineItems.stream()
                .map(LegacyProduct::from)
                .toList();
        BigDecimal legacyTotal = amounts.grossTotal();
        BigDecimal legacySubtotal = amounts.subtotal();
        BigDecimal legacyTax = amounts.taxTotal();

        return new InvoiceExtractionResult(
                SCHEMA_VERSION,
                fields.document(),
                fields.merchant(),
                fields.customer(),
                fields.amounts(),
                fields.taxes(),
                lineItems,
                adjustments,
                fields.payments(),
                fields.paymentInstructions(),
                fields.fiscal(),
                fields.fuelDetails(),
                unclassifiedRows,
                evidence,
                input.extraction(),
                validation,
                confidence,
                warnings,
                review,
                legacyProducts,
                fields.document().issueDate(),
                fields.document().currency(),
                legacySubtotal,
                legacyTax,
                legacyTotal,
                "Local extraction from OCR/text tools. Review warnings, confidence, and evidence before using it for accounting.",
                rawText
        );
    }

    private ReviewInfo withSuggestions(ReviewInfo review, ReviewSuggestionResult suggestions) {
        List<String> actions = new ArrayList<>(review.suggestedActions());
        if (!suggestions.suggestions().isEmpty()) {
            actions.add("Review suggested field values before import");
        }
        return new ReviewInfo(
                review.state(),
                review.required(),
                review.reasons(),
                actions,
                suggestions.fields(),
                suggestions.suggestions()
        );
    }

    private List<FieldExtractionSource> fieldSources(ExtractionInput input,
                                                     List<ReconstructedRow> primaryRows,
                                                     List<RowClassification> primaryClassifications,
                                                     String primaryRawText) {
        List<FieldExtractionSource> sources = new ArrayList<>();
        OcrAttemptEvidence selectedAttempt = input.ocrAttempts()
                .stream()
                .filter(OcrAttemptEvidence::selected)
                .findFirst()
                .orElse(null);
        sources.add(FieldExtractionSource.primary(
                primaryRawText,
                input.primarySource(),
                primaryRows,
                input.tokens(),
                primaryClassifications,
                input.primarySource() == EvidenceSource.OCR ? selectedAttempt : null
        ));
        for (OcrAttemptEvidence attempt : input.ocrAttempts()) {
            if (attempt.selected()) {
                continue;
            }
            List<ReconstructedRow> attemptRows = prefixRows(
                    rowReconstructor.reconstruct(attempt.rawText(), attempt.visualLines()),
                    attempt.id()
            );
            if (attemptRows.isEmpty()) {
                continue;
            }
            List<RowClassification> attemptClassifications = rowRoleClassifier.classify(attemptRows);
            sources.add(FieldExtractionSource.fromAttempt(attempt, attemptRows, attemptClassifications));
        }
        return sources;
    }

    private List<ReconstructedRow> prefixRows(List<ReconstructedRow> rows, String prefix) {
        if (rows == null || rows.isEmpty()) {
            return List.of();
        }
        return rows.stream()
                .map(row -> new ReconstructedRow(
                        "%s:%s".formatted(prefix, row.id()),
                        row.page(),
                        row.index(),
                        row.rawText(),
                        row.normalizedText(),
                        row.x(),
                        row.y(),
                        row.width(),
                        row.height(),
                        row.sourceConfidence(),
                        row.tokenIds()
                ))
                .toList();
    }

    private void addParserWarnings(List<ExtractionWarning> warnings,
                                   List<ReconstructedRow> rows,
                                   List<RowClassification> classifications,
                                   List<LineItem> lineItems,
                                   FieldExtractionResult fields,
                                   ValidationResult validation,
                                   ExtractionInput input) {
        if (input.tokens() != null && !input.tokens().isEmpty()) {
            double averageOcrConfidence = input.tokens().stream()
                    .mapToDouble(token -> token.sourceConfidence())
                    .average()
                    .orElse(1.0);
            if (averageOcrConfidence < 0.45) {
                warnings.add(new ExtractionWarning(
                        WarningCode.LOW_OCR_QUALITY,
                        WarningSeverity.WARNING,
                        "/evidence/tokens",
                        "Average OCR token confidence is low; review extracted fields.",
                        List.of(),
                        "Review fields against the original document"
                ));
            }
        }

        if (lineItems.isEmpty()) {
            warnings.add(new ExtractionWarning(
                    WarningCode.NO_RELIABLE_LINE_ITEMS,
                    WarningSeverity.WARNING,
                    "/lineItems",
                    "No row had enough evidence to be safely treated as a line item.",
                    List.of(),
                    "Add missing products manually or import without line items after review"
            ));
        }

        if (validation.arithmeticStatus() == ArithmeticStatus.FAILED) {
            warnings.add(new ExtractionWarning(
                    WarningCode.TOTALS_DO_NOT_RECONCILE,
                    WarningSeverity.SEVERE,
                    "/validation",
                    "Extracted amounts do not reconcile within the configured tolerance.",
                    validation.conflictingFields(),
                    "Correct totals or line items before import"
            ));
        } else if (hasIncompleteFinancialReconciliation(validation)) {
            warnings.add(new ExtractionWarning(
                    WarningCode.TOTALS_NOT_FULLY_RECONCILABLE,
                    WarningSeverity.WARNING,
                    "/validation",
                    "Some arithmetic checks could not be evaluated because extracted monetary values are missing.",
                    validation.checks().stream()
                            .filter(check -> check.status() == ReconciliationCheckStatus.NOT_ENOUGH_DATA)
                            .flatMap(check -> check.evidenceIds().stream())
                            .distinct()
                            .toList(),
                    "Review missing item, adjustment, tax, or payment amounts if line-level reconciliation is required"
            ));
        }

        if (!fields.paymentInstructions().isEmpty()) {
            warnings.add(new ExtractionWarning(
                    WarningCode.PAYMENT_REFERENCE_NOT_CONFIRMED_PAYMENT,
                    WarningSeverity.INFO,
                    "/paymentInstructions",
                    "Payment references are instructions and were not treated as completed payments.",
                    fields.paymentInstructions().stream().flatMap(instruction -> instruction.evidenceIds().stream()).toList(),
                    "Confirm payment status separately"
            ));
        }

        for (RowClassification classification : classifications) {
            if (classification.role() == RowRole.ITEM
                    && classification.negativeSignals().stream().anyMatch(signal -> signal.contains("PAYMENT"))) {
                warnings.add(new ExtractionWarning(
                        WarningCode.POSSIBLE_PAYMENT_AS_ITEM,
                        WarningSeverity.WARNING,
                        "/lineItems",
                        "An item row also contains payment vocabulary and should be reviewed.",
                        classification.evidenceIds(),
                        "Confirm whether this row is a product or payment text"
                ));
            }
        }
    }

    private boolean hasIncompleteFinancialReconciliation(ValidationResult validation) {
        if (validation == null || validation.checks().isEmpty()) {
            return false;
        }
        return validation.checks().stream().anyMatch(check ->
                check.status() == ReconciliationCheckStatus.NOT_ENOUGH_DATA
                        && (check.code().equals("LINE_TOTALS_RECONCILE_TO_GROSS")
                        || check.code().equals("NET_PLUS_TAX_EQUALS_GROSS")
                        || check.code().equals("PAYMENT_RECONCILES_TO_GROSS")
                        || check.code().equals("COMPLETED_PAYMENTS_EQUAL_AMOUNT_PAID"))
        );
    }

    BigDecimal roundMoney(BigDecimal value) {
        return value == null ? null : value.setScale(2, RoundingMode.HALF_UP);
    }
}
