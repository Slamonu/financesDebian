package pt.finances.management.invoice.parser;

import pt.finances.management.invoice.model.Adjustment;
import pt.finances.management.invoice.model.Amounts;
import pt.finances.management.invoice.model.CandidateValue;
import pt.finances.management.invoice.model.DocumentData;
import pt.finances.management.invoice.model.EvidenceSource;
import pt.finances.management.invoice.model.FieldEvidence;
import pt.finances.management.invoice.model.FiscalData;
import pt.finances.management.invoice.model.FuelDetails;
import pt.finances.management.invoice.model.PartyData;
import pt.finances.management.invoice.model.Payment;
import pt.finances.management.invoice.model.PaymentInstruction;
import pt.finances.management.invoice.model.ReconstructedRow;
import pt.finances.management.invoice.model.RowClassification;
import pt.finances.management.invoice.model.RowRole;
import pt.finances.management.invoice.model.TaxBreakdown;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

public class InvoiceFieldExtractor {

    private static final Pattern NIF_VALUE_PATTERN = Pattern.compile("\\b(\\d{9})\\b");
    private static final Pattern NIF_CANDIDATE_PATTERN = Pattern.compile("\\b(\\d{8,10})\\b");
    private static final Pattern ATCUD_PATTERN = Pattern.compile("(?i)\\bATCUD\\s*[:\\-]?\\s*([A-Z0-9]+(?:\\s*[-/]\\s*[A-Z0-9]+)*)");
    private static final Pattern SOFTWARE_CERTIFICATE_PATTERN = Pattern.compile("(?i)certificad[oa].*?(\\d{3,8})\\s*/\\s*AT");
    private static final Pattern DOCUMENT_NUMBER_PATTERN = Pattern.compile(
            "(?i)(?:n[.ºo]?|numero|fatura|factura|recibo|documento|doc\\.?|ft|fs|fr)\\s*[:#/\\-]?\\s*([A-Z0-9][A-Z0-9./\\-]{2,})"
    );
    private static final Pattern TAX_RATE_PATTERN = Pattern.compile("(?<!\\d)(\\d{1,2})(?:[,.]0+)?\\s*%");
    private static final Pattern ENTITY_PATTERN = Pattern.compile("(?i)entidade\\s*[:\\-]?\\s*(\\d{5})");
    private static final Pattern REFERENCE_PATTERN = Pattern.compile("(?i)refer\\p{L}*\\s*[:\\-]?\\s*([\\d ]{9,})");
    private static final Pattern CARD_DIGITS_PATTERN = Pattern.compile("\\b(\\d{4,19})\\b");
    private static final Pattern PUMP_PATTERN = Pattern.compile("(?i)\\b(?:bomba|pump|pos)\\s*[:\\-]?\\s*([A-Z0-9]+)\\b");
    private static final Pattern ODOMETER_PATTERN = Pattern.compile("(?i)\\b(?:kms?|quil[oó]metros?|od[oó]metro)\\s*[:\\-]?\\s*(\\d{1,8})\\b");
    private static final Pattern PLATE_PATTERN = Pattern.compile("(?i)\\b(?:matr[ií]cula|plate)\\s*[:\\-]?\\s*([A-Z0-9\\-]{5,10})\\b");

    private static final double STRONG_CANDIDATE_THRESHOLD = 0.55;
    private static final double OCR_VARIANT_AGREEMENT_BONUS = 0.01;
    private static final double INDEPENDENT_EVIDENCE_AGREEMENT_BONUS = 0.05;
    private static final double INDEPENDENT_SOURCE_AGREEMENT_BONUS = 0.08;
    private static final double OCR_VARIANT_CONFLICT_PENALTY = 0.02;
    private static final double OCR_EVIDENCE_CONFLICT_PENALTY = 0.04;
    private static final double SOURCE_CONFLICT_PENALTY = 0.06;

    private final PortugueseNumberParser numberParser;
    private final PortugueseDateParser dateParser;
    private final PortugueseNifValidator nifValidator;

    public InvoiceFieldExtractor(PortugueseNumberParser numberParser, PortugueseDateParser dateParser) {
        this.numberParser = numberParser;
        this.dateParser = dateParser;
        this.nifValidator = new PortugueseNifValidator();
    }

    public FieldExtractionResult extract(List<ReconstructedRow> rows,
                                         List<RowClassification> classifications,
                                         String rawText,
                                         String language) {
        return extract(
                rows,
                classifications,
                rawText,
                language,
                List.of(FieldExtractionSource.primary(rawText, EvidenceSource.DERIVED, rows, classifications))
        );
    }

    public FieldExtractionResult extract(List<ReconstructedRow> rows,
                                         List<RowClassification> classifications,
                                         String rawText,
                                         String language,
                                         List<FieldExtractionSource> fieldSources) {
        Map<String, RowClassification> byRowId = classifications.stream()
                .collect(Collectors.toMap(RowClassification::rowId, Function.identity()));
        List<FieldEvidence> fieldEvidence = new ArrayList<>();
        List<CandidateValue> candidates = new ArrayList<>();
        List<FieldExtractionSource> sources = normalizeSources(rows, classifications, rawText, fieldSources);

        PartyData merchant = merchant(rows, byRowId, fieldEvidence, candidates);
        PartyData customer = customer(rows, byRowId, fieldEvidence, candidates);
        FiscalData fiscal = fiscal(sources, fieldEvidence, candidates);
        List<TaxBreakdown> taxes = taxes(rows, byRowId, fieldEvidence, candidates);
        List<Payment> payments = payments(rows, byRowId, fieldEvidence, candidates);
        List<PaymentInstruction> paymentInstructions = paymentInstructions(rows, byRowId, fieldEvidence, candidates);
        List<Adjustment> adjustments = adjustments(rows, byRowId);
        Amounts amounts = amounts(rows, byRowId, taxes, payments, adjustments, fieldEvidence, candidates, sources);
        DocumentData document = document(sources, rows, rawText, amounts, fiscal, language, fieldEvidence, candidates);
        FuelDetails fuelDetails = fuelDetails(rows, byRowId);

        return new FieldExtractionResult(
                document,
                merchant,
                customer,
                amounts,
                taxes,
                adjustments,
                payments,
                paymentInstructions,
                fiscal,
                fuelDetails,
                fieldEvidence,
                candidates
        );
    }

