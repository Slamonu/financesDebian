package pt.finances.management.invoice.processing;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.client.j2se.MatrixToImageWriter;
import com.google.zxing.qrcode.QRCodeWriter;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import pt.finances.management.invoice.ocr.ReceiptPhotos;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.assertj.core.api.Assertions.assertThat;

class FiscalDataExtractionServiceTest {

    /* The fiscal QR code of a real Mercadona receipt (#109). */
    static final String FISCAL_QR = "A:514038942*B:123456789*C:PT*D:FS*E:N*F:20250831*G:FS 70280142025001/037113"
            + "*H:JJ956W3K-037113*I1:PT*I3:11.41*I4:0.68*I7:6.06*I8:1.39*N:2.07*O:19.54*Q:uWHJ*R:2794";

    private final FiscalDataExtractionService service = new FiscalDataExtractionService(1, "220");

    @Test
    void parsesPortugueseFiscalQrFields() {
        Map<String, String> fields = service.parsePortugueseFiscalQr("A:505464942*B:123456789*G:FT 2025A350/4943*H:ABCD1234-4943*O:125.00");

        assertThat(fields)
                .containsEntry("A", "505464942")
                .containsEntry("B", "123456789")
                .containsEntry("G", "FT 2025A350/4943")
                .containsEntry("H", "ABCD1234-4943")
                .containsEntry("O", "125.00");
    }

    @Test
    void extractsAtcudFromVisibleText() {
        assertThat(service.extractAtcud("Documento com ATCUD: ABCD1234-4943 no rodape"))
                .isEqualTo("ABCD1234-4943");
    }

    // ---- #109: the fiscal QR code's own fields, read the way the AT defines them

    @Test
    void takesTheTotalFromTheQrTotalField() {
        assertThat(service.fromQrText(FISCAL_QR, "").total()).isEqualByComparingTo("19.54");
    }

    @Test
    void takesTheVatTotalFromTheQrVatField() {
        assertThat(service.fromQrText(FISCAL_QR, "").vatTotal()).isEqualByComparingTo("2.07");
    }

    @Test
    void neverTakesTheCertificateNumberAsTheTotal() {
        assertThat(service.fromQrText("A:514038942*Q:uWHJ*R:2794", "").total()).isNull();
    }

    @Test
    void givesTheQrDateAsAnIsoDate() {
        assertThat(service.fromQrText(FISCAL_QR, "").documentDate()).isEqualTo("2025-08-31");
    }

    @Test
    void takesTheAtcudFromTheQr() {
        assertThat(service.fromQrText(FISCAL_QR, "ATCUD: JaSSOH IK ug7113").atcud()).isEqualTo("JJ956W3K-037113");
    }

    @Test
    void saysTheQrWasDecodedWhenItHasFiscalFields() {
        assertThat(service.fromQrText(FISCAL_QR, "").qrStatus()).isEqualTo("DECODED");
    }

    @Test
    void saysTheQrWasNotFoundWithoutQrText() {
        assertThat(service.fromQrText(null, "TOTAL 19,54").qrStatus()).isEqualTo("NOT_FOUND");
    }

    @Test
    void readsAFiscalQrFromAnImage() throws WriterException {
        assertThat(service.decodeFiscalQr(qrImage(FISCAL_QR))).isEqualTo(FISCAL_QR);
    }

    @Test
    void readsAFiscalQrThroughScannerNoise() throws WriterException {
        assertThat(service.decodeFiscalQr(withScannerNoise(qrImage(FISCAL_QR, 300)))).isEqualTo(FISCAL_QR);
    }

    @Test
    void readsAFiscalQrWhoseIssuerNifHasACountryPrefix() throws WriterException {
        String prefixed = FISCAL_QR.replace("A:514038942", "A:PT514038942");

        assertThat(service.decodeFiscalQr(qrImage(prefixed))).isEqualTo(prefixed);
    }

    @Test
    void takesTheIssuerNifWithoutItsCountryPrefix() {
        assertThat(service.fromQrText(FISCAL_QR.replace("A:514038942", "A:PT514038942"), "").merchantNif()).isEqualTo("514038942");
    }

    @Test
    void takesTheCustomerNifWithoutItsCountryPrefix() {
        assertThat(service.fromQrText(FISCAL_QR.replace("B:123456789", "B:PT123456789"), "").customerNif()).isEqualTo("123456789");
    }

