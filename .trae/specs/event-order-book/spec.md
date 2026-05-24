# 赛事秩序册管理功能 Spec

## Why
管理员和承办方需要在赛事详情页面管理秩序册文件（PDF/Word格式），包括导入、导出和删除操作。目前缺少这些功能。

## What Changes
- 在 EventHome.vue 和 OrganizerEventHome.vue 添加3个按钮：导入秩序册、导出秩序册、删除秩序册
- 开发后端接口支持文件上传、下载、删除
- 在 Event 表添加 orderBookPath 字段存储文件路径
- 复用 useSignupExport.js 的模式，创建 useOrderBook.js 公共模块

## Impact
- Affected specs: 赛事管理模块
- Affected code:
  - 前端：EventHome.vue、OrganizerEventHome.vue、useOrderBook.js
  - 后端：EventController.java、EventService.java、EventMapper.java
  - 数据库：Event 表添加字段

## ADDED Requirements

### Requirement: 导入秩序册功能
系统应支持上传 PDF/Word 格式的秩序册文件

#### Scenario: 成功导入
- **WHEN** 用户点击"导入秩序册"按钮并选择文件
- **THEN** 文件上传到服务器，路径保存到数据库，页面显示成功提示

#### Scenario: 重复导入
- **WHEN** 用户对一个已有秩序册的赛事再次导入
- **THEN** 覆盖原有文件，更新数据库路径

#### Scenario: 导入失败（无文件）
- **WHEN** 用户未选择文件就点击确定
- **THEN** 提示用户"请选择文件"

### Requirement: 导出秩序册功能
系统应支持下载已上传的秩序册文件

#### Scenario: 成功导出
- **WHEN** 用户点击"导出秩序册"，且该赛事已有秩序册
- **THEN** 浏览器下载对应文件

#### Scenario: 无秩序册时导出
- **WHEN** 用户点击"导出秩序册"，但该赛事尚未导入秩序册
- **THEN** 提示用户"该赛事尚未导入秩序册"

### Requirement: 删除秩序册功能
系统应支持删除已上传的秩序册文件

#### Scenario: 成功删除
- **WHEN** 用户点击"删除秩序册"
- **THEN** 服务器删除文件，清空数据库路径，提示"删除成功"

#### Scenario: 无秩序册时删除
- **WHEN** 用户点击"删除秩序册"，但该赛事尚未导入秩序册
- **THEN** 提示用户"该赛事暂无秩序册可删除"

## MODIFIED Requirements

### Requirement: Event 实体
在 Event 类中添加 orderBookPath 字段，用于存储秩序册文件路径

## REMOVED Requirements
无

## Technical Design

### 存储方案
- **存储位置**：项目运行目录下的 `files/order-books/` 目录
- **文件命名**：`{eventId}_{timestamp}_{originalFilename}`
- **数据库字段**：`event.order_book_path` (VARCHAR 500)

### API 设计
| 接口 | 方法 | 说明 |
|------|------|------|
| /api/events/{id}/order-book | POST | 上传秩序册 |
| /api/events/{id}/order-book | GET | 下载秩序册 |
| /api/events/{id}/order-book | DELETE | 删除秩序册 |

### 前端组件
- 创建 `useOrderBook.js` 作为公共模块
- 导出三个函数：importOrderBook、exportOrderBook、deleteOrderBook
- 按钮组放在报名信息下载按钮附近
