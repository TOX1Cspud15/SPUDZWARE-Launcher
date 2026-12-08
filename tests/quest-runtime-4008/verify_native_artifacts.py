"""Inspect the actual final APKs. Every subprocess has a deadline; no device claims."""
import hashlib,json,os,struct,subprocess,sys,zipfile,re
from pathlib import Path

root=Path(__file__).resolve().parents[2]
evidence=Path(__file__).resolve().parent
sdk=Path(sys.argv[1]);deliverables=Path(sys.argv[2])
env=os.environ.copy();env['JAVA_HOME']='/usr/lib/jvm/java-17-openjdk-amd64'
report=[]
for platform,package in [('Android','net.spudzware.launcher.mobile'),('Quest','net.spudzware.launcher.quest')]:
    apk=deliverables/f'SPUDZWARE-{platform}-debug.apk'
    row={'platform':platform,'file':apk.name,'bytes':apk.stat().st_size,'sha256':hashlib.sha256(apk.read_bytes()).hexdigest()}
    for name,args in [('badging',['aapt2','dump','badging',str(apk)]),('manifest',['aapt2','dump','xmltree',str(apk),'--file','AndroidManifest.xml']),('signature',['apksigner','verify','--verbose','--print-certs',str(apk)])]:
        result=subprocess.run([str(sdk/'build-tools/35.0.0'/args[0])]+args[1:],env=env,text=True,stdout=subprocess.PIPE,stderr=subprocess.STDOUT,timeout=30,check=True)
        (evidence/f'{platform.lower()}-{name}-final.txt').write_text(result.stdout)
        if name=='badging':assert f"package: name='{package}'" in result.stdout and "versionCode='4008'" in result.stdout and "versionName='0.4.3-quest-dev8'" in result.stdout
        if name=='signature':row['certificateSha256']=re.search(r'certificate SHA-256 digest: ([a-f0-9]+)',result.stdout).group(1);assert 'Verified using v2 scheme' in result.stdout
        if name=='manifest':row['hasHostingService']='LocalHostingService' in result.stdout;row['hasVRCategory']='com.oculus.intent.category.VR' in result.stdout
    with zipfile.ZipFile(apk) as z:
        assert z.testzip() is None
        names=z.namelist();row['nativeLibraries']=[x for x in names if x.startswith('lib/')]
        dex=b''.join(z.read(x) for x in names if re.fullmatch(r'classes\d*\.dex',x))
        assert b'bc47c2df-bfa1-4ae4-8968-51e5a424ac21' in dex and b'https://api.spudzware.net' in dex and b'consumers' in dex
        row['bundledProductionConfiguration']=True
        profiles=json.loads(z.read('assets/quest-vr-profiles.json'));assert profiles['revision']=='4008-2026-10-10' and all(p['status']!='VERIFIED' and not p['complete'] for p in profiles['profiles']);row['questCandidateVersions']=[p['minecraftVersion'] for p in profiles['profiles']];row['noUnvalidatedProfileCertified']=True
        assert b'QuestMinecraftRuntime' in dex and b'QuestVRCompatibilityResolver' in dex
        if platform=='Quest':
            assert all(x.startswith('lib/arm64-v8a/') for x in row['nativeLibraries'])
            assert 'lib/arm64-v8a/libspudzware_quest.so' in names and 'lib/arm64-v8a/libopenxr_loader.so' in names
            lib=z.read('lib/arm64-v8a/libspudzware_quest.so');assert lib[:4]==b'\x7fELF' and lib[4]==2 and struct.unpack('<H',lib[18:20])[0]==183
            assert not row['hasHostingService'] and row['hasVRCategory'] and not any('libspudzware_java.so' in x for x in names)
            row['audioFiles']=[x for x in names if x.startswith('assets/audio/')]
            for p in (root/'native/quest/src/main/assets/audio').glob('*.wav'):assert z.read('assets/audio/'+p.name)==p.read_bytes()
            row['questAudioMatchesPreservedSource']=True
        else:
            assert row['hasHostingService']
            for abi in ['arm64-v8a','x86_64']:
                lib=z.read('lib/'+abi+'/libspudzware_java.so');assert lib[:4]==b'\x7fELF'
            row['androidHostingRunnerRetained']=True
    old=evidence.parent/'native-services-2026-10-10'/f'{platform.lower()}-signature-final.txt'
    previous=re.search(r'certificate SHA-256 digest: ([a-f0-9]+)',old.read_text())
    row['sameDebugCertificateAs4007']=previous is not None and previous.group(1)==row['certificateSha256']
    report.append(row)
(evidence/'artifact-verification-final.json').write_text(json.dumps(report,indent=2));print(json.dumps(report,indent=2))
