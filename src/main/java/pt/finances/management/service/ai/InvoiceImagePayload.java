package pt.finances.management.service.ai;

public record InvoiceImagePayload(
        String filename,
        String contentType,
        byte[] data
) {
    public InvoiceImagePayload {
        data = data == null ? new byte[0] : data.clone();
    }

    @Override
    public byte[] data() {
        return data.clone();
    }
}
