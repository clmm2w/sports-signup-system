package com.example.signupbackend.entity;

import lombok.Data;

import java.util.List;

@Data
public class SignupIntentionConvertRequest {
    private List<Long> intentionIds;
}