    private List<FieldExtractionSource> normalizeSources(List<ReconstructedRow> rows,
                                                         List<RowClassification> classifications,
                                                         String rawText,
                                                         List<FieldExtractionSource> fieldSources) {
        if (fieldSources == null || fieldSources.isEmpty()) {
            return List.of(FieldExtractionSource.primary(rawText, EvidenceSource.DERIVED, rows, classifications));
        }
        return fieldSources;
    }

    private PartyData merchant(List<ReconstructedRow> rows,
                               Map<String, RowClassification> classifications,
                               List<FieldEvidence> fields,
                               List<CandidateValue> candidates) {
        for (ReconstructedRow row : rows) {
            RowClassification classification = classifications.get(row.id());
            if (classification != null && classification.role() == RowRole.MERCHANT_HEADER && row.rawText().length() >= 3) {
                addCandidate(candidates, "/merchant/name", row.rawText(), row.normalizedText(), row.id(), classification.confidence(), "MERCHANT_HEADER_ROW");
                addField(fields, "/merchant/name", row.id(), classification.confidence());
                return new PartyData(row.rawText(), null, null, classification.confidence(), List.of(row.id()));
            }
        }
        return new PartyData(null, null, null, 0.0, List.of());
    }

    private PartyData customer(List<ReconstructedRow> rows,
                               Map<String, RowClassification> classifications,
                               List<FieldEvidence> fields,
                               List<CandidateValue> candidates) {
        for (ReconstructedRow row : rows) {
            RowClassification classification = classifications.get(row.id());
            if (classification != null && classification.role() == RowRole.CUSTOMER_METADATA) {
                String nif = firstMatch(NIF_VALUE_PATTERN, row.rawText()).orElse(null);
                addCandidate(candidates, "/customer/nif", nif, nif, row.id(), 0.72, "CUSTOMER_METADATA_ROW");
                addField(fields, "/customer/nif", row.id(), 0.72);
                return new PartyData(null, nif, null, 0.62, List.of(row.id()));
            }
        }
        return new PartyData(null, null, null, 0.0, List.of());
    }

    private FiscalData fiscal(List<FieldExtractionSource> sources,
                              List<FieldEvidence> fields,
                              List<CandidateValue> candidates) {
        List<String> evidenceIds = new ArrayList<>();

        List<FieldCandidate<String>> issuerNifs = scoreCandidateAgreement(nifCandidates(sources, "/fiscal/issuerNif"), false);
        List<FieldCandidate<String>> customerNifs = scoreCandidateAgreement(nifCandidates(sources, "/fiscal/customerNif"), false);
        List<FieldCandidate<String>> atcuds = scoreCandidateAgreement(atcudCandidates(sources), true);
        List<FieldCandidate<String>> certificates = scoreCandidateAgreement(certificateCandidates(sources), true);
        addCandidateValues(candidates, issuerNifs);
        addCandidateValues(candidates, customerNifs);
        addCandidateValues(candidates, atcuds);
        addCandidateValues(candidates, certificates);

        Optional<FieldCandidate<String>> issuerNif = bestNifCandidate(issuerNifs);
        Optional<FieldCandidate<String>> customerNif = bestNifCandidate(customerNifs);
        Optional<FieldCandidate<String>> atcud = bestCandidate(atcuds, 0.56);
        Optional<FieldCandidate<String>> certificate = bestCandidate(certificates, 0.56);

        issuerNif.ifPresent(candidate -> {
            addField(fields, candidate);
            evidenceIds.addAll(candidate.evidenceIds());
        });
        customerNif.ifPresent(candidate -> {
            addField(fields, candidate);
            evidenceIds.addAll(candidate.evidenceIds());
        });
        atcud.ifPresent(candidate -> {
            addField(fields, candidate);
            evidenceIds.addAll(candidate.evidenceIds());
        });
        certificate.ifPresent(candidate -> {
            addField(fields, candidate);
            evidenceIds.addAll(candidate.evidenceIds());
        });

        return new FiscalData(
                issuerNif.map(FieldCandidate::value).orElse(null),
                customerNif.map(FieldCandidate::value).orElse(null),
                atcud.map(FieldCandidate::value).orElse(null),
                certificate.map(FieldCandidate::value).orElse(null),
                null,
                "NOT_ATTEMPTED",
                evidenceIds.isEmpty() ? 0.0 : 0.78,
                evidenceIds
        );
    }

    private DocumentData document(List<FieldExtractionSource> sources,
                                  List<ReconstructedRow> rows,
                                  String rawText,
                                  Amounts amounts,
                                  FiscalData fiscal,
                                  String language,
                                  List<FieldEvidence> fields,
                                  List<CandidateValue> candidates) {
        String documentType = documentType(rows);
        String documentNumber = documentNumber(sources, fields, candidates);
        String issueDate = issueDate(sources, rawText, fields, candidates);
        String currency = amounts.grossTotal() != null || TextNormalizer.normalize(rawText).contains("iva") ? "EUR" : null;
        if (currency != null) {
            addCandidate(candidates, "/document/currency", currency, currency, "document", 0.8, "EUR_OR_IVA_TEXT");
        }
        return new DocumentData(documentType, documentNumber, null, issueDate, null, null, currency, language);
    }

    private String documentType(List<ReconstructedRow> rows) {
        String normalized = rows.stream().map(ReconstructedRow::normalizedText).collect(Collectors.joining(" "));
        if (normalized.contains("nota de credito")) {
            return "CREDIT_NOTE";
        }
        if (normalized.contains("nota de debito")) {
            return "DEBIT_NOTE";
        }
        if (normalized.contains("fatura-recibo") || normalized.contains("factura-recibo")) {
            return "INVOICE_RECEIPT";
        }
        if (normalized.contains("fatura simplificada") || normalized.contains("factura simplificada")) {
            return "SIMPLIFIED_INVOICE";
        }
        if (normalized.contains("recibo")) {
            return "RECEIPT";
        }
        if (normalized.contains("fatura") || normalized.contains("factura")) {
            return "INVOICE";
        }
        return null;
    }

