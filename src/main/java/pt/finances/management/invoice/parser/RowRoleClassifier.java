package pt.finances.management.invoice.parser;

import pt.finances.management.invoice.model.AlternativeRole;
import pt.finances.management.invoice.model.ReconstructedRow;
import pt.finances.management.invoice.model.RowClassification;
import pt.finances.management.invoice.model.RowRole;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

public class RowRoleClassifier {

    private static final Pattern DATED_TRANSACTION_PATTERN = Pattern.compile("\\b\\d{4}-\\d{2}-\\d{2}\\s+\\d{1,2}:\\d{2}\\b");
    private static final Pattern TAX_RATE_PATTERN = Pattern.compile("(?<!\\d)(\\d{1,2})(?:[,.]0+)?\\s*%");
    private static final Pattern POSTAL_CODE_PATTERN = Pattern.compile("\\b\\d{4}-\\d{3}\\b");
    private static final Pattern NIF_PATTERN = Pattern.compile("\\b(?:nif|contribuinte|nipc|nipc:)\\b|\\b\\d{9}\\b");
    private static final Pattern ENTITY_NUMBER_PATTERN = Pattern.compile("(?i)\\bentidade\\s*[:\\-]?\\s*\\d{5}\\b");
    private static final Pattern REFERENCE_NUMBER_PATTERN = Pattern.compile("(?i)\\brefer\\p{L}*\\s*[:\\-]?\\s*[\\d ]{9,}\\b");
    private static final Set<String> FUEL_PRODUCT_TERMS = Set.of("gasolina", "gasoleo", "diesel", "combustivel");

    private final PortugueseNumberParser numberParser;
    private final RowScoringConfig config;

    public RowRoleClassifier(PortugueseNumberParser numberParser, RowScoringConfig config) {
        this.numberParser = numberParser;
        this.config = config;
    }

    public List<RowClassification> classify(List<ReconstructedRow> rows) {
        List<RowClassification> classifications = new ArrayList<>();
        boolean insideItemRegion = false;
        boolean afterGrandTotal = false;

        for (int index = 0; index < rows.size(); index++) {
            ReconstructedRow row = rows.get(index);
            RowClassification classification = classifyRow(row, rows, index, insideItemRegion, afterGrandTotal);
            classifications.add(classification);

            if (classification.role() == RowRole.ITEM_TABLE_HEADER) {
                insideItemRegion = true;
            }
            if (classification.role() == RowRole.SUBTOTAL
                    || classification.role() == RowRole.TAX_SUMMARY
                    || classification.role() == RowRole.TOTAL) {
                insideItemRegion = false;
            }
            if (classification.role() == RowRole.TOTAL && classification.confidence() >= 0.75) {
                afterGrandTotal = true;
            }
        }
        return classifications;
    }

