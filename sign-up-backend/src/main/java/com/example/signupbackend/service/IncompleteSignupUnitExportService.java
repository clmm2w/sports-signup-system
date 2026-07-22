package com.example.signupbackend.service;

import com.example.signupbackend.entity.User;

public interface IncompleteSignupUnitExportService {
    ExportFile generate(Long eventId, User currentUser);

    record ExportFile(byte[] content, String filename, String contentType) {
    }
}
