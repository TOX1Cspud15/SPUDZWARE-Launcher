from pathlib import Path
import ast,sys
R=Path(__file__).resolve().parents[2]
private=Path('C:/Users/dmcgu/Documents/Codex/2026-10-17/files-mentioned-by-the-user-spudzware/work/run_gradle.py')
sys.argv=[str(private),'--init-script',str(R/'scripts/quest-grip4107/native-staging.gradle'),*sys.argv[1:],'--stacktrace','-PspudzwareQuestReleaseUi=true','-PspudzwareVisualTests=true','-PspudzwareQuestNativeDiagnostics=true','-PspudzwareQuestTaskIdentityTest=true','-PspudzwareQuestHeapTagging=off','-PspudzwareQuestRuntimeHost=true','-PspudzwareQuestRuntimeHostDefault=true','-PspudzwareQuestArm64Only=true','-Dorg.gradle.jvmargs=-Xmx640m -XX:MaxMetaspaceSize=256m -XX:ActiveProcessorCount=2 -Dfile.encoding=UTF-8']
tree=ast.parse(private.read_text(),str(private));changed=0
for n in tree.body:
 if isinstance(n,ast.Assign) and any(isinstance(t,ast.Name) and t.id=='ROOT' for t in n.targets):
  if isinstance(n.value,ast.Call):n.value.args[0]=ast.Constant(str(R/'native'))
  else:n.value=ast.Constant(str(R/'native'))
  changed+=1
assert changed==1;ast.fix_missing_locations(tree);exec(compile(tree,str(private),'exec'),{'__file__':str(private),'__name__':'__main__'})
