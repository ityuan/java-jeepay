# Jeepay 从 0 到 1 部署实操：本地构建 → 阿里云 ACR → 服务器 → OSS

整理日期：2026-12-12。结合根目录 [jeepay_docker_check.md](../../../jeepay_docker_check.md) 重新核对，适用于全新空数据库；已有环境更新见第15节。

本文是按顺序执行的操作手册；架构说明、云数据库分支及后续扩容要求见 [多服务器部署方案](multi-server.md)。**服务器 A 运行三个后端、两个管理前端、Nginx，以及本次选择自建的 MySQL、Redis、RocketMQ；收银台前端部署到 OSS。** 本文先完成 A 单支付节点，B 不在本次启动范围内。

## 0. 执行位置与部署信息

每一节注明执行位置，务必区分：

- **Mac 本地终端**：你的电脑，负责构建和推送；不是 FinalShell 的服务器终端。
- **服务器终端**：通过 FinalShell／SSH 登录 A，以下命令使用 root，工作目录为 `/srv/jeepay`。
- **阿里云控制台**：ACR、DNS、安全组、OSS、证书等网页操作。

本文使用本次实际信息；迁移到新服务器时替换相应值：

| 项目 | 本次值 |
| --- | --- |
| 本地项目根目录 | `/Users/yearn/Documents/code/java-jeepay` |
| 独立构建目录 | `/Users/yearn/Documents/build/java-jeepay-release-20261212-01` |
| A 内网 IP | `10.0.25.2` |
| 服务器部署目录 | `/srv/jeepay` |
| 中间件数据目录 | `/srv/jeepay-data` |
| 运营端 | `https://mgr.lefu.hb.cn` |
| 商户端 | `https://mch.lefu.hb.cn` |
| 支付网关 | `https://pay.lefu.hb.cn` |
| OSS 收银台 | `https://cashier.07903.cn` |
| ACR 公网域名 | `crpi-of9atvq2ygu0uqt1.cn-hangzhou.personal.cr.aliyuncs.com` |
| ACR 命名空间 | `yuan-jeepay` |
| 首次发布标签 | `release-20261212-01` |

文中的 `服务器公网IP`、`你的ACR登录名` 是需要替换的占位文字。密码、证书私钥不写进文档、不提交 Git。真实production.env／redis.conf已加入忽略规则，但此前已暂存或跟踪的文件不会自动退出Git跟踪，提交前仍需检查暂存内容。重复发布应改用新标签，例如 `release-20261212-02`，保留旧版本用于回滚。

### 0.1 自检结论：先区分镜像大小与运行内存

| 自检项 | 当前事实与本次调整 |
| --- | --- |
| 完整JDK是否进入应用镜像 | 原来已经是JRE；现在默认 `eclipse-temurin:17-jre-alpine`，补齐验证码字体、fontconfig、时区和bash |
| 中间件是否与应用装在同一容器 | 没有，MySQL／Redis／MQ一直是独立容器；“同一服务器”不等于“同一容器” |
| JVM是否配置偏大 | 原来三个Java均为512MB初始堆、1GB最大堆；现在按角色分别设置，禁止共享旧变量覆盖所有服务 |
| 是否必须增加Docker多阶段 | 当前本地Maven构建＋运行镜像COPY JAR已经隔离编译环境；不为形式再添加重复Maven阶段 |
| 测试和开发配置是否进入发布物 | 测试依赖主要已有test scope；新增 `-Pproduction` 排除 devCommons，发布前扫描JAR拒绝测试／热开发依赖 |
| 资源是否受约束 | 所有8个容器新增 `mem_limit`、`cpus`，同步限制DB连接池、Tomcat线程、Redis maxmemory与MQ直接内存 |

镜像体积主要影响拉取和磁盘，运行内存由堆、堆外、线程、连接池、缓存和负载决定，不能将“换Alpine”理解成运行内存自动减半。Alpine使用musl；如未来SDK有glibc原生库依赖，要重新验证或使用 `JEEPAY_BASE_IMAGE=eclipse-temurin:17-jre`，不能删掉运行依赖强行减小镜像。

### 0.2 2核4GB的小流量验证预算

以下为新版模板默认值，**是待压测的起点，不是已经证明2核4GB稳定承载生产或月百万订单**：

| 容器 | 内存上限MiB | Java堆／其他限制 | CPU上限 |
| --- | ---: | --- | ---: |
| manager | 512 | Xms64m／Xmx192m，直接内存64m | 0.75 |
| merchant | 512 | Xms64m／Xmx192m，直接内存64m | 0.75 |
| payment | 768 | Xms64m／Xmx320m，直接内存64m | 1.25 |
| MySQL | 512 | buffer pool128M，max_connections60，performance_schema关闭 | 0.75 |
| Redis | 128 | maxmemory64mb，noeviction，另留持久化／fork余量 | 0.25 |
| MQ NameServer | 224 | Xms32m／Xmx64m，元空间64m、直接内存16m | 0.25 |
| MQ Broker | 448 | Xms64m／Xmx128m，直接内存64m，元空间96m | 0.75 |
| Nginx | 96 | worker_processes auto | 0.25 |
| **合计** | **3200** | 4GiB主机约剩896MiB给系统／Docker等 | — |

这些是每个容器可用的上限，不是立即预占，也不保证物理内存足够；CPU配额可共享宿主机，总和不必等于2核。**不能给8个容器分别都配置 `--cpus 2 -m 4g`，那不是整机4GB预算。** Docker指标中的缓存与宿主机缓存口径不同，不能只看Java堆。

Java各角色池默认initial=1、minIdle=1、maxActive=10，Tomcat maxThreads=40、minSpare=4。低预算可能导致GC、排队或缓存容量不足，特别是Redis持久化和MQ积压时；应按第13节测量后提高对应容器上限及其内部限制，或将MySQL／Redis放云服务。此方案不降低幂等、验签等业务校验。

### 最终需要交付什么

