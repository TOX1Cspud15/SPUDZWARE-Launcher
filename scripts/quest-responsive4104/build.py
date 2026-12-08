"""Use the existing signing setup privately; only the launcher home stage differs."""
from pathlib import Path
import ast,sys
R=Path(__file__).resolve().parents[2]
private=Path('C:/Users/dmcgu/Documents/Codex/2026-10-17/files-mentioned-by-the-user-spudzware/work/run_gradle.py')
tasks=sys.argv[1:]
sys.argv=[str(private),'--init-script',str(R/'scripts/quest-responsive4104/native-staging.gradle'),*tasks,'--stacktrace',
 '-PspudzwareQuestReleaseUi=true','-PspudzwareVisualTests=true','-PspudzwareQuestNativeDiagnostics=true',
 '-PspudzwareQuestTaskIdentityTest=true','-PspudzwareQuestHeapTagging=off','-PspudzwareQuestRuntimeHost=true',
 '-PspudzwareQuestRuntimeHostDefault=true','-PspudzwareQuestArm64Only=true',
 '-Dorg.gradle.jvmargs=-Xmx640m -XX:MaxMetaspaceSize=256m -XX:ActiveProcessorCount=2 -Dfile.encoding=UTF-8']
tree=ast.parse(private.read_text(),str(private));changed=0
for node in tree.body:
 if isinstance(node,ast.Assign) and any(isinstance(t,ast.Name) and t.id=='ROOT' for t in node.targets):
  if isinstance(node.value,ast.Call):node.value.args[0]=ast.Constant(str(R/'native'))
  else:node.value=ast.Constant(str(R/'native'))
  changed+=1
assert changed==1;ast.fix_missing_locations(tree)
exec(compile(tree,str(private),'exec'),{'__file__':str(private),'__name__':'__main__'})