    private String documentNumber(List<FieldExtractionSource> sources,
                                  List<FieldEvidence> fields,
                                  List<CandidateValue> candidates) {
        List<FieldCandidate<String>> numberCandidates = scoreCandidateAgreement(documentNumberCandidates(sources), true);
        addCandidateValues(candidates, numberCandidates);
        Optional<FieldCandidate<String>> selected = bestCandidate(numberCandidates, 0.52);
        selected.ifPresent(candidate -> addField(fields, candidate));
        return selected.map(FieldCandidate::value).orElse(null);
    }

    private List<FieldCandidate<String>> documentNumberCandidates(List<FieldExtractionSource> sources) {
        List<FieldCandidate<String>> fieldCandidates = new ArrayList<>();
        for (FieldExtractionSource source : sources) {
            for (ReconstructedRow row : source.rows()) {
                if (row.index() > 15) {
                    break;
                }
                Matcher matcher = DOCUMENT_NUMBER_PATTERN.matcher(row.rawText());
                while (matcher.find()) {
                    String value = matcher.group(1) == null ? "" : matcher.group(1).strip();
                    String compact = value.replaceAll("\\s+", "");
                    if (compact.length() < 4 || compact.chars().noneMatch(Character::isDigit)) {
                        continue;
                    }

                    List<String> reasons = new ArrayList<>(List.of("DOCUMENT_NUMBER_PATTERN"));
                    double score = 0.14
                            + sourceConfidenceContribution(source)
                            + rowConfidenceContribution(row) * 0.5;
                    String normalized = row.normalizedText();
                    if (containsAny(normalized, "fatura simplificada", "factura simplificada", "fatura recibo", "factura recibo")) {
                        score += 0.12;
                        reasons.add("EXACT_DOCUMENT_NUMBER_LABEL");
                    } else if (containsAny(normalized, "fatura", "factura", "recibo", "documento", "doc", " nfr ", "nfr ")) {
                        score += 0.06;
                        reasons.add("WEAK_DOCUMENT_NUMBER_LABEL");
                    }
                    if (row.index() <= 8 || row.y() <= 0.25) {
                        score += 0.06;
                        reasons.add("DOCUMENT_HEADER_REGION");
                    } else if (row.index() <= 15 || row.y() <= 0.40) {
                        score += 0.03;
                        reasons.add("POSSIBLE_DOCUMENT_HEADER_REGION");
                    }
                    if (strongDocumentNumberSyntax(compact)) {
                        score += 0.18;
                        reasons.add("EXPECTED_DOCUMENT_NUMBER_SYNTAX");
                    } else {
                        score += 0.06;
                        reasons.add("LOOSE_DOCUMENT_NUMBER_SYNTAX");
                    }
                    long digitCount = compact.chars().filter(Character::isDigit).count();
                    if (digitCount >= 2 && compact.length() <= 30) {
                        score += 0.05;
                        reasons.add("PLAUSIBLE_DOCUMENT_NUMBER_CHARACTERS");
                    } else {
                        score -= 0.06;
                        reasons.add("WEAK_DOCUMENT_NUMBER_CHARACTERS");
                    }
                    if (compact.length() > 36) {
                        score -= 0.04;
                        reasons.add("LONG_NOISY_DOCUMENT_NUMBER");
                    }
                    if (source.primary()) {
                        score += 0.02;
                        reasons.add("PRIMARY_TEXT_SOURCE");
                    }
                    fieldCandidates.add(new FieldCandidate<>(
                            "/document/number",
                            compact,
                            compact,
                            source.source(),
                            source.sourceAttemptId(),
                            List.of(row.id()),
                            clamp(score),
                            reasons,
                            source.evidenceFamilyKey(row),
                            source.sourceFamilyKey()
                    ));
                }
            }
        }
        return fieldCandidates;
    }

    private String issueDate(List<FieldExtractionSource> sources,
                             String rawText,
                             List<FieldEvidence> fields,
                             List<CandidateValue> candidates) {
        List<FieldCandidate<String>> dateCandidates = scoreCandidateAgreement(dateCandidates(sources), true);
        addCandidateValues(candidates, dateCandidates);
        Optional<FieldCandidate<String>> selected = bestCandidate(dateCandidates, 0.52);
        selected.ifPresent(candidate -> addField(fields, candidate));
        if (selected.isPresent()) {
            return selected.get().value();
        }

        Optional<String> firstDate = dateParser.firstDate(rawText);
        firstDate.ifPresent(date -> addCandidate(candidates, "/document/issueDate", date, date, "document", 0.45, "FIRST_DATE_CANDIDATE"));
        return firstDate.orElse(null);
    }

    private boolean strongDocumentNumberSyntax(String value) {
        if (value == null || value.isBlank()) {
            return false;
        }
        String compact = value.strip();
        long digitCount = compact.chars().filter(Character::isDigit).count();
        boolean hasSeparator = compact.contains("/") || compact.contains("-") || compact.contains(".");
        boolean hasLetter = compact.chars().anyMatch(Character::isLetter);
        return compact.length() >= 5
                && compact.length() <= 30
                && digitCount >= 2
                && hasSeparator
                && (hasLetter || digitCount >= 4)
                && compact.matches("(?i)[A-Z0-9./\\-]+");
    }

    private Amounts amounts(List<ReconstructedRow> rows,
                            Map<String, RowClassification> classifications,
                            List<TaxBreakdown> taxes,
                            List<Payment> payments,
                            List<Adjustment> adjustments,
                            List<FieldEvidence> fields,
                            List<CandidateValue> candidates,
                            List<FieldExtractionSource> sources) {
        BigDecimal subtotal = amountForRole(rows, classifications, RowRole.SUBTOTAL, "/amounts/subtotal", fields, candidates).orElse(null);
        BigDecimal discountTotal = sumAdjustments(adjustments, "DISCOUNT");
        BigDecimal feeTotal = sumAdjustments(adjustments, "FEE");
        BigDecimal taxTotal = taxTotal(rows, classifications, taxes, fields, candidates).orElse(null);
        BigDecimal grossTotal = grossTotal(sources, fields, candidates).orElse(null);
        BigDecimal amountPaid = sumPayments(payments);
        BigDecimal netTotal = subtotal;
        if (netTotal == null && taxes != null && !taxes.isEmpty()) {
            List<BigDecimal> taxableBases = taxes.stream()
                    .map(TaxBreakdown::taxableBase)
                    .filter(value -> value != null)
                    .toList();
            if (!taxableBases.isEmpty()) {
                BigDecimal baseSum = taxableBases.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
                netTotal = baseSum.setScale(2, RoundingMode.HALF_UP);
            }
        }

        return new Amounts(subtotal, discountTotal, feeTotal, netTotal, taxTotal, grossTotal, amountPaid, null, null);
    }

