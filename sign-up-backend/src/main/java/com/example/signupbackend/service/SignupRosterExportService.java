package com.example.signupbackend.service;

public interface SignupRosterExportService {
    ExportFile generateRoster(Long signupId);

    record ExportFile(byte[] content, String filename, String contentType) {
    }
}
