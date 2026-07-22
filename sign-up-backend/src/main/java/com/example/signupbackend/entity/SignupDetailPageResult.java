package com.example.signupbackend.entity;

import lombok.Data;

import java.util.List;

@Data
public class SignupDetailPageResult {
    private List<SignupDetailVO> items;
    private long total;
    private int page;
    private int size;
    private int pages;
    private SignupDetailStats stats;
}
