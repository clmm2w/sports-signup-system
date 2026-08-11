package com.example.signupbackend.service;

public interface WeighInSheetExportService {
    ExportFile generate(Long eventId);

    record ExportFile(byte[] content, String filename, String contentType) {
    }

    class InvalidDataException extends RuntimeException {
        public InvalidDataException(String message) {
            super(message);
        }
    }
}
