package com.gigfinder.service;

import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Stores uploaded images and PDFs under uploads/documents with a random name. Only the
 * file types below are accepted, and the stored name never comes from the client.
 */
@Service
public class FileUploadService {

    /** Where uploads are stored, relative to the working directory; also the prefix of every stored URL. */
    public static final String UPLOAD_DIR = "uploads/documents/";

    /** Allowed extension -> content type the browser must report for it. */
    private static final Map<String, String> ALLOWED = Map.of(
            "jpg", "image/jpeg",
            "jpeg", "image/jpeg",
            "png", "image/png",
            "webp", "image/webp",
            "pdf", "application/pdf");

    public String saveFile(MultipartFile file) throws IOException {
        if (file == null || file.isEmpty()) {
            throw new InvalidUploadException("File is empty");
        }

        String original = file.getOriginalFilename();
        int dot = original == null ? -1 : original.lastIndexOf('.');
        String extension = dot < 0 ? "" : original.substring(dot + 1).toLowerCase(Locale.ROOT);
        String expectedType = ALLOWED.get(extension);
        if (expectedType == null) {
            throw new InvalidUploadException("Only JPG, PNG, WEBP and PDF files are allowed");
        }
        String contentType = file.getContentType();
        if (contentType != null && !contentType.equalsIgnoreCase(expectedType)) {
            throw new InvalidUploadException("File content type does not match its extension");
        }

        Path uploadPath = Paths.get(UPLOAD_DIR);
        Files.createDirectories(uploadPath);
        String filename = UUID.randomUUID() + "." + extension;
        try (InputStream in = file.getInputStream()) {
            Files.copy(in, uploadPath.resolve(filename));
        }
        return UPLOAD_DIR + filename;
    }

    public static class InvalidUploadException extends RuntimeException {
        public InvalidUploadException(String message) {
            super(message);
        }
    }
}