    private RowClassification classifyRow(ReconstructedRow row,
                                          List<ReconstructedRow> rows,
                                          int index,
                                          boolean insideItemRegion,
                                          boolean afterGrandTotal) {
        String text = row.normalizedText();
        List<String> positiveSignals = new ArrayList<>();
        List<String> negativeSignals = new ArrayList<>();
        Map<RowRole, Double> scores = new EnumMap<>(RowRole.class);
        List<BigDecimal> moneyValues = numberParser.moneyValues(row.rawText());

        if (isNoise(row)) {
            negativeSignals.add("MOSTLY_PUNCTUATION_OR_LOW_TEXT");
            return classification(row, RowRole.NOISE, 0.88, -4.0, positiveSignals, negativeSignals, scores);
        }

        if (isItemHeader(text)) {
            positiveSignals.add("ITEM_TABLE_HEADER_VOCABULARY");
            scores.put(RowRole.ITEM_TABLE_HEADER, 4.0);
            return classification(row, RowRole.ITEM_TABLE_HEADER, 0.9, 4.0, positiveSignals, negativeSignals, scores);
        }

        if (isLegalFooter(text, rows, index)) {
            positiveSignals.add("LEGAL_OR_CONSUMER_DISPUTE_CONTEXT");
            scores.put(RowRole.LEGAL_FOOTER, 4.5);
            return classification(row, RowRole.LEGAL_FOOTER, 0.9, 4.5, positiveSignals, negativeSignals, scores);
        }

        double itemScore = itemScore(row, rows, index, insideItemRegion, afterGrandTotal, positiveSignals, negativeSignals);
        scores.put(RowRole.ITEM, itemScore);

        RowRole forcedRole = forcedNonItemRole(text, moneyValues, row, rows, index, positiveSignals, negativeSignals);
        if (forcedRole != RowRole.UNKNOWN) {
            double nonItemScore = nonItemScore(forcedRole, text, row, rows, index);
            scores.put(forcedRole, nonItemScore);
            if (!(forcedRole == RowRole.PAYMENT && itemScore >= config.strongItemThreshold())) {
                return classification(row, forcedRole, confidenceForNonItem(nonItemScore), nonItemScore, positiveSignals, negativeSignals, scores);
            }
        }

        if (itemScore >= config.strongItemThreshold()) {
            return classification(row, RowRole.ITEM, confidenceForItem(itemScore, row), itemScore, positiveSignals, negativeSignals, scores);
        }

        if (isMerchantHeaderCandidate(row, index, text, moneyValues)) {
            positiveSignals.add("EARLY_NON_AMOUNT_TEXT");
            scores.put(RowRole.MERCHANT_HEADER, 2.2);
            return classification(row, RowRole.MERCHANT_HEADER, 0.68, 2.2, positiveSignals, negativeSignals, scores);
        }

        RowRole weakRole = weakMetadataRole(text);
        if (weakRole != RowRole.UNKNOWN) {
            scores.put(weakRole, 1.6);
            return classification(row, weakRole, 0.62, 1.6, positiveSignals, negativeSignals, scores);
        }

        if (!moneyValues.isEmpty() && itemScore >= config.ambiguousItemThreshold()) {
            positiveSignals.add("AMBIGUOUS_AMOUNT_BEARING_ROW");
            scores.put(RowRole.UNKNOWN, itemScore);
            return classification(row, RowRole.UNKNOWN, 0.48, itemScore, positiveSignals, negativeSignals, scores);
        }

        scores.put(RowRole.UNKNOWN, 0.0);
        return classification(row, RowRole.UNKNOWN, 0.45, 0.0, positiveSignals, negativeSignals, scores);
    }

    private double itemScore(ReconstructedRow row,
                             List<ReconstructedRow> rows,
                             int index,
                             boolean insideItemRegion,
                             boolean afterGrandTotal,
                             List<String> positiveSignals,
                             List<String> negativeSignals) {
        String text = row.normalizedText();
        String raw = row.rawText();
        List<BigDecimal> moneyValues = numberParser.moneyValues(raw);
        double score = 0.0;

        if (insideItemRegion) {
            score += config.insideLikelyItemRegion();
            positiveSignals.add("INSIDE_LIKELY_ITEM_REGION");
        }
        if (DATED_TRANSACTION_PATTERN.matcher(raw).find()) {
            score += config.datedTransaction();
            positiveSignals.add("DATED_TRANSACTION_ROW");
        }
        if (!moneyValues.isEmpty() && amountLooksRightAligned(raw)) {
            score += config.stableAmountColumn();
            positiveSignals.add("RIGHT_ALIGNED_AMOUNT_TEXT");
        }
        if (hasDescriptionBeforeAmount(raw)) {
            score += config.descriptionBeforeAmount();
            positiveSignals.add("DESCRIPTION_BEFORE_AMOUNT");
        }
        if (hasQuantityUnitPriceTotalRelationship(raw)) {
            score += config.quantityUnitPriceRelation();
            positiveSignals.add("QUANTITY_UNIT_PRICE_TOTAL_RELATIONSHIP");
        }
        if (hasRepeatedNearbyStructure(rows, index)) {
            score += config.repeatedRowStructure();
            positiveSignals.add("REPEATED_NEARBY_AMOUNT_STRUCTURE");
        }
        Optional<SemanticTextMatcher.SemanticMatch> productMatch = productVocabularyMatch(text);
        if (productMatch.isPresent()) {
            score += config.productVocabulary();
            positiveSignals.add(productMatch.get().signal("PRODUCT_OR_SERVICE_VOCABULARY"));
        }
        if (!afterGrandTotal && looksLikeFuelItemInReceiptSection(row, rows, index, productMatch)) {
            score += 1.2;
            positiveSignals.add("FUEL_ITEM_BEFORE_DISCOUNT_TAX_TOTAL_CONTEXT");
        }

        if (containsTotalVocabulary(text)) {
            score += config.totalVocabularyPenalty();
            negativeSignals.add("TOTAL_OR_SUBTOTAL_VOCABULARY");
        }
        if (containsPaymentVocabulary(text)) {
            score += config.paymentVocabularyPenalty();
            negativeSignals.add("PAYMENT_VOCABULARY");
        }
        if (containsTaxVocabulary(text)) {
            score += config.taxVocabularyPenalty();
            negativeSignals.add("IVA_OR_TAX_SUMMARY_VOCABULARY");
        }
        if (containsFiscalOrLegalVocabulary(text) || NIF_PATTERN.matcher(text).find()) {
            score += config.fiscalOrLegalVocabularyPenalty();
            negativeSignals.add("FISCAL_OR_LEGAL_VOCABULARY");
        }
        if (afterGrandTotal) {
            score += config.afterGrandTotalPenalty();
            negativeSignals.add("AFTER_HIGH_CONFIDENCE_GRAND_TOTAL");
        }
        if (row.sourceConfidence() > 0 && row.sourceConfidence() < 0.35) {
            score += config.lowOcrQualityPenalty();
            negativeSignals.add("LOW_OCR_QUALITY");
        }
        if (!moneyValues.isEmpty() && !hasDescriptionBeforeAmount(raw)) {
            score += config.inconsistentColumnsPenalty();
            negativeSignals.add("INCONSISTENT_ITEM_COLUMNS");
        }

        return score;
    }

