#!/usr/bin/env python3
"""SPUDZWARE ServerPC launcher release publisher, run on Ubuntu as the data owner.

Staging with no --publish remains invisible to the public release API.
Approved releases cannot be modified in-place; use a new build ID instead.
"""
import argparse
import base64
import datetime as dt
import fcntl
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import sys
import tempfile
import zipfile

KIND = {'android': ('.apk',), 'quest': ('.apk',), 'windows': ('.exe', '.msi')}
LIMIT = 16 * 1024**3
VERSION = re.compile(r'(0|[1-9]\d*)\.(0|[1-9]\d*)\.(0|[1-9]\d*)(?:-([0-9A-Za-z-]+(?:\.[0-9A-Za-z-]+)*))?')


def release_order(label):
    match = VERSION.fullmatch(label)
    if not match:
        return None
    prerelease = match[4]
    identifiers = prerelease.split('.') if prerelease else []
    if any(i.isdecimal() and len(i) > 1 and i.startswith('0') for i in identifiers):
        return None
    return (*map(int, match.groups()[:3]), prerelease is None,
            tuple((0, int(i)) if i.isdecimal() else (1, i) for i in identifiers))


def sha256_file(p):
    h = hashlib.sha256()
    with p.open('rb') as file:
        for chunk in iter(lambda: file.read(4 * 1024 * 1024), b''):
            h.update(chunk)
    return h.hexdigest()


