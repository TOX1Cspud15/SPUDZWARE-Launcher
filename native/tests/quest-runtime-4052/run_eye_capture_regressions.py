#!/usr/bin/env python3
"""Compile actual image-diagnostic C ABI and verify files/state with fake GLES.

No headset rendering or actual GLES readback is claimed. The compiler may be a
local portable g++ wrapper; only GLES/EGL/KHR headers are copied from the NDK.
"""
from pathlib import Path
import argparse, hashlib, json, os, re, shutil, stat, subprocess

p = argparse.ArgumentParser()
p.add_argument('--output', type=Path, required=True)
p.add_argument('--ndk', type=Path, required=True)
p.add_argument('--compiler', default='g++')
a = p.parse_args()
source = Path(__file__).resolve().parent
native = source.parents[1]
out = a.output.resolve()
out.mkdir(parents=True, exist_ok=True)
stubs = out / 'stubs'
prebuilt = a.ndk / 'toolchains/llvm/prebuilt'
include = next(prebuilt.glob('*/sysroot/usr/include'))
for folder in ['EGL', 'GLES2', 'GLES3', 'KHR']:
    shutil.copytree(include / folder, stubs / folder, dirs_exist_ok=True)
binary = out / 'eye-capture-fixture'
subprocess.run([a.compiler, '-std=c++17', '-pthread', '-O1', '-g', '-DANDROID',
                '-I' + str(native / 'shared/src/main/cpp'), '-I' + str(stubs),
                str(source / 'eye_capture_fixture.cpp'), '-o', str(binary)], check=True)

modes = ['disabled-no-dir', 'knowncolor-empty', 'missing-dir', 'noncanonical-dir',
         'symlink-dir', 'wrong-context', 'old-api', 'before-menu', 'paired',
         'malformed', 'source-mismatch', 'xr-mismatch', 'unsupported', 'incomplete',
         'bind-mismatch', 'no-write', 'black-read', 'exception', 'collision', 'budget']