    private RowRole forcedNonItemRole(String text,
                                      List<BigDecimal> moneyValues,
                                      ReconstructedRow row,
                                      List<ReconstructedRow> rows,
                                      int index,
                                      List<String> positiveSignals,
                                      List<String> negativeSignals) {
        if (isPaymentInstruction(text, rows, index)) {
            positiveSignals.add("MULTIBANCO_ENTITY_REFERENCE_AMOUNT_BLOCK");
            return RowRole.PAYMENT_INSTRUCTION;
        }
        if (isCompletedCardPayment(text, row, rows, index, moneyValues, positiveSignals)) {
            return RowRole.PAYMENT;
        }
        if (containsPaymentVocabulary(text) && !DATED_TRANSACTION_PATTERN.matcher(row.rawText()).find()) {
            return RowRole.PAYMENT;
        }
        if (containsTotalVocabulary(text) || (!moneyValues.isEmpty() && containsFuzzyTotalVocabulary(text))) {
            return text.contains("subtotal") || text.contains("sub total") ? RowRole.SUBTOTAL : RowRole.TOTAL;
        }
        if (containsDiscountVocabulary(text)) {
            return RowRole.DISCOUNT;
        }
        if (containsTaxVocabulary(text)) {
            return RowRole.TAX_SUMMARY;
        }
        if (containsFiscalOrLegalVocabulary(text) || NIF_PATTERN.matcher(text).find()) {
            return RowRole.FISCAL_METADATA;
        }
        if (containsLegalFooterVocabulary(text) || containsLegalDisputeVocabulary(text)) {
            return RowRole.LEGAL_FOOTER;
        }
        if (containsFuelMetadataVocabulary(text)) {
            return RowRole.FUEL_METADATA;
        }
        if (moneyValues.isEmpty() && containsDocumentMetadataVocabulary(text)) {
            return RowRole.DOCUMENT_METADATA;
        }
        return RowRole.UNKNOWN;
    }

    private RowRole weakMetadataRole(String text) {
        if (containsCustomerVocabulary(text)) {
            return RowRole.CUSTOMER_METADATA;
        }
        if (containsDocumentMetadataVocabulary(text)) {
            return RowRole.DOCUMENT_METADATA;
        }
        if (POSTAL_CODE_PATTERN.matcher(text).find() || containsAddressVocabulary(text)) {
            return RowRole.MERCHANT_HEADER;
        }
        return RowRole.UNKNOWN;
    }

    private double nonItemScore(RowRole role, String text, ReconstructedRow row, List<ReconstructedRow> rows, int index) {
        return switch (role) {
            case PAYMENT -> isCompletedCardPayment(text, row, rows, index, numberParser.moneyValues(row.rawText()), new ArrayList<>())
                    ? 4.8
                    : containsAny(text, "cartao", "visa", "mastercard", "multibanco", "referencia") ? 4.6 : 3.5;
            case PAYMENT_INSTRUCTION -> 4.6;
            case TOTAL -> containsAny(text, "total a pagar", "total euros", "total final") ? 4.7 : 3.8;
            case SUBTOTAL -> 4.0;
            case TAX_SUMMARY -> containsAny(text, "iva", "incidencia", "base tributavel", "valor do iva") ? 4.5 : 3.4;
            case FISCAL_METADATA -> containsAny(text, "atcud", "certificado", "nif") ? 4.7 : 3.7;
            case LEGAL_FOOTER, FUEL_METADATA -> 4.1;
            case DISCOUNT, FEE -> 3.6;
            default -> 2.0;
        };
    }

