# Jeepay UI

Jeepay 前端项目，包括运营平台、商户系统、聚合码收银台。

三个子项目均采用 **Vue 3** + **Vite** 构建，UI 框架使用 Ant Design Vue（管理端/商户端）。

社区贡献请先阅读 [贡献指南](CONTRIBUTING.md)：日常 PR 提交到 `dev`，`main` 用于稳定发布，发布版本以 Tag + Release 为准。

## 服务端项目

- GitHub：<https://github.com/jeequan/jeepay>
- Gitee：<https://gitee.com/jeequan/jeepay>
- GitCode：<https://gitcode.com/jeequantech/jeepay>

## 目录结构

```
jeepay-ui
├── jeepay-ui-cashier   -- 聚合码收银台（Vue 3 + Vite）
├── jeepay-ui-manager   -- 运营平台（Vue 3 + Vite + Ant Design Vue 4）
├── jeepay-ui-merchant  -- 商户系统（Vue 3 + Vite + Ant Design Vue 4）
└── shared              -- 两个管理端共享组件与工具
```

## 技术栈

| 组件 | 版本 |
|------|------|
| Vue | 3.2+ |
| Vue Router | 4.x |
| Vite | 4.x（cashier）/ 2.x（manager/merchant） |
| Ant Design Vue | 4.2（manager/merchant） |
| Node.js | >= 16 |

## 快速开始

### 环境要求

- Node.js >= 18（推荐 20 LTS）
- npm >= 7

### 安装与运行

以运营平台为例（其他子项目操作相同）：

```bash
# 进入子项目目录
cd jeepay-ui-manager

# 安装依赖
npm install

# 修改开发环境后端地址
# 编辑 .env.development 中的 VITE_API_BASE_URL

# 本地开发
npm run dev

# 生产构建
npm run build
# 产物输出到 dist/ 目录
```

### 各子项目命令对照

| 操作 | 命令 |
|------|------|
| 本地开发 | `npm run dev` |
| 生产构建 | `npm run build` |
| 预览构建产物 | `npm run serve` |

### 环境变量

| 变量名 | 说明 | 示例 |
|--------|------|------|
| `VITE_BASE_URL` | 前端资源部署根路径 | `/` 或 `/cashier/` |
| `VITE_API_BASE_URL` | 后端 API 地址 | `http://localhost:9216` |

- 开发环境：修改 `.env.development`
- 生产环境：修改 `.env`

## 线上发布

统一使用服务端仓库的 [线上部署方案](../jeepay/docs/deploy/multi-server.md)：

- 运营端、商户端分别构建 `dist`，由A服务器Nginx托管，API使用同源反向代理。
- 收银台构建 `dist` 后发布到阿里云OSS，构建时将 `VITE_API_BASE_URL` 指向公网支付网关，`VITE_BASE_URL=/`；不在应用服务器部署收银台容器。
- B及后续节点只运行payment后端，不复制前端。
- 生产构建使用 `npm ci` 和明确的环境变量覆盖，避免本地地址进入制品；Nginx和OSS跨域配置见部署方案。

## 运营端与商户端共享代码

公共组件、登录页、布局菜单、基础样式和路由守卫位于 [`shared`](shared/README.md)。开发、构建时需保留此同级目录；共享修改请在两个应用中分别运行 `npm run test:shared` 和 `npm run build`。
