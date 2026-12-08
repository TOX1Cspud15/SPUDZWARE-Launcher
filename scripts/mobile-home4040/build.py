"""Use the existing private signing helper without copying or printing credentials."""
from pathlib import Path
import ast,sys,zipfile,hashlib
root=Path(__file__).resolve().parents[2]
baseline=root/'Output/SPUDZWARE-ANDROID-4039-CONTENT-MANAGER-SIGNED.apk'
with baseline.open('rb') as source:assert hashlib.file_digest(source,'sha256').hexdigest()=='26ab788783ca00db05c3281fc77437b1b4408a33dfa7d76e59e1b84839834d53'
assets=root/'Build/mobile-content4039/baseline-assets'
with zipfile.ZipFile(baseline) as apk:
    for name in apk.namelist():
        if not name.startswith('assets/') or name.endswith('/'):continue
        target=assets/name[len('assets/'):]
        assert target.resolve().is_relative_to(assets.resolve())
        data=apk.read(name)
        if not target.is_file() or hashlib.sha256(target.read_bytes()).digest()!=hashlib.sha256(data).digest():
            target.parent.mkdir(parents=True,exist_ok=True);target.write_bytes(data)
helper=Path('C:/Users/dmcgu/Documents/Codex/2026-10-17/files-mentioned-by-the-user-spudzware/work/run_gradle.py')
tree=ast.parse(helper.read_text(encoding='utf-8'),str(helper))
changed=0
for node in tree.body:
    if isinstance(node,ast.Assign) and any(isinstance(t,ast.Name) and t.id=='ROOT' for t in node.targets):
        if isinstance(node.value,ast.Call):node.value.args[0]=ast.Constant(str(root/'native'))
        else:node.value=ast.Constant(str(root/'native'))
        changed+=1
assert changed==1
class PhoneSigning(ast.NodeTransformer):
    def visit_Constant(self,node):
        if isinstance(node.value,str) and node.value.startswith('SPUDZWARE_QUEST_') and node.value[len('SPUDZWARE_QUEST_'):] in {'KEYSTORE','KEYSTORE_PASSWORD','KEY_ALIAS','KEY_PASSWORD','CERT_SHA256'}:
            return ast.copy_location(ast.Constant(node.value.replace('SPUDZWARE_QUEST_','SPUDZWARE_ANDROID_',1)),node)
        return node
tree=PhoneSigning().visit(tree);ast.fix_missing_locations(tree)
tasks=sys.argv[1:] or [':android:testReleaseUnitTest','--tests','net.spudzware.launcher.mobile.PhoneHome4040Test']
sys.argv=[str(__file__),'--init-script',str(root/'scripts/mobile-home4040/phone-staging.gradle')]+tasks+[
    '--stacktrace','-PspudzwareVisualTests=true',
    '-PspudzwareQuestArm64Only=false','-PspudzwareQuestNativeDiagnostics=false','-PspudzwareQuestHeapTagging=on',
    '-Dorg.gradle.jvmargs=-Xmx640m -XX:MaxMetaspaceSize=256m -XX:ActiveProcessorCount=2 -Dfile.encoding=UTF-8']
exec(compile(tree,str(helper),'exec'),{'__file__':str(helper),'__name__':'__main__'})
