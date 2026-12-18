package com.example.profileservice.service;

import org.apache.tika.Tika;

import java.util.Optional;

/**
 * Identifies a file's real type from both leading magic bytes and Apache Tika MIME analysis,
 * so renamed executables or mismatched polyglot payloads are rejected.
 */
public final class MagicBytesValidator {

    private static final Tika TIKA = new Tika();

    private MagicBytesValidator() {}

    public enum FileType {
        PDF("pdf", "application/pdf"),
        JPG("jpg", "image/jpeg"),
        PNG("png", "image/png");

        private final String extension;
        private final String contentType;

        FileType(String extension, String contentType) {
            this.extension = extension;
            this.contentType = contentType;
        }

        public String extension() {
            return extension;
        }

        public String contentType() {
            return contentType;
        }
    }

    private static final byte[] PDF_SIGNATURE = {0x25, 0x50, 0x44, 0x46};
    private static final byte[] JPG_SIGNATURE = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF};
    private static final byte[] PNG_SIGNATURE =
            {(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A};

    public static Optional<FileType> detect(byte[] content) {
        if (content == null || content.length == 0) {
            return Optional.empty();
        }
        FileType magicDetected = null;
        if (startsWith(content, PDF_SIGNATURE)) {
            magicDetected = FileType.PDF;
        } else if (startsWith(content, JPG_SIGNATURE)) {
            magicDetected = FileType.JPG;
        } else if (startsWith(content, PNG_SIGNATURE)) {
            magicDetected = FileType.PNG;
        }
        if (magicDetected == null) {
            return Optional.empty();
        }

        // Cross-check with Apache Tika content detection to reject disguised polyglot payloads
        String tikaMime = TIKA.detect(content);
        if (tikaMime != null && !tikaMime.isBlank() && !magicDetected.contentType().equalsIgnoreCase(tikaMime)) {
            return Optional.empty();
        }
        return Optional.of(magicDetected);
    }

    private static boolean startsWith(byte[] content, byte[] signature) {
        if (content.length < signature.length) {
            return false;
        }
        for (int i = 0; i < signature.length; i++) {
            if (content[i] != signature[i]) {
                return false;
            }
        }
        return true;
    }
}
