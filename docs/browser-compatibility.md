# 浏览器兼容策略

前端生产构建的目标版本为 Chrome / Chromium Edge 80+、Firefox 78+、Safari 13.1+、iOS Safari 13.4+。这是编译兼容目标，不代表所有页面都已在这些历史版本上实机验收。Vue 3 依赖 Proxy，不支持 IE；国产浏览器应使用 Chromium 内核模式。

## 实现

- `vite.config.js` 使用 `@vitejs/plugin-legacy` 输出现代与旧版两套脚本。旧版脚本转译语法，并按实际使用补充运行时 API；现代分支也显式补充 `Array.at`、`String.at`、`String.replaceAll` 和 `Object.fromEntries`。
- CSS 编译目标与上述桌面版本保持一致。无法转换的布局特性（例如旧版浏览器不支持的 flex gap）及视觉效果仍需逐页验收；JavaScript 补丁不等于完整 CSS 兼容。
- 运动会名单来自 JSON 接口，使用 JSON 序列化快照创建独立编辑副本，避免依赖 `structuredClone`。复制成功后再更新页面状态，编辑不会修改原始响应名单。
- 新增浏览器 API 时，需要同时检查语法转译、运行时 API 和 DOM/CSS 支持；构建成功不能替代浏览器验证。

## 验证与发布

```sh
cd sign-up-frontend
npm ci
node --test src/utils/*.test.js
npm run build
npm run preview -- --host 127.0.0.1
```

兼容补丁由生产构建生成，验收应使用 preview，而不是仅使用 dev。部署时须完整发布 `dist`（包括现代脚本、legacy 脚本和 polyfills），并确保入口 HTML 缓存更新。无需数据库迁移。如果以后启用严格 CSP，需要按插件文档配置其内联启动脚本的 hash。

2026-09-17 验证：18 项现有 Node 测试通过，生产构建通过。使用本地模拟接口在 Chromium 中删除 `structuredClone`、`Array.at`、`String.at`、`String.replaceAll`、`Object.fromEntries`、`crypto.randomUUID` 后，运动会页面可加载并添加学生，补丁方法结果正确。强制加载 legacy 分支后页面正常，未出现控制台错误。测试没有访问或修改生产数据。

上述模拟验证不等于历史浏览器实机测试。发布前建议在实际受影响电脑上补验登录、名单编辑/保存、项目选择和 Excel 导入导出。
