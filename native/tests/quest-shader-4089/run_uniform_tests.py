"""Compile the actual original/patched processor and validate reduced shader expressions offline."""
from pathlib import Path
import tarfile,os,subprocess,json,importlib.util
R=Path(__file__).resolve().parents[3];B=R/'Build/shader-token4089/host';D=R/'Reports/shader-token4089';B.mkdir(parents=True,exist_ok=True);D.mkdir(exist_ok=True)
spec=importlib.util.spec_from_file_location('patch_uniform',R/'scripts/quest-shader4089/patch_uniform.py');module=importlib.util.module_from_spec(spec);spec.loader.exec_module(module)
with tarfile.open(R/'native/third-party/runtime/mobileglues-source.tar.gz') as archive:
    item=next(x for x in archive if x.name.endswith('/gl/glsl/glsl_for_es.cpp'));original=archive.extractfile(item).read().decode('utf-8')
def function(source):
    start=source.index('std::string process_uniform_declarations(');begin=source.index('{',start);depth=1;i=begin+1
    while depth:
        if source[i]=='{':depth+=1
        if source[i]=='}':depth-=1
        i+=1
    return source[start:i]
msvc=Path('D:/SPUDZWARE/TOOLS/desktop-rust/msvc/VC/Tools/MSVC/14.44.35207');sdk=Path('D:/SPUDZWARE/TOOLS/desktop-rust/sdk');inc=sdk/'microsoft.windows.sdk.cpp/c/Include/10.0.26100.0';libs=sdk/'microsoft.windows.sdk.cpp.x64/c';env=os.environ.copy();env['PATH']=str(msvc/'bin/Hostx64/x64')+os.pathsep+env['PATH'];env['INCLUDE']=';'.join(str(x) for x in [msvc/'include',inc/'ucrt',inc/'shared',inc/'um']);env['LIB']=';'.join(str(x) for x in [msvc/'lib/x64',libs/'ucrt/x64',libs/'um/x64'])
head='#include <string>\n#include <vector>\n#include <cctype>\n#include <fstream>\n#include <iterator>\n'
tail='\nint main(int argc,char**argv){std::ifstream f(argv[1]);std::string in((std::istreambuf_iterator<char>(f)),{});std::ofstream(argv[2])<<(argc>3?shader_cache_key(in.c_str(),320):process_uniform_declarations(in));}\n'
for name,source in [('original',original),('fixed',module.patch_source(original))]:
    start=source.index('    std::string sha256_string(glsl_code);');end=source.index('    const char* cachedESSL',start)
    key_function='\nstd::string shader_cache_key(const char* glsl_code,unsigned essl_version){\n'+source[start:end]+'return sha256_string;\n}\n'
    cpp=B/(name+'.cpp');cpp.write_text(head+'#define MAJOR 2\n#define MINOR 0\n#define REVISION 0\n'+function(source)+key_function+tail,encoding='utf-8');exe=B/(name+'.exe')
    p=subprocess.run([str(msvc/'bin/Hostx64/x64/cl.exe'),'/nologo','/std:c++17','/EHsc','/MT','/Od',str(cpp),'/Fo:'+str(B/(name+'.obj')),'/Fe:'+str(exe),'/link','/NODEFAULTLIB:OLDNAMES.lib'],env=env,cwd=B,capture_output=True,text=True);assert p.returncode==0,p.stdout+p.stderr
cases=[]
prefix='#version 320 es\nprecision highp float;\nprecision highp int;\nlayout(std140) uniform _uniform_00_01 { int UseRgss; } _uniform_instance_00_01;\nlayout(location=0) out vec4 color;\n'
for name,expression in [('terrain-equality','_uniform_instance_00_01.UseRgss == 1'),('terrain-inequality','_uniform_instance_00_01.UseRgss != 1'),('terrain-second-binding','_uniform_instance_00_00.UseRgss == 1')]:
    text=prefix+'void main(){ color = ('+expression+' ? vec4(1.0) : vec4(0.0)); }\n'
    if 'second-binding' in name:text=text.replace('_00_01','_00_00')
    cases.append((name,text,text,True))
for name,text,expected in [('ordinary','uniform vec4 Color;','uniform vec4 Color;'),('initializer','uniform vec4 Color = vec4(1.0);','uniform vec4 Color;'),('precision-first','uniform highp vec4 Color = vec4(1.0);','uniform highp vec4 Color;'),('precision-after-type','uniform vec4 highp Color = vec4(1.0);','uniform highp vec4 Color;'),('prefix-token','float uniformScale = 2.0;','float uniformScale = 2.0;'),('suffix-token','float custom_uniform = 2.0;','float custom_uniform = 2.0;'),('embedded-token','float custom_uniform_value = 2.0;','float custom_uniform_value = 2.0;'),('empty','', ''),('keyword-at-end','uniform','uniform')]:cases.append((name,text,expected,False))
validator=Path(os.environ.get('LOCALAPPDATA','C:/Users/dmcgu/AppData/Local'))/'Android/Sdk/emulator/lib64/vulkan/glslangValidator.exe';records=[]
for name,text,expected,shader in cases:
    src=B/(name+'.input');src.write_text(text,encoding='utf-8');outputs={};valid={}
    for variant in ['original','fixed']:
        output=B/(name+'.'+variant+'.frag');subprocess.check_call([str(B/(variant+'.exe')),str(src),str(output)]);outputs[variant]=output.read_text(encoding='utf-8');
        if shader:
            p=subprocess.run([str(validator),'-S','frag',str(output)],capture_output=True,text=True,encoding='utf-8',errors='replace');valid[variant]={'exitCode':p.returncode,'log':p.stdout+p.stderr}
    assert outputs['fixed']==expected,(name,outputs['fixed'],expected)
    if shader:assert valid['original']['exitCode']!=0 and valid['fixed']['exitCode']==0,(name,valid)
    records.append({'name':name,'fixedExpectedOutput':True,'shaderValidation':valid,'originalOutput':outputs['original'],'fixedOutput':outputs['fixed']})
keys={}
for variant in ['original','fixed']:
    path=B/(variant+'.cache-key');subprocess.check_call([str(B/(variant+'.exe')),str(B/'terrain-equality.input'),str(path),'key']);keys[variant]=path.read_text(encoding='utf-8')
assert keys['fixed']==keys['original']+'\n//spudzware-uniform-token-v1'
old_cache={keys['original']:'broken persisted ESSL'};assert keys['fixed'] not in old_cache
old_cache[keys['fixed']]='corrected ESSL';assert old_cache[keys['original']]=='broken persisted ESSL' and old_cache[keys['fixed']]=='corrected ESSL'
(D/'UNIFORM_HOST_TESTS.json').write_text(json.dumps({'cases':len(cases),'failures':0,'sourceFunction':'actual bundled MobileGlues processor and actual pre-cache key expression','cacheNamespaceCase':{'distinctFromOriginal':True,'oldDataPreserved':True,'cachedBrokenOutputCannotHitNewKey':True},'reducedShadersNotCompleteCapturedDeviceShaders':True,'tests':records},indent=2),encoding='utf-8');print(json.dumps({'cases':len(cases),'failures':0,'originalFailFixedPassShaderCases':3,'cacheNamespaceCasePassed':True},indent=2))