| 产物 | 去哪里 | 如何交付 |
| --- | --- | --- |
| payment／manager／merchant 三个镜像 | 阿里云 ACR | Mac `docker push`，服务器 `pull` |
| manager 前端 dist 内容 | A `/srv/jeepay/www/manager/` | SCP 或 FinalShell 上传 |
| merchant 前端 dist 内容 | A `/srv/jeepay/www/merchant/` | SCP 或 FinalShell 上传 |
| cashier 前端 dist 内容 | OSS Bucket 根目录 | OSS 控制台／上传工具 |
| Compose、env、外部 YAML、Nginx／MQ／Redis 配置 | A `/srv/jeepay/` 对应子目录 | SCP 或 FinalShell 上传 |
| `init.sql` | A `/srv/jeepay/init.sql` | 只在空库首次启动时自动导入 |
| 三个站点证书和私钥 | A `/srv/jeepay/tls/` | 安全上传 |

服务器不需要上传源码、`node_modules`，也不需要安装 JDK／Maven／Node。后端 JAR 已装入应用镜像，不再单独上传运行。

## 1. 准备 A 服务器和阿里云资源

### 1.1 网络、域名和端口

**位置：云控制台。**

1. 准备 Linux 服务器，本文安装命令适用于全新 Ubuntu 24.04 LTS 64 位系统。
2. `mgr.lefu.hb.cn`、`mch.lefu.hb.cn`、`pay.lefu.hb.cn` 的 DNS A 记录指向 A 公网 IP。
3. `cashier.07903.cn` 按 OSS／CDN 提供的目标设置 CNAME，不指向 A。
4. 申请前三个站点的 HTTPS 证书；收银台 HTTPS 在 OSS／CDN 配置。中国内地域名按平台要求备案。
5. 安全组放行网站公网 80／443；SSH 22 尽量仅允许运维来源。
6. 3306、6379、9216～9218、MQ 9876／10909／10911 不向公网开放；后续跨机仅允许必要内网来源。MQ10912仅按复制／管理需求放行。

**位置：服务器终端。** 检查真实系统、架构、内网地址：

```bash
cat /etc/os-release
uname -m
ip addr
```

本次 A 的网卡地址为 `10.0.25.2`，不能用 Docker 网桥地址 `172.17.0.1` 代替。Mac 镜像构建下面按服务器 `x86_64`／`linux/amd64` 处理；服务器若为 ARM，需要重新选择平台。

### 1.2 安装 Docker

**位置：服务器终端。** 已经安装成功的服务器跳过，不卸载现有 Docker。

