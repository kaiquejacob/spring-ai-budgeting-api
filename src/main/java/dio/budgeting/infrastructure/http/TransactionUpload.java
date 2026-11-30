package dio.budgeting.infrastructure.http;

import org.springframework.http.MediaType;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartFile;

import java.util.Locale;
import java.util.Map;
import java.util.Set;

enum TransactionUpload {
    AUDIO(Map.of(
            "mp3", Set.of("audio/mpeg", "audio/mp3", "audio/x-mp3", "audio/mpeg3", "audio/x-mpeg-3"),
            "m4a", Set.of("audio/mp4", "audio/m4a", "audio/x-m4a", "application/mp4"),
            "wav", Set.of("audio/wav", "audio/wave", "audio/x-wav", "audio/vnd.wave"),
            "webm", Set.of("audio/webm", "video/webm")),
            "Selecione um áudio MP3, M4A, WAV ou WebM."),
    RECEIPT(Map.of(
            "jpg", Set.of("image/jpeg"),
            "jpeg", Set.of("image/jpeg"),
            "png", Set.of("image/png")),
            "Selecione uma imagem JPG ou PNG.");

    private static final long MAX_BYTES = 9L * 1024 * 1024;

    private final Map<String, Set<String>> supportedTypes;
    private final String formatMessage;

    TransactionUpload(Map<String, Set<String>> supportedTypes, String formatMessage) {
        this.supportedTypes = supportedTypes;
        this.formatMessage = formatMessage;
    }

    void validate(MultipartFile file) {
        if (file.isEmpty()) {
            throw new IllegalArgumentException("O arquivo selecionado está vazio.");
        }
        if (file.getSize() > MAX_BYTES) {
            throw new MaxUploadSizeExceededException(MAX_BYTES);
        }

        var filename = file.getOriginalFilename();
        int dot = filename == null ? -1 : filename.lastIndexOf('.');
        var extension = dot < 0 ? "" : filename.substring(dot + 1).toLowerCase(Locale.ROOT);
        var allowed = supportedTypes.get(extension);
        if (allowed == null || !matchesContentType(file.getContentType(), allowed)) {
            throw new UnsupportedFormatException(formatMessage);
        }
    }

    private static boolean matchesContentType(String contentType, Set<String> allowed) {
        if (contentType == null || contentType.isBlank()) {
            return true;
        }
        try {
            var type = MediaType.parseMediaType(contentType);
            var baseType = (type.getType() + "/" + type.getSubtype()).toLowerCase(Locale.ROOT);
            return MediaType.APPLICATION_OCTET_STREAM_VALUE.equals(baseType) || allowed.contains(baseType);
        } catch (IllegalArgumentException exception) {
            return false;
        }
    }

    static class UnsupportedFormatException extends RuntimeException {
        UnsupportedFormatException(String message) {
            super(message);
        }
    }
}
