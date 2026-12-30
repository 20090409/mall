"""Create this project's database/account and local-only settings; never alter sky_take_out."""
from __future__ import annotations
import argparse
import json
import os
from pathlib import Path
import re
import secrets
import shutil
import sys

import pymysql
import yaml

ROOT = Path(__file__).resolve().parents[1]
DATA = ROOT.parent / 'data'
DATABASE = 'xiaofu_mall'
APP_USER = 'xiaofu_mall_app'


def resolve(value):
    value = str(value or '')
    match = re.fullmatch(r'\$\{([^:}]+)(?::(.*))?}', value)
    return os.environ.get(match[1], match[2] or '') if match else value


def read_properties(path):
    values = {}
    if path.exists():
        for line in path.read_text(encoding='utf-8').splitlines():
            if line.strip() and not line.lstrip().startswith('#') and '=' in line:
                key, value = line.split('=', 1)
                values[key.strip()] = value.strip()
    return values


def prepare_assets():
    uploads = ROOT / 'storage' / 'uploads'
    uploads.mkdir(parents=True, exist_ok=True)
    aliases = {'p01': '小学秋季上衣', 'p02': '初中秋季上衣', 'p03': '秋季裤子', 'p09': '冲锋衣', 'p10': '棉内胆', 'p11': '羽绒内胆', 'p15': '夏季短裤', 'p16': '加厚加长棉服'}
    count = 0
    for product_id, folder in aliases.items():
        files = sorted((DATA / folder).glob('*.jpg'))
        if not files:
            continue
        shutil.copy2(files[0], uploads / (product_id + '.jpg'))
        for index, source in enumerate(files, 1):
            shutil.copy2(source, uploads / f'{product_id}-{index}.jpg')
            count += 1
    return count


def initialize_database(legacy_config):
    path = ROOT / 'config' / 'local.properties'
    values = read_properties(path)
    legacy = {}
    if legacy_config and legacy_config.exists():
        legacy = yaml.safe_load(legacy_config.read_text(encoding='utf-8')).get('sky', {}).get('datasource', {})
    host = os.environ.get('XA_MYSQL_HOST', resolve(legacy.get('host', '127.0.0.1')))
    port = int(os.environ.get('XA_MYSQL_PORT', resolve(legacy.get('port', 3306))))
    root_user = os.environ.get('XA_MYSQL_ROOT_USER', resolve(legacy.get('username', 'root')))
    root_password = os.environ.get('XA_MYSQL_ROOT_PASSWORD', resolve(legacy.get('password', '')))
    app_password = os.environ.get('XA_DB_PASSWORD') or values.get('spring.datasource.password') or secrets.token_urlsafe(28)
    conn = pymysql.connect(host=host, port=port, user=root_user, password=root_password, charset='utf8mb4', autocommit=True)
    try:
        with conn.cursor() as cursor:
            cursor.execute('CREATE DATABASE IF NOT EXISTS xiaofu_mall CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci')
            for account_host in ['localhost', '127.0.0.1']:
                cursor.execute("CREATE USER IF NOT EXISTS %s@%s IDENTIFIED BY %s", (APP_USER, account_host, app_password))
                cursor.execute(f"GRANT ALL PRIVILEGES ON `{DATABASE}`.* TO %s@%s", (APP_USER, account_host))
    finally:
        conn.close()
    # Verify the application account before writing a reusable local configuration.
    app = pymysql.connect(host=host, port=port, user=APP_USER, password=app_password, database=DATABASE, charset='utf8mb4')
    app.close()
    values.update({
        'spring.datasource.url': f'jdbc:mysql://{host}:{port}/{DATABASE}?useUnicode=true&characterEncoding=UTF-8&serverTimezone=Asia%2FShanghai&useSSL=false&allowPublicKeyRetrieval=true',
        'spring.datasource.username': APP_USER,
        'spring.datasource.password': app_password,
        'xiaofu.jwt-secret': values.get('xiaofu.jwt-secret') or values.get('app.jwt-secret') or secrets.token_urlsafe(48),
        'xiaofu.admin-password': os.environ.get('XA_ADMIN_PASSWORD') or values.get('xiaofu.admin-password') or values.get('app.admin-password') or 'Admin12345!',
        'xiaofu.upload-dir': (ROOT / 'storage' / 'uploads').as_posix(),
        'xiaofu.dev-login-enabled': 'true',
        'xiaofu.mock-payment-enabled': 'true',
        'server.address': '127.0.0.1',
    })
    for key in ['app.jwt-secret','app.admin-password','app.upload-dir']:
        values.pop(key,None)
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text('# LOCAL ONLY: ignored by Git. Do not share database/JWT credentials.\n' + '\n'.join(key+'='+value for key, value in values.items())+'\n', encoding='utf-8')
    print('Initialized local database xiaofu_mall with a dedicated application account.')
    print('Local settings written to config/local.properties (credentials are not printed).')


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--legacy-config', type=Path, default=Path(r'E:\sky-take-out\sky-take-out\sky-server\src\main\resources\application-dev.yml'))
    parser.add_argument('--assets-only', action='store_true')
    args = parser.parse_args()
    print('Prepared', prepare_assets(), 'original product photos; source files retained.')
    if not args.assets_only:
        initialize_database(args.legacy_config)


if __name__ == '__main__':
    try:
        main()
    except Exception as exc:
        # Never echo a connection string or password through an exception repr.
        print('Initialization failed:', type(exc).__name__, file=sys.stderr)
        print('Check MySQL service and XA_MYSQL_HOST/PORT/ROOT_USER/ROOT_PASSWORD or the existing development config.', file=sys.stderr)
        sys.exit(1)

