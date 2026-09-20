package pt.finances.management.invoice.ocr;

import pt.finances.management.invoice.model.Adjustment;
import pt.finances.management.invoice.model.InvoiceExtractionResult;
import pt.finances.management.invoice.model.LineItem;
import pt.finances.management.invoice.model.ReconstructedRow;
import pt.finances.management.invoice.model.RowClassification;
import pt.finances.management.invoice.model.RowRole;
import pt.finances.management.invoice.model.TextToken;
import pt.finances.management.invoice.parser.TextNormalizer;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

public class SemanticOcrRegionPlanner {

    public List<OcrRegion> plan(InvoiceExtractionResult result, int maxRegions) {
        if (result == null || result.evidence() == null) {
            return List.of();
        }
        int limit = Math.max(0, maxRegions);
        if (limit == 0) {
            return List.of();
        }

        Map<String, ReconstructedRow> rows = byRowId(result.evidence().rows());
        Map<String, RowClassification> classifications = byRowIdClassification(result.evidence().rowClassifications());
        Map<String, TextToken> tokens = byTokenId(result.evidence().tokens());
        List<OcrRegion> regions = new ArrayList<>();

        for (LineItem item : result.lineItems()) {
            if (!lineItemNeedsRegionOcr(item)) {
                continue;
            }
            for (String evidenceId : item.evidenceIds()) {
                ReconstructedRow row = rows.get(evidenceId);
                if (row == null) {
                    continue;
                }
                List<ReconstructedRow> blockRows = semanticBlockRows(row, rows.values(), classifications);
                addIfRoom(regions, blockRegion(row, blockRows), limit);
                addIfRoom(regions, rowRegion(row, RegionPurpose.ITEM_ROW, List.of(row.id()), "itemRow"), limit);
                addItemCellRegions(regions, row, previousRow(row, rows.values()).orElse(null), tokens, limit);
                if (regions.size() >= limit) {
                    return dedupe(regions);
                }
            }
        }

        for (Adjustment adjustment : result.adjustments()) {
            if (!"DISCOUNT".equalsIgnoreCase(adjustment.type()) || adjustment.amount() != null) {
                continue;
            }
            for (String evidenceId : adjustment.evidenceIds()) {
                ReconstructedRow row = rows.get(evidenceId);
                if (row == null) {
                    continue;
                }
                addIfRoom(regions, rowRegion(row, RegionPurpose.DISCOUNT_ROW, List.of(row.id()), "discountRow"), limit);
                addIfRoom(regions, rightSideCell(row, RegionPurpose.DISCOUNT_AMOUNT, List.of(row.id()), "discountAmount"), limit);
                if (regions.size() >= limit) {
                    return dedupe(regions);
                }
            }
        }

        return dedupe(regions);
    }

    private boolean lineItemNeedsRegionOcr(LineItem item) {
        return item != null
                && (item.quantity() == null
                || item.unitPrice() == null
                || item.preDiscountAmount() == null
                || item.discountAmount() == null
                || item.finalAmount() == null);
    }

    private List<ReconstructedRow> semanticBlockRows(ReconstructedRow row,
                                                     Iterable<ReconstructedRow> rows,
                                                     Map<String, RowClassification> classifications) {
        List<ReconstructedRow> block = new ArrayList<>();
        previousRow(row, rows).ifPresent(block::add);
        block.add(row);
        rowsForPage(rows, row.page()).stream()
                .filter(candidate -> candidate.index() > row.index())
                .filter(candidate -> candidate.index() <= row.index() + 2)
                .filter(candidate -> {
                    RowClassification classification = classifications.get(candidate.id());
                    return classification != null
                            && (classification.role() == RowRole.DISCOUNT || classification.role() == RowRole.TAX_SUMMARY);
                })
                .findFirst()
                .ifPresent(block::add);
        return block;
    }

