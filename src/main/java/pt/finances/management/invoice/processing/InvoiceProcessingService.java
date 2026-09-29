package pt.finances.management.invoice.processing;

import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import pt.finances.management.invoice.model.InvoiceExtractionResult;
import pt.finances.management.service.InvoiceProductListingService;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Service
public class InvoiceProcessingService {

    private final InvoiceProductListingService invoiceProductListingService;
    private final FiscalDataExtractionService fiscalDataExtractionService;
    private final LocalInvoiceExtractionClient localInvoiceExtractionClient;
    private final InvoiceDraftMapper invoiceDraftMapper;
    private final MerchantRecognitionService merchantRecognitionService;
    private final InvoiceValidationService invoiceValidationService;

    public InvoiceProcessingService(InvoiceProductListingService invoiceProductListingService,
                                    FiscalDataExtractionService fiscalDataExtractionService,
                                    LocalInvoiceExtractionClient localInvoiceExtractionClient,
                                    InvoiceDraftMapper invoiceDraftMapper,
                                    MerchantRecognitionService merchantRecognitionService,
                                    InvoiceValidationService invoiceValidationService) {
        this.invoiceProductListingService = invoiceProductListingService;
        this.fiscalDataExtractionService = fiscalDataExtractionService;
        this.localInvoiceExtractionClient = localInvoiceExtractionClient;
        this.invoiceDraftMapper = invoiceDraftMapper;
        this.merchantRecognitionService = merchantRecognitionService;
        this.invoiceValidationService = invoiceValidationService;
    }

    public InvoiceProcessingResult process(MultipartFile file) {
        InvoiceExtractionResult extraction = invoiceProductListingService.extractProductListing(file);
        FiscalExtractionResult fiscal = fiscalDataExtractionService.extract(file, extraction.rawText());
        MerchantIdentity initialMerchant = new MerchantIdentity(
                extraction.merchant() == null ? null : extraction.merchant().name(),
                extraction.merchant() == null ? null : extraction.merchant().nif(),
                FieldConfidence.UNKNOWN,
                "INITIAL_EXTRACTION"
        );
        LocalLlmExtractionResponse llm = localInvoiceExtractionClient.extract(
                new LocalLlmExtractionContext(extraction.rawText(), fiscal, initialMerchant));
        InvoiceDraft draft = invoiceDraftMapper.from(extraction, fiscal, llm);
        MerchantIdentity merchant = merchantRecognitionService.recognize(draft, extraction, fiscal);
        InvoiceValidationSummary validation = invoiceValidationService.validate(draft, extraction, fiscal, merchant);

        List<String> warnings = new ArrayList<>();
        warnings.addAll(fiscal.warnings());
        warnings.addAll(llm.warnings());

        return new InvoiceProcessingResult(
                "invoice-processing-v1",
                Instant.now(),
                file.getOriginalFilename(),
                validation.decision(),
                draft,
                validation,
                merchant,
                fiscal,
                extraction,
                warnings
        );
    }
}
