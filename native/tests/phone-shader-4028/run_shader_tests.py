"""Compile the actual provider helpers; reproduce real-resource ESSL rejection offline."""
from pathlib import Path
import tarfile,importlib.util,os,subprocess,json,re
R=Path(__file__).resolve().parents[3];B=R/'Build/mobile-shader4028/host';D=R/'Reports/mobile-shader4028';B.mkdir(parents=True,exist_ok=True)
spec=importlib.util.spec_from_file_location('provider_patch',R/'scripts/mobile-shader4028/patch_provider.py');patch=importlib.util.module_from_spec(spec);spec.loader.exec_module(patch)
with tarfile.open(R/'native/third-party/runtime/mobileglues-source.tar.gz') as archive:
    item=next(x for x in archive if x.name.endswith('/gl/glsl/glsl_for_es.cpp'));original=archive.extractfile(item).read().decode('utf-8')
fixed=patch.patch_source(original)
def function(source,name):
    start=source.index('std::string '+name+'(');i=source.index('{',start)+1;depth=1
    while depth:
        if source[i]=='{':depth+=1
        if source[i]=='}':depth-=1
        i+=1
    return source[start:i]
msvc=Path('D:/SPUDZWARE/TOOLS/desktop-rust/msvc/VC/Tools/MSVC/14.44.35207');sdk=Path('D:/SPUDZWARE/TOOLS/desktop-rust/sdk');inc=sdk/'microsoft.windows.sdk.cpp/c/Include/10.0.26100.0';libs=sdk/'microsoft.windows.sdk.cpp.x64/c'
env=os.environ.copy();env['PATH']=str(msvc/'bin/Hostx64/x64')+os.pathsep+env['PATH'];env['INCLUDE']=';'.join(str(x) for x in [msvc/'include',inc/'ucrt',inc/'shared',inc/'um']);env['LIB']=';'.join(str(x) for x in [msvc/'lib/x64',libs/'ucrt/x64',libs/'um/x64'])
def compile(name,code):
    cpp=B/(name+'.cpp');exe=B/(name+'.exe');cpp.write_text(code,encoding='utf-8')
    p=subprocess.run([str(msvc/'bin/Hostx64/x64/cl.exe'),'/nologo','/std:c++17','/EHsc','/MT','/Od',str(cpp),'/Fo:'+str(B/(name+'.obj')),'/Fe:'+str(exe),'/link','/NODEFAULTLIB:OLDNAMES.lib'],env=env,cwd=B,capture_output=True,text=True)
    assert p.returncode==0,p.stdout+p.stderr
    return exe
head='#include <string>\n#include <regex>\n#include <vector>\n#include <cctype>\n#include <fstream>\n#include <iterator>\n#define MAJOR 2\n#define MINOR 0\n#define REVISION 0\n'
for name,source in [('original',original),('fixed',fixed)]:
    start=source.index('    std::string sha256_string(glsl_code);');end=source.index('    const char* cachedESSL',start)
    key='\nstd::string shader_cache_key(const char* glsl_code,unsigned essl_version){\n'+source[start:end]+'return sha256_string;\n}\n'
    helper=Path(R/'scripts/mobile-shader4028/fragment_output.cpp.inc').read_text() if name=='fixed' else ''
    transform='if(argc>3 && std::string(argv[3])=="frag") in=lower_fragment_output_copies(in);' if name=='fixed' else ''
    tail='\nint main(int argc,char**argv){std::ifstream f(argv[1]);std::string in((std::istreambuf_iterator<char>(f)),{});if(argc>3 && std::string(argv[3])=="key"){std::ofstream(argv[2])<<shader_cache_key(in.c_str(),320);return 0;}'+transform+'std::ofstream(argv[2])<<process_uniform_declarations(in);}\n'
    compile(name,head+helper+function(source,'process_uniform_declarations')+key+tail)
assert 'if (glsl_type == GL_FRAGMENT_SHADER) converted = lower_fragment_output_copies(converted);' in fixed
assert fixed.index('lower_fragment_output_copies(converted);') < fixed.index('converted = process_uniform_declarations(converted);')
def transform(name,text,stage='frag',variant='fixed'):
    src=B/(name+'.input');dest=B/(name+'.'+variant+'.'+stage+'.frag');src.write_text(text,encoding='utf-8');subprocess.check_call([str(B/(variant+'.exe')),str(src),str(dest),stage]);return dest
validator=Path('C:/Users/dmcgu/AppData/Local/Android/Sdk/emulator/lib64/vulkan/glslangValidator.exe')
def validate(path):
    p=subprocess.run([str(validator),'-S','frag',str(path)],capture_output=True,text=True);return {'exitCode':p.returncode,'log':p.stdout+p.stderr}
