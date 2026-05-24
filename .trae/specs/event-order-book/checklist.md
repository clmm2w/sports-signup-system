# Checklist - 赛事秩序册管理功能

## 数据库与实体
- [x] Event表添加order_book_path字段
- [x] Event.java添加orderBookPath字段并有getter/setter

## 后端接口
- [x] EventMapper.java添加updateOrderBookPath方法
- [x] EventMapper.xml添加对应SQL
- [x] EventService.java实现uploadOrderBook方法
- [x] EventService.java实现downloadOrderBook方法
- [x] EventService.java实现deleteOrderBook方法
- [x] EventController.java添加POST /events/{id}/order-book接口
- [x] EventController.java添加GET /events/{id}/order-book接口
- [x] EventController.java添加DELETE /events/{id}/order-book接口
- [x] application.yml配置上传文件路径

## 前端公共模块
- [x] useOrderBook.js导出importOrderBook函数
- [x] useOrderBook.js导出exportOrderBook函数
- [x] useOrderBook.js导出deleteOrderBook函数

## EventHome.vue修改
- [x] 导入useOrderBook.js
- [x] 添加"导入秩序册"按钮，点击调用importOrderBook
- [x] 添加"导出秩序册"按钮，点击调用exportOrderBook
- [x] 添加"删除秩序册"按钮，点击调用deleteOrderBook
- [x] 无文件时导出/删除给出提示

## OrganizerEventHome.vue修改
- [x] 导入useOrderBook.js
- [x] 添加"导入秩序册"按钮，点击调用importOrderBook
- [x] 添加"导出秩序册"按钮，点击调用exportOrderBook
- [x] 添加"删除秩序册"按钮，点击调用deleteOrderBook
- [x] 无文件时导出/删除给出提示