    private OcrRegion blockRegion(ReconstructedRow itemRow, List<ReconstructedRow> rows) {
        double left = rows.stream().mapToDouble(ReconstructedRow::x).min().orElse(itemRow.x());
        double top = rows.stream().mapToDouble(ReconstructedRow::y).min().orElse(itemRow.y());
        double right = rows.stream().mapToDouble(row -> row.x() + row.width()).max().orElse(itemRow.x() + itemRow.width());
        double bottom = rows.stream().mapToDouble(row -> row.y() + row.height()).max().orElse(itemRow.y() + itemRow.height());
        return new OcrRegion(
                "roi-%s-item-block".formatted(itemRow.id()),
                itemRow.page(),
                left,
                top,
                Math.max(0.001, right - left),
                Math.max(0.001, bottom - top),
                RegionPurpose.ITEM_BLOCK,
                rows.stream().map(ReconstructedRow::id).toList(),
                "itemBlock"
        );
    }

    private void addItemCellRegions(List<OcrRegion> regions,
                                    ReconstructedRow row,
                                    ReconstructedRow header,
                                    Map<String, TextToken> tokens,
                                    int limit) {
        ColumnAnchors anchors = ColumnAnchors.from(header, tokens);
        if (anchors.quantityX().isEmpty() && anchors.unitPriceX().isEmpty() && anchors.amountX().isEmpty()) {
            return;
        }
        anchors.quantityX().ifPresent(x -> addIfRoom(regions, centeredCell(row, x, RegionPurpose.ITEM_QUANTITY, "quantity"), limit));
        anchors.unitPriceX().ifPresent(x -> addIfRoom(regions, centeredCell(row, x, RegionPurpose.ITEM_UNIT_PRICE, "unitPrice"), limit));
        anchors.amountX().ifPresent(x -> addIfRoom(regions, rightAnchoredCell(row, x, RegionPurpose.ITEM_AMOUNT, "amount"), limit));
        anchors.quantityX().ifPresent(x -> addIfRoom(regions, descriptionCell(row, x), limit));
    }

    private OcrRegion centeredCell(ReconstructedRow row, double centerX, RegionPurpose purpose, String column) {
        double width = Math.max(0.055, Math.min(0.18, row.width() * 0.22));
        double left = clamp(centerX - width / 2.0);
        return new OcrRegion(
                "roi-%s-%s".formatted(row.id(), column),
                row.page(),
                left,
                row.y(),
                Math.min(width, 1.0 - left),
                row.height(),
                purpose,
                List.of(row.id()),
                column
        );
    }

    private OcrRegion rightAnchoredCell(ReconstructedRow row, double anchorX, RegionPurpose purpose, String column) {
        double left = clamp(anchorX - Math.max(0.04, row.width() * 0.08));
        double right = Math.min(1.0, row.x() + row.width());
        return new OcrRegion(
                "roi-%s-%s".formatted(row.id(), column),
                row.page(),
                left,
                row.y(),
                Math.max(0.04, right - left),
                row.height(),
                purpose,
                List.of(row.id()),
                column
        );
    }

    private OcrRegion descriptionCell(ReconstructedRow row, double firstNumericColumnX) {
        double right = Math.max(row.x() + 0.05, firstNumericColumnX - 0.02);
        return new OcrRegion(
                "roi-%s-description".formatted(row.id()),
                row.page(),
                row.x(),
                row.y(),
                Math.max(0.04, right - row.x()),
                row.height(),
                RegionPurpose.ITEM_DESCRIPTION,
                List.of(row.id()),
                "description"
        );
    }

    private OcrRegion rightSideCell(ReconstructedRow row, RegionPurpose purpose, List<String> evidenceIds, String column) {
        double left = clamp(row.x() + row.width() * 0.62);
        return new OcrRegion(
                "roi-%s-%s".formatted(row.id(), column),
                row.page(),
                left,
                row.y(),
                Math.max(0.04, row.x() + row.width() - left),
                row.height(),
                purpose,
                evidenceIds,
                column
        );
    }

