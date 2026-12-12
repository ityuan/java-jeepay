#!/usr/bin/env python3
"""离线解析部署模板，不拉取镜像、不启动容器、不读取生产环境文件。"""
import json
import os
import re
from pathlib import Path
import subprocess
import tempfile

BASE = Path(__file__).resolve().parent


def render(filename, env_path, process_env, profiles=()):
    command = ["docker", "compose", "--env-file", str(env_path), "-f", str(BASE / filename)]
    for profile in profiles:
        command.extend(["--profile", profile])
    result = subprocess.run(command + ["config", "--format", "json"], env=process_env,
                            text=True, capture_output=True, check=False)
    if result.returncode:
        raise RuntimeError(f"{filename} 配置校验失败：{result.stderr.strip()}")
    return json.loads(result.stdout)


def main():
    values = {}
    for line in (BASE / "production.env.example").read_text().splitlines():
        if line and not line.startswith("#") and "=" in line:
            key, value = line.split("=", 1)
            values[key] = value
    for key in ("DB_PASSWORD", "MYSQL_ROOT_PASSWORD", "REDIS_PASSWORD", "MANAGER_JWT_SECRET", "MERCHANT_JWT_SECRET"):
        values[key] = "VALIDATION_ONLY_NOT_FOR_DEPLOY"
    # 明确覆盖同名进程变量，避免CI/开发机环境改变示例校验结果。
    base_env = {k: v for k, v in os.environ.items() if k not in values}
    with tempfile.TemporaryDirectory(prefix="jeepay-compose-check-") as directory:
        def check(filename, supplied, profiles=()):
            env_path = Path(directory) / "validation.env"
            env_path.write_text("".join(f"{k}={v}\n" for k, v in supplied.items()))
            env_path.chmod(0o600)
            return render(filename, env_path, {**base_env, **supplied}, profiles)

        app = check("apps.compose.yml", values)
        assert set(app["services"]) == {"manager", "merchant", "payment"}
        for name, database in (("manager", "1"), ("merchant", "2"), ("payment", "3")):
            service = app["services"][name]
            assert service["network_mode"] == "host"
            assert service["environment"]["SPRING_DATA_REDIS_DATABASE"] == database
            assert service["environment"]["SPRING_APPLICATION_NAME"] == f"jeepay-{name}"
        print("A三套后端配置：通过")

        excluded = {"MANAGER_IMAGE", "MERCHANT_IMAGE", "MANAGER_JWT_SECRET", "MERCHANT_JWT_SECRET", "MYSQL_ROOT_PASSWORD"}
        payment = check("payment.compose.yml", {k: v for k, v in values.items() if k not in excluded})
        assert set(payment["services"]) == {"payment"}
        assert payment["services"]["payment"]["environment"] == app["services"]["payment"]["environment"]
        print("B及后续节点仅payment且不依赖控制面密钥：通过")

        cloud = check("infra.compose.yml", {**values, "MYSQL_ROOT_PASSWORD": ""}, ("mq",))
        assert set(cloud["services"]) == {"rocketmq-namesrv", "rocketmq-broker"}
        local = check("infra.compose.yml", values, ("mysql", "redis", "mq"))
        assert set(local["services"]) == {"mysql", "redis", "rocketmq-namesrv", "rocketmq-broker"}
        assert local["services"]["mysql"]["ports"][0]["host_ip"] == values["MYSQL_BIND_IP"]
        print("A自建中间件 / 云数据库及Redis组合配置：通过")

        edge = check("edge.compose.yml", values)
        assert set(edge["services"]) == {"edge"}
        print("A入口Compose配置：通过")

        all_services = {**app["services"], **local["services"], **edge["services"]}
        for name, service in all_services.items():
            assert int(service["mem_limit"]) > 0, f"{name}: 缺少内存上限"
            assert float(service["cpus"]) > 0, f"{name}: 缺少CPU上限"
        total = sum(int(service["mem_limit"]) for service in all_services.values())
        assert total <= 3200 * 1024**2, "默认小流量预算超过3200MiB，需同步说明宿主机余量"
        for name in ("manager", "merchant", "payment"):
            service = app["services"][name]
            options = service["environment"]["JAVA_TOOL_OPTIONS"]
            heap = int(re.search(r"-Xmx(\d+)m", options).group(1)) * 1024**2
            assert heap + 256 * 1024**2 <= int(service["mem_limit"]), f"{name}: 未预留堆外内存"
            assert service["environment"]["SPRING_DATASOURCE_DRUID_MAX_ACTIVE"] == "10"
        assert "-XX:MaxDirectMemorySize=64m" in local["services"]["rocketmq-broker"]["environment"]["JAVA_OPT_EXT"]
        assert "--maxmemory" in local["services"]["redis"]["command"]
        assert any("max-connections=60" in v for v in local["services"]["mysql"]["command"])
        override = {**values, "PAYMENT_MEM_LIMIT": "1024m", "PAYMENT_JAVA_TOOL_OPTIONS": "-Xms128m -Xmx512m", "PAYMENT_CPUS": "1.5"}
        for filename in ("apps.compose.yml", "payment.compose.yml"):
            service = check(filename, override)["services"]["payment"]
            assert int(service["mem_limit"]) == 1024 * 1024**2
            assert service["environment"]["JAVA_TOOL_OPTIONS"] == override["PAYMENT_JAVA_TOOL_OPTIONS"]
            assert float(service["cpus"]) == 1.5
        print(f"8个容器资源限制、堆外余量与独立覆盖：通过（默认上限合计 {total // 1024**2} MiB）")
    print("仅配置解析；真实证书、Nginx语法和跨主机联调仍需在部署环境验收。")


if __name__ == "__main__":
    main()
