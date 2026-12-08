#!/usr/bin/env python3
"""Bundle the complete continued workspace, omitting only generated build state."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import zipfile

parser = argparse.ArgumentParser()
parser.add_argument('--source-root', required=True, type=Path)
parser.add_argument('--output', required=True, type=Path)
args = parser.parse_args()
root = args.source_root.resolve()
output = args.output.resolve()
if output.is_relative_to(root):
    raise SystemExit('Write the bundle outside the source tree.')
excluded = {'target', 'build', 'node_modules', '.gradle', '.cxx', 'dist',
            '__pycache__', '.cache', '.git'}
files = []
omitted = []
for directory, dirs, names in os.walk(root):
    for name in list(dirs):
        if name in excluded:
            omitted.append(str((Path(directory) / name).relative_to(root)) + '/')
            dirs.remove(name)
    for name in names:
        path = Path(directory) / name
        relative = path.relative_to(root).as_posix()
        if name == 'local.properties' or name.endswith(('.pyc', '.tsbuildinfo')) or name == '.DS_Store':
            omitted.append(relative)
            continue
        if path.is_symlink():
            raise SystemExit(f'Unreviewed source symlink: {relative}')
        files.append((relative, path))
manifest = {'format': 1, 'files': {}, 'omitted_generated_paths': sorted(omitted),
            'note': 'All platform source, bundled runtime inputs, assets, configs, tests and historical/current documentation retained. SDKs and package caches must be installed using the supplied build instructions.'}
output.parent.mkdir(parents=True, exist_ok=True)
prefix = 'SPUDZWARE-LAUNCHER-FINAL-SOURCE/'
with zipfile.ZipFile(output, 'w', compression=zipfile.ZIP_DEFLATED, compresslevel=6, allowZip64=True) as archive:
    for relative, path in sorted(files):
        with path.open('rb') as stream:
            digest = hashlib.file_digest(stream, 'sha256').hexdigest()
        manifest['files'][relative] = {'size': path.stat().st_size, 'sha256': digest}
        archive.write(path, prefix + relative)
    archive.writestr(prefix + 'BUNDLE-CONTENTS-SHA256.json', json.dumps(manifest, indent=2) + '\n')
with zipfile.ZipFile(output) as archive:
    for relative, entry in manifest['files'].items():
        name = prefix + relative
        assert archive.getinfo(name).file_size == entry['size'], name
        with archive.open(name) as stream:
            assert hashlib.file_digest(stream, 'sha256').hexdigest() == entry['sha256'], name
with output.open('rb') as stream:
    digest = hashlib.file_digest(stream, 'sha256').hexdigest()
print(json.dumps({'file': str(output), 'size': output.stat().st_size,
                  'sha256': digest, 'files': len(files), 'zip_crc': 'PASS', 'all_contents_sha256': 'PASS',
                  'excluded_generated_paths': len(omitted)}))
