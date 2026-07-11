package com.example.signupbackend.service.impl;

import com.example.signupbackend.entity.ProjectCatalogEntry;
import com.example.signupbackend.entity.ProjectCatalogItem;
import com.example.signupbackend.mapper.ProjectCatalogMapper;
import com.example.signupbackend.service.ProjectCatalogService;
import com.example.signupbackend.utils.ProjectCatalog;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class ProjectCatalogServiceImpl implements ProjectCatalogService {
    @Autowired
    private ProjectCatalogMapper projectCatalogMapper;

    @Override
    public List<ProjectCatalogItem> listPublicCatalog() {
        return projectCatalogMapper.findAll().stream()
                .map(this::toPublicItem)
                .toList();
    }

    @Override
    public List<ProjectCatalogEntry> listAdminCatalog() {
        return projectCatalogMapper.findAllWithUsage();
    }

    @Override
    @Transactional
    public synchronized ProjectCatalogEntry create(ProjectCatalogEntry item) {
        ProjectCatalogEntry normalized = normalizeForCreate(item);
        Integer maxCode = projectCatalogMapper.findMaxCode();
        normalized.setCode(maxCode == null ? 0 : maxCode + 1);
        projectCatalogMapper.insert(normalized);
        return projectCatalogMapper.findByCode(normalized.getCode());
    }

    @Override
    @Transactional
    public ProjectCatalogEntry update(ProjectCatalogEntry item) {
        if (item == null || item.getCode() == null) {
            throw new IllegalArgumentException("项目编号不能为空");
        }
        ProjectCatalogEntry existing = projectCatalogMapper.findByCode(item.getCode());
        if (existing == null) {
            throw new IllegalArgumentException("项目不存在");
        }

        ProjectCatalogEntry normalized = normalizeForUpdate(item, existing);
        boolean referenced = projectCatalogMapper.countContestReferences(existing.getCode()) > 0;
        if (referenced && !existing.getSignupType().equals(normalized.getSignupType())) {
            throw new IllegalArgumentException("该项目已有赛事引用，不能修改报名类型");
        }

        projectCatalogMapper.update(normalized);
        return projectCatalogMapper.findByCode(normalized.getCode());
    }

    @Override
    public ProjectCatalogItem requireByCode(Integer code) {
        ProjectCatalogEntry item = projectCatalogMapper.findByCode(code);
        if (item == null) {
            throw new IllegalArgumentException("项目编号不存在：" + code);
        }
        return toPublicItem(item);
    }

    @Override
    public boolean supportsSignupType(Integer code, String signupType) {
        ProjectCatalogEntry item = projectCatalogMapper.findByCode(code);
        if (item == null || signupType == null) {
            return false;
        }
        return item.getSignupType().equals(ProjectCatalog.normalizeSignupType(signupType));
    }

    private ProjectCatalogEntry normalizeForCreate(ProjectCatalogEntry item) {
        if (item == null) {
            throw new IllegalArgumentException("项目信息不能为空");
        }
        ProjectCatalogEntry normalized = new ProjectCatalogEntry();
        normalized.setName(normalizeNameForSave(item.getName()));
        normalized.setSignupType(ProjectCatalog.normalizeSignupType(item.getSignupType()));
        ensureUniqueName(normalized.getName(), null);
        return normalized;
    }

    private ProjectCatalogEntry normalizeForUpdate(ProjectCatalogEntry item, ProjectCatalogEntry existing) {
        ProjectCatalogEntry normalized = new ProjectCatalogEntry();
        normalized.setCode(existing.getCode());
        normalized.setName(normalizeNameForSave(item.getName()));
        normalized.setSignupType(item.getSignupType() == null || item.getSignupType().isBlank()
                ? existing.getSignupType()
                : ProjectCatalog.normalizeSignupType(item.getSignupType()));
        ensureUniqueName(normalized.getName(), existing.getCode());
        return normalized;
    }

    private String normalizeNameForSave(String name) {
        String value = name == null ? "" : name.trim();
        if (value.isBlank()) {
            throw new IllegalArgumentException("项目名称不能为空");
        }
        return value;
    }

    private void ensureUniqueName(String name, Integer exceptCode) {
        int duplicateCount = exceptCode == null
                ? projectCatalogMapper.countByName(name)
                : projectCatalogMapper.countByNameExceptCode(name, exceptCode);
        if (duplicateCount > 0 || hasNormalizedNameDuplicate(name, exceptCode)) {
            throw new IllegalArgumentException("项目名称已存在");
        }
    }

    private boolean hasNormalizedNameDuplicate(String name, Integer exceptCode) {
        String normalizedName = ProjectCatalog.normalizeName(name);
        return projectCatalogMapper.findAll().stream()
                .anyMatch(item -> !item.getCode().equals(exceptCode)
                        && ProjectCatalog.normalizeName(item.getName()).equals(normalizedName));
    }

    private ProjectCatalogItem toPublicItem(ProjectCatalogEntry item) {
        return new ProjectCatalogItem(item.getCode(), item.getName(), List.of(item.getSignupType()));
    }
}