records=[];oracles=[]
for es in sorted((R/'Build/mobile-shader4028/game').glob('*.essl.frag')):
    text=es.read_text();before=validate(es);after=transform(es.stem,text);result=validate(after)
    assert before['exitCode']!=0 and 'variable indexing fragment shader output array' in before['log'],before
    assert result['exitCode']==0,result
    assert re.findall(r'layout\(location = \d+\) out[^;]+;',text)==re.findall(r'layout\(location = \d+\) out[^;]+;',after.read_text())
    # Compare only the replaced block: all unrelated math, branches, discard,
    # helper returns, locations and declarations must be byte-preserved.
    start=text.index('for (int attachmentIndex');brace=text.index('{',start);end=brace+1;depth=1
    while depth:
        if text[end]=='{':depth+=1
        if text[end]=='}':depth-=1
        end+=1
    corrected=after.read_text();assert corrected.startswith(text[:start]) and corrected.endswith(text[end:])
    if es.stem.startswith('position_color-'):
        count=int(re.search(r'out highp vec4 coeff\[(\d+)\]',text)[1]);copy=corrected[start:len(corrected)-len(text[end:])]
        # Execute original generated GLSL copy loop and actual transformed block
        # as C++ over varied coefficient values. This checks attachment/component
        # routing independently of whether a shader compiler accepts the syntax.
        code='#include <array>\n#include <cstring>\nint main(){for(int seed=0;seed<257;seed++){std::array<float,'+str(count*4)+'> coefficients;for(unsigned n=0;n<coefficients.size();n++)coefficients[n]=(int(n)*31-seed*7)*0.0125f;std::array<std::array<float,4>,'+str(count)+'> expected;{auto& coeff=expected;'+text[start:end]+'}std::array<std::array<float,4>,'+str(count)+'> actual;{auto& coeff=actual;'+copy+'}if(std::memcmp(expected.data(),actual.data(),sizeof(expected)))return 1;}return 0;}'
        oracle=compile('routing-'+str(count),code);subprocess.check_call([str(oracle)]);oracles.append({'attachments':count,'coefficientVectors':257,'bitExactOutput':True})
    records.append({'name':es.name,'originalFails':True,'fixedCompiles':True,'outsideCopyLoopByteIdentical':True})
assert len(records)==24
fixtures=[]
base=(R/'Build/mobile-shader4028/game/position_color-oit8.essl.frag').read_text()
for name,text in [('no-output-loop',base[:base.index('void addTransmittance')]),('mismatched-array-size',base.replace('vec4 coeff[2]','vec4 coeff[3]')),('side-effect',base.replace('coeff[attachmentIndex][i_1] =','sideEffect(); coeff[attachmentIndex][i_1] =')),('break-in-loop',base.replace('coeff[attachmentIndex][i_1] =','break; coeff[attachmentIndex][i_1] =')),('no-explicit-location',base.replace('layout(location = 0) out','out')),('private-array',base.replace('layout(location = 0) out highp vec4 coeff','highp vec4 coeff')),('different-coefficient-size',base.replace('float coefficients[8]','float coefficients[9]'))]:
    assert transform('unchanged-'+name,text).read_text()==text,name;fixtures.append(name)
assert transform('vertex-stage',base,'vert').read_text()==base;fixtures.append('vertex-stage-unchanged')
for name,text in [('renamed-loop-variables',base.replace('attachmentIndex','target').replace('i_1','component')),('two-output-copies',base.replace('void executeAlphaOnlyPhase',base[base.index('void addTransmittance'):base.index('void executeAlphaOnlyPhase')].replace('addTransmittance','anotherCopy')+'void executeAlphaOnlyPhase'))]:
    out=transform(name,text);assert validate(out)['exitCode']==0,name;fixtures.append(name)
prefix='#version 320 es\nprecision highp float;\nprecision highp int;\nlayout(std140) uniform _uniform_00_01 { int UseRgss; } _uniform_instance_00_01;\nlayout(location=0) out vec4 color;\n'
uniforms=[]
for suffix in ['== 1','!= 1']:
    text=prefix+'void main(){color=(_uniform_instance_00_01.UseRgss '+suffix+' ? vec4(1) : vec4(0));}\n'
    old=validate(transform('uniform-'+suffix[:2],text,variant='original'));new=validate(transform('uniform-'+suffix[:2],text));assert old['exitCode']!=0 and new['exitCode']==0;uniforms.append({'expression':suffix,'originalFailsFixedPasses':True})
keys={v:transform('cache',base,'key',v).read_text() for v in ['original','fixed']}
assert keys['fixed']==keys['original']+'\n//spudzware-uniform-token-v1\n//spudzware-fragment-output-copy-v1'
record={'gameResourceCases':records,'numericRoutingOracles':oracles,'guardCases':fixtures,'uniformCases':uniforms,'cacheNamespaceIsolated':True,'oldCacheDataNotDeleted':True,'completeCapturedPhoneShaders':False,'allPassed':True,'phoneGameplayVerified':False}
(D/'SHADER_HOST_TESTS.json').write_text(json.dumps(record,indent=2),encoding='utf-8');print(json.dumps({k:(len(v) if isinstance(v,list) else v) for k,v in record.items()},indent=2))
