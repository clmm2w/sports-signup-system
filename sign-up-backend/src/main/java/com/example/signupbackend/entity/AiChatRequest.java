package com.example.signupbackend.entity;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

@Data
public class AiChatRequest {
    private String message;
    private String currentPath;
    private Long eventId;
    private String conversationId;
    private List<AiChatMessage> history = new ArrayList<>();
}
