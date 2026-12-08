"""Naming-only releases through the existing platform signing/staging helpers."""
from pathlib import Path
import hashlib, json, shutil, subprocess, sys, time, zipfile

root = Path(__file__).resolve().parents[1]
report = root/'Reports/platform-names4042-4112'
platform = sys.argv[1]
assert platform in ('mobile','meta')
if platform == 'mobile':
    helper = root/'scripts/mobile-loading4041/build.py'
    tasks = [':android:assembleRelease',':android:bundleRelease']
    class_roots = [root/'Build/mobile-hosting4020'/p/'intermediates/javac/release/compileReleaseJavaWithJavac/classes' for p in ('android','shared')]
else:
    helper = root/'scripts/quest-living4111/build.py'
    tasks = [':quest:assembleRelease']
    class_roots = [root/'Build/quest-living4111/launcher'/p/'intermediates/javac/release/compileReleaseJavaWithJavac/classes' for p in ('quest','shared')]
assert shutil.disk_usage(root).free > 3*1024**3
classes = {}
for folder in class_roots:
    if folder.is_dir():
        for path in folder.rglob('*.class'):
            if path.name == 'BuildConfig.class': continue
            classes[path.relative_to(root).as_posix()] = hashlib.sha256(path.read_bytes()).hexdigest()
    else:
        # Existing cleanup can retain AGP's complete compiled library JAR while
        # removing its duplicate javac tree. Compare the actual retained input.
        jar=folder.parents[3]/'compile_library_classes_jar/release/bundleLibCompileToJarRelease/classes.jar'
        assert jar.is_file(), str(jar)
        with zipfile.ZipFile(jar) as archive:
            for name in archive.namelist():
                if name.endswith('.class') and not name.endswith('/BuildConfig.class'):
                    classes[jar.relative_to(root).as_posix()+'!'+name]=hashlib.sha256(archive.read(name)).hexdigest()
(report/(platform+'-CLASSES-BEFORE.json')).write_text(json.dumps(classes,indent=2),encoding='utf-8')
start = time.monotonic()
with (report/(platform+'-BUILD.log')).open('wb') as log:
    process = subprocess.Popen([sys.executable,'-X','utf8',str(helper)]+tasks,cwd=root,stdout=log,stderr=subprocess.STDOUT,creationflags=subprocess.CREATE_NO_WINDOW)
    (report/(platform+'-PROCESS.json')).write_text(json.dumps({'pid':process.pid,'tasks':tasks,'workers':1}),encoding='utf-8')
    while process.poll() is None:
        if shutil.disk_usage(root).free < 768*1024**2:
            subprocess.run(['taskkill','/PID',str(process.pid),'/T','/F'],capture_output=True)
            raise RuntimeError('Stopped only owned build due to low disk space')
        time.sleep(2)
changes=[]
for name,digest in classes.items():
    if '!' in name:
        path,entry=name.split('!',1)
        with zipfile.ZipFile(root/path) as archive: current=hashlib.sha256(archive.read(entry)).hexdigest()
    else:
        current=hashlib.sha256((root/name).read_bytes()).hexdigest() if (root/name).is_file() else None
    if current!=digest: changes.append(name)
result = {'exitCode':process.returncode,'elapsedSeconds':round(time.monotonic()-start,1),'workers':1,'productionClassFilesCheckedExcludingBuildConfig':len(classes),'changedProductionClasses':changes,'installed':False,'published':False}
(report/(platform+'-BUILD.json')).write_text(json.dumps(result,indent=2),encoding='utf-8')
print(json.dumps(result))
sys.exit(process.returncode)