    private RowClassification classification(ReconstructedRow row,
                                             RowRole role,
                                             double confidence,
                                             double score,
                                             List<String> positiveSignals,
                                             List<String> negativeSignals,
                                             Map<RowRole, Double> scores) {
        List<AlternativeRole> alternatives = scores.entrySet()
                .stream()
                .filter(entry -> entry.getKey() != role)
                .sorted(Map.Entry.<RowRole, Double>comparingByValue(Comparator.reverseOrder()))
                .limit(3)
                .map(entry -> new AlternativeRole(entry.getKey(), round(entry.getValue())))
                .toList();
        List<String> evidence = new ArrayList<>();
        evidence.add(row.id());
        evidence.addAll(row.tokenIds());
        return new RowClassification(
                row.id(),
                role,
                round(confidence),
                round(score),
                positiveSignals,
                negativeSignals,
                alternatives,
                evidence
        );
    }

    private boolean isItemHeader(String text) {
        if (text.startsWith("total") || text.startsWith("subtotal")) {
            return false;
        }
        return containsAny(text, "descritivo", "descricao", "designacao", "artigo", "produto")
                && containsAny(text, "valor", "total", "preco", "qtd", "quant", "iva");
    }

    private boolean isNoise(ReconstructedRow row) {
        String text = row.normalizedText();
        if (text.length() < 2) {
            return true;
        }
        long lettersOrDigits = text.chars().filter(Character::isLetterOrDigit).count();
        return lettersOrDigits < Math.max(1, text.length() / 3L);
    }

    private boolean isMerchantHeaderCandidate(ReconstructedRow row, int index, String text, List<BigDecimal> moneyValues) {
        return index <= 5
                && moneyValues.isEmpty()
                && text.length() >= 3
                && !containsAny(text, "original", "duplicado", "segunda via", "pagina")
                && text.chars().anyMatch(Character::isLetter)
                && !containsDocumentMetadataVocabulary(text)
                && !containsFiscalOrLegalVocabulary(text);
    }

    private boolean amountLooksRightAligned(String raw) {
        return PortugueseNumberParser.MONEY_PATTERN.matcher(raw.strip()).replaceAll("AMOUNT").endsWith("AMOUNT")
                || TAX_RATE_PATTERN.matcher(raw).find();
    }

    private boolean hasDescriptionBeforeAmount(String raw) {
        java.util.regex.Matcher matcher = PortugueseNumberParser.MONEY_PATTERN.matcher(raw);
        if (!matcher.find()) {
            return false;
        }
        String before = raw.substring(0, matcher.start()).strip();
        long letters = before.chars().filter(Character::isLetter).count();
        return before.length() >= 3 && letters >= 2;
    }

    private boolean hasQuantityUnitPriceTotalRelationship(String raw) {
        List<BigDecimal> values = numberParser.decimalValues(raw);
        if (values.size() < 3) {
            return false;
        }
        BigDecimal total = values.getLast();
        for (int first = 0; first < values.size() - 2; first++) {
            BigDecimal quantity = values.get(first);
            BigDecimal unitPrice = values.get(first + 1);
            BigDecimal product = quantity.multiply(unitPrice);
            if (product.subtract(total).abs().compareTo(new BigDecimal("0.03")) <= 0) {
                return true;
            }
        }
        return false;
    }

    private boolean hasRepeatedNearbyStructure(List<ReconstructedRow> rows, int index) {
        boolean currentHasMoney = !numberParser.moneyValues(rows.get(index).rawText()).isEmpty();
        if (!currentHasMoney) {
            return false;
        }
        int matches = 0;
        int start = Math.max(0, index - 2);
        int end = Math.min(rows.size() - 1, index + 2);
        for (int i = start; i <= end; i++) {
            if (i != index && !numberParser.moneyValues(rows.get(i).rawText()).isEmpty()) {
                matches++;
            }
        }
        return matches >= 1;
    }

