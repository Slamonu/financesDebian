package pt.finances.management.service.ai;

import pt.finances.management.dto.AiInvoiceReaderResponseDTO;

public interface InvoiceAnalyzer {

    AiInvoiceReaderResponseDTO analyze(InvoiceImagePayload image);
}
