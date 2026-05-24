# Tasks - 赛事秩序册管理功能

## 前置准备
- [x] Task 0.1: 创建数据库迁移SQL（Event表添加orderBookPath字段）
- [x] Task 0.2: 在 Event.java 实体类添加 orderBookPath 字段

## 后端开发
- [x] Task 1.1: 在 EventMapper.java 添加 updateOrderBookPath 方法
- [x] Task 1.2: 在 EventMapper.xml 添加 updateOrderBookPath SQL
- [x] Task 1.3: 在 EventService.java 添加上传/下载/删除秩序册方法
- [x] Task 1.4: 在 EventController.java 添加3个API接口
- [x] Task 1.5: 配置文件上传路径（application.yml）

## 前端开发
- [x] Task 2.1: 创建 useOrderBook.js 公共模块
- [x] Task 2.2: 在 EventHome.vue 添加3个按钮和调用逻辑
- [x] Task 2.3: 在 OrganizerEventHome.vue 添加3个按钮和调用逻辑

## 测试验证
- [ ] Task 3.1: 测试导入功能（上传PDF/Word）
- [ ] Task 3.2: 测试导出功能（下载已上传文件）
- [ ] Task 3.3: 测试删除功能（删除并验证）
- [ ] Task 3.4: 测试无文件时的提示
