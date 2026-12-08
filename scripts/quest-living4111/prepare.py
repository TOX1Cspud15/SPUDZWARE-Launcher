"""Stage immutable 4110 runtime content, plus the one new scenery asset/library."""
from pathlib import Path
import hashlib,json,zipfile,shutil,re
root=Path(__file__).resolve().parents[2];build=root/'Build/quest-living4111';build.mkdir(exist_ok=True)
apk=root/'Output/SPUDZWARE-QUEST-4110-REVIEWED-ARTIFACT-SIGNED.apk'
with apk.open('rb') as stream:assert hashlib.file_digest(stream,'sha256').hexdigest()=='0aad72a870ada0bc3802c11ad04ab57ddd55b19b575977bd1b7e432cbeec3348'
native=build/'frozen-libs';assets=build/'assets'
with zipfile.ZipFile(apk) as source:
    for name in source.namelist():
        if name.endswith('/'):continue
        if name.startswith('assets/'):target=assets/name[len('assets/'):]
        elif re.fullmatch(r'lib/arm64-v8a/[A-Za-z0-9_.+\-]+\.so',name):target=native/name[len('lib/'):]
        else:continue
        assert target.resolve().is_relative_to(build.resolve());data=source.read(name)
        if not target.is_file() or hashlib.sha256(target.read_bytes()).digest()!=hashlib.sha256(data).digest():target.parent.mkdir(parents=True,exist_ok=True);target.write_bytes(data)
assert len(list(native.rglob('*.so')))==20
library=build/'native/libspudzware_quest.so';assert library.is_file()
shutil.copy2(library,native/'arm64-v8a/libspudzware_quest.so')
extra=assets/'quest-home/enchanted_valley4111.rgba';extra.parent.mkdir(exist_ok=True)
shutil.copy2(root/'native/quest/src/main/assets/quest-home/enchanted_valley4111.rgba',extra)
# Quest keeps its exact proven ART Activity too; the phone-only 4041 hooks are
# deliberately excluded from this Quest build without editing the active source.
original=root/'Reports/mobile-loading4041/RuntimeGameActivity.before.java.txt'
expected=json.loads((root/'Reports/quest-legacy4108/START_BOUNDARY.json').read_text())['files']['native/shared/src/main/java/net/spudzware/nativecore/runtime/RuntimeGameActivity.java']
assert hashlib.sha256(original.read_bytes()).hexdigest()==expected
dest=build/'shared-runtime/net/spudzware/nativecore/runtime/RuntimeGameActivity.java';dest.parent.mkdir(parents=True,exist_ok=True);shutil.copy2(original,dest)
print('4110 runtime assets/19 game libraries frozen; original Quest ART Activity staged; scenery asset/library added.')
