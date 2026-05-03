# 管理端代码拆分重构计划

## 任务概述
将 `AdminConsoleView.vue` (约3170行) 拆分为独立的模块文件，便于维护和后续开发。

## 现有模块分析

根据 `groups` 配置，拆分出以下模块：

| 模块key | 模块名称 | 文件 |
|---------|----------|------|
| user | 用户管理 | UserManagement.vue |
| unit | 单位管理 | UnitManagement.vue |
| team | 队伍信息管理 | TeamManagement.vue |
| audit-event | 审核赛事 | AuditEvent.vue |
| event | 赛事管理 | EventManagement.vue |
| event-home | 赛事主页 | EventHome.vue |
| group | 组别管理 | GroupManagement.vue |
| level | 级别管理 | LevelManagement.vue |
| account | 账号管理 | AccountManagement.vue |
| system-config | 系统配置 | SystemConfig.vue |
| single-signup | 个人参赛 | SingleSignup.vue |
| athlete | 运动员管理 | AthleteManagement.vue |
| personal-info | 个人信息 | PersonalInfo.vue |

## 目录结构

```
src/views/admin/
├── modules/                    # 独立模块目录
│   ├── UserManagement.vue      # 用户管理
│   ├── UnitManagement.vue     # 单位管理
│   ├── TeamManagement.vue     # 队伍信息管理
│   ├── AuditEvent.vue          # 审核赛事
│   ├── EventManagement.vue     # 赛事管理
│   ├── EventHome.vue           # 赛事主页
│   ├── GroupManagement.vue     # 组别管理
│   ├── LevelManagement.vue     # 级别管理
│   ├── AccountManagement.vue   # 账号管理
│   ├── SystemConfig.vue        # 系统配置
│   ├── SingleSignup.vue        # 个人参赛
│   ├── AthleteManagement.vue  # 运动员管理
│   └── PersonalInfo.vue        # 个人信息
└── AdminConsoleView.vue        # 主容器（精简后）
```

## 拆分原则

1. **每个模块独立文件**：包含 `<script setup>`、`<template>` 和 `<style scoped>`
2. **Props/Emits 通信**：
   - 接收父组件的状态数据作为 props
   - 通过 emits 向父组件发送事件（如更新数据、打开弹窗等）
3. **完整迁移**：包括所有相关的 ref、reactive、computed、functions 和样式
4. **样式隔离**：每个模块的样式使用 `scoped` 防止污染

## 详细拆分步骤

### 步骤1：创建 modules 目录
创建 `src/views/admin/modules/` 目录

### 步骤2：拆分用户管理 (UserManagement.vue)
**对应代码范围**：
- script: userFilters, userPageSize, userCurrentPage, userTypeOptions, checkedUserIds, adminUsers, showUserEditModal, showUserUnitBindModal, showUserPasswordModal, showAddUserModal, userUnitKeyword, userEditForm, userPasswordForm, addUserForm, pendingUnitId 及所有相关 functions
- template: activeItem === 'user' 部分
- style: 相关样式

### 步骤3：拆分单位管理 (UnitManagement.vue)
**对应代码范围**：
- script: unitFilter, unitPageSize, unitCurrentPage, unitTypeOptions, checkedUnitIds, unitList, unitMemberStore, showUnitEditModal, unitModalMode, showUnitMemberModal, unitMemberModalMode, unitEditForm, unitMemberForm 及所有相关 functions
- template: activeItem === 'unit' 部分
- style: 相关样式

### 步骤4：拆分队伍信息管理 (TeamManagement.vue)
**说明**：该模块当前是占位模块（第一阶段壳层页面），无具体实现，只需创建空壳待后续开发

### 步骤5：拆分运动员管理 (AthleteManagement.vue)
**对应代码范围**：
- script: athleteFilter, athletePageSize, athleteCurrentPage, checkedAthleteIds, athleteList, showAthleteModal, athleteForm 及所有相关 functions
- template: activeItem === 'athlete' 部分
- style: 相关样式

### 步骤6：拆分审核赛事 (AuditEvent.vue)
**对应代码范围**：
- script: auditFilter, auditPageSize, auditCurrentPage, checkedAuditIds, showAuditModal, currentAuditEvent, auditComment, auditEvents 及所有相关 functions
- template: activeItem === 'audit-event' 部分
- style: 相关样式

### 步骤7：拆分赛事管理 (EventManagement.vue)
**对应代码范围**：
- script: eventFilter, eventPageSize, eventCurrentPage, checkedEventIds, eventManageList 及所有相关 functions
- template: activeItem === 'event' 部分
- style: 相关样式

### 步骤8：拆分赛事主页 (EventHome.vue)
**对应代码范围**：
- script: adminEventList, adminEventSearch, adminEventSelectedId, adminEventOptions, adminSelectedEvent, adminContestGroups, adminContestOpenKeys 及所有相关 functions
- template: activeItem === 'event-home' 部分
- style: 相关样式

### 步骤9：拆分组别管理 (GroupManagement.vue)
**对应代码范围**：
- script: groupFilter, groupPageSize, groupCurrentPage, checkedGroupIds, groupList 及所有 related functions
- template: activeItem === 'group' 部分
- style: 相关样式

### 步骤10：拆分级别管理 (LevelManagement.vue)
**对应代码范围**：
- script: levelFilter, levelPageSize, levelCurrentPage, checkedLevelIds, levelList 及所有 related functions
- template: activeItem === 'level' 部分
- style: 相关样式

### 步骤11：拆分账号管理 (AccountManagement.vue)
**对应代码范围**：
- script: accountFilter, accountPageSize, accountCurrentPage, checkedAccountIds, accountList 及所有 related functions
- template: activeItem === 'account' 部分
- style: 相关样式

### 步骤12：拆分系统配置 (SystemConfig.vue)
**对应代码范围**：
- script: systemConfig 及 uploadConfigSheet, submitConfigSheet, previewConfigSheet, downloadConfigSheet, deleteConfigSheet functions
- template: activeItem === 'system-config' 部分
- style: 相关样式

### 步骤13：拆分个人参赛 (SingleSignup.vue)
**对应代码范围**：
- script: singleSignupFilter, singleSignupPageSize, singleSignupCurrentPage, checkedSingleSignupIds, singleSignupList 及所有 related functions
- template: activeItem === 'single-signup' 部分
- style: 相关样式

### 步骤14：拆分个人信息 (PersonalInfo.vue)
**对应代码范围**：
- script: profileForm, editProfile, showPasswordModal, passwordError, passwordForm 及 saveAdminProfile, openPasswordModal, closePasswordModal, savePassword functions
- template: activeItem === 'personal-info' 部分
- style: 相关样式

### 步骤15：精简 AdminConsoleView.vue
移除各模块的具体实现，仅保留：
- 布局结构 (sidebar + workspace)
- 菜单配置 (groups)
- 状态管理 (activeItem)
- 路由和认证逻辑
- 组件引用和动态渲染

### 步骤15：验证功能完整性
- 确保所有菜单项正确切换
- 确保弹窗和交互功能正常工作
- 确保样式一致

## 注意事项

1. **弹窗处理**：部分弹窗（如单位编辑、用户编辑）与列表在同一个模块中，需要一起迁移
2. **共享状态**：一些数据如 unitList 在多个模块间共享，需要通过父组件传递
3. **样式重复**：多个模块有相似的表格样式，需要确保每个模块样式完整
4. **导入路径**：模块文件使用 `@/views/admin/modules/` 路径
5. **Toast 使用**：所有模块继续使用 useToast composable
