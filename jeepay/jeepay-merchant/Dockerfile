# 本地／CI 先执行 -Pproduction clean verify；此处只组装运行镜像，不安装 Maven/JDK。
ARG BASE_IMAGE=eclipse-temurin:17-jre-alpine
FROM ${BASE_IMAGE}

ENV LANG=C.UTF-8 TZ=Asia/Shanghai
# bash 用于端口探测；字体用于验证码／Java2D。不能仅为缩小镜像删掉运行依赖。
RUN if command -v apk >/dev/null 2>&1; then apk add --no-cache bash fontconfig ttf-dejavu tzdata; \
    elif command -v apt-get >/dev/null 2>&1; then apt-get update && apt-get install -y --no-install-recommends bash fontconfig fonts-dejavu-core tzdata && rm -rf /var/lib/apt/lists/*; \
    else echo 'Unsupported base image package manager' >&2; exit 1; fi

EXPOSE 9218
VOLUME ["/jeepayhomes/service/logs", "/jeepayhomes/service/uploads"]
WORKDIR /jeepayhomes/service/app
COPY target/jeepay-merchant.jar ./jeepay-merchant.jar
CMD ["java", "-jar", "jeepay-merchant.jar", "--spring.config.additional-location=file:/jeepayhomes/service/app/application.yml"]
HEALTHCHECK --interval=30s --timeout=5s --start-period=180s --retries=3 \
  CMD bash -c 'echo > /dev/tcp/localhost/9218'
