"""Serial release/test runner; freezes the installed 4043 game components."""
from pathlib import Path
import ast,hashlib,json,shutil,sys,zipfile
ROOT=Path(__file__).resolve().parents[2]
REPORT=ROOT/'Reports/mobile-startup4044-pc116'
BUILD=ROOT/'Build/mobile-startup4044'
BUILD.mkdir(parents=True,exist_ok=True)
base=ROOT/'Output/Mobile-4043/SPUDZWARE Launcher Mobile.apk'
expected='4ea52c359c57da99d0ded71c632e5e70f68803c9e54bc84556199272c081dd90'
assert hashlib.sha256(base.read_bytes()).hexdigest()==expected
assert shutil.disk_usage(ROOT).free>3*1024**3
assets=BUILD/'baseline-assets'
with zipfile.ZipFile(base) as z:
    for n in z.namelist():
        if n.startswith('assets/') and not n.endswith('/'):
            t=assets/n[7:];assert t.resolve().is_relative_to(assets.resolve());data=z.read(n)
            if not t.is_file() or t.read_bytes()!=data:t.parent.mkdir(parents=True,exist_ok=True);t.write_bytes(data)
source=(ROOT/'scripts/mobile-loading4041/phone-staging.gradle').read_text()
source=source.replace('D:/SPUDZWARE/New/Output/SPUDZWARE-ANDROID-4040-PURPLE-HOME-SIGNED.apk',base.as_posix()).replace('acb685902b06961e17d4f537ef431fb9eae847339ccde0b437e86172639fd0db',expected)
source=source.replace('D:/SPUDZWARE/New/Build/mobile-loading4041/baseline-assets',assets.as_posix()).replace('Reports/mobile-loading4041/screenshots','Reports/mobile-startup4044-pc116/screenshots')
source=source.replace("if(p.name=='android')p.android.sourceSets.main.assets.setSrcDirs([])","if(p.name=='android')p.android.sourceSets.main.assets.setSrcDirs([p.file('src/main/assets')])")
init=BUILD/'staging.gradle';init.write_text(source,encoding='utf-8')
private=Path('C:/Users/dmcgu/Documents/Codex/2026-10-17/files-mentioned-by-the-user-spudzware/work/run_gradle.py')
tree=ast.parse(private.read_text(encoding='utf-8'),str(private));changed=0
for node in tree.body:
    if isinstance(node,ast.Assign) and any(isinstance(t,ast.Name) and t.id=='ROOT' for t in node.targets):
        if isinstance(node.value,ast.Call):node.value.args[0]=ast.Constant(str(ROOT/'native'))
        else:node.value=ast.Constant(str(ROOT/'native'))
        changed+=1
assert changed==1
class PhoneSigning(ast.NodeTransformer):
    def visit_Constant(self,node):
        if isinstance(node.value,str) and node.value.startswith('SPUDZWARE_QUEST_') and node.value[len('SPUDZWARE_QUEST_'):] in {'KEYSTORE','KEYSTORE_PASSWORD','KEY_ALIAS','KEY_PASSWORD','CERT_SHA256'}:
            return ast.copy_location(ast.Constant(node.value.replace('SPUDZWARE_QUEST_','SPUDZWARE_ANDROID_',1)),node)
        return node
tree=PhoneSigning().visit(tree);ast.fix_missing_locations(tree)
sys.argv=[str(private),'--init-script',str(init),*sys.argv[1:],'--stacktrace','-PspudzwareVisualTests=true','-PspudzwareQuestArm64Only=false','-PspudzwareQuestNativeDiagnostics=false','-PspudzwareQuestHeapTagging=on','-Dorg.gradle.jvmargs=-Xmx640m -XX:MaxMetaspaceSize=256m -XX:ActiveProcessorCount=2 -Dfile.encoding=UTF-8']
exec(compile(tree,str(private),'exec'),{'__file__':str(private),'__name__':'__main__'})