    private OcrRegion rowRegion(ReconstructedRow row, RegionPurpose purpose, List<String> evidenceIds, String column) {
        return new OcrRegion(
                "roi-%s-%s".formatted(row.id(), column),
                row.page(),
                row.x(),
                row.y(),
                row.width(),
                row.height(),
                purpose,
                evidenceIds,
                column
        );
    }

    private void addIfRoom(List<OcrRegion> regions, OcrRegion region, int limit) {
        if (regions.size() < limit) {
            regions.add(region);
        }
    }

    private List<OcrRegion> dedupe(List<OcrRegion> regions) {
        Map<String, OcrRegion> byId = new LinkedHashMap<>();
        for (OcrRegion region : regions) {
            byId.putIfAbsent(region.id(), region);
        }
        return List.copyOf(byId.values());
    }

    private Optional<ReconstructedRow> previousRow(ReconstructedRow row, Iterable<ReconstructedRow> rows) {
        return rowsForPage(rows, row.page()).stream()
                .filter(candidate -> candidate.index() < row.index())
                .max(Comparator.comparingInt(ReconstructedRow::index));
    }

    private List<ReconstructedRow> rowsForPage(Iterable<ReconstructedRow> rows, int page) {
        List<ReconstructedRow> result = new ArrayList<>();
        for (ReconstructedRow row : rows) {
            if (row.page() == page) {
                result.add(row);
            }
        }
        return result.stream()
                .filter(Objects::nonNull)
                .sorted(Comparator.comparingInt(ReconstructedRow::index))
                .toList();
    }

    private Map<String, ReconstructedRow> byRowId(List<ReconstructedRow> rows) {
        Map<String, ReconstructedRow> byId = new LinkedHashMap<>();
        for (ReconstructedRow row : rows == null ? List.<ReconstructedRow>of() : rows) {
            byId.put(row.id(), row);
        }
        return byId;
    }

    private Map<String, RowClassification> byRowIdClassification(List<RowClassification> classifications) {
        Map<String, RowClassification> byId = new LinkedHashMap<>();
        for (RowClassification classification : classifications == null ? List.<RowClassification>of() : classifications) {
            byId.put(classification.rowId(), classification);
        }
        return byId;
    }

    private Map<String, TextToken> byTokenId(List<TextToken> tokens) {
        Map<String, TextToken> byId = new LinkedHashMap<>();
        for (TextToken token : tokens == null ? List.<TextToken>of() : tokens) {
            byId.put(token.id(), token);
        }
        return byId;
    }

    private double clamp(double value) {
        if (Double.isNaN(value) || Double.isInfinite(value)) {
            return 0.0;
        }
        return Math.max(0.0, Math.min(1.0, value));
    }

    private record ColumnAnchors(
            Optional<Double> quantityX,
            Optional<Double> unitPriceX,
            Optional<Double> amountX
    ) {
        private static ColumnAnchors from(ReconstructedRow header, Map<String, TextToken> tokens) {
            if (header == null || tokens == null || tokens.isEmpty()) {
                return new ColumnAnchors(Optional.empty(), Optional.empty(), Optional.empty());
            }
            List<TextToken> headerTokens = header.tokenIds().stream()
                    .map(tokens::get)
                    .filter(Objects::nonNull)
                    .toList();
            return new ColumnAnchors(
                    tokenX(headerTokens, "qtd", "qt", "quant", "quantidade"),
                    tokenX(headerTokens, "p.unit", "punit", "unit", "preco", "preco/unit", "val/ex"),
                    tokenX(headerTokens, "valor", "total", "val")
            );
        }

        private static Optional<Double> tokenX(List<TextToken> tokens, String... needles) {
            Set<String> seen = new LinkedHashSet<>();
            for (TextToken token : tokens) {
                String normalized = TextNormalizer.normalize(token.text())
                        .replace(" ", "")
                        .toLowerCase(Locale.ROOT);
                if (!seen.add(normalized)) {
                    continue;
                }
                for (String needle : needles) {
                    if (normalized.contains(needle.replace(" ", ""))) {
                        return Optional.of(token.x());
                    }
                }
            }
            return Optional.empty();
        }
    }
}
