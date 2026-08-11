package com.example.signupbackend.entity;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.LinkedHashMap;
import java.util.Map;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class AiAction {
    private String label;
    private String route;
    private Map<String, String> query = new LinkedHashMap<>();
}