    private Optional<BigDecimal> amountForRole(List<ReconstructedRow> rows,
                                               Map<String, RowClassification> classifications,
                                               RowRole role,
                                               String path,
                                               List<FieldEvidence> fields,
                                               List<CandidateValue> candidates) {
        for (ReconstructedRow row : rows) {
            RowClassification classification = classifications.get(row.id());
            if (classification != null && classification.role() == role) {
                List<BigDecimal> values = numberParser.moneyValues(row.rawText());
                if (!values.isEmpty()) {
                    BigDecimal value = values.getLast();
                    addCandidate(candidates, path, value.toPlainString(), value.toPlainString(), row.id(), classification.confidence(), role.name());
                    addField(fields, path, row.id(), classification.confidence());
                    return Optional.of(value);
                }
            }
        }
        return Optional.empty();
    }

    private Optional<BigDecimal> grossTotal(List<FieldExtractionSource> sources,
                                            List<FieldEvidence> fields,
                                            List<CandidateValue> candidates) {
        List<FieldCandidate<BigDecimal>> totalCandidates = scoreCandidateAgreement(grossTotalCandidates(sources), true);
        addCandidateValues(candidates, totalCandidates);
        Optional<FieldCandidate<BigDecimal>> selected = bestCandidate(totalCandidates, 0.58);
        selected.ifPresent(candidate -> addField(fields, candidate));
        return selected.map(FieldCandidate::value);
    }

    private List<FieldCandidate<String>> nifCandidates(List<FieldExtractionSource> sources, String fieldPath) {
        List<FieldCandidate<String>> fieldCandidates = new ArrayList<>();
        boolean customerPath = fieldPath.endsWith("/customerNif");
        for (FieldExtractionSource source : sources) {
            for (ReconstructedRow row : source.rows()) {
                String normalized = row.normalizedText();
                boolean customerContext = containsAny(normalized, "cliente", "contribuinte", "adquirente", "consumidor");
                if (customerPath != customerContext) {
                    continue;
                }

                Matcher matcher = NIF_CANDIDATE_PATTERN.matcher(row.rawText());
                while (matcher.find()) {
                    String value = nifValidator.digits(matcher.group(1));
                    boolean exactLabel = containsAny(normalized, "nif", "nipc");
                    boolean fiscalContext = exactLabel || containsAny(normalized, "fiscal", "contribuinte");
                    boolean expectedRegion = row.index() <= 14 || row.y() <= 0.36;
                    if (!fiscalContext && !expectedRegion) {
                        continue;
                    }

                    List<String> reasons = new ArrayList<>();
                    double score = 0.08 + sourceConfidenceContribution(source) + rowConfidenceContribution(row);
                    if (source.primary()) {
                        score += 0.03;
                        reasons.add("PRIMARY_TEXT_SOURCE");
                    }
                    if (exactLabel) {
                        score += 0.18;
                        reasons.add("EXACT_NIF_LABEL");
                    } else if (fiscalContext) {
                        score += 0.12;
                        reasons.add("FISCAL_IDENTIFIER_CONTEXT");
                    } else {
                        score += 0.08;
                        reasons.add("EXPECTED_NIF_REGION");
                    }
                    if (nifValidator.hasValidFormat(value)) {
                        score += 0.18;
                        reasons.add("VALID_NIF_FORMAT");
                    } else {
                        reasons.add("INVALID_NIF_LENGTH");
                    }
                    if (nifValidator.hasValidChecksum(value)) {
                        score += 0.28;
                        reasons.add("VALID_NIF_CHECKSUM");
                    } else if (nifValidator.hasValidFormat(value)) {
                        reasons.add("INVALID_NIF_CHECKSUM");
                    }

                    fieldCandidates.add(new FieldCandidate<>(
                            fieldPath,
                            value,
                            value,
                            source.source(),
                            source.sourceAttemptId(),
                            List.of(row.id()),
                            clamp(score),
                            reasons,
                            source.evidenceFamilyKey(row),
                            source.sourceFamilyKey()
                    ));
                }
            }
        }
        return fieldCandidates;
    }

    private List<FieldCandidate<String>> atcudCandidates(List<FieldExtractionSource> sources) {
        List<FieldCandidate<String>> fieldCandidates = new ArrayList<>();
        for (FieldExtractionSource source : sources) {
            for (ReconstructedRow row : source.rows()) {
                Optional<String> match = firstMatch(ATCUD_PATTERN, row.rawText())
                        .map(value -> value.replaceAll("\\s+", ""));
                if (match.isEmpty()) {
                    continue;
                }

                String value = match.get();
                List<String> reasons = new ArrayList<>(List.of("ATCUD_LABEL"));
                double score = 0.18
                        + sourceConfidenceContribution(source)
                        + rowConfidenceContribution(row) * 0.5
                        + 0.12;
                if (value.matches("[A-Z0-9]{4,}[-/][A-Z0-9]{3,}")) {
                    score += 0.16;
                    reasons.add("VALID_ATCUD_SHAPE");
                } else {
                    score += 0.03;
                    reasons.add("WEAK_ATCUD_SHAPE");
                }
                if (value.matches("[A-Z0-9\\-/]{8,}") && value.chars().anyMatch(Character::isDigit)) {
                    score += 0.08;
                    reasons.add("ATCUD_CHARACTER_SEQUENCE");
                } else {
                    reasons.add("WEAK_ATCUD_CHARACTERS");
                }
                if (source.primary()) {
                    score += 0.02;
                    reasons.add("PRIMARY_TEXT_SOURCE");
                }
                fieldCandidates.add(new FieldCandidate<>(
                        "/fiscal/atcud",
                        value,
                        value,
                        source.source(),
                        source.sourceAttemptId(),
                        List.of(row.id()),
                        clamp(score),
                        reasons,
                        source.evidenceFamilyKey(row),
                        source.sourceFamilyKey()
                ));
            }
        }
        return fieldCandidates;
    }

