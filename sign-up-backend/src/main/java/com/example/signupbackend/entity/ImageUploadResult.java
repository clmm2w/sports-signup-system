package com.example.signupbackend.entity;

import lombok.AllArgsConstructor;
import lombok.Data;

@Data
@AllArgsConstructor
public class ImageUploadResult {
    private String url;
    private String key;
}
