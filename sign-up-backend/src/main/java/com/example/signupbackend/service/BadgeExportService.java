package com.example.signupbackend.service;

import com.example.signupbackend.entity.BadgeExportRequest;
import com.example.signupbackend.entity.BadgeVerifyVO;
import com.example.signupbackend.entity.User;

public interface BadgeExportService {
    ExportFile exportBadges(BadgeExportRequest request, User currentUser);

    BadgeVerifyVO verify(String token);

    record ExportFile(byte[] content, String filename, String contentType) {
    }
}