    private List<FieldCandidate<String>> certificateCandidates(List<FieldExtractionSource> sources) {
        List<FieldCandidate<String>> fieldCandidates = new ArrayList<>();
        for (FieldExtractionSource source : sources) {
            for (ReconstructedRow row : source.rows()) {
                Optional<String> match = firstMatch(SOFTWARE_CERTIFICATE_PATTERN, row.rawText());
                if (match.isEmpty()) {
                    continue;
                }
                List<String> reasons = new ArrayList<>(List.of("SOFTWARE_CERTIFICATE_TEXT"));
                double score = 0.44 + sourceConfidenceContribution(source) + rowConfidenceContribution(row);
                if (source.primary()) {
                    score += 0.03;
                    reasons.add("PRIMARY_TEXT_SOURCE");
                }
                fieldCandidates.add(new FieldCandidate<>(
                        "/fiscal/softwareCertificateNumber",
                        match.get(),
                        match.get(),
                        source.source(),
                        source.sourceAttemptId(),
                        List.of(row.id()),
                        clamp(score),
                        reasons,
                        source.evidenceFamilyKey(row),
                        source.sourceFamilyKey()
                ));
            }
        }
        return fieldCandidates;
    }

    private List<FieldCandidate<String>> dateCandidates(List<FieldExtractionSource> sources) {
        List<FieldCandidate<String>> fieldCandidates = new ArrayList<>();
        for (FieldExtractionSource source : sources) {
            for (ReconstructedRow row : source.rows()) {
                List<String> dates = dateParser.allDates(row.rawText());
                if (dates.isEmpty()) {
                    continue;
                }
                for (String date : dates) {
                    String normalized = row.normalizedText();
                    List<String> reasons = new ArrayList<>(List.of("VALID_DATE_FORMAT"));
                    double score = 0.35 + sourceConfidenceContribution(source) + rowConfidenceContribution(row) + 0.20;
                    if (containsAny(normalized, "data de emissao", "data emissao", "emissao", "data da operacao")) {
                        score += 0.18;
                        reasons.add("EXACT_DATE_LABEL");
                    } else if (containsAny(normalized, "data", "date", "rete")) {
                        score += 0.08;
                        reasons.add("WEAK_DATE_LABEL");
                    }
                    if (row.index() <= 18 || row.y() <= 0.45) {
                        score += 0.05;
                        reasons.add("EXPECTED_DOCUMENT_DATE_REGION");
                    }
                    if (source.primary()) {
                        score += 0.03;
                        reasons.add("PRIMARY_TEXT_SOURCE");
                    }
                    fieldCandidates.add(new FieldCandidate<>(
                            "/document/issueDate",
                            date,
                            date,
                            source.source(),
                            source.sourceAttemptId(),
                            List.of(row.id()),
                            clamp(score),
                            reasons,
                            source.evidenceFamilyKey(row),
                            source.sourceFamilyKey()
                    ));
                }
            }
        }
        return fieldCandidates;
    }

    private List<FieldCandidate<BigDecimal>> grossTotalCandidates(List<FieldExtractionSource> sources) {
        List<FieldCandidate<BigDecimal>> fieldCandidates = new ArrayList<>();
        for (FieldExtractionSource source : sources) {
            for (ReconstructedRow row : source.rows()) {
                RowClassification classification = source.classifications().get(row.id());
                if (classification == null || classification.role() != RowRole.TOTAL) {
                    continue;
                }
                List<BigDecimal> values = numberParser.moneyValues(row.rawText());
                if (values.isEmpty()) {
                    continue;
                }
                BigDecimal value = values.getLast();
                String normalized = row.normalizedText();
                List<String> reasons = new ArrayList<>(List.of("TOTAL_ROW", "VALID_MONEY_FORMAT"));
                double score = 0.34
                        + Math.min(0.36, Math.max(0.0, classification.confidence()) * 0.36)
                        + sourceConfidenceContribution(source)
                        + rowConfidenceContribution(row);
                if (containsAny(normalized, "total a pagar", "total euros", "total final")) {
                    score += 0.14;
                    reasons.add("EXACT_TOTAL_LABEL");
                } else {
                    reasons.add("FUZZY_OR_CONTEXT_TOTAL_LABEL");
                }
                if (source.primary()) {
                    score += 0.03;
                    reasons.add("PRIMARY_TEXT_SOURCE");
                }
                fieldCandidates.add(new FieldCandidate<>(
                        "/amounts/grossTotal",
                        value,
                        value.toPlainString(),
                        source.source(),
                        source.sourceAttemptId(),
                        List.of(row.id()),
                        Math.min(0.96, clamp(score)),
                        reasons,
                        source.evidenceFamilyKey(row),
                        source.sourceFamilyKey()
                ));
            }
        }
        return fieldCandidates;
    }

    private Optional<BigDecimal> taxTotal(List<ReconstructedRow> rows,
                                          Map<String, RowClassification> classifications,
                                          List<TaxBreakdown> taxes,
                                          List<FieldEvidence> fields,
                                          List<CandidateValue> candidates) {
        for (ReconstructedRow row : rows) {
            RowClassification classification = classifications.get(row.id());
            if (classification != null && classification.role() == RowRole.TAX_SUMMARY
                    && containsAny(row.normalizedText(), "valor do iva", "total iva", "iva total")) {
                List<BigDecimal> values = numberParser.moneyValues(row.rawText());
                if (!values.isEmpty()) {
                    BigDecimal value = values.getLast();
                    addCandidate(candidates, "/amounts/taxTotal", value.toPlainString(), value.toPlainString(), row.id(), 0.78, "IVA_TOTAL_ROW");
                    addField(fields, "/amounts/taxTotal", row.id(), 0.78);
                    return Optional.of(value);
                }
            }
        }
        List<BigDecimal> taxAmounts = taxes.stream()
                .map(TaxBreakdown::taxAmount)
                .filter(value -> value != null)
                .toList();
        if (!taxAmounts.isEmpty()) {
            BigDecimal taxSum = taxAmounts.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
            return Optional.of(taxSum.setScale(2, RoundingMode.HALF_UP));
        }
        return Optional.empty();
    }

