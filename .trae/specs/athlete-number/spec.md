# 运动员号码管理功能 Spec

## Why
当前系统缺少运动员号码管理功能。在体育赛事中，每个运动员需要一个唯一的号码来标识身份，方便比赛组织和管理。一个运动员在同一个赛事中可能报名多个项目，但只能有一个运动员号码。

## What Changes
- 新增 `athlete_event_number` 表存储运动员号码（已创建）
- 新增后端实体类、Mapper、Service
- 修改报名流程，自动为运动员分配号码
- 前端页面显示运动员号码
- 导出功能包含运动员号码

## Impact
- Affected specs: 报名流程、导出功能
- Affected code: 
  - 后端: 新增 AthleteEventNumber 相关类，修改 SignupServiceImpl
  - 前端: EventDetailView.vue, UnitDetailView.vue, useSignupExport.js 等

## ADDED Requirements

### Requirement: 运动员号码自动生成
系统 SHALL 在运动员首次报名某赛事时，自动为其分配一个唯一的运动员号码。

#### Scenario: 首次报名自动分配号码
- **WHEN** 运动员首次报名某赛事
- **THEN** 系统自动生成全局递增的号码（如 001, 002, 003）
- **AND** 号码格式为3位数字，不足补零

#### Scenario: 再次报名使用已有号码
- **WHEN** 运动员在同一赛事报名第二个项目
- **THEN** 系统使用该运动员已有的号码，不重新分配

### Requirement: 运动员号码显示
系统 SHALL 在相关页面显示运动员号码。

#### Scenario: 报名页面显示号码
- **WHEN** 用户查看报名信息
- **THEN** 显示该运动员的号码

#### Scenario: 导出包含号码
- **WHEN** 用户导出报名信息
- **THEN** Excel 中包含运动员号码列

### Requirement: 号码唯一性
系统 SHALL 保证一个运动员在一个赛事中只有一个号码。

#### Scenario: 唯一性约束
- **WHEN** 尝试为同一运动员在同一赛事分配第二个号码
- **THEN** 系统拒绝操作，使用已有号码