全新 Ubuntu 执行以下步骤，其他发行版使用 [Docker 对应系统的安装说明](https://docs.docker.com/engine/install/ubuntu/)：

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

**成功标志：** 有 Docker 服务端版本、Compose 版本和 `Hello from Docker!`。

如果 apt 出现 `Daemons using outdated libraries` 服务重启选择窗口：用方向键移动、空格取消勾选，Tab 选择 `<Ok>`，回车后等待 apt 完成。SSH 远程操作时可暂缓重启网络／SSH 服务；全新无业务服务器待所有安装结束后安排一次重启，再重新连接。`install -m 0755 -d` 只是建目录，正常不弹此窗口。

### 1.3 准备 ACR

**位置：阿里云 ACR 控制台。** 在当前实例创建命名空间 `yuan-jeepay`，创建三个私有仓库：

```text
payment
manager
merchant
```

在“访问凭证”页面设置镜像仓库密码、取得登录名。Mac 推送使用实例的公网域名，域名以控制台为准；不能把阿里云网页登录密码直接当作 ACR 密码。[ACR 凭证说明](https://help.aliyun.com/zh/acr/user-guide/configure-access-credentials/)

## 2. 本地发布入口：统一脚本与独立副本

**位置：Mac本地终端。** 已提供 [`build-release.sh`](../../docker/production/build-release.sh)。它会创建新的源码副本，不在开发目录执行clean；`all`不会上传ACR，也不会连接生产数据库或修改服务器。

```bash
cd /Users/yearn/Documents/code/java-jeepay
export JEEPAY_SOURCE=/Users/yearn/Documents/code/java-jeepay
export JEEPAY_RELEASE=release-20261212-01
export JEEPAY_BUILD_DIR=/Users/yearn/Documents/build/java-jeepay-release-20261212-01
export JEEPAY_REGISTRY=crpi-of9atvq2ygu0uqt1.cn-hangzhou.personal.cr.aliyuncs.com/yuan-jeepay
export JEEPAY_PAY_API=https://pay.lefu.hb.cn
export JEEPAY_BASE_IMAGE=eclipse-temurin:17-jre-alpine
export JEEPAY_PLATFORM=linux/amd64
export JAVA_HOME=/Applications/ServBay/package/openjdk/17/current
export PATH="$JAVA_HOME/bin:$PATH"
```

以上ServBay JDK17路径已在本机核对，其他电脑使用其真实JDK17目录。旧 `current.sdk/Contents/Home` 无效时会导致Maven JAVA_HOME错误。新终端需重新设置这些变量。构建目录必须不存在且在源码目录之外，脚本不会自动删旧目录；再次发布使用新标签、新目录，避免上次已删除的源码残留。

环境检查：

```bash
java -version
mvn -version
node -v
npm -v
docker version
```

Docker Desktop应启动。Node使用本机已经完成三端构建的版本；脚本可通过 `JEEPAY_NODE_BIN=/实际Node的bin目录` 指定已有版本。不要为处理依赖警告执行 `npm audit fix --force`。

## 3. 本地打包后端、前端和镜像

**位置：Mac，源码根目录。** 一次执行：

```bash
bash jeepay/docker/production/build-release.sh all
```

脚本依次完成：

1. rsync当前工作区到独立目录，包含未提交的代码；排除target／node_modules／dist／运行日志／上传文件／真实production.env和Redis配置／证书私钥。
2. 在副本中执行 `mvn -B -Pproduction -pl jeepay-payment,jeepay-manager,jeepay-merchant -am clean verify`，不跳过测试。
3. 检查三个可执行JAR：不含devCommons的config/application.yml、不含测试输出／源码及JUnit／Mockito／H2／devtools运行依赖；仅复制JAR的Docker上下文不会发送完整源码。
4. 构建三个前端：manager／merchant同源API，cashier使用JEEPAY_PAY_API；保留npm lock，执行npm ci。
5. 构建三个运行镜像：指定Java17JRE、linux/amd64、关闭provenance和SBOM附属产物以兼容当前ACR。

**成功标志：** Maven BUILD SUCCESS、JAR扫描与Compose校验通过、三端dist生成、三个镜像构建成功。任何阶段失败即停止，不会自动上传。测试失败需修复，不用skipTests绕过。

也可以逐段执行，环境变量保持一致；执行过all成功后不要再执行prepare：

```bash
bash jeepay/docker/production/build-release.sh prepare
bash jeepay/docker/production/build-release.sh backend
bash jeepay/docker/production/build-release.sh frontend
bash jeepay/docker/production/build-release.sh images
```

单独使用images前仍会扫描JAR，因此旧的开发构建不会直接被误发布。仅手动打包时，必须使用 `-Pproduction clean verify` 并执行 `python3 docker/production/check-artifacts.py`；普通开发构建仍保留原来的devCommons资源，互不影响。

| 本机产物 | 路径 |
| --- | --- |
| 三个后端JAR | `$JEEPAY_BUILD_DIR/jeepay/jeepay-{payment,manager,merchant}/target/jeepay-对应角色.jar` |
| 运营端dist | `$JEEPAY_BUILD_DIR/jeepay-ui/jeepay-ui-manager/dist/` |
| 商户端dist | `$JEEPAY_BUILD_DIR/jeepay-ui/jeepay-ui-merchant/dist/` |
| 收银台dist | `$JEEPAY_BUILD_DIR/jeepay-ui/jeepay-ui-cashier/dist/` |
| 镜像 | `$JEEPAY_REGISTRY/角色:$JEEPAY_RELEASE` |

镜像变更后先做验证码、中文／字体显示、HTTPS SDK、OAuth及支付退款回归，Alpine／内存参数变更不能只看镜像构建成功。若需回退Ubuntu JRE，在构建镜像前改BASE_IMAGE再执行images，使用新的发布标签。验证后锁定基础镜像摘要，避免同标签以后内容变化。

## 4. 上传三个镜像到阿里云ACR

**位置：Mac本地终端，源码根目录。** 准备好第1节三个仓库，在ACR控制台复制登录名：

```bash
docker login --username='你的ACR登录名' \
  crpi-of9atvq2ygu0uqt1.cn-hangzhou.personal.cr.aliyuncs.com
bash jeepay/docker/production/build-release.sh push
```

输入ACR仓库密码，不能把密码写进命令。只有显式 `push` 才会上传。推送每个镜像末尾应有当前标签和 `digest: sha256:...`，并在ACR三个仓库的“镜像版本”中确认。

- `Mounted from yuan-jeepay/payment`、`Layer already exists` 是复用层，正常。
- 各层Pushed但最后报 `unknown manifest class for application/vnd.oci.empty.v1+json` 仍是失败；脚本使用指定平台push排除附属证明，无需重打Java。
- 仅推amd64的Info提示正常，本方案没有声明多架构发布。原理见 [Docker push参数](https://docs.docker.com/reference/cli/docker/image/push/)。
- 服务器拉取需单独登录ACR；Mac登录不能代替服务器凭据。

## 5. 整理本地部署配置

**位置：Mac 本地项目 `jeepay/docker/production/`。** 已配置好的文件继续使用；首次缺少真实文件时，从对应 `.example` 复制，不覆盖已填写的密码／域名。

需要准备：

```text
production.env
nginx.conf
broker.conf
redis.conf
apps.compose.yml
edge.compose.yml
infra.compose.yml
```

### 5.1 production.env

完整字段参考 [production.env.example](../../docker/production/production.env.example)。下面只是关键配置说明，**不要用这段局部内容覆盖整个 env 文件**：

```dotenv
PAYMENT_IMAGE=crpi-of9atvq2ygu0uqt1.cn-hangzhou.personal.cr.aliyuncs.com/yuan-jeepay/payment:release-20261212-01
MANAGER_IMAGE=crpi-of9atvq2ygu0uqt1.cn-hangzhou.personal.cr.aliyuncs.com/yuan-jeepay/manager:release-20261212-01
MERCHANT_IMAGE=crpi-of9atvq2ygu0uqt1.cn-hangzhou.personal.cr.aliyuncs.com/yuan-jeepay/merchant:release-20261212-01

MYSQL_IMAGE=mysql:8.0.46@sha256:7dcddc01f13bab2f15cde676d44d01f61fc9f99fe7785e86196dfc07d358ae2b
REDIS_IMAGE=redis:7.4-alpine@sha256:7f7d30b7fdd09467bac58198a1f166dd69789d348d4fe859cccb20e0cf287fbe
NGINX_IMAGE=nginx:1.27-alpine@sha256:65645c7bb6a0661892a8b03b89d0743208a18dd2f3f17a54ef4b76fb8e2f2a10
ROCKETMQ_IMAGE=apache/rocketmq:5.3.1

DEPLOY_ROOT=/srv/jeepay
CONFIG_ROOT=/srv/jeepay
UPLOAD_ROOT=/srv/jeepay/uploads
DATA_ROOT=/srv/jeepay-data
INIT_SQL_PATH=/srv/jeepay/init.sql

MYSQL_BIND_IP=10.0.25.2
REDIS_BIND_IP=10.0.25.2
MQ_BIND_IP=10.0.25.2
DB_URL=jdbc:mysql://10.0.25.2:3306/jeepaydb?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai&sslMode=REQUIRED
DB_USER=jeepay
DB_PASSWORD=填写独立的应用数据库密码
MYSQL_ROOT_PASSWORD=填写独立的数据库root密码
REDIS_HOST=10.0.25.2
REDIS_PORT=6379
REDIS_PASSWORD=填写Redis密码
MQ_NAMESERVER=10.0.25.2:9876
MANAGER_JWT_SECRET=填写运营端独立随机密钥
MERCHANT_JWT_SECRET=填写商户端独立随机密钥
# 不再使用统一 JAVA_TOOL_OPTIONS；按服务分别维护。
MANAGER_JAVA_TOOL_OPTIONS=-Xms64m -Xmx192m -XX:ActiveProcessorCount=2 -XX:MaxDirectMemorySize=64m -XX:ReservedCodeCacheSize=64m -XX:+ExitOnOutOfMemoryError
MERCHANT_JAVA_TOOL_OPTIONS=-Xms64m -Xmx192m -XX:ActiveProcessorCount=2 -XX:MaxDirectMemorySize=64m -XX:ReservedCodeCacheSize=64m -XX:+ExitOnOutOfMemoryError
PAYMENT_JAVA_TOOL_OPTIONS=-Xms64m -Xmx320m -XX:ActiveProcessorCount=2 -XX:MaxDirectMemorySize=64m -XX:ReservedCodeCacheSize=64m -XX:+ExitOnOutOfMemoryError
MANAGER_MEM_LIMIT=512m
MERCHANT_MEM_LIMIT=512m
PAYMENT_MEM_LIMIT=768m
```

资源参数的完整清单见 `production.env.example`，CPU、MQ、MySQL、Redis等未显式填写时采用第0.2节的Compose默认值。调整Redis缓存请修改env中的REDIS_MAXMEMORY，Compose启动参数优先于redis.conf；调整MySQL上限使用MYSQL_BUFFER_POOL_SIZE／MYSQL_MAX_CONNECTIONS。已有服务器旧的JAVA_TOOL_OPTIONS不再由模板引用，应迁移到三个角色变量。

上述三个摘要来自本机已有镜像：MySQL8.0.46、Redis7.4.12、Nginx1.27.5；用于复现本次版本，不表示这些版本始终是最新或已经完成生产安全验收。以后升级需重新测试并替换摘要。

密码和 JWT 分别生成、独立保存，例如在可信终端运行 `openssl rand -hex 32`。不要把示例中文当密码。env 含 `$` 等特殊字符时按 Compose 语法使用单引号字面量；不要 `source production.env`。

MySQL8使用 `sslMode=REQUIRED`，本次 `useSSL=false` 导致 `Public Key Retrieval is not allowed` 并阻止三个后端启动。REQUIRED 加密但不验证数据库证书身份；正式生产完善可信 CA／匹配域名后使用 VERIFY_IDENTITY，云 MySQL 遵循其证书要求。[驱动官方说明](https://dev.mysql.com/doc/connector-j/en/connector-j-connp-props-security.html)

### 5.2 broker.conf、redis.conf

`broker.conf`：

```properties
brokerIP1=10.0.25.2
```

必须填写字面 IP，不能写 `${MQ_BIND_IP}`；当前挂载方式不替换该配置文件里的变量。

`redis.conf`：

```conf
bind 0.0.0.0
protected-mode yes
requirepass 与production.env中REDIS_PASSWORD相同的真实密码
```

Redis 的配置语法不同于 env，复杂密码按 Redis 语法引用。`bind 0.0.0.0` 是容器内监听，宿主机通过 Compose 仅绑定内网地址。

### 5.3 nginx.conf 和外部 YAML

Nginx 配置的三个站点与收银台 CORS：

| 内容 | 本次配置 |
| --- | --- |
| manager server_name | `mgr.lefu.hb.cn` |
| merchant server_name | `mch.lefu.hb.cn` |
| payment server_name | `pay.lefu.hb.cn` |
| 收银台允许 Origin | `https://cashier.07903.cn`，无结尾 `/` |
| payment upstream | 首次仅 `127.0.0.1:9216` |
| manager upstream | `127.0.0.1:9217` |
| merchant upstream | `127.0.0.1:9218` |

证书路径写**容器内路径** `/etc/nginx/tls/console/fullchain.pem` 等，不能写服务器 `/srv/nginx/...`，除非另行增加了对应挂载。当前规范路径见第 6 节。

外部应用配置来自 `jeepay/conf/{payment,manager,merchant}/application.yml`，不是 `conf/devCommons`。Compose 覆盖 DB／Redis／MQ／JWT 等共享参数。`isys.cache-config` 先保持 false，文件存储先保持 local，三个后端共享 A 的 uploads。

生产前在三份 YAML 已有的 `logging.level` 下设置项目 info，并抑制以下两个类的敏感 INFO 日志，不要新增重复根键：

```yaml
logging:
  level:
    root: info
    com.jeequan.jeepay: info
    com.jeequan.jeepay.core.utils.JeepayKit: warn
    com.jeequan.jeepay.pay.channel.huifupay.HuifupayClient: warn
```

保留原有日志路径等其他配置，验证实际输出。当前进件密文使用代码内密钥，正式采集前落实生产密钥管理；不要在已有加密数据后随意更换密钥。

## 6. 上传到服务器：文件与路径一一对应

### 6.1 创建服务器目录

**位置：服务器 root 终端。**

```bash
mkdir -p /srv/jeepay/conf/{payment,manager,merchant}
mkdir -p /srv/jeepay/www/{manager,merchant}
mkdir -p /srv/jeepay/tls/{console,merchant,pay}
mkdir -p /srv/jeepay/logs/{payment,manager,merchant,nginx}
mkdir -p /srv/jeepay/uploads/{public,private}
mkdir -p /srv/jeepay-data/{mysql,redis,mq-namesrv-logs,mq-broker-logs,mq-store}
```

### 6.2 上传应用配置、初始化 SQL 和前端

**位置：Mac 本地终端。** 先设置真实公网 IP：

```bash
export JEEPAY_SSH_TARGET='root@服务器公网IP'

scp "$JEEPAY_SOURCE/jeepay/docker/production/"{apps,infra,edge}.compose.yml "$JEEPAY_SSH_TARGET:/srv/jeepay/"
scp "$JEEPAY_SOURCE/jeepay/docker/production/production.env" "$JEEPAY_SSH_TARGET:/srv/jeepay/production.env"
scp "$JEEPAY_SOURCE/jeepay/docker/production/nginx.conf" "$JEEPAY_SSH_TARGET:/srv/jeepay/conf/nginx.conf"
scp "$JEEPAY_SOURCE/jeepay/docker/production/broker.conf" "$JEEPAY_SSH_TARGET:/srv/jeepay/conf/broker.conf"
scp "$JEEPAY_SOURCE/jeepay/docker/production/redis.conf" "$JEEPAY_SSH_TARGET:/srv/jeepay/conf/redis.conf"

scp "$JEEPAY_SOURCE/jeepay/conf/payment/application.yml" "$JEEPAY_SSH_TARGET:/srv/jeepay/conf/payment/application.yml"
scp "$JEEPAY_SOURCE/jeepay/conf/manager/application.yml" "$JEEPAY_SSH_TARGET:/srv/jeepay/conf/manager/application.yml"
scp "$JEEPAY_SOURCE/jeepay/conf/merchant/application.yml" "$JEEPAY_SSH_TARGET:/srv/jeepay/conf/merchant/application.yml"
scp "$JEEPAY_BUILD_DIR/jeepay/docs/sql/init.sql" "$JEEPAY_SSH_TARGET:/srv/jeepay/init.sql"

scp -r "$JEEPAY_BUILD_DIR/jeepay-ui/jeepay-ui-manager/dist/." "$JEEPAY_SSH_TARGET:/srv/jeepay/www/manager/"
scp -r "$JEEPAY_BUILD_DIR/jeepay-ui/jeepay-ui-merchant/dist/." "$JEEPAY_SSH_TARGET:/srv/jeepay/www/merchant/"
```

也可以在 FinalShell 文件面板完成相同上传。上传外部 YAML 后按第 5.3 节在服务器加固，或在上传前整理好本地生产专用副本；不要直接改开发配置来迁就服务器。

**首次部署**可以执行上面的上传命令；后续更新不能覆盖已生效的服务器密码、YAML 和 Nginx 配置。修改配置以服务器实际使用的 `/srv/jeepay` 文件为准，本地改完不会自动同步。

### 6.3 上传证书

通过 SFTP 将实际证书文件整理到以下路径，pem 使用完整证书链，key 使用配对私钥：

| 域名 | 服务器证书 | 服务器私钥 |
| --- | --- | --- |
| mgr.lefu.hb.cn | `/srv/jeepay/tls/console/fullchain.pem` | `/srv/jeepay/tls/console/privkey.pem` |
| mch.lefu.hb.cn | `/srv/jeepay/tls/merchant/fullchain.pem` | `/srv/jeepay/tls/merchant/privkey.pem` |
| pay.lefu.hb.cn | `/srv/jeepay/tls/pay/fullchain.pem` | `/srv/jeepay/tls/pay/privkey.pem` |

如果本次证书已在服务器 `/srv/nginx`，可复制而不删除原文件：

```bash
cp /srv/nginx/mgr.lefu.hb.cn.pem /srv/jeepay/tls/console/fullchain.pem
cp /srv/nginx/mgr.lefu.hb.cn.key /srv/jeepay/tls/console/privkey.pem
cp /srv/nginx/mch.lefu.hb.cn.pem /srv/jeepay/tls/merchant/fullchain.pem
cp /srv/nginx/mch.lefu.hb.cn.key /srv/jeepay/tls/merchant/privkey.pem
cp /srv/nginx/pay.lefu.hb.cn.pem /srv/jeepay/tls/pay/fullchain.pem
cp /srv/nginx/pay.lefu.hb.cn.key /srv/jeepay/tls/pay/privkey.pem
```

Compose 映射 `/srv/jeepay/tls` → `/etc/nginx/tls`。cashier 证书在 OSS／CDN，不上传到这里。

### 6.4 设置权限并检查文件

**位置：服务器 root 终端。**

```bash
cd /srv/jeepay
ls -l production.env conf/nginx.conf conf/redis.conf conf/broker.conf init.sql
ls -l www/manager/index.html www/merchant/index.html
chmod 600 production.env conf/{payment,manager,merchant}/application.yml
chmod 600 tls/{console,merchant,pay}/privkey.pem
chmod 644 tls/{console,merchant,pay}/fullchain.pem
```

如果 `chmod ... production.env` 提示不存在，先上传真实 `production.env`，chmod 不会创建文件。Redis 配置权限在第 8 节单独处理，不能设成 root 专属600 后直接启动非 root Redis。

## 7. 启动 MySQL 并验证初始化

**位置：服务器终端。** 首次必须是空数据目录，确认 env 密码均已填写、`init.sql` 已上传：

```bash
cd /srv/jeepay
docker compose --env-file production.env -f infra.compose.yml --profile mysql config --quiet
docker compose --env-file production.env -f infra.compose.yml --profile mysql up -d mysql
docker compose --env-file production.env -f infra.compose.yml --profile mysql logs --tail=100 mysql
docker compose --env-file production.env -f infra.compose.yml --profile mysql ps mysql
```

首次启动会自动创建 `jeepaydb`、`DB_USER=jeepay` 账号，用 DB_PASSWORD 设置密码并授权，然后执行挂载的 `01-init.sql`。

日志中的临时服务停止、`root ... empty password` 初始化早期提示，不等于最终运行服务无密码。等待 `MySQL init process done` 及正式服务运行，再验证应用账号：

```bash
docker compose --env-file production.env -f infra.compose.yml --profile mysql exec mysql mysql -ujeepay -p jeepaydb
```

按提示输入 DB_PASSWORD，在 MySQL 客户端执行：

```sql
SELECT CURRENT_USER();
SELECT COUNT(*) AS table_count
FROM information_schema.tables WHERE table_schema='jeepaydb';
exit;
```

当前初始化版本为36张表；以后版本以对应 SQL 为准。**不要再次导入 init.sql**。数据目录已经初始化后，修改 env 不会自动修改数据库账号或密码，也不会重新导入 SQL。

## 8. 启动 Redis：先解决配置文件读取权限

**位置：服务器 root 终端。** Redis 容器内使用非 root 用户，配置含密码，应授予 Redis 组读权限，而不是开放给所有用户。

```bash
cd /srv/jeepay
JEEPAY_REDIS_GID=$(docker compose --env-file production.env -f infra.compose.yml --profile redis run -T --rm --no-deps --entrypoint sh redis -c 'id -g redis')
echo "$JEEPAY_REDIS_GID"
```

应返回数字，临时容器只查询身份。**查询失败或不是数字时停止，不继续。**

```bash
chown root:"$JEEPAY_REDIS_GID" /srv/jeepay/conf/redis.conf
chmod 640 /srv/jeepay/conf/redis.conf
docker compose --env-file production.env -f infra.compose.yml --profile redis up -d redis
docker compose --env-file production.env -f infra.compose.yml --profile redis logs --since=2m redis
```

看到 `Ready to accept connections` 后：

```bash
docker compose --env-file production.env -f infra.compose.yml --profile redis exec redis redis-cli
```

客户端中输入以下命令，密码替换为真实值，不分享终端凭据：

```text
AUTH 真实Redis密码
SELECT 3
PING
QUIT
```

预期 `OK`、`OK`、`PONG`。manager 使用 DB1、merchant DB2、payment DB3。

若之前已因配置 `Permission denied` 反复重启，先 `stop redis`，修正上述文件权限后再 `up -d redis`，无需删除数据。若报 `/data` 写权限错误，按镜像实际 Redis UID／GID 调整 `/srv/jeepay-data/redis` 所有权，不能用777解决。

## 9. 启动 RocketMQ

**位置：服务器 root 终端。**

```bash
cd /srv/jeepay
docker pull apache/rocketmq:5.3.1
docker run --rm --entrypoint sh apache/rocketmq:5.3.1 -c 'id -u; id -g'
grep '^brokerIP1=' /srv/jeepay/conf/broker.conf
```

前两行身份输出分别是 UID／GID；brokerIP1 应为 `10.0.25.2`。若 UID／GID 均为3000，执行下面属主命令，否则替换为实际值：

```bash
chown -R 3000:3000 /srv/jeepay-data/mq-namesrv-logs /srv/jeepay-data/mq-broker-logs /srv/jeepay-data/mq-store
docker compose --env-file production.env -f infra.compose.yml --profile mq up -d rocketmq-namesrv rocketmq-broker
docker compose --env-file production.env -f infra.compose.yml --profile mq logs --tail=100 rocketmq-namesrv rocketmq-broker
docker compose --env-file production.env -f infra.compose.yml --profile mq ps
```

确认无权限错误、Broker 启动成功且不反复重启。仅9876可达不代表完整可用，还要能访问 Broker 实际广播地址的10911／10909。MQ当前是单Broker，不具有完整高可用能力。

## 10. 服务器拉取并启动三个后端

**位置：服务器终端。** Mac 已登录 ACR 不代表服务器也登录，需要单独操作：

```bash
cd /srv/jeepay
docker login --username='你的ACR登录名' \
  crpi-of9atvq2ygu0uqt1.cn-hangzhou.personal.cr.aliyuncs.com

docker compose --env-file production.env -f apps.compose.yml config --quiet
docker compose --env-file production.env -f apps.compose.yml pull manager merchant payment
# 小机器顺序启动，降低三个Spring应用同时初始化的CPU／内存峰值。
docker compose --env-file production.env -f apps.compose.yml up -d --wait --wait-timeout 300 manager
docker compose --env-file production.env -f apps.compose.yml up -d --wait --wait-timeout 300 merchant
docker compose --env-file production.env -f apps.compose.yml up -d --wait --wait-timeout 300 payment
```

`config --quiet` 成功时通常无输出，避免直接输出完整 config 泄露密码。

等待启动再检查：

```bash
docker compose --env-file production.env -f apps.compose.yml ps
docker compose --env-file production.env -f apps.compose.yml logs --since=5m --tail=150 manager merchant payment
ss -lntp | grep -E ':(9216|9217|9218)\b'
```

**成功标志：** 各自应用出现 `Started ...Application`，三个端口监听、容器持续运行。`Started` 容器或 `Tomcat initialized` 不等于 Spring 启动完成，`Init DruidDataSource` 也不能证明数据库连接成功。healthcheck 只测端口，仍需后续功能验收。

### 已启动但发现 DB_URL 仍是旧值怎么办

编辑服务器 `/srv/jeepay/production.env`，将 useSSL=false 改成 sslMode=REQUIRED，保存后执行：

```bash
docker compose --env-file production.env -f apps.compose.yml up -d --force-recreate manager merchant payment
```

只重建应用容器，不重建数据库、不重新打包镜像。单独 `restart` 不会读取新的 Compose 环境变量。

### 关于黄色 orphan 提示

apps、infra、edge 在同一目录、同一 Compose 项目内分别启动，命令可能提示其他文件的容器是 `orphan containers`。这里列出的 MySQL、Redis、MQ、其他后端均需要保留。**不要添加 `--remove-orphans`，也不要执行 `down -v`。**

## 11. 检查并启动 Nginx

**位置：服务器终端。** 确保证书、前端 dist、配置都已上传。若服务器已有 Nginx 占用80／443，先确认其用途并完成入口迁移，不盲目杀进程或同时启动第二个入口：

```bash
ss -lntp | grep -E ':(80|443)\b'
```

端口可用后：

```bash
cd /srv/jeepay
docker compose --env-file production.env -f edge.compose.yml config --quiet
docker compose --env-file production.env -f edge.compose.yml pull edge
docker compose --env-file production.env -f edge.compose.yml run --rm edge nginx -t
```

看到 `syntax is ok`、`test is successful` 才启动：

```bash
docker compose --env-file production.env -f edge.compose.yml up -d edge
docker compose --env-file production.env -f edge.compose.yml ps
docker compose --env-file production.env -f edge.compose.yml logs --tail=50 edge
```

Nginx 容器内 TLS 路径应为：

```text
/etc/nginx/tls/console/fullchain.pem
/etc/nginx/tls/console/privkey.pem
/etc/nginx/tls/merchant/fullchain.pem
/etc/nginx/tls/merchant/privkey.pem
/etc/nginx/tls/pay/fullchain.pem
/etc/nginx/tls/pay/privkey.pem
```

## 12. 发布 OSS 收银台

**位置：OSS／CDN 控制台。**

1. 创建只用于公开收银台静态资源的 Bucket，静态首页设为 `index.html`。
2. 绑定 `cashier.07903.cn`，按 OSS／CDN 要求配置 CNAME、HTTPS 和访问权限。
3. 上传本地 `$JEEPAY_BUILD_DIR/jeepay-ui/jeepay-ui-cashier/dist/` **里面的文件**到根目录；最终是 `/index.html`、`/assets/...`，不是 `/dist/index.html`。
4. 配置静态资源可被浏览器访问；进件图片、证件、私钥和源码不能放进此公开桶。
5. 首页短缓存／重新验证，hash资源可长缓存；先上传资源再更新首页，保留旧 hash 资源。
6. 确认 `/index.html?check=1` 可正常加载，查询参数不会被跳转丢失。微信域名校验文件按要求上传到站点指定位置。

OSS默认域名访问HTML可能触发下载，按 [OSS静态托管说明](https://www.alibabacloud.com/help/en/oss/user-guide/hosting-static-websites) 使用自定义域名。

浏览器从 OSS 页面调用公网 `https://pay.lefu.hb.cn/api/cashier/...`，不能填写内网地址。API CORS由 A 的 Nginx响应，允许 Origin为 `https://cashier.07903.cn`。**只配置 OSS桶CORS不能解决支付API跨域。**

## 13. 登录、站点地址与业务验收

浏览器访问：

```text
https://mgr.lefu.hb.cn
https://mch.lefu.hb.cn
```

全新 init.sql 的运营端初始超管：`jeepay / jeepay123`，仅首次登录使用，立即修改默认密码。商户端使用运营端创建的商户操作员，不共用超管登录。

运营端系统配置中填写：

```text
mgrSiteUrl=https://mgr.lefu.hb.cn
mchSiteUrl=https://mch.lefu.hb.cn
paySiteUrl=https://pay.lefu.hb.cn
cashierSiteUrl=https://cashier.07903.cn
```

新库需要配置真实服务商、商户、应用、渠道参数、费率、应用支付通道。按业务需要完成进件平台审核、渠道开户、业务开通、实名、协议、微信商户配置等，不以页面能打开代表支付可用。

- [ ] 两个管理端 HTTPS／登录／权限正常，验证码接口无502。
- [ ] 前端请求无 localhost／本机／旧测试域名。
- [ ] OSS收银台请求正确公网API，预检和实际响应均有精确CORS头。
- [ ] 文件上传和受控预览正常，私有资料不可匿名访问。
- [ ] 微信公众平台网页授权域名覆盖实际回调域名；JS接口安全域名、网页授权域名、支付授权目录分别核对。
- [ ] 实际手机完成OAuth，AppID／OpenID对应；汇付托管收银台与自有OSS支付页面分别配置授权目录。
- [ ] 经业务授权进行小额支付、通知、查单、退款，数据库与渠道金额／状态一致。
- [ ] 三个后端不反复重启，日志无敏感原始参数和密钥。
- [ ] 数据库、文件、配置、密钥、证书和发布产物有异机备份并验证可恢复。

不创建订单的 CORS预检可以这样验证：

```bash
curl -i -X OPTIONS 'https://pay.lefu.hb.cn/api/cashier/pay' \
  -H 'Origin: https://cashier.07903.cn' \
  -H 'Access-Control-Request-Method: POST' \
  -H 'Access-Control-Request-Headers: content-type'
```

预期204和匹配的允许Origin，仅证明预检，不代表实际支付成功。

### 13.1 2核4GB必须做的验证

先逐服务启动，观察空载，再验证登录／验证码／上传／进件查询／小额支付退款，最后用授权测试商户压测预期峰值并持续运行。**禁止通过真实资金重放来压测。** 记录成功率、p95延迟、进程RSS、GC、数据库连接等待、MQ积压／投递延迟、Redis内存和磁盘空间。建议至少24小时含定时任务周期并覆盖通知重试、材料上传和缓存持久化峰值；测试时长是验收要求，不代表本次已完成。

```bash
docker stats --no-stream
free -m
docker inspect --format '{{.Name}} memory={{.HostConfig.Memory}} cpuNano={{.HostConfig.NanoCpus}} oom={{.State.OOMKilled}} restarts={{.RestartCount}}' jeepay-manager-1 jeepay-merchant-1 jeepay-payment-1 jeepay-rocketmq-broker-1
```

出现OOMKilled、137退出、持续GC、数据库排队、Redis OOM、MQ持续积压或磁盘高延迟时，不能以容器自动重启作为稳定性通过。先定位内存类别／并发量，增加对应内外上限或外置中间件；不要取消全部限制或直接将每个容器改成4GB。Swap可影响诊断和延迟，不能用它替代实际内存与压测。

## 14. 本次遇到的问题与排查命令

| 现象 | 原因／操作 |
| --- | --- |
| apt安装出现服务重启选择框 | 软件包更新提示，处理完窗口等待 apt完成，不是 mkdir失败 |
| Maven报JAVA_HOME错误 | 本机使用真实ServBay JDK17目录，见第2节 |
| Maven日志前面成功但最后BUILD FAILURE | 以最终结果和失败测试为准，不能只看某个模块SUCCESS |
| ACR所有层Pushed但unknown manifest class | 证明产物兼容问题，指定平台push，见第3节 |
| chmod说production.env不存在 | 本地真实配置尚未上传，先上传再设权限 |
| Redis配置Permission denied、容器restarting | root600无法供非root Redis读取，按镜像GID设root:Redis组640 |
| MySQL temporary server shutdown | 首次初始化正常阶段，等待正式服务并验证账号／表结构 |
| MySQL配置密码变了但登录失败 | 已初始化账号不会随env改变，需按数据库账号管理方式修改，不删除数据重装 |
| Nginx找不到/srv/nginx证书 | 宿主机路径没有映射到容器，按第6节与第11节统一路径 |
| 页面正常但验证码502 | Nginx可用，后端可能未启动，查manager和Nginx错误日志 |
| Public Key Retrieval is not allowed | JDBC关闭TLS，改sslMode=REQUIRED并重新创建应用容器 |
| healthy但业务失败 | TCP探测只验证监听，继续查业务依赖和渠道结果 |
| Found orphan containers | 多Compose文件共用项目，保留现有组件，勿使用remove-orphans |

服务器排查常用命令：

```bash
cd /srv/jeepay
docker compose --env-file production.env -f apps.compose.yml ps
docker compose --env-file production.env -f apps.compose.yml logs --since=5m --tail=150 manager
tail -n 30 /srv/jeepay/logs/nginx/error.log
ss -lntp | grep -E ':(9216|9217|9218)\b'
docker stats --no-stream
free -h
df -h
```

日志跟随 `logs -f` 时按Ctrl+C只退出查看，不停止服务。分享日志前隐藏账号密码、密钥、证件、银行卡和登录凭据。

## 15. 后续更新、停止和扩容

### 已部署环境迁移到本版（先备份、维护窗口操作）

新版需要**新镜像＋新版Compose＋资源参数**配套，不能只改文档或旧镜像标签：

1. 本地all测试并推送新标签，不覆盖线上旧标签；将服务器真实env备份到仅运维可读的位置。
2. 上传新版apps／payment／infra／edge Compose。服务器env保留原密码、JWT、IP和镜像摘要，按example补充三个角色JVM／资源参数，并将应用镜像改为新发布标签；不要用example整份覆盖真实env。
3. 先停三个应用，降低迁移资源峰值；本次不改SQL、不重导init.sql、不删除数据。
4. 在维护窗口按服务重新创建自建MySQL、Redis、MQ，再启动三个后端。中间件重建会中断连接，不能宣称无停机迁移；已有MQ／Redis积压或缓存超过小预算时先评估容量，不机械降低。

```bash
docker compose --env-file production.env -f apps.compose.yml stop manager merchant payment
docker compose --env-file production.env -f infra.compose.yml --profile mysql up -d --force-recreate mysql
docker compose --env-file production.env -f infra.compose.yml --profile redis up -d --force-recreate redis
docker compose --env-file production.env -f infra.compose.yml --profile mq up -d --force-recreate rocketmq-namesrv rocketmq-broker
```

等待中间件就绪，再执行第10节拉取／逐个启动；Nginx也用up -d重新创建才会应用新容器资源上限，单独reload只更新Nginx配置。使用云MySQL／Redis的环境跳过对应容器。备份必须包括uploads、数据库、密钥和配置；修改上限后发现OOM可恢复原资源预算与兼容镜像，不回滚覆盖新交易数据。

### 后续常规更新

1. 使用干净构建副本、新发布标签，构建测试后推送ACR。
2. 备份数据库、文件、真实配置与旧制品，核对数据库变更，已有库不重跑init.sql。
3. 修改服务器env的应用镜像版本，执行：

```bash
cd /srv/jeepay
docker compose --env-file production.env -f apps.compose.yml pull manager merchant payment
# 小机器顺序启动，降低三个Spring应用同时初始化的CPU／内存峰值。
docker compose --env-file production.env -f apps.compose.yml up -d --wait --wait-timeout 300 manager
docker compose --env-file production.env -f apps.compose.yml up -d --wait --wait-timeout 300 merchant
docker compose --env-file production.env -f apps.compose.yml up -d --wait --wait-timeout 300 payment
```

4. 发布两端dist和OSS资源，先资源后首页，保留旧资源。
5. Nginx修改后先检查再reload：

```bash
docker compose --env-file production.env -f edge.compose.yml exec edge nginx -t
docker compose --env-file production.env -f edge.compose.yml exec edge nginx -s reload
```

6. 回归验证。单副本应用更新有短暂停机窗口，安排维护；回滚前核对数据库和加密版本兼容，不用旧数据库覆盖新交易。

### 停止与启动

只停止三个Java服务，不动数据库等数据组件：

```bash
cd /srv/jeepay
docker compose --env-file production.env -f apps.compose.yml stop manager merchant payment
# 小机器顺序启动，降低三个Spring应用同时初始化的CPU／内存峰值。
docker compose --env-file production.env -f apps.compose.yml up -d --wait --wait-timeout 300 manager
docker compose --env-file production.env -f apps.compose.yml up -d --wait --wait-timeout 300 merchant
docker compose --env-file production.env -f apps.compose.yml up -d --wait --wait-timeout 300 payment
```

### B服务器扩容

B以后仅部署payment，但当前还有定时任务互斥、资金请求幂等、订单ID、MQ客户端身份、共享文件等改造与验收要求，**不能直接复制A再启动第二个生产payment**。详细条件见 [多服务器部署方案](multi-server.md) 第12节“将来增加 B”。

本文及本次改动不自动执行线上部署。代码构建／制品扫描／Compose校验与真实2核4GB持续压测是不同验收层级；即使前者通过，也须完成第13节现场验证。

## 16. 本轮验证范围（2026-12-12）

| 检查 | 结果 |
| --- | --- |
| 独立副本prepare与生产Maven clean verify | 通过，未在开发运行目录clean |
| 三个JAR开发配置／测试依赖扫描 | 通过；旧开发构建被扫描器拒绝 |
| manager／merchant／cashier前端npm ci＋build | 三端构建通过；既有依赖弃用／审计和打包警告未在本轮升级处理 |
| 三个Java17 Alpine JRE镜像 | 本地构建通过，未推送ACR |
| 镜像基础运行检查 | 三端均无javac，bash可用，隔离网络和256MiB容器内Java2D字体绘制通过 |
| Compose资源和角色检查 | 默认预算3200MiB、每角色JVM、DB池、CPU／内存独立覆盖及B仅payment通过 |
| Spring属性绑定 | 数据库连接池环境变量绑定检查通过 |
| 目标服务器2核4GB端到端及持续压测 | **未执行，必须按第13节现场验证** |

镜像字体检查不是完整登录／支付回归，也不证明三个应用已在上述小堆预算下完成真实负载运行。以上本地验证未修改线上容器、数据库或云资源。