    private List<TaxBreakdown> taxes(List<ReconstructedRow> rows,
                                     Map<String, RowClassification> classifications,
                                     List<FieldEvidence> fields,
                                     List<CandidateValue> candidates) {
        List<TaxBreakdown> taxes = new ArrayList<>();
        for (ReconstructedRow row : rows) {
            RowClassification classification = classifications.get(row.id());
            if (classification == null || classification.role() != RowRole.TAX_SUMMARY) {
                continue;
            }
            Matcher rateMatcher = TAX_RATE_PATTERN.matcher(row.rawText());
            List<BigDecimal> values = numberParser.moneyValues(row.rawText());
            if (!rateMatcher.find() || values.size() < 2) {
                continue;
            }
            BigDecimal rate = numberParser.parseDecimal(rateMatcher.group(1)).orElse(null);
            BigDecimal taxableBase = values.get(values.size() - 2);
            BigDecimal taxAmount = values.getLast();
            String id = row.id();
            taxes.add(new TaxBreakdown(null, "STANDARD", rate, taxableBase, taxAmount, classification.confidence(), List.of(id)));
            addField(fields, "/taxes/%d".formatted(taxes.size() - 1), id, classification.confidence());
            addCandidate(candidates, "/taxes/%d/taxAmount".formatted(taxes.size() - 1), taxAmount.toPlainString(), taxAmount.toPlainString(), id, classification.confidence(), "TAX_SUMMARY_ROW");
        }
        return taxes;
    }

    private List<Adjustment> adjustments(List<ReconstructedRow> rows, Map<String, RowClassification> classifications) {
        List<Adjustment> adjustments = new ArrayList<>();
        int index = 1;
        for (ReconstructedRow row : rows) {
            RowClassification classification = classifications.get(row.id());
            if (classification == null || (classification.role() != RowRole.DISCOUNT && classification.role() != RowRole.FEE)) {
                continue;
            }
            List<BigDecimal> values = numberParser.moneyValues(row.rawText());
            String type = classification.role() == RowRole.DISCOUNT ? "DISCOUNT" : "FEE";
            BigDecimal amount = values.isEmpty() ? null : values.getLast();
            adjustments.add(new Adjustment("adjustment-%04d".formatted(index++), type, row.rawText(), amount, classification.confidence(), List.of(row.id())));
        }
        return adjustments;
    }

    private List<Payment> payments(List<ReconstructedRow> rows,
                                   Map<String, RowClassification> classifications,
                                   List<FieldEvidence> fields,
                                   List<CandidateValue> candidates) {
        List<Payment> payments = new ArrayList<>();
        int index = 1;
        for (ReconstructedRow row : rows) {
            RowClassification classification = classifications.get(row.id());
            if (classification == null || classification.role() != RowRole.PAYMENT) {
                continue;
            }
            List<BigDecimal> values = numberParser.moneyValues(row.rawText());
            BigDecimal amount = values.isEmpty() ? null : values.getLast();
            String cardNetwork = cardNetwork(row.normalizedText());
            String cardLastFour = cardLastFour(row.rawText());
            String authorizationReference = authorizationReference(row.rawText());
            if (amount == null && cardNetwork == null && cardLastFour == null && authorizationReference == null) {
                continue;
            }
            Payment payment = new Payment(
                    "payment-%04d".formatted(index++),
                    paymentType(row.normalizedText()),
                    "COMPLETED",
                    amount,
                    cardNetwork,
                    cardLastFour,
                    authorizationReference,
                    classification.confidence(),
                    List.of(row.id())
            );
            payments.add(payment);
            addField(fields, "/payments/%d".formatted(payments.size() - 1), row.id(), classification.confidence());
            if (amount != null) {
                addCandidate(candidates, "/payments/%d/amount".formatted(payments.size() - 1), amount.toPlainString(), amount.toPlainString(), row.id(), classification.confidence(), "PAYMENT_ROW");
            }
        }
        return payments;
    }

    private List<PaymentInstruction> paymentInstructions(List<ReconstructedRow> rows,
                                                         Map<String, RowClassification> classifications,
                                                         List<FieldEvidence> fields,
                                                         List<CandidateValue> candidates) {
        List<PaymentInstruction> instructions = new ArrayList<>();
        int index = 1;
        for (ReconstructedRow row : rows) {
            RowClassification classification = classifications.get(row.id());
            if (classification == null || classification.role() != RowRole.PAYMENT_INSTRUCTION) {
                continue;
            }
            List<BigDecimal> values = numberParser.moneyValues(row.rawText());
            BigDecimal amount = values.isEmpty() ? null : values.getLast();
            String entity = firstMatch(ENTITY_PATTERN, row.rawText()).orElse(null);
            String reference = firstMatch(REFERENCE_PATTERN, row.rawText())
                    .map(value -> value.replaceAll("\\s+", ""))
                    .orElse(null);
            if (entity == null || reference == null || amount == null) {
                continue;
            }
            instructions.add(new PaymentInstruction(
                    "instruction-%04d".formatted(index++),
                    "MULTIBANCO",
                    entity,
                    reference,
                    amount,
                    "PENDING",
                    classification.confidence(),
                    List.of(row.id())
            ));
            addField(fields, "/paymentInstructions/%d".formatted(instructions.size() - 1), row.id(), classification.confidence());
            if (amount != null) {
                addCandidate(candidates, "/paymentInstructions/%d/amount".formatted(instructions.size() - 1), amount.toPlainString(), amount.toPlainString(), row.id(), classification.confidence(), "PAYMENT_INSTRUCTION_AMOUNT");
            }
        }
        return instructions;
    }

    private FuelDetails fuelDetails(List<ReconstructedRow> rows, Map<String, RowClassification> classifications) {
        String pumpNumber = null;
        String odometer = null;
        String plate = null;
        List<String> metadataRows = new ArrayList<>();
        List<String> evidenceIds = new ArrayList<>();
        for (ReconstructedRow row : rows) {
            RowClassification classification = classifications.get(row.id());
            if (classification == null || classification.role() != RowRole.FUEL_METADATA) {
                continue;
            }
            metadataRows.add(row.rawText());
            evidenceIds.add(row.id());
            pumpNumber = pumpNumber == null ? firstMatch(PUMP_PATTERN, row.rawText()).orElse(null) : pumpNumber;
            odometer = odometer == null ? firstMatch(ODOMETER_PATTERN, row.rawText()).orElse(null) : odometer;
            plate = plate == null ? firstMatch(PLATE_PATTERN, row.rawText()).orElse(null) : plate;
        }
        return new FuelDetails(pumpNumber, plate, odometer, metadataRows, metadataRows.isEmpty() ? 0.0 : 0.62, evidenceIds);
    }

