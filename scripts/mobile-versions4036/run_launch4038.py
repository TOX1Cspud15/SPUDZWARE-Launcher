"""Same bounded single-worker build/checks as4037, with the new mapping regression suite."""
from pathlib import Path
import ast
original=Path(__file__).with_name('run_runtime4037.py')
tree=ast.parse(original.read_text())
class Candidate(ast.NodeTransformer):
    def visit_Constant(self,node):
        if node.value=='Reports/mobile-runtime4037':node.value='Reports/mobile-launch4038'
        if node.value=='Phone4037 build and tests exit':node.value='Phone4038 build and tests exit'
        return node
    def visit_Assign(self,node):
        self.generic_visit(node)
        if any(isinstance(t,ast.Name) and t.id=='android' for t in node.targets):
            node.value.elts.append(ast.Constant('net.spudzware.nativecore.runtime.PhonePlatformMappings4038Test'))
        return node
tree=Candidate().visit(tree);ast.fix_missing_locations(tree)
exec(compile(tree,str(original),'exec'),{'__file__':str(original),'__name__':'__main__'})
