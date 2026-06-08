package com.example.signupbackend.entity;

import lombok.AllArgsConstructor;
import lombok.Data;

import java.util.List;

@Data
@AllArgsConstructor
public class ProjectCatalogItem {
    private Integer code;
    private String name;
    private List<String> signupTypes;
}