    private BigDecimal sumAdjustments(List<Adjustment> adjustments, String type) {
        List<BigDecimal> amounts = adjustments.stream()
                .filter(adjustment -> type.equals(adjustment.type()))
                .map(Adjustment::amount)
                .filter(value -> value != null)
                .toList();
        if (amounts.isEmpty()) {
            return null;
        }
        BigDecimal total = amounts.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        return total.setScale(2, RoundingMode.HALF_UP);
    }

    private BigDecimal sumPayments(List<Payment> payments) {
        List<BigDecimal> amounts = payments.stream()
                .map(Payment::amount)
                .filter(value -> value != null)
                .toList();
        if (amounts.isEmpty()) {
            return null;
        }
        BigDecimal total = amounts.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        return total.setScale(2, RoundingMode.HALF_UP);
    }

    private String paymentType(String normalized) {
        if (containsAny(normalized, "cartao", "visa", "mastercard", "maestro") || looksLikeCardPayment(normalized)) {
            return "CARD";
        }
        if (containsAny(normalized, "dinheiro", "numerario")) {
            return "CASH";
        }
        if (containsAny(normalized, "transferencia")) {
            return "BANK_TRANSFER";
        }
        return "UNKNOWN";
    }

    private boolean looksLikeCardPayment(String normalized) {
        return SemanticTextMatcher.bestTokenMatch(normalized, List.of("cartao"), 0.74).isPresent()
                && SemanticTextMatcher.bestTokenMatch(normalized, List.of("bancario"), 0.74).isPresent();
    }

    private String cardNetwork(String normalized) {
        if (normalized.contains("visa")) {
            return "VISA";
        }
        if (normalized.contains("mastercard")) {
            return "MASTERCARD";
        }
        if (normalized.contains("maestro")) {
            return "MAESTRO";
        }
        return null;
    }

    private String cardLastFour(String rawText) {
        Matcher matcher = CARD_DIGITS_PATTERN.matcher(rawText);
        String candidate = null;
        while (matcher.find()) {
            candidate = matcher.group(1);
        }
        if (candidate == null || candidate.length() < 4) {
            return null;
        }
        return candidate.substring(candidate.length() - 4);
    }

    private String authorizationReference(String rawText) {
        Matcher matcher = Pattern.compile("(?i)(?:autorizacao|autor\\.?|auth)\\s*[:\\-]?\\s*([A-Z0-9]{3,})").matcher(rawText);
        return matcher.find() ? matcher.group(1) : null;
    }

    private <T> List<FieldCandidate<T>> scoreCandidateAgreement(List<FieldCandidate<T>> candidates, boolean penalizeConflicts) {
        if (candidates == null || candidates.isEmpty()) {
            return List.of();
        }
        Map<String, List<FieldCandidate<T>>> candidatesByValue = new HashMap<>();
        Map<String, Set<String>> evidenceFamiliesByValue = new HashMap<>();
        Map<String, Set<String>> sourceFamiliesByValue = new HashMap<>();
        for (FieldCandidate<T> candidate : candidates) {
            candidatesByValue.computeIfAbsent(candidate.normalizedValue(), ignored -> new ArrayList<>()).add(candidate);
            evidenceFamiliesByValue.computeIfAbsent(candidate.normalizedValue(), ignored -> new LinkedHashSet<>())
                    .add(candidate.evidenceFamilyKey());
            sourceFamiliesByValue.computeIfAbsent(candidate.normalizedValue(), ignored -> new LinkedHashSet<>())
                    .add(candidate.sourceFamilyKey());
        }

        List<FieldCandidate<T>> strongCandidates = candidates.stream()
                .filter(candidate -> candidate.confidence() >= STRONG_CANDIDATE_THRESHOLD)
                .toList();
        long strongDistinctValues = strongCandidates.stream()
                .map(FieldCandidate::normalizedValue)
                .distinct()
                .count();
        long strongSourceFamilies = strongCandidates.stream()
                .map(FieldCandidate::sourceFamilyKey)
                .distinct()
                .count();
        long strongEvidenceFamilies = strongCandidates.stream()
                .map(FieldCandidate::evidenceFamilyKey)
                .distinct()
                .count();
        boolean allStrongOcr = !strongCandidates.isEmpty()
                && strongCandidates.stream()
                .allMatch(candidate -> candidate.source() == EvidenceSource.OCR);
        boolean hasSourceConflict = penalizeConflicts && strongDistinctValues > 1 && strongSourceFamilies > 1;
        boolean hasOcrEvidenceConflict = penalizeConflicts
                && !hasSourceConflict
                && strongDistinctValues > 1
                && strongEvidenceFamilies > 1
                && allStrongOcr;
        boolean hasOcrVariantConflict = penalizeConflicts
                && !hasSourceConflict
                && !hasOcrEvidenceConflict
                && strongDistinctValues > 1
                && allStrongOcr;

        List<FieldCandidate<T>> scored = new ArrayList<>();
        for (FieldCandidate<T> candidate : candidates) {
            double score = candidate.confidence();
            List<String> reasons = new ArrayList<>(candidate.reasons());
            List<FieldCandidate<T>> matchingCandidates = candidatesByValue.getOrDefault(candidate.normalizedValue(), List.of());
            int rawCandidateCount = matchingCandidates.size();
            int evidenceFamilyCount = evidenceFamiliesByValue.getOrDefault(candidate.normalizedValue(), Set.of()).size();
            int sourceFamilyCount = sourceFamiliesByValue.getOrDefault(candidate.normalizedValue(), Set.of()).size();
            int conflictingEvidenceFamilyCount = conflictingFamilyCount(strongCandidates, candidate.normalizedValue(), FieldCandidate::evidenceFamilyKey);
            int conflictingSourceFamilyCount = conflictingFamilyCount(strongCandidates, candidate.normalizedValue(), FieldCandidate::sourceFamilyKey);
            long rawOcrCandidateCount = matchingCandidates.stream()
                    .filter(matching -> matching.source() == EvidenceSource.OCR)
                    .count();

            if (sourceFamilyCount > 1) {
                score += INDEPENDENT_SOURCE_AGREEMENT_BONUS;
                reasons.add("INDEPENDENT_SOURCE_AGREEMENT");
            } else if (evidenceFamilyCount > 1) {
                score += INDEPENDENT_EVIDENCE_AGREEMENT_BONUS;
                reasons.add("INDEPENDENT_EVIDENCE_AGREEMENT");
            } else if (rawOcrCandidateCount > 1 && candidate.source() == EvidenceSource.OCR) {
                score += OCR_VARIANT_AGREEMENT_BONUS;
                reasons.add("OCR_VARIANTS_AGREE");
            }
            if (hasSourceConflict && candidate.confidence() >= STRONG_CANDIDATE_THRESHOLD) {
                score -= SOURCE_CONFLICT_PENALTY;
                reasons.add("SOURCE_CONFLICT");
            } else if (hasOcrEvidenceConflict && candidate.confidence() >= STRONG_CANDIDATE_THRESHOLD) {
                score -= OCR_EVIDENCE_CONFLICT_PENALTY;
                reasons.add("OCR_EVIDENCE_CONFLICT");
            } else if (hasOcrVariantConflict && candidate.confidence() >= STRONG_CANDIDATE_THRESHOLD) {
                score -= OCR_VARIANT_CONFLICT_PENALTY;
                reasons.add("OCR_VARIANT_CONFLICT");
            }
            scored.add(candidate
                    .withConfidence(clamp(score), reasons)
                    .withDiagnostics(
                            rawCandidateCount,
                            evidenceFamilyCount,
                            sourceFamilyCount,
                            conflictingEvidenceFamilyCount,
                            conflictingSourceFamilyCount
                    ));
        }
        return scored;
    }

