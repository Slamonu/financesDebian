package pt.finances.management.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Named.named;
import static org.junit.jupiter.params.provider.Arguments.arguments;

/**
 * Unit tests for #15: the type of an uploaded file comes from its first bytes, never from its name or the type the
 * client declared.
 */
class UploadedFileTypesTest {

    static final byte[] PDF = "%PDF-1.4\n%âãÏÓ\n".getBytes(StandardCharsets.ISO_8859_1);
    static final byte[] JPEG = {(byte) 0xff, (byte) 0xd8, (byte) 0xff, (byte) 0xe0, 0, 0x10, 'J', 'F', 'I', 'F', 0, 1};
    static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0d, 0x0a, 0x1a, 0x0a, 0, 0, 0, 0x0d, 'I', 'H', 'D', 'R'};
    static final byte[] WEBP = {'R', 'I', 'F', 'F', 0x24, 0, 0, 0, 'W', 'E', 'B', 'P', 'V', 'P', '8', ' '};

    static Stream<Arguments> supportedFiles() {
        return Stream.of(
                arguments(named("PDF", PDF), "application/pdf"),
                arguments(named("JPEG", JPEG), "image/jpeg"),
                arguments(named("PNG", PNG), "image/png"),
                arguments(named("WebP", WEBP), "image/webp"),
                arguments(named("short PDF header", "%PDF-1.4".getBytes(StandardCharsets.US_ASCII)), "application/pdf"));
    }

    static Stream<Arguments> unsupportedFiles() {
        return Stream.of(
                arguments(named("HTML", "<!doctype html><html>".getBytes(StandardCharsets.UTF_8))),
                arguments(named("plain text", "TOTAL 12,30".getBytes(StandardCharsets.UTF_8))),
                arguments(named("empty", new byte[0])),
                arguments(named("PDF without the dash", "%PDF".getBytes(StandardCharsets.US_ASCII))),
                arguments(named("RIFF that is not WebP", new byte[]{'R', 'I', 'F', 'F', 0, 0, 0, 0, 'W', 'A', 'V', 'E'})),
                arguments(named("GIF", "GIF89a".getBytes(StandardCharsets.US_ASCII))));
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @MethodSource("supportedFiles")
    void supportedFilesAreRecognisedByTheirFirstBytes(byte[] data, String type) {
        assertThat(UploadedFileTypes.detect(data)).contains(type);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("unsupportedFiles")
    void otherFilesHaveNoSupportedType(byte[] data) {
        assertThat(UploadedFileTypes.detect(data)).isEmpty();
    }

    @Test
    void nullDataHasNoType() {
        assertThat(UploadedFileTypes.detect((byte[]) null)).isEmpty();
    }

    @Test
    void anUploadIsRecognisedByItsContentNotByTheDeclaredType() {
        MockMultipartFile pdfCalledAnImage = new MockMultipartFile("file", "receipt.png", "image/png", PDF);

        assertThat(UploadedFileTypes.detect(pdfCalledAnImage)).isEqualTo(Optional.of("application/pdf"));
    }

    @Test
    void anUploadThatOnlyClaimsToBeAPdfHasNoType() {
        MockMultipartFile htmlCalledAPdf = new MockMultipartFile("file", "receipt.pdf", "application/pdf",
                "<html><script>".getBytes(StandardCharsets.UTF_8));

        assertThat(UploadedFileTypes.detect(htmlCalledAPdf)).isEmpty();
    }
}
