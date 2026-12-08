"""Narrow phone SDL adaptation of the pinned LGPL shader translator source."""
from pathlib import Path
import importlib.util
R=Path(__file__).resolve().parents[2]
uniform_path=Path(__file__).with_name('patch_uniform.py')
if not uniform_path.is_file():uniform_path=R/'scripts/quest-shader4089/patch_uniform.py'
spec=importlib.util.spec_from_file_location('uniform_patch',uniform_path)
uniform=importlib.util.module_from_spec(spec);spec.loader.exec_module(uniform)
def patch_source(original):
    source=uniform.patch_source(original)
    anchor='std::string GLSLtoGLSLES(const char* glsl_code,'
    assert source.count(anchor)==1
    helper=Path(__file__).with_name('fragment_output.cpp.inc').read_text(encoding='utf-8')
    source=source.replace(anchor,helper+'\n'+anchor)
    anchor='    sha256_string += "\\n//spudzware-uniform-token-v1";'
    assert source.count(anchor)==1
    source=source.replace(anchor,anchor+'\n    sha256_string += "\\n//spudzware-fragment-output-copy-v1";')
    anchor='        converted = process_uniform_declarations(converted);'
    assert source.count(anchor)==1
    return source.replace(anchor,'        if (glsl_type == GL_FRAGMENT_SHADER) converted = lower_fragment_output_copies(converted);\n'+anchor)

if __name__=='__main__':
    import sys
    p=Path(sys.argv[1]);p.write_text(patch_source(p.read_text(encoding='utf-8')),encoding='utf-8')