    private <T> int conflictingFamilyCount(List<FieldCandidate<T>> candidates,
                                           String normalizedValue,
                                           Function<FieldCandidate<T>, String> familyKey) {
        return (int) candidates.stream()
                .filter(candidate -> !Objects.equals(candidate.normalizedValue(), normalizedValue))
                .map(familyKey)
                .filter(Objects::nonNull)
                .distinct()
                .count();
    }

    private <T> Optional<FieldCandidate<T>> bestCandidate(List<FieldCandidate<T>> candidates, double minimumConfidence) {
        if (candidates == null || candidates.isEmpty()) {
            return Optional.empty();
        }
        return candidates.stream()
                .filter(candidate -> candidate.confidence() >= minimumConfidence)
                .max(Comparator.comparingDouble(FieldCandidate<T>::confidence)
                        .thenComparingInt(candidate -> candidate.sourceAttemptId() == null ? 1 : 0)
                        .thenComparing(FieldCandidate::normalizedValue));
    }

    private Optional<FieldCandidate<String>> bestNifCandidate(List<FieldCandidate<String>> candidates) {
        if (candidates == null || candidates.isEmpty()) {
            return Optional.empty();
        }
        return bestCandidate(
                candidates.stream()
                        .filter(candidate -> nifValidator.isValid(candidate.value()))
                        .toList(),
                0.58
        );
    }

    private double sourceConfidenceContribution(FieldExtractionSource source) {
        if (source == null) {
            return 0.0;
        }
        if (source.source() == EvidenceSource.NATIVE_PDF_TEXT) {
            return 0.14;
        }
        return Math.min(0.12, Math.max(0.0, source.qualityScore()) * 0.10
                + Math.max(0.0, source.meanConfidence()) * 0.04);
    }

    private double rowConfidenceContribution(ReconstructedRow row) {
        if (row == null) {
            return 0.0;
        }
        return Math.min(0.10, Math.max(0.0, row.sourceConfidence()) * 0.10);
    }

    private Optional<String> firstMatch(Pattern pattern, String value) {
        Matcher matcher = pattern.matcher(value == null ? "" : value);
        return matcher.find() ? Optional.of(matcher.group(1)) : Optional.empty();
    }

    private void addField(List<FieldEvidence> fields, FieldCandidate<?> candidate) {
        fields.add(new FieldEvidence(candidate.fieldPath(), candidate.evidenceIds(), candidate.source(), round(candidate.confidence())));
    }

    private void addField(List<FieldEvidence> fields, String path, String rowId, double confidence) {
        fields.add(new FieldEvidence(path, List.of(rowId), EvidenceSource.DERIVED, round(confidence)));
    }

    private void addCandidateValues(List<CandidateValue> candidates, List<? extends FieldCandidate<?>> fieldCandidates) {
        for (FieldCandidate<?> candidate : fieldCandidates) {
            addCandidate(candidates, candidate);
        }
    }

    private void addCandidate(List<CandidateValue> candidates, FieldCandidate<?> candidate) {
        String value = Objects.toString(candidate.value(), null);
        if (value == null) {
            return;
        }
        candidates.add(new CandidateValue(
                candidate.fieldPath(),
                value,
                candidate.normalizedValue(),
                candidate.source(),
                candidate.evidenceIds(),
                round(candidate.confidence()),
                candidate.reasons(),
                candidate.sourceAttemptId(),
                candidate.evidenceFamilyKey(),
                candidate.sourceFamilyKey(),
                candidate.rawCandidateCount(),
                candidate.evidenceFamilyCount(),
                candidate.sourceFamilyCount(),
                candidate.conflictingEvidenceFamilyCount(),
                candidate.conflictingSourceFamilyCount()
        ));
    }

    private void addCandidate(List<CandidateValue> candidates,
                              String path,
                              String value,
                              String normalizedValue,
                              String evidenceId,
                              double confidence,
                              String reason) {
        if (value == null) {
            return;
        }
        candidates.add(new CandidateValue(path, value, normalizedValue, EvidenceSource.DERIVED, List.of(evidenceId), round(confidence), List.of(reason)));
    }

    private boolean containsAny(String value, String... needles) {
        String normalized = value == null ? "" : value.toLowerCase(Locale.ROOT);
        for (String needle : needles) {
            if (normalized.contains(needle)) {
                return true;
            }
        }
        return false;
    }

    private double round(double value) {
        return BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP).doubleValue();
    }

    private double clamp(double value) {
        if (Double.isNaN(value) || Double.isInfinite(value)) {
            return 0.0;
        }
        return Math.max(0.0, Math.min(1.0, value));
    }
}