pattern = re.compile(r'eye-capture-b[01]-f[0-9]+-c[0-9]+-i[0-9]+-(xr|scene|gui|fsaa1|fsaa2)\.(ppm|json)')
rows = []
for mode in modes:
    folder = out / mode
    folder.mkdir(exist_ok=False)
    target = str(folder)
    outside = out / (mode + '-outside.txt')
    if mode == 'missing-dir':
        target = str(folder / 'absent')
    elif mode == 'noncanonical-dir':
        target = str(folder) + '/.'
    elif mode == 'symlink-dir':
        link = out / 'directory-link'
        link.symlink_to(folder, target_is_directory=True)
        target = str(link)
    elif mode == 'collision':
        outside.write_text('UNCHANGED PRIVATE SENTINEL', encoding='utf-8')
        (folder / 'eye-capture-b0-f360-c900-i2-xr.ppm').symlink_to(outside)
    result = subprocess.run([str(binary), mode, target], capture_output=True, text=True, timeout=60)
    (out / (mode + '.txt')).write_text(result.stdout + result.stderr, encoding='utf-8')
    assert result.returncode == 0, (mode, result.stdout, result.stderr)
    files = list(folder.iterdir())
    assert len(files) <= 24
    assert sum(f.stat().st_size for f in files if not f.is_symlink()) <= 96 * 1024 * 1024
    metadata = []
    for file in files:
        assert pattern.fullmatch(file.name), file.name
        if file.is_symlink():
            assert mode == 'collision'
            continue
        # NTFS/WSL mount permissions can be synthesized by mount options. The
        # production open flags are tested by real Linux fixtures when available;
        # report this limitation explicitly instead of claiming host mode0600.
        if file.suffix == '.json':
            assert file.stat().st_size <= 16384
            raw = file.read_text(encoding='utf-8')
            assert 'PRIVATE_' not in raw
            item = json.loads(raw)
            assert item['phase'] == 'END_OF_EYE_BEFORE_RELEASE'
            assert item['menuWorldConstructionObserved'] is True
            assert item['menuOrGameVisibilityVerified'] is False
            assert item['glErrorConsumed'] is False
            assert item['pid'] > 0 and item['renderTid'] > 0
            assert item['clock'] == 'CLOCK_BOOTTIME' and item['clockValid'] is True and item['monotonicMs'] > 0
            assert item['scratchInitializedByte'] == 205
            assert item['readbackSuccessByGlError'] == 'NOT_CHECKED_DO_NOT_INFER_FROM_BLACK_PIXELS'
            assert item['eyeAssignment'] == 'UNVERIFIED_CORRELATE_COMPOSITION_CHAIN'
            if item['role'] != 'xr':
                assert item['sourceSamplingSemantics'] == 'SHARED_LATEST_SOURCE_AT_END_FRAME_NOT_ORIGINAL_EYE'
            metadata.append(item)
            if item['imageFile']:
                image = folder / item['imageFile']
                assert image.is_file() and not image.is_symlink()
                data = image.read_bytes()
                prefix, dimensions, maximum, pixels = data.split(b'\n', 3)
                width, height = map(int, dimensions.split())
                assert prefix == b'P6' and maximum == b'255'
                assert len(pixels) == width * height * 3
                if mode == 'black-read':
                    assert pixels == bytes(width * height * 3) and item['nonblackPixels'] == 0
                    assert item['minAlpha'] == item['maxAlpha'] == 255
                else:
                    assert pixels[:3] == bytes([item['texture'] % 251, (height - 1) % 251, 0])
                    assert pixels[-3:] == bytes([item['texture'] % 251, 0, (width - 1) % 251])
                    assert item['minAlpha'] == item['maxAlpha'] == 200
                assert item['readAttachmentTexture'] == item['texture']
                assert item['readBufferChanged'] is True
                assert item['originalReadFbo'] == 41 and item['originalDrawFbo'] == 42
                assert item['originalDrawAttachmentObject'] == 144
    if mode in ['disabled-no-dir', 'knowncolor-empty', 'missing-dir', 'noncanonical-dir',
                'symlink-dir', 'wrong-context', 'old-api', 'exception']:
        assert not files, (mode, files)
    elif mode == 'paired':
        assert len(metadata) == 12 and len(files) == 24
        for batch in [0, 1]:
            group = [m for m in metadata if m['batch'] == batch]
            assert len({m['frame'] for m in group}) == 1
            assert len({m['chain'] for m in group if m['role'] == 'xr'}) == 2
            assert len([m for m in group if m['role'] != 'xr']) == 4
    elif mode == 'malformed':
        assert len(metadata) == 1 and metadata[0]['role'] == 'xr'
    elif mode == 'source-mismatch':
        assert next(m for m in metadata if m['role'] == 'scene')['status'] == 'SOURCE_ALLOCATION_DIMENSIONS_DIFFER'
    elif mode in ['xr-mismatch', 'unsupported', 'incomplete', 'bind-mismatch']:
        assert len(metadata) == 1 and not metadata[0]['imageFile']
        expected = {'xr-mismatch': 'XR_DRIVER_DIMENSIONS_DIFFER', 'unsupported': 'UNSUPPORTED_COLOR_FORMAT',
                    'incomplete': 'INCOMPLETE_OR_DIFFERENT_READ_ATTACHMENT', 'bind-mismatch': 'NOT_SUPPORTED_2D_BINDING'}
        assert metadata[0]['status'] == expected[mode]
    elif mode == 'collision':
        assert outside.read_text() == 'UNCHANGED PRIVATE SENTINEL'
        assert metadata[0]['status'] == 'IMAGE_FILE_WRITE_FAILED'
    elif mode == 'no-write':
        assert len(metadata) == 1 and len(files) == 1
        assert metadata[0]['status'] == 'UNVERIFIED_NO_OBSERVED_BUFFER_WRITE'
        assert metadata[0]['readRequested'] is True and metadata[0]['readBufferChanged'] is False
        assert not metadata[0]['imageFile']
    elif mode == 'budget':
        assert any(m['status'] == 'CAPTURE_BUDGET' for m in metadata)
        assert len([m for m in metadata if m['role'] == 'xr' and m['imageFile']]) == 4
    rows.append({'fixture': mode, 'status': 'PASS', 'files': len(files),
                 'metadata': len(metadata), 'bytes': sum(f.stat().st_size for f in files if not f.is_symlink())})
report = {'status': 'PASS', 'scope': 'Production C ABI with fake GLES/EGL; no headset/driver proof',
          'permissionLimitation': 'WSL NTFS mode bits can be mount-synthesized; production uses O_EXCL/O_NOFOLLOW0600',
          'fixtures': rows, 'productionSha256': hashlib.sha256((native / 'shared/src/main/cpp/gl_image_diagnostics.cpp').read_bytes()).hexdigest()}
(out / 'result.json').write_text(json.dumps(report, indent=2) + '\n', encoding='utf-8')
print(json.dumps(report, indent=2))
