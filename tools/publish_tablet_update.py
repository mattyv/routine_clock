#!/usr/bin/env python3
"""Mirror the latest private tablet release to the NAS."""
import argparse
import hashlib
import http.client
import os
import re
import subprocess
import sys
import tempfile
from pathlib import Path

REPOSITORY = 'mattyv/routine_clock'
ASSET = 'RoutineClock-release.apk'
MAX_APK_BYTES = 32 * 1024 * 1024
VERIFIER = Path(__file__).resolve().with_name('verify-update.sh')
ORIGIN_PATTERN = re.compile(r'https://((?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\.)+[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\.ts\.net):8445\Z')
TAG_PATTERN = re.compile(r'tablet-([1-9][0-9]*)\Z')


def publish(origin):
    validate_origin(origin)
    tag = latest_tag()
    version = release_version(tag)
    apk = download_apk(tag)
    check_apk_size(apk)
    if verify_apk(apk, version - 1) != version:
        raise ValueError('APK version does not match release tag')
    upload(origin, apk, version, hashlib.sha256(apk).hexdigest())


# Boundary layer: parse external representations and communicate with tools and HTTPS.
def validate_origin(origin):
    match = ORIGIN_PATTERN.fullmatch(origin)
    if not match or len(match.group(1)) > 253:
        raise ValueError('origin must be https://HOST.TAILNET.ts.net:8445')
    return match.group(1)


def release_version(tag):
    match = TAG_PATTERN.fullmatch(tag)
    if not match:
        raise ValueError('latest release tag must be tablet-N with a positive version')
    return int(match.group(1))


def run_command(args):
    environment = {key: value for key, value in os.environ.items() if key.lower() not in
                   {'http_proxy', 'https_proxy', 'all_proxy', 'no_proxy'}}
    try:
        result = subprocess.run(args, check=True, stdout=subprocess.PIPE, stderr=subprocess.PIPE,
                                text=True, env=environment)
    except (OSError, subprocess.SubprocessError):
        raise ValueError('release command failed; check gh authentication and Android build tools') from None
    return result.stdout.strip()


def latest_tag():
    return run_command(['gh', 'release', 'view', '--repo', REPOSITORY, '--json', 'tagName', '--jq', '.tagName'])


def download_apk(tag):
    with tempfile.TemporaryDirectory() as directory:
        run_command(['gh', 'release', 'download', tag, '--repo', REPOSITORY,
                     '--pattern', ASSET, '--dir', directory])
        path = Path(directory) / ASSET
        with path.open('rb') as source:
            return source.read(MAX_APK_BYTES + 1)


def check_apk_size(apk):
    if not apk or len(apk) > MAX_APK_BYTES:
        raise ValueError('APK must be between 1 byte and 32 MiB')


def verify_apk(apk, previous):
    with tempfile.TemporaryDirectory() as directory:
        path = Path(directory) / ASSET
        path.write_bytes(apk)
        output = run_command([str(VERIFIER), str(path), str(previous)])
    if not re.fullmatch(r'[1-9][0-9]*', output):
        raise ValueError('verifier returned an invalid version')
    return int(output)


def upload(origin, apk, version, digest):
    host = validate_origin(origin)
    headers = {'Origin': origin, 'Content-Type': 'application/vnd.android.package-archive',
               'Content-Length': str(len(apk)), 'X-Clock-Version': str(version),
               'X-Clock-SHA256': digest}
    connection = http.client.HTTPSConnection(host, 8445, timeout=60)
    try:
        connection.request('POST', '/tablet-update', body=apk, headers=headers)
        if connection.getresponse().status != 204:
            raise ValueError('NAS rejected the update')
    finally:
        connection.close()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--origin', required=True, help='NAS Tailscale HTTPS origin on port 8445')
    args = parser.parse_args()
    try:
        publish(args.origin)
    except (ValueError, OSError, http.client.HTTPException) as error:
        print(f'Update failed: {error}', file=sys.stderr)
        return 1
    print('Tablet update published to NAS')
    return 0


if __name__ == '__main__':
    sys.exit(main())
