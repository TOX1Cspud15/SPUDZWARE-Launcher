"""Launch an explicitly selected local candidate and collect payload-free milestones.

Does not install, close/kill a process, modify a profile, or launch Minecraft.
The caller must close the previous launcher normally before running this script.
"""
from pathlib import Path
import argparse, json, os, subprocess, tempfile, time

parser = argparse.ArgumentParser()
parser.add_argument('executable', type=Path)
parser.add_argument('name')
parser.add_argument('--profile', type=Path)
args = parser.parse_args()
root = Path(__file__).resolve().parents[2]
report = root / 'Reports/desktop-startup0413'
assert args.executable.is_file()
assert args.name.replace('-', '').isalnum()
running = subprocess.check_output(['powershell.exe', '-NoProfile', '-Command',
    "@(Get-Process -Name spudzware-launcher -ErrorAction SilentlyContinue).Count"], text=True)
assert running.strip() == '0', 'Close the previous launcher normally first'
trace = Path(tempfile.gettempdir()) / 'spudzware-startup-diagnostics/logs/startup-trace.log'
offset = trace.stat().st_size if trace.exists() else 0
env = os.environ.copy()
env['SPUDZWARE_STARTUP_TRACE'] = '1'
env.pop('WEBVIEW2_USER_DATA_FOLDER', None)
if args.profile:
    assert args.profile.resolve().is_relative_to(report.resolve())
    env['WEBVIEW2_USER_DATA_FOLDER'] = str(args.profile.resolve())
started = time.monotonic()
process = subprocess.Popen([str(args.executable)], env=env, cwd=root)
record = {'pid': process.pid, 'executable': str(args.executable), 'profile': str(args.profile) if args.profile else 'original',
          'milestones': [], 'installed': False, 'gameLaunched': False}
(report / (args.name + '-launch.json')).write_text(json.dumps(record, indent=2))
while time.monotonic() - started < 90:
    if trace.exists():
        with trace.open('r', encoding='utf-8') as stream:
            stream.seek(offset)
            lines = stream.readlines()
            offset = stream.tell()
        for line in lines:
            row = json.loads(line)
            record['milestones'].append({'stage': row['message'], 'time': row['time'],
                                         'observedSeconds': round(time.monotonic() - started, 2)})
    if any(row['stage'] == 'bootstrap-complete' for row in record['milestones']):
        record['result'] = 'bootstrap-complete'
        break
    if process.poll() is not None:
        record['result'] = 'exited-before-bootstrap'
        record['exitCode'] = process.returncode
        break
    time.sleep(.2)
else:
    record['result'] = 'timeout-left-open-for-inspection'
record['elapsedSeconds'] = round(time.monotonic() - started, 2)
(report / (args.name + '-launch.json')).write_text(json.dumps(record, indent=2))
print(json.dumps(record, indent=2))