def atomic_json(p, data):
    fd, name = tempfile.mkstemp(dir=p.parent, prefix='.releases-', suffix='.tmp')
    try:
        with os.fdopen(fd, 'w', encoding='utf-8') as f:
            json.dump(data, f, indent=2, ensure_ascii=False)
            f.write('\n')
            f.flush()
            os.fsync(f.fileno())
        os.chmod(name, 0o600)
        os.replace(name, p)
    finally:
        if os.path.exists(name):
            os.unlink(name)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--platform', required=True, choices=sorted(KIND))
    parser.add_argument('--file', required=True, type=Path)
    parser.add_argument('--version', default='Pre-release', help='Display label, not verified APK versionName')
    parser.add_argument('--channel', default='prerelease', choices=['stable', 'beta', 'prerelease'])
    parser.add_argument('--notes', default='Early access build. Some features may be incomplete.')
    parser.add_argument('--notes-base64')
    parser.add_argument('--expected-sha256')
    parser.add_argument('--version-code', type=int)
    parser.add_argument('--data-dir', type=Path, default=Path('/home/spudz/Desktop/SPUDZWAREdata'))
    parser.add_argument('--publish', action='store_true', help='Make this build publicly downloadable')
    parser.add_argument('--publish-only', action='store_true', help='Approve the exact existing staged build')
    args = parser.parse_args()
    infile = args.file.absolute()
    if not infile.is_file() or infile.is_symlink():
        parser.error('Input is not a regular local file')
    if infile.suffix.lower() not in KIND[args.platform]:
        parser.error('Incorrect installer extension for platform')
    if not 1 <= len(args.version) <= 80 or re.search(r'[\r\n<>]', args.version):
        parser.error('Invalid version label')
    if args.notes_base64 is not None:
        try:
            args.notes = base64.b64decode(args.notes_base64, validate=True).decode('utf-8')
        except ValueError:
            parser.error('Invalid encoded release notes')
    if len(args.notes.encode('utf-16-le')) // 2 > 1500 or any(c in args.notes for c in '\r\0'):
        parser.error('Invalid release notes')
    if args.publish_only and (not args.publish or not args.expected_sha256):
        parser.error('Publish-only requires --publish and the staged SHA-256')
    requested_version = release_order(args.version)
    if args.expected_sha256 and (requested_version is None or args.channel == 'stable' and not requested_version[3]):
        parser.error('Use the exact semantic version for this release channel')
    if args.version_code is not None and (args.platform == 'windows' or args.version_code < 1):
        parser.error('Invalid APK versionCode')
    stat = infile.stat()
    if stat.st_size <= 0 or stat.st_size > LIMIT:
        parser.error('File size outside supported range')
    if infile.suffix.lower() == '.apk':
        try:
            with zipfile.ZipFile(infile) as apk:
                if 'AndroidManifest.xml' not in apk.namelist():
                    parser.error('APK missing AndroidManifest.xml')
                if apk.testzip():
                    parser.error('APK ZIP member CRC verification failed')
        except zipfile.BadZipFile:
            parser.error('Invalid APK archive')
    digest = sha256_file(infile)
    if args.expected_sha256 and digest != args.expected_sha256:
        parser.error('Uploaded file SHA-256 does not match the local artifact')
    build_id = dt.datetime.now(dt.timezone.utc).strftime('%Y%m%d') + '-' + digest[:12]
    root = args.data_dir.resolve() / 'launcher-releases'
    if root.is_symlink():
        parser.error('Release root cannot be a symlink')
    root.mkdir(parents=True, exist_ok=True)
    if root.is_symlink():
        parser.error('Release root cannot be a symlink')
    (root / 'files').mkdir(exist_ok=True)
    os.chmod(root, 0o750)
    lock_file = root / '.publisher.lock'
    with lock_file.open('a+') as lock:
        fcntl.flock(lock.fileno(), fcntl.LOCK_EX)
        manifest = root / 'releases.json'
        try:
            doc = json.loads(manifest.read_text('utf-8'))
        except FileNotFoundError:
            doc = {'schema_version': 1, 'releases': []}
        if doc.get('schema_version') != 1 or not isinstance(doc.get('releases'), list):
            raise SystemExit('Existing release manifest has invalid schema: refusing overwrite')
        current = next((r for r in doc['releases'] if r.get('platform') == args.platform and r.get('sha256') == digest), None)
        if current:
            build_id = current['buildId']
            if not re.fullmatch(r'[A-Za-z0-9][A-Za-z0-9._-]{0,95}', build_id) or '..' in build_id:
                raise SystemExit('Existing staged build has an invalid ID')
        collision = next((r for r in doc['releases'] if r.get('platform') == args.platform and r.get('buildId') == build_id), None)
        if collision and collision.get('sha256') != digest:
            raise SystemExit('Existing build ID conflicts with a different checksum')
        if current and current.get('sha256') != digest:
            raise SystemExit('Existing build ID conflicts with a different checksum')
        if current and current.get('published'):
            print('Already published; refusing to overwrite an immutable release:', build_id)
            return
        if args.publish_only and not current:
            raise SystemExit('No staged release matches this SHA-256')
        if args.publish_only:
            if (current.get('version'), current.get('channel'), current.get('versionCode'), current.get('releaseNotes')) != (args.version, args.channel, args.version_code, args.notes):
                raise SystemExit('Staged version, channel or release notes do not match the approved request')
        target_dir = root / 'files' / args.platform / build_id
        target_dir.mkdir(parents=True, exist_ok=True)
        os.chmod(target_dir, 0o750)
        file_name = f'SPUDZWARE-Launcher-{args.platform}-{build_id}{infile.suffix.lower()}'
        dest = target_dir / file_name
        if dest.exists():
            if dest.is_symlink() or dest.stat().st_size != stat.st_size or sha256_file(dest) != digest:
                raise SystemExit('Conflicting destination file exists')
        elif args.publish_only:
            raise SystemExit('Staged release artifact is missing')
        else:
            temp = dest.with_name(dest.name + '.uploading')
            if temp.exists():
                raise SystemExit('Unfinished upload found. Inspect/remove it before retrying')
            try:
                with infile.open('rb') as src, temp.open('xb') as dst:
                    shutil.copyfileobj(src, dst, length=4 * 1024 * 1024)
                os.chmod(temp, 0o640)
                if sha256_file(temp) != digest:
                    raise SystemExit('Copied file checksum mismatch')
                os.replace(temp, dest)
            finally:
                if temp.exists(): temp.unlink()
        now = dt.datetime.now(dt.timezone.utc).isoformat(timespec='milliseconds').replace('+00:00', 'Z')
        record = {
            'platform': args.platform, 'buildId': build_id, 'version': args.version,
            'channel': args.channel, 'filename': file_name, 'sizeBytes': stat.st_size,
            'sha256': digest, 'releaseNotes': args.notes,
            'published': bool(args.publish), 'publishedAt': now if args.publish else None
        }
        if args.version_code is not None:
            record['versionCode'] = args.version_code
        if args.publish:
            for older in doc['releases']:
                if older.get('platform') != args.platform or not older.get('published'):
                    continue
                old = release_order(older.get('version', ''))
                if older.get('channel') == args.channel and old is not None and (requested_version is None or requested_version <= old):
                    raise SystemExit('Publication would reuse or lower the version on this channel')
                if args.version_code is not None and (older.get('versionCode') or 0) >= args.version_code:
                    raise SystemExit('Publication would reuse or lower the APK versionCode')
        if current:
            doc['releases'] = [r for r in doc['releases'] if not (r.get('platform') == args.platform and r.get('buildId') == build_id)]
        doc['releases'].append(record)
        atomic_json(manifest, doc)
        print(('PUBLISHED' if args.publish else 'STAGED — NOT PUBLIC'), args.platform, build_id)
        print('Size:', stat.st_size, 'SHA-256:', digest)
        print('Website API:', '/api/launcher/releases')
        if args.publish:
            print('Download:', f'/api/launcher/releases/{args.platform}/{build_id}/download')
        else:
            print('To publish: run the same command again with --publish')


if __name__ == '__main__':
    main()
