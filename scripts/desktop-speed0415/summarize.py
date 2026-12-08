"""Summarize completed checks and preserve hashes of the existing delivered files."""
from pathlib import Path
import hashlib, json, statistics

root = Path(__file__).resolve().parents[2]
report = root / 'Reports/desktop-speed0415'
samples = [json.loads(line.split('ASSETBENCH ', 1)[1])
           for line in (report / 'assets-bench.log').read_text().splitlines()
           if line.startswith('ASSETBENCH ')]
full = [row['ms'] for row in samples if row['mode'] == 'full']
fast = [row['ms'] for row in samples if row['mode'] == 'fast']
assert len(full) == 2 and len(fast) == 3
assert all(row['readOnly'] and row['files'] == 5224 for row in samples)
assert all(row['reusedAssets'] == 5147 for row in samples if row['mode'] == 'fast')
result = {
    'status': 'passed', 'samples': samples,
    'fullMedianMs': statistics.median(full), 'fastMedianMs': statistics.median(fast),
    'warmVerificationSpeedRatio': round(statistics.median(full) / statistics.median(fast), 3),
    'scope': 'Same selected receipt, alternating warm full/fast checks, two workers; proof only in memory',
    'firstCheckStillHashesAssets': True, 'readOnly': True,
    'gameLaunched': False, 'fullPlayToMenuMeasured': False,
    'under22SecondsProven': False,
}
(report / 'BENCHMARK.json').write_text(json.dumps(result, indent=2))

preserved = report / 'PRESERVED.json'
if not preserved.exists():
    files = []
    for directory in sorted((root / 'Output').glob('desktop-ready-*')):
        if directory.name == 'desktop-ready-0.4.15':
            continue
        for file in sorted(directory.iterdir()):
            if file.is_file():
                with file.open('rb') as stream:
                    digest = hashlib.file_digest(stream, 'sha256').hexdigest()
                files.append({'path': str(file), 'sha256': digest})
    preserved.write_text(json.dumps(files, indent=2))
print(json.dumps(result, indent=2))
