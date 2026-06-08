package com.example.signupbackend.service;

public interface OrderBookService {
    ExportFile generateOrderBook(Long eventId, String format);

    record ExportFile(byte[] content, String filename, String contentType) {
    }
}
