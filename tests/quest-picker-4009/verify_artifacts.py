"""Inspect built 4009 APKs and compare every native library with the preserved 4008 APKs."""
import hashlib,json,re,struct,subprocess,sys,zipfile
from pathlib import Path
project=Path(__file__).resolve().parents[2];evidence=Path(__file__).resolve().parent
sdk=Path(sys.argv[1]);output=Path(sys.argv[2]);baseline=Path(sys.argv[3]);results=[]
for platform,package in [('Android','net.spudzware.launcher.mobile'),('Quest','net.spudzware.launcher.quest')]:
    apk=output/f'SPUDZWARE-{platform}-debug.apk';row={'platform':platform,'file':apk.name,'bytes':apk.stat().st_size,'sha256':hashlib.sha256(apk.read_bytes()).hexdigest()}
    for label,args in [('badging',['aapt2','dump','badging',str(apk)]),('manifest',['aapt2','dump','xmltree',str(apk),'--file','AndroidManifest.xml']),('signature',['apksigner','verify','--verbose','--print-certs',str(apk)])]:
        run=subprocess.run([str(sdk/'build-tools/35.0.0'/args[0])]+args[1:],timeout=25,text=True,stdout=subprocess.PIPE,stderr=subprocess.STDOUT,check=True);(evidence/f'{platform.lower()}-{label}.txt').write_text(run.stdout)
        if label=='badging':assert f"package: name='{package}'" in run.stdout and "versionCode='4009'" in run.stdout and "versionName='0.4.4-picker-dev9'" in run.stdout
        if label=='signature':row['certificateSha256']=re.search(r'certificate SHA-256 digest: ([a-f0-9]+)',run.stdout).group(1);assert 'Verified using v2 scheme' in run.stdout
        if label=='manifest':row['hostingService']='LocalHostingService' in run.stdout;row['vrCategory']='com.oculus.intent.category.VR' in run.stdout
    old_signature=(project/'tests/quest-runtime-4008'/f'{platform.lower()}-signature-final.txt').read_text();row['sameCertificateAs4008']=row['certificateSha256']==re.search(r'certificate SHA-256 digest: ([a-f0-9]+)',old_signature).group(1)
    with zipfile.ZipFile(apk) as z,zipfile.ZipFile(baseline/apk.name) as old:
        assert z.testzip() is None;names=z.namelist();libs=[n for n in names if n.startswith('lib/') and n.endswith('.so')];old_libs=[n for n in old.namelist() if n.startswith('lib/') and n.endswith('.so')];assert sorted(libs)==sorted(old_libs)
        for name in libs:assert z.read(name)==old.read(name),name
        row['nativeLibrariesByteIdenticalTo4008']=libs
        profiles=json.loads(z.read('assets/quest-vr-profiles.json'));assert profiles['revision']=='4009-2026-10-10' and profiles['schemaVersion']==2
        assert z.read('assets/quest-vr-profiles.json')==(project/'native/shared/src/main/assets/quest-vr-profiles.json').read_bytes()
        assert all(p['status']=='EXPERIMENTAL' and not p['complete'] and not p['validation']['headsetPassed'] for p in profiles['profiles']);assert all(len(p['loaders'])==5 for p in profiles['profiles']);row['noInventedVerifiedStack']=True
        dex=b''.join(z.read(n) for n in names if re.fullmatch(r'classes\d*\.dex',n))
        for value in [b'bc47c2df-bfa1-4ae4-8968-51e5a424ac21',b'https://api.spudzware.net',b'consumers',b'QuestProfileStore',b'InstanceProfileSelection',b'QuestMinecraftRuntime']:assert value in dex,value
        row['productionConfigurationAndSelectionCode']=True
        if platform=='Quest':
            for value in [b'CHANGE VERSION',b'CHANGE LOADER',b'LOADER CHANGE REQUIRED']:assert value in dex
            assert all(n.startswith('lib/arm64-v8a/') for n in libs);lib=z.read('lib/arm64-v8a/libspudzware_quest.so');assert lib[:4]==b'\x7fELF' and struct.unpack('<H',lib[18:20])[0]==183
            assert not row['hostingService'] and row['vrCategory'] and not any('libspudzware_java' in n for n in libs)
            for p in (project/'native/quest/src/main/assets/audio').glob('*.wav'):assert z.read('assets/audio/'+p.name)==p.read_bytes()
            row['preservedAudio']=True
        else:assert row['hostingService'] and all('lib/'+abi+'/libspudzware_java.so' in names for abi in ['arm64-v8a','x86_64'])
    results.append(row)
(evidence/'artifact-verification.json').write_text(json.dumps(results,indent=2));print(json.dumps(results,indent=2))