    @Test
    void ignoresAQrCodeThatIsNotAFiscalQr() throws WriterException {
        assertThat(service.decodeFiscalQr(qrImage("https://www.example.com/promo"))).isNull();
    }

    @Test
    void readsTheFiscalQrFromAPdfPage() throws Exception {
        assertThat(service.extract(pdfWithQr(2.0f), "").qrStatus()).isEqualTo("DECODED");
    }

    @Test
    void aQrTooSmallForTheOnlyResolutionTriedIsNotFound() throws Exception {
        assertThat(new FiscalDataExtractionService(1, "72").extract(pdfWithQr(0.6f), "").qrStatus()).isEqualTo("NOT_FOUND");
    }

    @Test
    void triesTheNextResolutionWhenTheQrCannotBeReadAtTheFirst() throws Exception {
        assertThat(new FiscalDataExtractionService(1, "72,300").extract(pdfWithQr(0.6f), "").qrStatus()).isEqualTo("DECODED");
    }

    @Test
    void triesTheResolutionsInTheConfiguredOrder() {
        assertThat(new FiscalDataExtractionService(1, " 220, 300 ,150 ").qrPdfDpis()).isEqualTo(List.of(220, 300, 150));
    }

    @Test
    void ignoresResolutionsThatAreNotNumbers() {
        assertThat(new FiscalDataExtractionService(1, "abc,300").qrPdfDpis()).isEqualTo(List.of(300));
    }

    @Test
    void fallsBackTo220DpiWithoutAnyResolution() {
        assertThat(new FiscalDataExtractionService(1, " ").qrPdfDpis()).isEqualTo(List.of(220));
    }

    @Test
    void theQrOfAReceiptPhotographedAtASteepAngleCannotBeReadAsTaken() throws WriterException {
        assertThat(service.decodeFiscalQr(ReceiptPhotos.qrReceiptAtASteepAngle(qrImage(FISCAL_QR)))).isNull();
    }

    @Test
    void readsTheQrOfAReceiptPhotographedAtASteepAngleOnceTheReceiptIsStraightened() throws WriterException {
        byte[] photo = ReceiptPhotos.png(ReceiptPhotos.qrReceiptAtASteepAngle(qrImage(FISCAL_QR)));

        FiscalExtractionResult result = service.extract(new MockMultipartFile("file", "receipt.png", MediaType.IMAGE_PNG_VALUE, photo), "");

        assertThat(result.qrStatus()).isEqualTo("DECODED");
    }

    @Test
    void anUnreadableFileIsReportedAsNotFound() {
        MockMultipartFile broken = new MockMultipartFile("file", "receipt.pdf", MediaType.APPLICATION_PDF_VALUE, "%PDF".getBytes());

        assertThat(service.extract(broken, "").qrStatus()).isEqualTo("NOT_FOUND");
    }

    static BufferedImage qrImage(String text) throws WriterException {
        return qrImage(text, 400);
    }

    static BufferedImage qrImage(String text, int size) throws WriterException {
        return MatrixToImageWriter.toBufferedImage(new QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size,
                Map.of(EncodeHintType.MARGIN, 4)));
    }

    /* 8% of the pixels flipped, like the speckle of a 1-bit scan of a thermal receipt; always the same pixels. */
    static BufferedImage withScannerNoise(BufferedImage image) {
        BufferedImage noisy = new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_BYTE_GRAY);
        noisy.getGraphics().drawImage(image, 0, 0, null);
        Random random = new Random(42);
        for (int y = 0; y < noisy.getHeight(); y++) {
            for (int x = 0; x < noisy.getWidth(); x++) {
                if (random.nextDouble() < 0.08) {
                    noisy.getRaster().setSample(x, y, 0, 255 - noisy.getRaster().getSample(x, y, 0));
                }
            }
        }
        return noisy;
    }

    /** A one-page A4 PDF with the fiscal QR code printed {@code inches} wide, like a scanned receipt. */
    static MockMultipartFile pdfWithQr(float inches) throws WriterException, IOException {
        try (PDDocument document = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            PDPage page = new PDPage();
            document.addPage(page);
            PDImageXObject image = LosslessFactory.createFromImage(document, qrImage(FISCAL_QR));
            try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                content.drawImage(image, 200, 100, inches * 72, inches * 72);
            }
            document.save(out);
            return new MockMultipartFile("file", "receipt.pdf", MediaType.APPLICATION_PDF_VALUE, out.toByteArray());
        }
    }
}
