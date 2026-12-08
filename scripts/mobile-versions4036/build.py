"""Phone4029 baseline plus the shared loader corrections; private signing stays in memory."""
from pathlib import Path
import ast,sys
r=Path('D:/SPUDZWARE/New');tasks=sys.argv[1:] or [':shared:testReleaseUnitTest','--tests','net.spudzware.nativecore.runtime.MultiLoaderReadinessTest','--tests','net.spudzware.nativecore.runtime.MultiLoaderResolverTest','--tests','net.spudzware.nativecore.runtime.MinecraftLaunchArgumentsTest','--tests','net.spudzware.nativecore.runtime.LoaderProcessorJvmArgumentsTest',':android:testDebugUnitTest','--tests','net.spudzware.nativecore.runtime.PhoneControlsTest','--tests','net.spudzware.nativecore.runtime.PhoneSdlInputModeTest','--tests','net.spudzware.launcher.mobile.PhonePlayPreparationTest']
sys.argv=[str(Path(__file__)), '--init-script',str(r/'scripts/mobile-versions4036/phone-staging.gradle')]+tasks+['--stacktrace','-PspudzwareQuestArm64Only=false','-PspudzwareQuestNativeDiagnostics=false','-PspudzwareQuestHeapTagging=on','-PspudzwareVisualTests=true','-Dorg.gradle.jvmargs=-Xmx640m -XX:MaxMetaspaceSize=256m -XX:ActiveProcessorCount=2 -Dfile.encoding=UTF-8']
original=Path('C:/Users/dmcgu/Documents/Codex/2026-10-17/files-mentioned-by-the-user-spudzware/work/run_gradle.py');tree=ast.parse(original.read_text(),str(original));changed=0
for node in tree.body:
 if isinstance(node,ast.Assign) and any(isinstance(t,ast.Name) and t.id=='ROOT' for t in node.targets):
  if isinstance(node.value,ast.Call):node.value.args[0]=ast.Constant(str(r/'native'))
  else:node.value=ast.Constant(str(r/'native'))
  changed+=1
assert changed==1
class PhoneSigningNames(ast.NodeTransformer):
 def visit_Constant(self,node):
  if isinstance(node.value,str) and node.value.startswith('SPUDZWARE_QUEST_') and node.value[len('SPUDZWARE_QUEST_'):] in {'KEYSTORE','KEYSTORE_PASSWORD','KEY_ALIAS','KEY_PASSWORD','CERT_SHA256'}:
   return ast.copy_location(ast.Constant(node.value.replace('SPUDZWARE_QUEST_','SPUDZWARE_ANDROID_',1)),node)
  return node
tree=PhoneSigningNames().visit(tree)
ast.fix_missing_locations(tree);exec(compile(tree,str(original),'exec'),{'__file__':str(original),'__name__':'__main__'})

