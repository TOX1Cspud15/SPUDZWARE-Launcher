"""Static consumer/JNI ABI checks. These do not execute Android or certify VR."""
import argparse, hashlib, io, json, struct, subprocess, zipfile
from pathlib import Path

def class_info(data):
    p = 8
    def u1():
        nonlocal p
        n=data[p];p+=1;return n
    def u2():
        nonlocal p
        n=struct.unpack_from('>H',data,p)[0];p+=2;return n
    def u4():
        nonlocal p
        n=struct.unpack_from('>I',data,p)[0];p+=4;return n
    cp=[None]*u2();i=1
    while i<len(cp):
        tag=u1()
        if tag==1:
            n=u2();cp[i]=(tag,data[p:p+n].decode('utf-8',errors='replace'));p+=n
        elif tag in (3,4):p+=4
        elif tag in (5,6):p+=8;i+=1
        elif tag in (7,8,16,19,20):cp[i]=(tag,u2())
        elif tag in (9,10,11,12,17,18):cp[i]=(tag,u2(),u2())
        elif tag==15:p+=3
        else:raise ValueError('Unknown class constant '+str(tag))
        i+=1
    def utf(n):return cp[n][1]
    def clazz(n):return utf(cp[n][1]) if n else None
    access=u2();name=clazz(u2());parent=clazz(u2());interfaces=[clazz(u2()) for _ in range(u2())]
    fields={};methods={}
    for target in (fields,methods):
        for _ in range(u2()):
            flags=u2();member=utf(u2());desc=utf(u2());target[(member,desc)]=flags
            for _ in range(u2()):u2();size=u4();p+=size
    refs=[]
    for entry in cp:
        if entry and entry[0] in (9,10,11):
            owner=clazz(entry[1]);pair=cp[entry[2]];refs.append((entry[0],owner,utf(pair[1]),utf(pair[2])))
    return dict(name=name,parent=parent,interfaces=interfaces,fields=fields,methods=methods,refs=refs)

def classes(path):
    with zipfile.ZipFile(path) as z:
        return {c['name']:c for n in z.namelist() if n.endswith('.class') and not n.endswith('module-info.class') and (c:=class_info(z.read(n)))}

def contains(universe,owner,name,desc,field=False,seen=None):
    seen=set() if seen is None else seen
    if owner in seen or owner not in universe:return False
    seen.add(owner);c=universe[owner]
    if (name,desc) in c['fields' if field else 'methods']:return True
    if name=='<init>':return False
    return any(contains(universe,s,name,desc,field,seen) for s in [c['parent'],*c['interfaces']] if s)

def mangle(s):
    return ''.join('_1' if c=='_' else '_2' if c==';' else '_3' if c=='[' else '_' if c=='/' else c if c.isascii() and c.isalnum() else '_0'+format(ord(c),'04x') for c in s)

def run():
    parser=argparse.ArgumentParser();parser.add_argument('--bindings',required=True);parser.add_argument('--consumer',action='append',required=True);parser.add_argument('--java-base',required=True);parser.add_argument('--nm',required=True);parser.add_argument('--dispatcher',required=True);parser.add_argument('--report',required=True);args=parser.parse_args()
    bindings=classes(args.bindings);universe={**classes(args.java_base),**bindings};consumers=[];missing=[];total=0
    # Vivecraft supplies the OpenXR Android structs and generic Java bindings as
    # nested jars. The managed client bindings retain priority on the classpath.
    for path in args.consumer:
        with zipfile.ZipFile(path) as z:
            for n in z.namelist():
                if n.startswith('META-INF/jars/') and n.endswith('.jar') and ('lwjgl-' in n or 'questcraft-android-openxr' in n):
                    for name,c in classes(io.BytesIO(z.read(n))).items():universe.setdefault(name,c)
    for path in [args.bindings,*args.consumer]:
        table=classes(path);count=0
        for c in table.values():
            for kind,owner,name,desc in c['refs']:
                if not owner.startswith('org/lwjgl/'):continue
                count+=1
                if not contains(universe,owner,name,desc,kind==9):missing.append(dict(consumer=Path(path).name,fromClass=c['name'],owner=owner,name=name,descriptor=desc))
        total+=count;consumers.append(dict(file=Path(path).name,sha256=hashlib.sha256(Path(path).read_bytes()).hexdigest(),references=count))
    output=subprocess.run([args.nm,'-D','--defined-only',args.dispatcher],check=True,capture_output=True,text=True).stdout;symbols={line.split()[-1] for line in output.splitlines() if line.strip()};jni=bindings['org/lwjgl/system/JNI'];missing_jni=[];checked=0
    for (name,desc),flags in jni['methods'].items():
        if not flags&0x100:continue
        checked+=1;stem='Java_org_lwjgl_system_JNI_'+mangle(name);long_name=stem+'__'+mangle(desc[1:desc.index(')')])
        if stem not in symbols and long_name not in symbols:missing_jni.append(dict(name=name,descriptor=desc,symbol=long_name))
    report=dict(scope='Static class member and compiled JNI symbol checks; no Android native execution or VR acceptance.',bindingsSha256=hashlib.sha256(Path(args.bindings).read_bytes()).hexdigest(),bindingClasses=len(bindings),consumers=consumers,lwjglReferences=total,missingConsumerMembers=missing,dispatchMethods=checked,missingDispatchSymbols=missing_jni,passed=not missing and not missing_jni)
    dest=Path(args.report);dest.parent.mkdir(parents=True,exist_ok=True);dest.write_text(json.dumps(report,indent=2)+'\n');print(json.dumps({k:report[k] for k in ('passed','bindingClasses','lwjglReferences','dispatchMethods')}));print('Missing members:',len(missing),'missing JNI:',len(missing_jni))
    if not report['passed']:raise SystemExit(1)

if __name__=='__main__':run()