    private Optional<SemanticTextMatcher.SemanticMatch> productVocabularyMatch(String text) {
        if (containsAny(text, "gasoleo", "gasolina", "diesel", "adblue", "combustivel", "litros", "litro", "lt",
                "portagem", "servico", "produto", "un", "kg", "kwh", "lavagem")) {
            return Optional.of(new SemanticTextMatcher.SemanticMatch("product-vocabulary", "exact", 1.0, "EXACT_SUBSTRING"));
        }
        return SemanticTextMatcher.bestTokenMatch(text, FUEL_PRODUCT_TERMS, 0.74);
    }

    private boolean looksLikeFuelItemInReceiptSection(ReconstructedRow row,
                                                      List<ReconstructedRow> rows,
                                                      int index,
                                                      Optional<SemanticTextMatcher.SemanticMatch> productMatch) {
        if (productMatch.isEmpty()) {
            return false;
        }
        if (numberParser.moneyValues(row.rawText()).isEmpty() && numberParser.decimalValues(row.rawText()).size() < 3) {
            return false;
        }
        String following = localText(rows, index + 1, Math.min(rows.size() - 1, index + 7));
        return containsDiscountVocabulary(following)
                || containsTaxVocabulary(following)
                || containsTotalVocabulary(following)
                || containsFuzzyTotalVocabulary(following);
    }

    private boolean containsTotalVocabulary(String text) {
        return containsAny(text, "subtotal", "sub total", "total a pagar", "total euros", "total final", "total factura", "total fatura")
                || text.matches(".*\\btotal\\b.*");
    }

    private boolean containsFuzzyTotalVocabulary(String text) {
        return SemanticTextMatcher.bestTokenMatch(text, List.of("total"), 0.78).isPresent();
    }

    private boolean containsPaymentVocabulary(String text) {
        return containsAny(text,
                "pago", "pagamento", "cartao", "cartao bancario", "visa", "mastercard", "maestro", "multibanco",
                "mb way", "terminal", "tpa", "autorizacao", "autoriz.", "transacao", "debito a", "credito");
    }

    private boolean isPaymentInstruction(String text, List<ReconstructedRow> rows, int index) {
        String localText = localText(rows, Math.max(0, index - 1), Math.min(rows.size() - 1, index + 1));
        if (containsLegalDisputeVocabulary(localText)) {
            return false;
        }
        boolean hasEntity = containsAny(localText, "entidade") && ENTITY_NUMBER_PATTERN.matcher(localText).find();
        boolean hasReference = containsAny(localText, "referencia", "referencia") && REFERENCE_NUMBER_PATTERN.matcher(localText).find();
        boolean hasAmount = containsAny(localText, "montante", "valor", "total a pagar") && !numberParser.moneyValues(localText).isEmpty();
        return hasEntity && hasReference && hasAmount;
    }

    private boolean isCompletedCardPayment(String text,
                                           ReconstructedRow row,
                                           List<ReconstructedRow> rows,
                                           int index,
                                           List<BigDecimal> moneyValues,
                                           List<String> positiveSignals) {
        if (moneyValues.isEmpty()) {
            return false;
        }
        Optional<SemanticTextMatcher.SemanticMatch> cardMatch = SemanticTextMatcher.bestTokenMatch(text, List.of("cartao"), 0.74);
        Optional<SemanticTextMatcher.SemanticMatch> bankMatch = SemanticTextMatcher.bestTokenMatch(text, List.of("bancario"), 0.74);
        if (cardMatch.isEmpty() || bankMatch.isEmpty()) {
            return false;
        }
        BigDecimal amount = moneyValues.getLast();
        if (!hasNearbyPreviousTotalWithAmount(rows, index, amount)) {
            return false;
        }
        positiveSignals.add(cardMatch.get().signal("FUZZY_CARD_PAYMENT_TERM"));
        positiveSignals.add(bankMatch.get().signal("FUZZY_CARD_PAYMENT_TERM"));
        positiveSignals.add("PAYMENT_AMOUNT_MATCHES_PREVIOUS_TOTAL");
        if (nextRowsContainFiscalFooter(rows, index)) {
            positiveSignals.add("PAYMENT_BEFORE_FISCAL_FOOTER");
        }
        return true;
    }

