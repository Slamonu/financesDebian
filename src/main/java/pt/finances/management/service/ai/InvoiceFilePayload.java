package pt.finances.management.service.ai;

public record InvoiceFilePayload(
        String filename,
        String contentType,
        byte[] data
) {
    public InvoiceFilePayload {
        data = data == null ? new byte[0] : data.clone();
    }

    @Override
    public byte[] data() {
        return data.clone();
    }
}
