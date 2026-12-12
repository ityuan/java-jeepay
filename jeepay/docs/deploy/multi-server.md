# Jeepay Docker 生产部署完整教程（新手版）

本次实际部署的逐步操作汇总见 [从 0 到 1 部署实操](docker-from-zero.md)，包含 Mac 打包、阿里云 ACR、文件上传、服务器启动及本次遇到的问题。本文保留通用架构、云服务分支与扩容说明。

更新日期：2026-12-11。适用当前仓库代码，部署文件统一使用 [`docker/production`](../../docker/production/)。

本文按你确认的方式部署：**A 服务器运行运营端、商户端、支付网关和两个管理前端；B 以及以后增加的服务器只运行支付网关；收银台前端发布到阿里云 OSS；MySQL、Redis 分别选择装在 A 或使用阿里云服务。** 服务器之间通过同地区内网通信。

这是操作教程，不是已经完成线上部署的记录。文中 IP、域名、仓库地址都需要替换；没有连接服务器、申请云资源或启动程序。

> **先看这一点：** A 单支付节点可以按本文部署、验收。A+B 同时运行支付网关之前，还需要完成第 12 节的任务互斥、订单 ID、文件共享等改造与验证。现在的 Compose 文件只是提供部署分工，不代表这些代码能力已经完成。请先完成 A 的部署，不要直接启动第二个生产支付实例。

## 阅读顺序与命令约定

第一次部署按第 1～10 节依次操作，日常维护看第 11 节，增加 B 看第 12 节，报错看第 13 节。

- **本机／构建机**：存放 `java-jeepay` 源码并编译程序的电脑或 CI 机器。不要在正在运行本地 Java 服务的目录执行 `clean` 构建，使用独立源码副本。
- **A 服务器**：通过 SSH 登录的 Linux 生产服务器。
- **B 服务器**：将来增加的支付节点。
- **云控制台**：阿里云网页中的 ECS、安全组、数据库、Redis、DNS、OSS 等操作界面。
- 每个命令块上方都标明执行位置。不要把 Linux 安装命令直接粘贴到 Mac 本机。
- 本文服务器命令使用 `root` 终端，方便理解路径和 Docker 权限；普通账号可先执行 `sudo -i`。仅让可信运维人员使用该权限。构建机无需切换 root。
- `production.env` 是服务器上的真实配置；`.example` 是仓库里的示例。修改配置后需要按后文重新创建对应容器，单独 `restart` 不会重新读取 Compose 环境变量。

## 1. 先准备一张部署信息表

将下表复制保存，先填好真实值，再执行后面的命令。文中的 `example.com`、`10.20.0.11`、`registry.example.com` 都是占位值。

| 项目          | 本文示例                      | 你需要准备的内容                                |
| ------------- | ----------------------------- | ----------------------------------------------- |
| A 公网 IP     | `A_PUBLIC_IP`                 | SSH、DNS 指向的公网 IP                          |
| A 内网 IP     | `10.20.0.11`                  | ECS 控制台中的私网地址                          |
| B 内网 IP     | `10.20.0.12`                  | 扩容时使用，首次部署可以先不购买                |
| 运营端域名    | `console.example.com`         | 指向 A 公网 IP                                  |
| 商户端域名    | `merchant.example.com`        | 指向 A 公网 IP                                  |
| 支付网关域名  | `pay.example.com`             | 指向 A 公网 IP，供 API 和渠道回调使用           |
| 收银台域名    | `cashier.example.com`         | CNAME 到 OSS／CDN，不指向 A                     |
| MySQL 位置    | A 或阿里云 MySQL              | 选择一种，记录内网端点、端口、应用账号          |
| Redis 位置    | A 或阿里云 Redis              | 独立选择，记录内网端点、端口、认证方式          |
| RocketMQ 位置 | A                             | 本文使用 A 自建 RocketMQ                        |
| 镜像仓库      | `registry.example.com/jeepay` | 实际仓库地址、命名空间和三个镜像仓库            |
| 发布版本      | `release-20261211-01`         | 一次发布一个独立版本号，不覆盖旧标签            |
| HTTPS 证书    | 三个站点各一套                | 完整证书链 `fullchain.pem` 和私钥 `privkey.pem` |

账号密码、证书私钥、渠道密钥使用密码管理工具保存，不放入此表的公开版本或 Git。

### 1.1 最后会部署成什么样

| 组件               | A 服务器           | B／C／D 服务器                    | 阿里云服务             |
| ------------------ | ------------------ | --------------------------------- | ---------------------- |
| 运营、商户两个前端 | Nginx 托管         | 不部署                            | —                      |
| manager 后端       | 9217               | 不部署                            | —                      |
| merchant 后端      | 9218               | 不部署                            | —                      |
| payment 后端       | 9216               | 每台一个 9216，完成扩容条件后启用 | —                      |
| cashier 前端       | 不部署             | 不部署                            | OSS，自定义 HTTPS 域名 |
| MySQL              | 选择自建时部署     | 不部署                            | 或使用云 MySQL         |
| Redis              | 选择自建时部署     | 不部署                            | 或使用云 Redis         |
| RocketMQ           | NameServer＋Broker | 不重复部署                        | 本文未采用云 MQ        |
| 公网入口           | Nginx 80／443      | 支付端口仅供内网访问              | 也可后续使用云负载均衡 |

```mermaid
flowchart LR
    User[用户浏览器] --> AUI[A：运营／商户前端]
    User --> OSS[OSS：收银台]
    AUI --> Ctrl[A：manager／merchant]
    OSS -->|浏览器公网 HTTPS| Nginx[A：支付网关入口]
    Channel[商户系统／渠道通知] --> Nginx
    Nginx --> PA[A：payment]
    Nginx -. 完成多实例改造后 .-> PB[B：仅 payment]
    Ctrl --> DB[共享 MySQL：A 或云服务]
    PA --> DB
    PB --> DB
    Ctrl --> Redis[共享 Redis：A 或云服务]
    PA --> Redis
    PB --> Redis
    Ctrl --> MQ[A：共享 RocketMQ]
    PA --> MQ
    PB --> MQ
```

A 仍是入口和管理服务的单点；自建单 MySQL、Redis、Broker 也有单点。这套部署不等于整个平台高可用。服务器规格应通过压测确定，不能根据“每月百万订单”直接推算 CPU 和内存；现已提供小流量资源预算，8容器上限合计3200MiB，2核4GB能否稳定运行仍需按实操文档压测，不能以配置总量证明稳定。

## 2. 准备服务器、域名和网络

### 2.1 操作系统和 Docker

**执行位置：A；将来 B 也重复。** 本教程安装示例针对全新 Ubuntu 24.04 LTS 64 位服务器，部署模板采用 Linux Docker Engine 的 host 网络。其他系统按对应官方安装文档操作，不照搬 `apt` 命令。

从本机登录 A，替换真实账号和公网 IP：

```bash
ssh root@A_PUBLIC_IP
```

确认登录的是目标服务器：

