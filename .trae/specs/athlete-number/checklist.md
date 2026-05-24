# Checklist

## 后端检查
- [ ] AthleteEventNumber 实体类字段完整，注解正确
- [ ] Mapper 接口方法完整，SQL 映射正确
- [ ] Service 层号码生成逻辑正确（3位数字，全局递增）
- [ ] 报名流程正确分配号码（首次分配，再次使用已有）
- [ ] 导出功能包含运动员号码

## 前端检查
- [ ] EventDetailView.vue 正确显示运动员号码
- [ ] UnitDetailView.vue 正确显示运动员号码
- [ ] OrganizerSignupManagement.vue 正确显示运动员号码
- [ ] SingleSignup.vue 正确显示运动员号码
- [ ] OrganizerSingleSignup.vue 正确显示运动员号码
- [ ] 导出 Excel 包含运动员号码列

## 业务逻辑检查
- [ ] 同一运动员在同一赛事只能有一个号码
- [ ] 号码格式为3位数字（001, 002, ...）
- [ ] 号码全局递增，不重复
- [ ] 报名多个项目时使用同一号码