    private boolean hasNearbyPreviousTotalWithAmount(List<ReconstructedRow> rows, int index, BigDecimal amount) {
        int start = Math.max(0, index - 3);
        for (int i = index - 1; i >= start; i--) {
            ReconstructedRow previous = rows.get(i);
            String normalized = previous.normalizedText();
            if (!containsTotalVocabulary(normalized) && !containsFuzzyTotalVocabulary(normalized)) {
                continue;
            }
            List<BigDecimal> values = numberParser.moneyValues(previous.rawText());
            if (!values.isEmpty() && values.getLast().compareTo(amount) == 0) {
                return true;
            }
        }
        return false;
    }

    private boolean nextRowsContainFiscalFooter(List<ReconstructedRow> rows, int index) {
        String following = localText(rows, index + 1, Math.min(rows.size() - 1, index + 4));
        return containsFiscalOrLegalVocabulary(following)
                || containsLegalFooterVocabulary(following)
                || containsLegalDisputeVocabulary(following);
    }

    private boolean isLegalFooter(String text, List<ReconstructedRow> rows, int index) {
        if (containsLegalFooterVocabulary(text) || containsLegalDisputeVocabulary(text)) {
            return true;
        }
        if (!containsAny(text, "entidades", "entidade")) {
            return false;
        }
        String localText = localText(rows, Math.max(0, index - 2), Math.min(rows.size() - 1, index + 2));
        return containsLegalDisputeVocabulary(localText);
    }

    private boolean containsTaxVocabulary(String text) {
        return containsAny(text,
                "iva", "vat", "imposto", "taxa", "base tributavel", "base tributavel", "incidencia",
                "valor do iva", "isento", "tax summary", "taxable base");
    }

    private boolean containsDiscountVocabulary(String text) {
        return containsAny(text, "desconto", "discount", "desc.");
    }

    private boolean containsFiscalOrLegalVocabulary(String text) {
        return containsAny(text,
                "nif", "contribuinte", "nipc", "atcud", "processado por programa certificado",
                "programa certificado", "certificado at", "certificado", "codigo qr", "qr code");
    }

    private boolean containsLegalFooterVocabulary(String text) {
        return containsAny(text,
                "portal da consumidor", "portal do consumidor", "livro de reclamacoes", "litigio", "litigios",
                "autoridade tributaria");
    }

    private boolean containsLegalDisputeVocabulary(String text) {
        if (containsAny(text, "resolucao", "litigio", "litigios", "consumidor", "consumo", "portal", "reclamacoes")) {
            return true;
        }
        return SemanticTextMatcher.bestTokenMatch(text, List.of("consumidor"), 0.78).isPresent();
    }

    private boolean containsFuelMetadataVocabulary(String text) {
        return containsAny(text,
                "energia fossil", "energia renovavel", "biocombustivel", "co2", "euro/litro", "euro/litros",
                "selo", "isp", "composicao", "fator de emissao", "sobrecusto");
    }

    private boolean containsDocumentMetadataVocabulary(String text) {
        return containsAny(text,
                "fatura", "factura", "fatura simplificada", "fatura-recibo", "recibo", "nota de credito",
                "nota de debito", "data de emissao", "data da operacao", "documento", "doc.", "numero");
    }

    private boolean containsCustomerVocabulary(String text) {
        return containsAny(text, "cliente", "consumidor final", "adquirente");
    }

    private boolean containsAddressVocabulary(String text) {
        return containsAny(text, "rua", "avenida", "av.", "largo", "tel", "telefone", "fax", "email", "www.");
    }

    private double confidenceForItem(double score, ReconstructedRow row) {
        double confidence = 0.52 + Math.min(0.4, Math.max(0, score) / 10.0);
        if (row.sourceConfidence() > 0) {
            confidence = (confidence * 0.75) + (row.sourceConfidence() * 0.25);
        }
        return Math.max(0.0, Math.min(0.94, confidence));
    }

    private double confidenceForNonItem(double score) {
        return Math.max(0.55, Math.min(0.95, 0.58 + score / 10.0));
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

    private String localText(List<ReconstructedRow> rows, int startInclusive, int endInclusive) {
        if (rows == null || rows.isEmpty() || startInclusive > endInclusive) {
            return "";
        }
        int start = Math.max(0, startInclusive);
        int end = Math.min(rows.size() - 1, endInclusive);
        StringBuilder text = new StringBuilder();
        for (int i = start; i <= end; i++) {
            if (!text.isEmpty()) {
                text.append(' ');
            }
            text.append(rows.get(i).normalizedText());
        }
        return text.toString();
    }

    private double round(double value) {
        return BigDecimal.valueOf(value).setScale(2, java.math.RoundingMode.HALF_UP).doubleValue();
    }
}