```bash
hostname
cat /etc/os-release
uname -m
```

若 Docker 已安装且正在承载服务，跳过安装，不卸载或重装。全新 Ubuntu 按 [Docker 官方安装文档](https://docs.docker.com/engine/install/ubuntu/) 配置软件源：

```bash
apt update
apt install -y ca-certificates curl openssl nano
install -m 0755 -d /etc/apt/keyrings
curl -fsSL https://download.docker.com/linux/ubuntu/gpg -o /etc/apt/keyrings/docker.asc
chmod a+r /etc/apt/keyrings/docker.asc
tee /etc/apt/sources.list.d/docker.sources <<EOF_DOCKER
Types: deb
URIs: https://download.docker.com/linux/ubuntu
Suites: $(. /etc/os-release && echo "${UBUNTU_CODENAME:-$VERSION_CODENAME}")
Components: stable
Architectures: $(dpkg --print-architecture)
Signed-By: /etc/apt/keyrings/docker.asc
EOF_DOCKER
apt update
apt install -y docker-ce docker-ce-cli containerd.io docker-buildx-plugin docker-compose-plugin
systemctl enable --now docker
docker version
docker compose version
docker run --rm hello-world
```

**成功标志：** 能看到 Docker 服务端版本、Compose 版本和 `Hello from Docker!`。安装完成后记录版本，正式环境升级前先测试。本文使用带空格的 `docker compose`，不是旧的 `docker-compose`。

软件源下载失败时先排查服务器出网和软件源访问，不要反复执行未知来源的一键脚本。普通账号使用 Docker 的权限设置见 [官方说明](https://docs.docker.com/engine/install/linux-postinstall/)。

### 2.2 安全组和内网

**操作位置：云控制台。** 同地区不自动代表内网已打通；应确认同 VPC 或已有路由互通。

| 目标                | 端口               | 允许来源                                         |
| ------------------- | ------------------ | ------------------------------------------------ |
| A SSH               | 22                 | 自己或运维固定公网 IP                            |
| A 网站              | 80、443            | 需要访问的公网来源；支付回调必须可达             |
| A manager／merchant | 9217、9218         | 不对公网开放，由 A 的 Nginx 转发                 |
| A／B payment        | 9216               | 所需内网来源，B 只允许 A／实际负载均衡等必要来源 |
| 自建／云 MySQL      | 3306 或实际端口    | A、后续 B／C 和必要运维来源                      |
| 自建／云 Redis      | 6379 或实际端口    | A、后续 B／C 和必要运维来源                      |
| A RocketMQ          | 9876、10909、10911 | 应用服务器内网 IP                                |
| A RocketMQ          | 10912              | 仅实际复制／管理所需来源，勿对公网开放           |

Docker 发布端口会影响主机防火墙规则，不能仅凭 UFW 显示关闭就认定公网不可达，需同时核对云安全组。host 网络下 Java 监听宿主机端口，不应让已有程序占用 9216～9218、80、443。

### 2.3 DNS 和证书

**操作位置：DNS／证书控制台。**

1. 运营端、商户端、支付网关添加 A 记录，指向 A 公网 IP。
2. 收银台域名稍后按 OSS／CDN 提供的地址添加 CNAME，不能也指向 A。
3. 为前三个域名申请有效 HTTPS 证书，下载 Nginx 格式证书及私钥。通配证书可复用到相应目录，但必须覆盖实际域名。
4. 收银台的 HTTPS 配置在 OSS／CDN，证书不挂载到 A 的 Nginx。
5. 中国内地网站域名按云平台要求完成备案。域名解析、证书有效与备案是不同事项。

## 3. 构建本次发布的程序

### 3.1 构建机需要什么

**执行位置：独立构建机或本机的独立源码副本，不在 A 的运行目录构建。**

准备 Git、JDK 17、Maven、Node.js／npm、Docker 和可推送的镜像仓库。Node 使用经过本项目三端构建验证的受支持版本，并固定 Node／npm 版本；三个前端使用不同代 Vite，不能把 cashier 的 `node>=18` 当作三个项目全部通过的证明。检查：

```bash
java -version
mvn -version
node -v
npm -v
docker version
```

JDK 必须是 17，构建过程中发现依赖或安装脚本失败先解决，不执行 `npm audit fix --force` 改动锁文件。保留三个前端的 lock 文件，使用 `npm ci`。

以下命令从含 `jeepay` 和 `jeepay-ui` 的 **`java-jeepay` 项目根目录**开始。构建机和服务器架构应匹配：Mac Apple Silicon 构建的默认镜像可能是 ARM，不能直接拿到 x86 ECS 运行。新手可使用与服务器架构一致的 Linux 构建机。

### 3.2 后端镜像

先在镜像仓库创建 payment、manager、merchant 三个仓库。设置实际仓库和发布版本；本节后续命令使用这两个变量：

```bash
export JEEPAY_REGISTRY='registry.example.com/jeepay'
export JEEPAY_RELEASE='release-20261211-01'
cd jeepay
mvn -B -Pproduction -pl jeepay-payment,jeepay-manager,jeepay-merchant -am clean verify
python3 docker/production/check-artifacts.py
python3 docker/production/validate.py
```

**成功标志：** Maven `BUILD SUCCESS`，部署模板校验通过。相关回归测试失败时不要跳过后继续上线。

当前 Dockerfile 默认使用官方 Temurin 17 Alpine JRE，补齐字体和bash，也支持 `BASE_IMAGE` 覆盖为Ubuntu JRE。下面使用与发布脚本一致的Java17镜像；首次验证后将基础镜像锁定到经过验证的具体版本或摘要，保留构建记录：

```bash
docker build --provenance=false --sbom=false --platform linux/amd64 --build-arg BASE_IMAGE=eclipse-temurin:17-jre-alpine -t "$JEEPAY_REGISTRY/payment:$JEEPAY_RELEASE" jeepay-payment
docker build --provenance=false --sbom=false --platform linux/amd64 --build-arg BASE_IMAGE=eclipse-temurin:17-jre-alpine -t "$JEEPAY_REGISTRY/manager:$JEEPAY_RELEASE" jeepay-manager
docker build --provenance=false --sbom=false --platform linux/amd64 --build-arg BASE_IMAGE=eclipse-temurin:17-jre-alpine -t "$JEEPAY_REGISTRY/merchant:$JEEPAY_RELEASE" jeepay-merchant
```

登录实际镜像仓库主机，例如 `docker login registry.example.com`，使用其推送账号交互登录；然后：

```bash
docker push --platform linux/amd64 "$JEEPAY_REGISTRY/payment:$JEEPAY_RELEASE"
docker push --platform linux/amd64 "$JEEPAY_REGISTRY/manager:$JEEPAY_RELEASE"
docker push --platform linux/amd64 "$JEEPAY_REGISTRY/merchant:$JEEPAY_RELEASE"
```

三次推送都成功后再继续。不要直接使用公开旧 Jeepay 镜像，它们不包含本仓库的进件、客诉、汇付等改动。A 只拉取构建好的镜像，不需要安装 Java 或 Maven。

### 3.3 三个前端

**执行位置：构建机。** 每块命令都从 `java-jeepay` 根目录进入对应目录；执行完返回根目录。

运营端：

```bash
cd jeepay-ui/jeepay-ui-manager
npm ci
env VITE_API_BASE_URL= VITE_BASE_URL=/ npm run build
cd ../..
```

商户端：

```bash
cd jeepay-ui/jeepay-ui-merchant
npm ci
env VITE_API_BASE_URL= VITE_BASE_URL=/ npm run build
cd ../..
```

收银台，先换成真实支付域名：

```bash
cd jeepay-ui/jeepay-ui-cashier
npm ci
env VITE_API_BASE_URL=https://pay.example.com VITE_BASE_URL=/ npm run build
cd ../..
```

**成功标志：** 每个项目生成 `dist/index.html` 和资源文件。前两个前端通过同源 `/api/` 请求 A；收银台必须填写公网支付 API，留空会错误请求 OSS 的 `/api/`。

Vite 配置在构建时写入 JS。以后修改 API 域名必须重新构建、重新上传，改变服务器环境变量不能修改已发布 JS。前端构建不能包含应用密钥、渠道私钥或 OSS AccessKey。

## 4. 把部署文件上传到 A

### 4.1 创建目录

**执行位置：A 的 root 终端。**

```bash
mkdir -p /srv/jeepay/conf/{payment,manager,merchant}
mkdir -p /srv/jeepay/www/{manager,merchant}
mkdir -p /srv/jeepay/tls/{console,merchant,pay}
mkdir -p /srv/jeepay/logs/{payment,manager,merchant,nginx}
mkdir -p /srv/jeepay/uploads/{public,private}
mkdir -p /srv/jeepay-data/{mysql,redis,mq-namesrv-logs,mq-broker-logs,mq-store}
```

`/srv/jeepay` 放部署文件，`/srv/jeepay-data` 放数据库等持久化数据。容器重建不会主动删除这些目录；不要把“重装容器”理解成“可以删数据目录”。

### 4.2 上传配置和页面

**执行位置：构建机，`java-jeepay` 根目录。** 替换所有 `root@A_PUBLIC_IP`，也可以使用 SFTP 工具上传到相同位置。

```bash
scp jeepay/docker/production/{apps,edge,infra}.compose.yml root@A_PUBLIC_IP:/srv/jeepay/
scp jeepay/docker/production/production.env.example root@A_PUBLIC_IP:/srv/jeepay/production.env
scp jeepay/docker/production/nginx.conf.example root@A_PUBLIC_IP:/srv/jeepay/conf/nginx.conf
scp jeepay/docker/production/broker.conf.example root@A_PUBLIC_IP:/srv/jeepay/conf/broker.conf
scp jeepay/docker/production/redis.conf.example root@A_PUBLIC_IP:/srv/jeepay/conf/redis.conf
scp jeepay/conf/payment/application.yml root@A_PUBLIC_IP:/srv/jeepay/conf/payment/application.yml
scp jeepay/conf/manager/application.yml root@A_PUBLIC_IP:/srv/jeepay/conf/manager/application.yml
scp jeepay/conf/merchant/application.yml root@A_PUBLIC_IP:/srv/jeepay/conf/merchant/application.yml
scp jeepay/docs/sql/init.sql root@A_PUBLIC_IP:/srv/jeepay/init.sql
scp -r jeepay-ui/jeepay-ui-manager/dist/. root@A_PUBLIC_IP:/srv/jeepay/www/manager/
scp -r jeepay-ui/jeepay-ui-merchant/dist/. root@A_PUBLIC_IP:/srv/jeepay/www/merchant/
```

这些上传命令用于首次部署。以后更新不要重新覆盖真实 `production.env`、生产 YAML、证书和已修改的 Nginx 配置。**不上传 `conf/devCommons` 本地开发配置，不上传 cashier 到 A。**

**执行位置：A。** 验证文件是文件，不是误创建的目录：

```bash
ls -l /srv/jeepay/conf/payment/application.yml /srv/jeepay/conf/nginx.conf /srv/jeepay/init.sql
ls -l /srv/jeepay/www/manager/index.html /srv/jeepay/www/merchant/index.html
chmod 600 /srv/jeepay/production.env
chmod 600 /srv/jeepay/conf/{payment,manager,merchant}/application.yml
chmod 600 /srv/jeepay/conf/redis.conf
```

Redis 配置此时暂时只允许 root 读取；启动 Redis 前必须按第 6.2 节设置容器 Redis 用户的组读权限，否则容器会报配置文件 `Permission denied`。

## 5. 填写 A 的配置

### 5.1 编辑 production.env

**执行位置：A，`/srv/jeepay`。**

```bash
cd /srv/jeepay
nano production.env
```

nano 编辑完成按 `Ctrl+O`、回车保存，`Ctrl+X` 退出。该文件是 Compose 配置，**不要执行 `source production.env`**。

| 配置                                               | 怎么填                                                           |
| -------------------------------------------------- | ---------------------------------------------------------------- |
| `PAYMENT_IMAGE`、`MANAGER_IMAGE`、`MERCHANT_IMAGE` | 第 3 节实际推送的完整镜像地址＋版本号                            |
| `MYSQL_IMAGE`                                      | 自建时选经过验证的 MySQL 8.0 具体版本／摘要                      |
| `REDIS_IMAGE`、`NGINX_IMAGE`                       | 填经过验证的具体标签／摘要，不能保留 `REPLACE`                   |
| `ROCKETMQ_IMAGE`                                   | 模板使用 `apache/rocketmq:5.3.1`；变更版本要同步验证配置挂载路径 |
| `DEPLOY_ROOT`、`CONFIG_ROOT`                       | 本教程均为 `/srv/jeepay`                                         |
| `DATA_ROOT`                                        | `/srv/jeepay-data`                                               |
| `UPLOAD_ROOT`                                      | A 单节点先用 `/srv/jeepay/uploads`                               |
| `INIT_SQL_PATH`                                    | `/srv/jeepay/init.sql`                                           |
| `MYSQL_BIND_IP`、`REDIS_BIND_IP`、`MQ_BIND_IP`     | A 的真实内网 IP；只影响自建容器绑定                              |
| `DB_URL`                                           | 真实 MySQL 内网端点、端口、库名 `jeepaydb` 和连接参数            |
| `DB_USER`、`DB_PASSWORD`                           | 应用账号及密码，不使用 root                                      |
| `MYSQL_ROOT_PASSWORD`                              | 仅 A 自建 MySQL 时必填；云 MySQL 可留空                          |
| `REDIS_HOST`、`REDIS_PORT`、`REDIS_PASSWORD`       | 自建填 A 内网地址；云服务填其内网端点                            |
| `MQ_NAMESERVER`                                    | A 真实内网 IP 加 `:9876`                                         |
| `MANAGER_JWT_SECRET`、`MERCHANT_JWT_SECRET`        | 两个分别生成且长期保存的随机值                                   |
| `MANAGER_JAVA_TOOL_OPTIONS`／`MERCHANT_JAVA_TOOL_OPTIONS`／`PAYMENT_JAVA_TOOL_OPTIONS`                                | 按角色独立配置，小流量预算见实操文档第0.2节              |

即使使用云数据库，完整 env 示例中的镜像／绑定字段也建议填合法值，避免 Compose 解析其他服务时遇到空变量。**填写字段不代表要启动该组件**，是否启动由第 6 节的指定服务命令决定。

新建密码或 JWT 可在 A 上每次单独运行 `openssl rand -hex 32`，将输出保存到对应配置，一次生成一个；不要多个字段都用同一个值。示例使用十六进制字符，可避免 `$` 等字符导致环境文件插值问题。已有云服务密码含特殊字符时，使用 Compose 支持的单引号字面量写法，例如 `DB_PASSWORD='实际密码'`，不要凭据明文运行 `docker compose config` 或贴到聊天中。

DB_URL 示例：

```text
DB_URL=jdbc:mysql://10.20.0.11:3306/jeepaydb?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai&sslMode=REQUIRED
```

自建 MySQL 镜像默认生成 TLS 证书，示例使用 `sslMode=REQUIRED` 强制加密连接，避免关闭 TLS 后触发 MySQL 8 的 `Public Key Retrieval is not allowed`。该模式不校验服务器证书身份；正式生产应配置可信 CA 和匹配的数据库域名，使用 `sslMode=VERIFY_IDENTITY`。云 MySQL 按其要求配置 TLS 与证书。修改 DB_URL 后使用 `up -d --force-recreate manager merchant payment` 重建应用容器以应用环境变量，不必重建镜像或初始化数据库。驱动参数见 [MySQL Connector/J 官方说明](https://dev.mysql.com/doc/connector-j/en/connector-j-connp-props-security.html)。

### 5.2 外部 application.yml

**执行位置：A。** 三份 YAML 已从仓库 `conf/payment`、`conf/manager`、`conf/merchant` 复制。Compose 会覆盖 DB、Redis、MQ 地址、端口、JWT 等，不需要将密码重复写入 YAML。

核对：

- 应用名分别保持 `jeepay-payment`、`jeepay-manager`、`jeepay-merchant`。
- `isys.cache-config` 先保持 `false`，验证 MQ 广播后再考虑开启。
- 本教程默认文件存储为 `local`，三个后端挂载相同 A 本地 uploads 目录。
- Compose 已关闭通配 CORS、Swagger／Knife4j，由 Nginx 控制浏览器跨域。
- 在各文件**已有的** `logging.level` 下整理成下面内容，不要在文件尾部再添加重复的 `logging` 根键：

```yaml
logging:
  level:
    root: info
    com.jeequan.jeepay: info
    com.jeequan.jeepay.core.utils.JeepayKit: warn
    com.jeequan.jeepay.pay.channel.huifupay.HuifupayClient: warn
```

保留已有日志路径等其他设置。当前代码有签名原串和完整进件请求的 INFO 日志，生产需抑制并检查实际输出，后续仍需代码级脱敏。

当前进件加密密钥在代码中，模板没有提供切换密钥的环境变量。正式采集前应落实独立生产密钥管理，并统一所有服务的密钥与版本；**更换密钥必须配套密文迁移，不能上线后随意改值**。数据库和密钥要独立备份。

### 5.3 自建 Redis／RocketMQ 的配置

**执行位置：A。**

- `conf/redis.conf`：将 `requirepass REPLACE_WITH_REAL_REDIS_PASSWORD` 中的占位密码替换成与 `production.env` 的 `REDIS_PASSWORD` 完全相同的值。该文件是 Redis 配置，不是 env 文件，复杂密码按 Redis 语法正确引用。
- `conf/broker.conf`：`brokerIP1` 改为 A 真实内网 IP。不能填 `127.0.0.1` 或容器 bridge 地址，B 后续要能访问此地址。
- NameServer 的地址和 Broker 广播的地址都要通，单独 9876 连通不代表 MQ 可用。

当前 MQ 模板是单 Broker、异步刷盘、自动创建 Topic，不包含完善的高可用或 ACL 配置；先以内网来源隔离，按业务可靠性要求另行加固。[RocketMQ Docker 官方说明](https://rocketmq.apache.org/docs/quickStart/02quickstartWithDocker/)

## 6. 初始化 MySQL、Redis、RocketMQ

MySQL 和 Redis 各选一个分支；MQ 按 6.3 执行。云服务和 A 自建可以混用。全部后端连接同一个业务库，不给 B 单独建第二份 Jeepay 数据库。

### 6.1 MySQL：二选一

**分支 A：在 A 自建。执行位置：A，`/srv/jeepay`。**

确认 `/srv/jeepay/init.sql` 是本次代码的文件、数据目录为空、root 密码和应用密码均非空，再执行：

```bash
cd /srv/jeepay
docker compose --env-file production.env -f infra.compose.yml --profile mysql up -d mysql
docker compose --env-file production.env -f infra.compose.yml --profile mysql logs --tail=100 mysql
docker compose --env-file production.env -f infra.compose.yml --profile mysql ps mysql
```

官方 MySQL 镜像首次启动会创建 `jeepaydb`、应用账号，并导入 `init.sql`。初始化可能需要几分钟，等待完成，不要反复删容器或数据目录。

验证表结构，以下命令进入交互客户端，按提示输入 root 密码：

```bash
docker compose --env-file production.env -f infra.compose.yml --profile mysql exec mysql mysql -uroot -p jeepaydb
```

进入后执行 `SHOW TABLES;`，应包含订单、进件、客诉等当前表；执行 `SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='jeepaydb';`，当前初始化版本应为 36 张表，再执行 `exit`。数量只用于发现明显漏导，后续版本新增表时以本次 SQL 为准。

**分支 B：阿里云 MySQL。操作位置：云控制台＋能内网连接数据库的运维终端。**

1. 创建空库 `jeepaydb`，字符集使用 `utf8mb4`；创建独立应用账号，授权此业务库。
2. 将 A 内网 IP 加入白名单，选择满足当前 MySQL 8.0 用法的产品及版本。
3. 使用 DMS／数据库客户端连接该空库，执行本次 `jeepay/docs/sql/init.sql` 一次；也可在安装了兼容 MySQL 客户端的内网终端执行：

```bash
mysql -h YOUR_MYSQL_INTERNAL_ENDPOINT -P 3306 -u YOUR_INIT_USER -p jeepaydb < /srv/jeepay/init.sql
```

按云产品要求补充 TLS 参数。导入账号应具备本次建表／初始化权限；日常 Java 使用应用账号，不使用数据库 root。导入后按上面的表结构检查。**选择云 MySQL 就跳过自建 MySQL 启动命令。**

`init.sql` 只用于全新空库。已有库、已有交易数据的环境不能重新执行；重启 MySQL 也不会自动重新导入已存在的数据目录。

### 6.2 Redis：二选一

**分支 A：在 A 自建。执行位置：A，`/srv/jeepay`。** 确保密码在两处一致：

先查询所选镜像中 Redis 用户的 GID，并授予该组读取配置文件的权限。下面的临时容器只查询用户信息，不启动 Redis 服务；查询失败时停止，不继续执行权限命令。

```bash
cd /srv/jeepay
JEEPAY_REDIS_GID=$(docker compose --env-file production.env -f infra.compose.yml --profile redis run -T --rm --no-deps --entrypoint sh redis -c 'id -g redis')
if [[ "$JEEPAY_REDIS_GID" =~ ^[0-9]+$ ]]; then
    chown root:"$JEEPAY_REDIS_GID" /srv/jeepay/conf/redis.conf
    chmod 640 /srv/jeepay/conf/redis.conf
else
    echo '未取得 Redis GID，请先检查镜像和 Compose 配置，勿继续启动。'
fi
```

保留配置的只读挂载，不将含密码的配置改成所有用户可读。权限设置成功后启动；如果容器已因权限问题反复重启，先执行下方 `stop redis` 再启动也可恢复，不删除数据目录：

```bash
docker compose --env-file production.env -f infra.compose.yml --profile redis stop redis
docker compose --env-file production.env -f infra.compose.yml --profile redis up -d redis
docker compose --env-file production.env -f infra.compose.yml --profile redis logs --tail=50 redis
docker compose --env-file production.env -f infra.compose.yml --profile redis exec redis redis-cli
```

在 Redis 客户端依次输入 `AUTH 实际密码`、`SELECT 3`、`PING`，预期依次是 `OK`、`OK`、`PONG`，然后 `QUIT`。此会话包含密码，不录屏或分享终端内容。

出现数据目录 `Permission denied` 时，查看所选镜像实际运行 UID／GID，仅调整 `/srv/jeepay-data/redis` 的属主，不能用 `chmod -R 777` 处理。

**分支 B：阿里云 Redis。操作位置：云控制台。**

创建兼容当前客户端的单端点 Redis，配置 A 的内网白名单，填写内网端点和认证。当前程序使用 manager=DB1、merchant=DB2、payment=DB3，所选产品／模式必须支持 `SELECT` 逻辑库。不能直接选仅支持 DB0 的原生 Redis Cluster 然后照填地址。

若云 Redis 使用 ACL 用户名、TLS、Sentinel 或 Cluster 客户端，当前通用模板只配置了主机、端口、密码，需要按该产品要求补齐并验证 Spring 配置；仅填密码不足以完成这些接入。**选择云 Redis 就跳过 Redis 容器。**

### 6.3 RocketMQ：在 A 部署一套

**执行位置：A。** MQ 镜像使用非 root 用户，先拉取并查询实际 UID／GID：

```bash
cd /srv/jeepay
docker pull apache/rocketmq:5.3.1
docker run --rm --entrypoint sh apache/rocketmq:5.3.1 -c 'id -u; id -g'
```

将输出的 UID、GID 用在下面命令中，**替换 `实际UID:实际GID` 后再执行**：

```bash
chown -R 实际UID:实际GID /srv/jeepay-data/mq-namesrv-logs /srv/jeepay-data/mq-broker-logs /srv/jeepay-data/mq-store
docker compose --env-file production.env -f infra.compose.yml --profile mq up -d rocketmq-namesrv rocketmq-broker
docker compose --env-file production.env -f infra.compose.yml --profile mq logs --tail=100 rocketmq-namesrv rocketmq-broker
```

如果修改了 env 中的 MQ 镜像，上面的查询也要使用同一个镜像。确认 Broker 启动成功、广播 A 内网地址，日志没有反复重启或权限错误。

**本节完成标志：** 数据库已初始化，Redis 可认证且支持 DB1～3，MQ Broker 可用。只有云数据库和云 Redis 时，A 本节只启动 MQ；不要执行没有明确服务名的整套启动命令。

## 7. 配置 HTTPS 和 A 的 Nginx

### 7.1 放置证书

**操作位置：本机 SFTP／SCP 上传到 A。** 最终路径必须是：

```text
/srv/jeepay/tls/console/fullchain.pem
/srv/jeepay/tls/console/privkey.pem
/srv/jeepay/tls/merchant/fullchain.pem
/srv/jeepay/tls/merchant/privkey.pem
/srv/jeepay/tls/pay/fullchain.pem
/srv/jeepay/tls/pay/privkey.pem
```

证书服务商下载的名字可能不同，上传时改成上述名字。私钥与证书必须配对。**执行位置：A：**

```bash
chmod 600 /srv/jeepay/tls/{console,merchant,pay}/privkey.pem
chmod 644 /srv/jeepay/tls/{console,merchant,pay}/fullchain.pem
```

### 7.2 修改 nginx.conf

**执行位置：A。** 编辑 `/srv/jeepay/conf/nginx.conf`，逐项替换：

| 查找的值                      | 替换成                                           |
| ----------------------------- | ------------------------------------------------ |
| `console.example.com`         | 真实运营端域名，所有出现位置都替换               |
| `merchant.example.com`        | 真实商户端域名                                   |
| `pay.example.com`             | 真实支付网关域名                                 |
| `https://cashier.example.com` | 真实收银台 Origin，保留 `https://`，不带结尾 `/` |

第一次上线 `payment_api` 上游只保留 `127.0.0.1:9216`，不要取消 B／C 地址的注释。

manager、merchant 前端分别由 `/srv/www/manager`、`/srv/www/merchant` 目录映射。三个域名的 `/api/` 代理保留原始路径，不能随意给 `proxy_pass` 加尾部 `/` 而改变路径。商户端已包含 WebSocket 升级头。

跨域是 **OSS 收银台 → 支付 API**，需要支付入口返回 CORS。模板仅允许指定收银台 Origin 访问 `/api/cashier/`，预检直接返回 204；不要改成 `*`，也不要同时打开 Java 通配 CORS。只修改 OSS 桶 CORS 无法解决 API 跨域。

支付／退款代理保持 `proxy_next_upstream off`，防止代理在请求失败后向其他节点自动重放资金请求。

## 8. 启动 A 的后端和入口

**执行位置：A，`/srv/jeepay`。** 先用只读镜像拉取账号登录实际仓库，如 `docker login registry.example.com`，再执行：

```bash
cd /srv/jeepay
docker compose --env-file production.env -f apps.compose.yml config --quiet
docker compose --env-file production.env -f edge.compose.yml config --quiet
docker compose --env-file production.env -f apps.compose.yml pull manager merchant payment
docker compose --env-file production.env -f apps.compose.yml up -d manager merchant payment
docker compose --env-file production.env -f apps.compose.yml ps
docker compose --env-file production.env -f apps.compose.yml logs --tail=100 manager merchant payment
```

`config --quiet` 成功时一般没有输出。若提示必填变量为空，回到第 5 节。不要使用未带 `--quiet` 的完整配置输出向他人求助，它可能包含真实密码。

三个 Java 启动完成且日志没有数据库／Redis／MQ 连接错误后：

```bash
docker compose --env-file production.env -f edge.compose.yml pull edge
docker compose --env-file production.env -f edge.compose.yml run --rm edge nginx -t
docker compose --env-file production.env -f edge.compose.yml up -d edge
docker compose --env-file production.env -f edge.compose.yml ps
```

**成功标志：** `nginx -t` 显示 `syntax is ok`、`test is successful`，浏览器可打开运营端和商户端 HTTPS 登录页。Java `healthy` 只证明端口监听，不证明支付功能正常，仍要完成第 10 节验收。

这些文件在同一目录时 Compose 使用同一默认项目，查看不同文件可能出现“orphan containers”提示；不要加 `--remove-orphans` 删除其他组件。日常命令始终指定文件和服务名。

## 9. 发布 OSS 收银台并设置系统公网地址

### 9.1 OSS 发布

**操作位置：阿里云 OSS／CDN 控制台。**

1. 建立用于静态收银台的 Bucket。只放公开页面资源，不放身份证、银行卡材料、渠道证书、应用密钥或源码。
2. 配置静态网站首页 `index.html`，绑定真实收银台自定义域名及 HTTPS；中国内地域名按平台要求完成备案。
3. 将 `jeepay-ui/jeepay-ui-cashier/dist` **里面的文件**上传到 Bucket 根目录。正确是 `/index.html`、`/assets/...`，不是 `/dist/index.html`。
4. 在 DNS 添加平台给出的 CNAME。使用 CDN 时按 CDN 的域名、回源和证书要求配置。
5. 根据所选 OSS／CDN 访问方式配置静态资源匿名可读或回源授权，确认浏览器无需 OSS 登录就能访问页面；不能为了收银台开放进件私有材料。
6. `index.html` 使用短缓存或重新验证，带 hash 的 JS／CSS 可长缓存；先上传资源再更新首页，更新时保留旧 hash 文件，避免进行中的页面出现 404。
7. 用浏览器访问 `https://cashier.example.com/index.html?check=1`，确认页面能加载且查询参数没有被重定向丢失。

OSS 默认域名访问 HTML 可能触发下载，按官方要求使用自定义域名：[OSS 静态网站文档](https://www.alibabacloud.com/help/en/oss/user-guide/hosting-static-websites)。HTTPS 配置参见 [OSS HTTPS 文档](https://www.alibabacloud.com/help/en/oss/how-to-access-oss-resources-through-https)。

不要把任意不存在路径都返回 `index.html` 当作解决所有 404 的办法；缺少 JS 时仍需定位资源上传和缓存问题。当前收银台采用 hash 路由，OAuth 回调入口为 index.html 的查询参数。

### 9.2 在运营端填写公网地址

**操作位置：运营端 → 系统配置中对应站点地址。** 当前 `init.sql` 注明的初始超管账号为 `jeepay`，初始密码为 `jeepay123`。仅首次登录使用，立即修改默认密码、核对权限；不要把初始账号长期保留为可公开访问的默认凭据。填写真实值：

| 配置键           | 值示例                         | 用途                        |
| ---------------- | ------------------------------ | --------------------------- |
| `mgrSiteUrl`     | `https://console.example.com`  | 运营端站点                  |
| `mchSiteUrl`     | `https://merchant.example.com` | 商户端站点                  |
| `paySiteUrl`     | `https://pay.example.com`      | 支付 API、渠道异步通知      |
| `cashierSiteUrl` | `https://cashier.example.com`  | 独立收银台入口和 OAuth 回调 |

不能填 `localhost`、内网 IP 或测试隧道地址。支付网关端点和 OSS 收银台端点是两项配置，不能用一个替代另一个。

全新数据库不会包含你本地调试时填写的真实服务商、商户和渠道密钥。还需要在运营端创建／核对服务商、商户、应用与操作员，配置对应服务商的支付渠道参数、进件默认费率和应用支付通道。商户端使用创建的商户操作员登录，不能直接假定运营端超管账号可用于商户端。进件、业务开通、实名、协议、微信 AppID 等按所用渠道完成，再做小额联调；不要把开发数据库整库复制到生产来代替配置。

### 9.3 微信与汇付的额外配置

- 使用自有 OSS 收银台拉起公众号支付时，微信公众平台的**网页授权域名**要覆盖实际收银台回调域名；JS 接口安全域名和支付授权目录是另外的配置，不能互相替代。
- 将微信要求的域名校验文件上传到指定网站根路径，确认公网可访问。
- 汇付后台微信商户配置中的 AppID、授权目录与实际调用场景一致；AppID 对应的 OpenID 不能混用。
- 汇付统一托管收银台使用汇付页面，例如 `https://api.huifu.com/hostingh5/`，与自建收银台的授权目录分开核对。
- 渠道请求的公网出口可能与 A 入站 IP 不同，将实际固定 NAT／服务器出口登记到渠道白名单；以后增加 B 也要登记出口，不能只放行内网 IP。

## 10. 按清单验收，不以页面能打开为结束

按顺序完成：

- [ ] 运营端、商户端登录页有效 HTTPS，无证书告警；登录和权限正常，默认密码已改。
- [ ] 浏览器 Network 中管理端 API 请求同源 `/api/`，没有开发机地址。
- [ ] 收银台静态页面从 OSS 自定义域名加载，API 请求实际发往 `https://真实支付域名/api/cashier/...`。
- [ ] 收银台 OPTIONS 返回 204，且预检与实际响应都有精确 `Access-Control-Allow-Origin`，没有重复响应头。
- [ ] 非白名单 Origin 不获得允许头；不要靠浏览器关闭安全限制测试。
- [ ] 数据库、Redis 和 MQ 日志无连接失败；使用应用账号正常访问当前表结构。
- [ ] 管理端上传普通文件、进件材料受控预览正常，私有材料无法匿名访问。
- [ ] 系统生成的收银台地址和支付回调地址使用正式域名，回调可从公网到达。
- [ ] 手机微信实际完成 OAuth，回调保留 code／state 并成功换取身份。只打开没有有效订单参数的收银台首页不算支付验收。
- [ ] 经业务授权创建一笔小额真实订单，支付、异步通知、查询、退款结果和数据库金额／状态一致。HTTP 200 不等于渠道成功。
- [ ] 日志不输出应用密钥、私钥、完整身份证／银行卡和进件原始参数，外部日志级别生效。
- [ ] 配置、数据库、上传文件、证书、加密密钥已经备份，并明确负责人和恢复方法。

可以在 **本机或 A** 对支付入口做不创建订单的预检检查，替换两个真实域名：

```bash
curl -i -X OPTIONS 'https://pay.example.com/api/cashier/pay' \
  -H 'Origin: https://cashier.example.com' \
  -H 'Access-Control-Request-Method: POST' \
  -H 'Access-Control-Request-Headers: content-type'
```

预期 204 和匹配的允许 Origin；这条命令只证明入口预检配置，不会验证实际下单成功。

## 11. 日常查看、停止、更新与备份

以下均在 **A 的 `/srv/jeepay`** 执行，除非另外说明。

### 11.1 查看状态和日志

```bash
docker compose --env-file production.env -f apps.compose.yml ps
docker compose --env-file production.env -f apps.compose.yml logs -f --tail=100 payment
docker compose --env-file production.env -f edge.compose.yml logs --tail=100 edge
docker stats --no-stream
df -h
```

跟随日志时按 `Ctrl+C` 只是退出查看，不会停止服务。应用文件日志还在 `/srv/jeepay/logs`，持久化数据在 `/srv/jeepay-data`；Compose 的容器日志轮转不等于应用文件日志自动限额，需要另外监控磁盘和保留周期。

自建组件查看状态时使用原 profile，例如：

```bash
docker compose --env-file production.env -f infra.compose.yml --profile mq ps
docker compose --env-file production.env -f infra.compose.yml --profile mq logs --tail=100 rocketmq-broker
```

### 11.2 停止／重新启动

停止三套后端会中断管理请求及支付处理，只在维护窗口执行：

```bash
docker compose --env-file production.env -f apps.compose.yml stop manager merchant payment
docker compose --env-file production.env -f apps.compose.yml up -d manager merchant payment
```

只停止入口使用 `-f edge.compose.yml stop edge`。日常停止应用不要顺带停止数据库／Redis／MQ；不使用 `down -v`，不删除数据目录来排错。

### 11.3 发布新版本

1. 在独立构建机执行第 3 节，使用新发布标签，测试通过后推送。
2. 备份真实 env、YAML、Nginx、数据库及本次静态产物，记录旧镜像标签／摘要；备份目录权限设为仅运维可读。
3. 阅读版本的数据库变更要求。全新初始化 SQL 不能当作线上升级脚本重复运行。
4. 在 A 修改 `production.env` 的三个应用镜像值，再执行：

```bash
docker compose --env-file production.env -f apps.compose.yml pull manager merchant payment
docker compose --env-file production.env -f apps.compose.yml up -d manager merchant payment
docker compose --env-file production.env -f apps.compose.yml ps
```

5. 更新 A 两端的 dist 内容，先放资源再替换首页，保留旧 hash 资源；OSS 收银台也按第 9 节发布。
6. 修改 Nginx 后先校验再热加载：

```bash
docker compose --env-file production.env -f edge.compose.yml exec edge nginx -t
docker compose --env-file production.env -f edge.compose.yml exec edge nginx -s reload
```

7. 重新做对应业务验收。A 当前单副本重建会有短暂不可用窗口，需安排维护时间。

仅修改 env 时使用 `up -d` 重新创建；`restart` 不应用新环境变量。修改 YAML 后可重新启动对应应用，但先检查 YAML 语法与服务日志。

回滚时恢复兼容的旧镜像和静态产物，再用 `up -d`；先确认数据库结构、资料快照和加密版本兼容。**不能用旧数据库备份直接覆盖上线后产生的新交易。**

### 11.4 备份和监控

| 内容             | 要求                                                                                                 |
| ---------------- | ---------------------------------------------------------------------------------------------------- |
| MySQL            | 云端开启备份／恢复策略；自建用数据库备份工具做一致性备份，不能把运行中的数据目录随便复制作为唯一备份 |
| uploads          | 公共文件和私有材料均需备份，私有材料备份同样限制权限                                                 |
| 密钥、证书、配置 | 与数据库分开安全保存；验证能恢复解密，不只确认文件存在                                               |
| Redis            | 持久化和恢复按产品配置核验；丢失会影响登录、OAuth state 和缓存                                       |
| RocketMQ         | 核验持久化、积压和消费失败情况，单 Broker 不提供完整容灾                                             |
| 制品             | 保存旧镜像、配置版本、A 静态产物及 OSS 旧资源                                                        |

备份至少有异机副本并定期恢复演练。监控磁盘、内存、数据库连接等待／慢 SQL、MQ 积压、支付／退款失败率和通知重试。所有 Java 实例的连接池总量不能超过数据库容量。

## 12. 将来增加 B：仅扩容支付网关

### 12.1 当前必须先完成的改造

以下是当前代码状态，不是要求更换你的服务器分工。**未完成之前，不启动 A+B 双活支付网关。**

| 项目         | 当前限制                                                                | 放开扩容前要验证                                                                                         |
| ------------ | ----------------------------------------------------------------------- | -------------------------------------------------------------------------------------------------------- |
| 定时任务     | payment 启动多个实例会同时执行多个 `@Scheduled`，未统一治理全部传统任务 | 所有任务具有领取锁／租约／恢复和幂等，或真实实现任务角色开关；当前没有可直接使用的“关闭全部业务任务”配置 |
| 渠道资金请求 | 数据库终态 CAS 不能保证渠道只收到一次请求                               | 唯一业务流水、请求前任务所有权；超时先查询，不能换流水重扣／重复退款                                     |
| 订单 ID      | `SeqKit` 使用 MyBatis-Plus `IdWorker`，跨容器节点分配尚未验证           | 明确节点标识、并发唯一性和时钟策略；不能填写不存在的 WORKER_ID 就视为生效                                |
| MQ           | 配置广播和任务消费语义不同                                              | 同角色应用名不变、客户端身份唯一，每台收到配置广播、业务任务按预期消费                                   |
| OAuth        | state 位于 Redis                                                        | 全部 payment 使用同一 DB3 与配置，验证 A 发起、B 回调及一次性消费                                        |
| 文件／证书   | 当前 local uploads，部分私有证书依赖本地文件                            | 使用经验证的共享文件系统，或完成对象存储适配；不能每台使用互不相通的本地 uploads                         |
| 配置／密钥   | 多实例必须兼容                                                          | 同次发布的代码、数据库、加密密钥与版本；配置更新可一致生效                                               |

OSS 托管收银台仅解决静态页面发布，不代表后端上传文件已经共享。当前 OSS SDK 有 provided 依赖，仅更改 `service-type` 不足以实现生产对象存储适配。manager／merchant 的 WebSocket 状态在进程内，继续只放 A。

### 12.2 条件完成后，准备 B

**执行位置：B。** 按第 2 节安装 Docker、配置内网访问和渠道出口白名单，然后建立：

```bash
mkdir -p /srv/jeepay/conf/payment /srv/jeepay/logs/payment /srv/jeepay/uploads
```

将已经验证的共享文件方案挂载到约定目录，确认实际能读取所需材料和证书。不要将空本地目录当作共享存储。

**执行位置：构建机，项目根目录。**

```bash
scp jeepay/docker/production/payment.compose.yml root@B_PUBLIC_IP:/srv/jeepay/
```

通过安全方式将与 A 一致且已经加固的 payment 外部 YAML 放到 B 的 `/srv/jeepay/conf/payment/application.yml`。在 B 创建 `production.env`，只放这些字段及实际值：

```text
PAYMENT_IMAGE=registry.example.com/jeepay/payment:release-20261211-01
DEPLOY_ROOT=/srv/jeepay
UPLOAD_ROOT=/srv/jeepay/uploads
DB_URL=jdbc:mysql://10.20.0.11:3306/jeepaydb?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai&sslMode=REQUIRED
DB_USER=jeepay
DB_PASSWORD=填写应用密码
REDIS_HOST=10.20.0.11
REDIS_PORT=6379
REDIS_PASSWORD=填写Redis密码
MQ_NAMESERVER=10.20.0.11:9876
PAYMENT_JAVA_TOOL_OPTIONS=-Xms64m -Xmx320m -XX:ActiveProcessorCount=2 -XX:MaxDirectMemorySize=64m -XX:ReservedCodeCacheSize=64m -XX:+ExitOnOutOfMemoryError
PAYMENT_MEM_LIMIT=768m
```

地址按 A／云服务真实端点填写，TLS 要求与 A 一致；不要照搬示例密码。B 不分发 manager／merchant 镜像、JWT 或数据库 root 密码，也不启动中间件和 Nginx。

**执行位置：B。** 登录镜像仓库，设配置权限，然后启动：

```bash
cd /srv/jeepay
chmod 600 production.env conf/payment/application.yml
docker compose --env-file production.env -f payment.compose.yml config --quiet
docker compose --env-file production.env -f payment.compose.yml pull payment
docker compose --env-file production.env -f payment.compose.yml up -d payment
docker compose --env-file production.env -f payment.compose.yml logs --tail=100 payment
```

先验证 B 到 DB、Redis、NameServer、Broker 和渠道的实际访问，不把 Docker 主机之间的服务名当作跨机 DNS。Linux host 网络及跨机连接解释见 [Docker 网络说明](https://docs.docker.com/compose/how-tos/networking/)。

### 12.3 将 B 加入 A 的负载均衡

**执行位置：A。** 在 `conf/nginx.conf` 的 `payment_api` 中加入 B 真实内网地址：

```nginx
upstream payment_api {
    server 127.0.0.1:9216;
    server 10.20.0.12:9216;
}
```

执行第 11 节的 `nginx -t` 和 reload，再验收跨节点 OAuth、支付、回调、查单、退款、任务与配置广播。后续 C／D 重复 B 的流程，只增加 payment 节点。

节点维护时先摘除入口流量，再停止接收新任务／MQ 消息并等待在途工作完成；仅从 Nginx 摘流不能阻止后台任务，`stop_grace_period` 也不等于完整任务排空。当前代码未完成的部分必须纳入扩容改造。

## 13. 常见报错查哪里

| 现象                                        | 优先检查                                                                            |
| ------------------------------------------- | ----------------------------------------------------------------------------------- |
| `required variable ... missing`             | `--env-file production.env` 是否正确，配置是否留空，是否仍是 REPLACE                |
| `pull access denied`                        | 登录了正确镜像仓库吗，A 使用拉取账号吗，镜像名／标签是否与推送一致                  |
| `no matching manifest`／`exec format error` | 构建架构与 ECS 架构是否一致，是否把 Mac ARM 镜像部署到 x86                          |
| 挂载报“not a directory”                     | YAML／证书是否上传到正确位置，是否因文件原本不存在被 Docker 创建成目录              |
| `port is already allocated`／监听失败       | A 是否已有 Nginx／Java／数据库占用端口；先 `ss -lntp` 确认，不盲目杀进程            |
| MySQL `Access denied`                       | 应用账号、密码、来源授权、白名单和 TLS；修改 env 不会改变已经初始化的数据库账号密码 |
| 表不存在／数据库服务异常                    | 是否在正确空库执行了本次 init.sql，不能通过重跑初始化覆盖线上库                     |
| Redis `NOAUTH`／`WRONGPASS`                 | env 与 redis.conf 是否一致，云端是否还要求 ACL 用户名／TLS                          |
| Redis `SELECT` 失败                         | 所选实例模式是否支持 DB1～3，不要直接切成 Cluster DB0                               |
| MQ 启动失败                                 | 挂载目录权限、镜像版本和 broker.conf 路径，Broker 广播地址是否为 A 内网 IP          |
| MQ 9876 可达但消息失败                      | Broker 10911／10909 访问和广播地址，不只是 NameServer                               |
| Nginx `cannot load certificate`             | fullchain／私钥路径、权限、格式、配对和实际域名                                     |
| 502                                         | Java 是否启动、有无外部依赖错误、Nginx 上游端口是否正确                             |
| 前端页面白屏                                | dist 是否直接放根目录、资源请求是否 404、构建 base 与缓存是否正确                   |
| 收银台 API 请求 OSS                         | 构建时漏填 `VITE_API_BASE_URL`；重构建后重新上传                                    |
| 收银台跨域失败                              | 支付入口 Origin 白名单、OPTIONS 和实际响应头；不是只改 OSS CORS                     |
| 微信 10003／redirect_uri 错误               | 当前 AppID 的网页授权域名是否覆盖回调域名；JS 安全域名不等于网页授权域名            |
| 汇付“当前页面 URL 未注册”                   | 实际支付页面的授权目录，区分自有 OSS 页面和汇付托管页面                             |
| HTTP 200 但支付失败                         | 响应业务码、已验签渠道结果和订单状态，HTTP 状态不代表交易成功                       |

## 14. 文件索引与当前范围

| 文件                                                                       | 用途                             |
| -------------------------------------------------------------------------- | -------------------------------- |
| [`apps.compose.yml`](../../docker/production/apps.compose.yml)             | A 的三个 Java 服务               |
| [`payment.compose.yml`](../../docker/production/payment.compose.yml)       | B／C 的独立支付服务              |
| [`infra.compose.yml`](../../docker/production/infra.compose.yml)           | A 可选 mysql／redis／mq profiles |
| [`edge.compose.yml`](../../docker/production/edge.compose.yml)             | A Nginx 入口                     |
| [`production.env.example`](../../docker/production/production.env.example) | 参数示例，不含生产凭据           |
| [`nginx.conf.example`](../../docker/production/nginx.conf.example)         | 三站点、支付代理、收银台 CORS    |
| [`broker.conf.example`](../../docker/production/broker.conf.example)       | A 的 RocketMQ Broker 配置        |
| [`redis.conf.example`](../../docker/production/redis.conf.example)         | 自建 Redis 持久化和密码配置      |
| [`validate.py`](../../docker/production/validate.py)                       | 离线解析部署模板，不启动容器     |
| [`init.sql`](../sql/init.sql)                                              | 当前全新系统一次性初始化         |

本次文档及模板没有实施真实云端部署。Compose 已做离线角色与配置校验；生产镜像、真实证书、数据库／缓存产品兼容、OSS 发布、跨机业务和压测需要按本文现场验收。订单月度分表尚未实现，当前仍使用单表；本文不会自动增加分表能力。
