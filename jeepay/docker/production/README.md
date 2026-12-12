# 生产部署模板：A主应用，B及以后仅支付网关，cashier上OSS

本次部署实操（含小流量资源预算与生产打包隔离）：[从 0 到 1：Mac 构建、阿里云 ACR、服务器启动与 OSS 发布](../../docs/deploy/docker-from-zero.md)。包含本次实际配置与问题处理，首次部署可按此顺序操作。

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

## 本机发布入口

从 `java-jeepay` 根目录执行 `bash jeepay/docker/production/build-release.sh help`。
设置新版本、独立构建目录、ACR命名空间、公网支付API后执行 `all`，只构建不上传；显式 `push` 才上传ACR。服务端无需Maven/JDK/Node，制品检查见 `check-artifacts.py`。

- Maven生产打包使用 `-Pproduction clean verify`，排除devCommons，默认本地开发打包行为不变。
- 应用默认Java17 Alpine JRE，包含字体及bash；有原生SDK兼容问题时可覆盖 `JEEPAY_BASE_IMAGE=eclipse-temurin:17-jre`。
- 本地编译和运行镜像组装已分离，运行镜像不安装编译工具，不额外重复Maven多阶段构建。
- 8容器默认内存上限合计3200MiB；每角色JVM、CPU、DB池、Redis缓存、MQ直接内存均独立配置。
- 2核4GB为验证目标，不是稳定性保证；按实操文档完成持续压测、OOM及积压检查。
- 旧统一 `JAVA_TOOL_OPTIONS` 不再使用，改为三个角色变量。已有环境按文档维护窗口迁移，不重导初始化SQL、不删除数据。
