#!/usr/bin/env python3
"""检查 -Pproduction 生成的运行 JAR，不读取或输出任何真实配置。"""
import argparse
import io
from pathlib import Path
import zipfile

ROLES = ('manager', 'merchant', 'payment')


def check(root):
    for role in ROLES:
        path = root / f'jeepay-{role}/target/jeepay-{role}.jar'
        with zipfile.ZipFile(path) as jar:
            names = jar.namelist()
            assert any(n.startswith('BOOT-INF/lib/') for n in names), f'{role}: 不是 Spring Boot 可执行 JAR'
            # conf/devCommons/config/application.yml 不得进入发布物；主资源 application.yml 保留。
            assert 'BOOT-INF/classes/config/application.yml' not in names, f'{role}: 带入开发环境配置，请 -Pproduction clean verify'
            assert not any('test-classes/' in n or n.endswith('.java') for n in names), f'{role}: 带入测试输出或源码'
            banned = ('spring-boot-devtools-', 'spring-boot-starter-test-', 'junit-', 'junit-jupiter-',
                      'junit-platform-', 'mockito-', 'h2-')
            libs = [n for n in names if n.startswith('BOOT-INF/lib/') and n.endswith('.jar')]
            assert not any(Path(n).name.startswith(banned) for n in libs), f'{role}: 带入测试／热开发依赖'
            # 同时检查项目内部依赖的源码／测试输出，防止聚合模块误打包。
            for name in libs:
                if Path(name).name.startswith('jeepay-'):
                    with zipfile.ZipFile(io.BytesIO(jar.read(name))) as lib:
                        assert not any(n.endswith('.java') or 'test-classes/' in n for n in lib.namelist()), f'{role}: 内部依赖含源码／测试输出'
            print(f'{role}: 生产配置隔离、运行依赖检查通过，JAR {path.stat().st_size / 1024**2:.1f} MiB')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('root', nargs='?', type=Path, default=Path(__file__).resolve().parents[2])
    check(parser.parse_args().root.resolve())
