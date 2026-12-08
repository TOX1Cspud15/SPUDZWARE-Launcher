"""Use the existing signing environment, build tools and serial Gradle workflow."""
from pathlib import Path
import ast,sys
R=Path('D:/SPUDZWARE/New');B=R/'Build/quest-fresh4138'
runner=Path(r'C:\Users\dmcgu\Documents\Codex\2026-10-17\files-mentioned-by-the-user-spudzware\work\run_gradle.py')
tree=ast.parse(runner.read_text(encoding='utf-8'),str(runner))
for node in tree.body:
 if isinstance(node,ast.Assign):
  if any(isinstance(t,ast.Name) and t.id=='ROOT' for t in node.targets):node.value=ast.Call(func=ast.Attribute(value=ast.Name(id='pathlib',ctx=ast.Load()),attr='Path',ctx=ast.Load()),args=[ast.Constant(str(R/'native'))],keywords=[])
  if any(isinstance(t,ast.Name) and t.id=='WORK' for t in node.targets):node.value=ast.Call(func=ast.Attribute(value=ast.Name(id='pathlib',ctx=ast.Load()),attr='Path',ctx=ast.Load()),args=[ast.Constant(str(R/'Reports/quest-fresh-install4138'))],keywords=[])
flags=['-PspudzwareQuestReleaseUi=true','-PspudzwareQuestNativeDiagnostics=true','-PspudzwareQuestTaskIdentityTest=true','-PspudzwareQuestHeapTagging=off','-PspudzwareQuestRuntimeHost=true','-PspudzwareQuestRuntimeHostDefault=true','-PspudzwareQuestArm64Only=true','-PspudzwareVisualTests=true']
tasks=sys.argv[1:] or [':quest:testReleaseUnitTest','--tests','*QuestSurfaceHandoff4137Test']
sys.argv=[str(runner),'--offline','--init-script',str(B/'staging.gradle'),*tasks,*flags,'-Dorg.gradle.jvmargs=-Xmx768m -XX:MaxMetaspaceSize=384m -XX:ActiveProcessorCount=2 -XX:+UseSerialGC -XX:ReservedCodeCacheSize=64m -Dfile.encoding=UTF-8']
ast.fix_missing_locations(tree);exec(compile(tree,str(runner),'exec'),{'__name__':'__main__','__file__':str(runner)})
