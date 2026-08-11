package com.example.signupbackend.entity;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class AiUsage {
    private int promptTokens;
    private int completionTokens;
    private int totalTokens;
}
