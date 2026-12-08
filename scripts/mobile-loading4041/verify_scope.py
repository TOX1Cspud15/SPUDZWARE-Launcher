"""Assert that runtime edits consist solely of optional phone presentation hooks."""
from pathlib import Path
import hashlib,json
root=Path(__file__).resolve().parents[2]
report=root/'Reports/mobile-loading4041'
source=(root/'native/shared/src/main/java/net/spudzware/nativecore/runtime/RuntimeGameActivity.java').read_bytes().decode('utf-8')
hooks=[
 ('    private RuntimeLoadingPresentation phoneLoading;\r\n',''),
 ('        if(!quest)phoneLoading=RuntimeLoadingPresentation.phone(this,root,status,instance,false);\r\n',''),
 ('if(phoneLoading!=null)phoneLoading.gameFrame();',''),
 ('if(phoneLoading!=null)phoneLoading.failed();',''),
 ('if(phoneLoading!=null)phoneLoading.close();','')]
for hook,replacement in hooks:
    assert source.count(hook)==1,hook
    source=source.replace(hook,replacement,1)
assert source.encode('utf-8')==(report/'RuntimeGameActivity.before.java.txt').read_bytes(), 'Non-presentation runtime change'
pins=json.loads((report/'PRESERVED.json').read_text(encoding='utf-8'))
for name,expected in pins.items():
    with (root/name).open('rb') as stream:actual=hashlib.file_digest(stream,'sha256').hexdigest()
    assert expected==actual,'Protected file changed: '+name
record={'optionalPresentationHooks':5,'allOtherRuntimeActivityBytesUnchanged':True,
        'protectedFilesUnchanged':len(pins),'nativeGraphicsAndSdlSourcesUnchanged':True,
        'phonePlayAuthValidationAndInputSourcesUnchanged':True,'questSourcesAndArtifactsUnchanged':True}
(report/'SCOPE-VERIFICATION.json').write_text(json.dumps(record,indent=2)+'\n',encoding='utf-8')
print(json.dumps(record))
