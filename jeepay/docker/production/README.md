# 生产部署模板：A主应用，B及以后仅支付网关，cashier上OSS

完整说明：[Docker 生产部署完整教程（新手版）](../../docs/deploy/multi-server.md)。首次部署按教程第 1～10 节依次操作；维护看第 11 节，支付节点扩容看第 12 节，排错看第 13 节。

- **A**：`apps.compose.yml`（manager、merchant、payment）＋`edge.compose.yml`（两个管理前端及API入口）。
- **B/C/D……**：仅使用`payment.compose.yml`，不需要控制面JWT和镜像。
- **MySQL、Redis**：分别选择A自建或阿里云内网服务；`infra.compose.yml`中的mysql/redis profiles只在A自建时启动。
- **RocketMQ**：参考模板默认A自建mq profile，全部支付节点共享。
- **cashier**：构建时指定公网支付API地址，dist发布到阿里云OSS；不部署在A/B。
- **Nginx**：两个管理站点＋支付入口；`/api/cashier/`对OSS自定义域名提供精确CORS。

文件里的IP、域名、镜像均为示例，凭据留空；实际替换后才能部署。先部署 A 单支付节点；B 上线前必须完成教程第 12 节的定时任务、ID、共享文件等改造与验证。

Compose采用Linux host网络，已做离线解析验证，未启动容器或连接实际服务器/云资源。

配置离线校验（Python3＋Docker Compose CLI，无需启动Docker容器）：

```bash
python3 docker/production/validate.py
```

从 `jeepay` 目录执行。统一入口文档包含镜像构建、推送与发布说明。
