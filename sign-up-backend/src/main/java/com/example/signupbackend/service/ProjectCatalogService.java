package com.example.signupbackend.service;

import com.example.signupbackend.entity.ProjectCatalogEntry;
import com.example.signupbackend.entity.ProjectCatalogItem;

import java.util.List;

public interface ProjectCatalogService {
    List<ProjectCatalogItem> listPublicCatalog();

    List<ProjectCatalogEntry> listAdminCatalog();

    ProjectCatalogEntry create(ProjectCatalogEntry item);

    ProjectCatalogEntry update(ProjectCatalogEntry item);

    ProjectCatalogItem requireByCode(Integer code);

    boolean supportsSignupType(Integer code, String signupType);
}
