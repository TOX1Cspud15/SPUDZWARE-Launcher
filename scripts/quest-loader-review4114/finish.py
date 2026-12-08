"""Verify a signed Meta APK and open its publisher on Meta Stable."""
import hashlib
import json
import shutil
import subprocess
import sys
import xml.etree.ElementTree as ET
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
FORGE_CLIENT = '--forge-client' in sys.argv[1:]
FORGE_CLASSPATH = FORGE_CLIENT or '--forge-classpath' in sys.argv[1:]
FORGE_PATCH = '--forge-patch' in sys.argv[1:]
FORGE_SPLIT = FORGE_PATCH or '--forge-split' in sys.argv[1:]
FORGE_RESUME = '--forge-resume' in sys.argv[1:]
PACK_BRIDGE = '--pack-bridge' in sys.argv[1:]
PACK_ZOMBIE = '--pack-zombie' in sys.argv[1:]
PACK_EMI = '--pack-emi' in sys.argv[1:]
PACK_NATIVE = '--pack-native' in sys.argv[1:]
PACK_ARCHIVE = '--pack-archive' in sys.argv[1:]
PACK_AUTO = '--pack-auto' in sys.argv[1:]
PACK_NAME = '--pack-name' in sys.argv[1:]
QUICK = '--vr-quick' in sys.argv[1:]
LAUNCH = '--vr-launch' in sys.argv[1:]
GRIP = '--vr-grip' in sys.argv[1:]
IDENTITY = '--pack-identity' in sys.argv[1:]
MODPACK = '--modpack' in sys.argv[1:]
VERSION, CODE, WORKSPACE = (
    ('0.7.19', 4131, 'quest-forge-client4131') if FORGE_CLIENT else
    ('0.7.18', 4130, 'quest-forge-classpath4130') if FORGE_CLASSPATH else
    ('0.7.17', 4129, 'quest-forge-patch4129') if FORGE_PATCH else
    ('0.7.16', 4128, 'quest-forge-split4128') if FORGE_SPLIT else
    ('0.7.15', 4127, 'quest-forge-resume4127') if FORGE_RESUME else
    ('0.7.14', 4126, 'quest-zombie-bridge4126') if PACK_BRIDGE else
    ('0.7.13', 4125, 'quest-zombie-pack4125') if PACK_ZOMBIE else
    ('0.7.12', 4124, 'quest-pack-emi4124') if PACK_EMI else
    ('0.7.11', 4123, 'quest-pack-native4123') if PACK_NATIVE else
    ('0.7.10', 4122, 'quest-pack-archive4122') if PACK_ARCHIVE else
    ('0.7.9', 4121, 'quest-pack-auto4121') if PACK_AUTO else
    ('0.7.8', 4120, 'quest-pack-name4120') if PACK_NAME else
    ('0.7.7', 4119, 'quest-quick4119') if QUICK else
    ('0.7.6', 4118, 'quest-launch4118') if LAUNCH else
    ('0.7.5', 4117, 'quest-grip4117') if GRIP else
    ('0.7.4', 4116, 'quest-pack-identity4116') if IDENTITY else
    ('0.7.3', 4115, 'quest-modpack4115') if MODPACK else
    ('0.7.2', 4114, 'quest-loader-review4114')
)
REPORT = ROOT / 'Reports' / WORKSPACE
BUILD = ROOT / 'Build/quest-living4111/launcher'
BASE = ROOT / f'Output/Meta-{CODE-1}/SPUDZWARE Launcher Meta.apk'
BASE_HASH = {
    4131: 'ad2df8d05195366264441d9ac63cae2a510238efd20011975bc7dd95bea8546b',
    4130: 'afd3ae0f8c4fdf21c61a9053f2a6255c31e92eb8024f0307527e0cdd6d55627e',
    4129: '89b4e20ff83ffb7a31860a8be244be7080e534e3e3d5ef00f084f24e1c9b244c',
    4128: 'ac10f8c00e76e45e472bf500cdadef7aa72b3f3b804fcb8efdbfde76390801d0',
    4127: '1f9b2da321003b1756e7516d0ceef06b5180e878a77252b1ab9b9d27b66d297e',
    4126: '44e4900edf267e28878191ada0c7fadcc07575cac21eb5f5caf94badbf86e7d7',
    4125: '4a6adc497949ec8f0caac96670af2e4897e5462a0dad945f1e31058a354156c5',
    4124: '743bc31a8fbbf80dbeaeca74777bef4c1b8654d898e8e48442587f9896e9bd64',
    4123: 'abdce4d1be67ba258838405987d5182b6394d8e6c4e19ff76a310b2347776849',
    4122: '68f8bac1ad2c2c1171a5c822ce3f4b318235121b0e9143c11e35762e87cc92d8',
    4114: '7919624bdbe48bf6ab2f08baea48054b4772091bc8206c7d1f1554005b743e71',
    4115: 'ff43f57dcdb3c35fdd98d93bd9f377e8f8cec5da6779558fd757b36808ab28eb',
    4121: 'ea1c2b5592c4f5b48b77af3cf9b1131a21cfd1143f104a0a2cd3ad3f3deb2133',
    4120: 'fa6c98391d4bbb58cb390f94027e5c8c87f6056843b31b8401570ae63bf16391',
    4119: '22f0c8a70eef27192a26327474881ae0eb451349c3de6a507cfc8b7ed5d391d5',
    4118: '7cc6f2ba6f3f6f77dd3ff02d616cc639962f4190a264fbf431b018562f556067',
    4117: 'da3d84b467d77811e8612662f344e95a905c108bb9d72ee8588a9d9eb21f6a0a',
    4116: '6bf4b62e4c87a68347ccd8b9a5021b435afce61854e6ab3665b1decd9ca73fdf',
}[CODE]
APK = BUILD / 'quest/outputs/apk/release/quest-release.apk'
SDK = Path.home() / 'AppData/Local/Android/Sdk/build-tools/35.0.0'
JAVA = ROOT.parent / 'TOOLS/jdk17/bin/java.exe'
CERT = 'fbb39f83706149a84e2272dc963dc5a97cf43b0883d5a8b5d98798cf3b96a5f0'
NOTES = 'Eight confirmed Quest releases now default to Fabric. Forge, NeoForge and Quilt remain selectable as untested combinations. Before starting one, choose Yes to continue or Switch to Fabric to use a separate instance.'
if MODPACK:
    NOTES = 'Quest modpack review now checks the exact Minecraft version and loader required by each pack. Compatible untested runtimes can be reviewed and installed. Packs requiring unsupported components explain the specific issue.'
if IDENTITY:
    NOTES = 'Quest modpacks now show their own exact Minecraft and loader requirements. Modpacks with missing or zero size hints can proceed with checksum checks. The review accepts larger pack downloads within the supported limit and identifies invalid files by name.'
if GRIP:
    NOTES = 'Quest now defaults to a wrist hotbar and first-person held items. In Minecraft, open Options > VR Settings > HUD and GUI Settings > HUD Orientation Lock to switch between Wrist and Head. Controller grip angles are corrected where the bundled runtime omitted calibration.'
if LAUNCH:
    NOTES = 'Fixes a Quest launch error when the wrist hotbar and grip update reaches an existing instance whose mod list was changed. The update keeps the active runtime configuration and repair records in sync.'
if QUICK:
    NOTES = 'Open SPUDZWARE VR Quick Settings from the Minecraft pause menu to change turning, movement, handedness and hotbar placement. First-person swords sit closer to the hand and angle farther upright.'
if PACK_NAME:
    NOTES = 'Quest modpack downloads now accept publisher filenames with spaces, punctuation, Unicode and long titles. The launcher stores the verified archive under a safe local name and keeps the pack title in the library.'
if PACK_AUTO:
    NOTES = 'Quest modpacks automatically select the Minecraft and loader versions required by the newest eligible pack release. Accept and install directly from the VR review screen. Play on an unverified setup now offers Yes or Change to a supported version. The supported option opens a separate instance.'
if PACK_ARCHIVE:
    NOTES = 'Fixes a size check that rejected large downloaded mod JARs during Quest modpack installation. The installer checks archives in bounded streams and names the file if it still exceeds a limit or contains unsupported native code.'
if PACK_NATIVE:
    NOTES = 'Quest modpacks with desktop-only native mods can now show a resolution in Downloads. Review and approve the exact files to skip, then resume the install. The launcher rechecks dependencies before activating any mods.'
if PACK_EMI:
    NOTES = 'Quest modpacks can include EMI defaults in emi.json. Installation seeds the file when absent and keeps existing player bookmarks and settings on retry, update, and pack removal.'
if PACK_ZOMBIE:
    NOTES = 'Quest modpacks can install Global Packs data and resources in the instance. KubeJS scripts, Patchouli books, default configs, and scripts now use the same path checks during review and installation.'
if PACK_BRIDGE:
    NOTES = 'Zombie Invade 100 Days 2.3 can use the verified files for Quest’s Forge-to-Fabric bridge after reviewing the files to skip. Forge’s declared bundled libraries now count toward dependency checks. Headset gameplay still needs testing.'
if FORGE_RESUME:
    NOTES = 'Quest Forge and NeoForge modpack retries can retain committed content and install the reviewed Vivecraft composition directly. The installer still checks the exact loader, file hashes and storage before activating the runtime.'
if FORGE_SPLIT:
    NOTES = 'Fixes a Forge client setup checksum failure seen with Zombie Invade 100 Days. The splitter can reuse the original Minecraft archive compression and still requires an exact match with Forge’s official checksums.'
if FORGE_PATCH:
    NOTES = 'Fixes a final patched-client checksum failure seen with Zombie Invade 100 Days. Forge setup uses a reference compressor when needed and still requires an exact match with Forge’s official checksum before activating the client.'
if FORGE_CLASSPATH:
    NOTES = 'Preserves the original filenames of verified Forge launch libraries so Java can find their modules. Adds a Quest warning for large Forge mods and modpacks during review.'
if FORGE_CLIENT:
    NOTES = 'Preserves the original Minecraft client filename on Quest so Forge can apply its own module exclusion rule and avoid loading two copies of the client. Keeps the large Forge warning.'
CATALOGS = set() if CODE > 4114 else {'assets/quest-confirmed-play.json', 'assets/quest-vr-profiles.json'}
PROCESSOR = 'assets/runtime/loader-processor-bootstrap.jar'
PROCESSOR_ASSETS = {PROCESSOR, PROCESSOR+'.sha256'} if FORGE_SPLIT else set()
DEFLATE_HELPER = 'lib/arm64-v8a/libspudzware_forge_deflate.so'


def sha(path):
    with path.open('rb') as stream:
        return hashlib.file_digest(stream, 'sha256').hexdigest()


def run(*args):
    return subprocess.check_output(list(map(str,args)), cwd=ROOT, text=True, encoding='utf-8', stderr=subprocess.STDOUT)


def payload(z):
    return {name: hashlib.sha256(z.read(name)).hexdigest() for name in z.namelist()
            if not name.endswith('/') and (name.startswith(('assets/', 'lib/', 'res/')) or name == 'resources.arsc')}


def manifest(apk):
    return [line for line in run(SDK/'aapt2.exe', 'dump', 'xmltree', '--file', 'AndroidManifest.xml', apk).splitlines()
            if not line.strip().startswith(('A: http://schemas.android.com/apk/res/android:versionCode(',
                                            'A: http://schemas.android.com/apk/res/android:versionName('))]


def class_changes():
    before = json.loads((REPORT/('meta-CLASSES-BEFORE.json' if GRIP or LAUNCH or QUICK or PACK_NAME or PACK_AUTO or PACK_ARCHIVE or PACK_NATIVE or PACK_EMI or PACK_ZOMBIE or PACK_BRIDGE or FORGE_RESUME or FORGE_SPLIT or FORGE_CLASSPATH else 'BASELINE-CLASSES.json')).read_text())
    after = {}
    for project in ('quest', 'shared'):
        folder = BUILD/project/'intermediates/javac/release/compileReleaseJavaWithJavac/classes'
        jar = BUILD/project/'intermediates/compile_library_classes_jar/release/bundleLibCompileToJarRelease/classes.jar'
        if folder.is_dir():
            for p in folder.rglob('*.class'):
                after[project+'/'+p.relative_to(folder).as_posix()] = sha(p)
        else:
            with zipfile.ZipFile(jar) as z:
                for name in z.namelist():
                    if name.endswith('.class'):
                        after[project+'/'+name] = hashlib.sha256(z.read(name)).hexdigest()
    removed = set(before)-set(after)
    assert removed <= {'shared/net/spudzware/nativecore/R.class'}, sorted(removed)
    changed = {n for n, digest in before.items() if n in after and after[n] != digest}
    added = set(after)-set(before)
    if FORGE_CLASSPATH:
        observed = {name.split('$')[0]+'.class' if '$' in name else name for name in changed|added}
        allowed = {
            'quest/net/spudzware/launcher/quest/BuildConfig.class',
            'shared/net/spudzware/nativecore/runtime/loader/QuestLoaderClasspath.class',
        }
        if not FORGE_CLIENT:
            allowed.add('quest/net/spudzware/launcher/quest/QuestActivity.class')
        assert observed == allowed, sorted(observed)
        return sorted(changed|added)
    if FORGE_SPLIT:
        allowed = {'quest/net/spudzware/launcher/quest/BuildConfig.class'}
        if FORGE_PATCH:
            allowed.add('shared/net/spudzware/nativecore/runtime/loader/LoaderInstaller.class')
        assert changed|added == allowed, sorted(changed|added)
        return sorted(changed|added)
    if FORGE_RESUME:
        shared = 'shared/net/spudzware/nativecore/'
        allowed = {'quest/net/spudzware/launcher/quest/BuildConfig.class'}
        allowed.update(shared+name+'.class' for name in (
            'NativeCatalog','PackInstanceRegistration','runtime/SpudzwareMinecraftRuntime','runtime/vr/SpudzwareVrRuntime',
        ))
        observed = {name.split('$')[0]+'.class' if '$' in name else name for name in changed|added}
        assert observed == allowed, sorted(observed)
        return sorted(changed|added)
    if PACK_BRIDGE:
        runtime = 'shared/net/spudzware/nativecore/runtime/'
        allowed = {'quest/net/spudzware/launcher/quest/BuildConfig.class'}
        allowed.update(runtime+name+'.class' for name in (
            'InstanceContentInstaller','ModDependencyGraph','PackStaging','QuestConnectorPack','SpudzwareMinecraftRuntime',
        ))
        observed = {name.split('$')[0]+'.class' if '$' in name else name for name in changed|added}
        assert observed == allowed, sorted(observed)
        return sorted(changed|added)
    if PACK_ZOMBIE:
        runtime = 'shared/net/spudzware/nativecore/runtime/'
        allowed = {'quest/net/spudzware/launcher/quest/BuildConfig.class'}
        allowed.update(runtime+name+'.class' for name in ('ModpackImport','InstanceTransaction'))
        assert changed|added == allowed, sorted(changed|added)
        return sorted(changed|added)
    if PACK_EMI:
        runtime = 'shared/net/spudzware/nativecore/runtime/'
        allowed = {'quest/net/spudzware/launcher/quest/BuildConfig.class'}
        allowed.update(runtime+name+'.class' for name in (
            'ModpackImport','InstanceContentInstaller','InstanceTransaction',
        ))
        observed = {name.split('$')[0]+'.class' if '$' in name else name for name in changed|added}
        assert observed == allowed, sorted(observed)
        return sorted(changed|added)
    if PACK_NATIVE:
        runtime = 'shared/net/spudzware/nativecore/runtime/'
        quest = 'quest/net/spudzware/launcher/quest/'
        allowed = {quest+'BuildConfig.class',quest+'QuestActivity.class'}
        allowed.update(runtime+name+'.class' for name in (
            'MobileModPolicy','ModpackImport','InstanceContentInstaller','PackStaging',
        ))
        observed = {name.split('$')[0]+'.class' if '$' in name else name for name in changed|added}
        assert observed == allowed, sorted(observed)
        return sorted(changed|added)
    if PACK_ARCHIVE:
        runtime = 'shared/net/spudzware/nativecore/runtime/'
        allowed = {'quest/net/spudzware/launcher/quest/BuildConfig.class'}
        allowed.update(runtime+name+'.class' for name in (
            'MobileModPolicy','ModpackImport','InstanceContentInstaller','SpudzwareMinecraftRuntime',
        ))
        observed = {name.split('$')[0]+'.class' if '$' in name else name for name in changed|added}
        assert observed == allowed, sorted(observed)
        return sorted(changed|added)
    if PACK_AUTO:
        allowed = {
            'quest/net/spudzware/launcher/quest/BuildConfig.class',
            'quest/net/spudzware/launcher/quest/QuestActivity.class',
            'shared/net/spudzware/nativecore/NativeCatalog.class',
            'shared/net/spudzware/nativecore/PackInstanceRegistration.class',
        }
        observed = {name.split('$')[0]+'.class' if '$' in name else name for name in changed|added}
        assert observed == allowed, sorted(observed)
        return sorted(changed|added)
    if PACK_NAME:
        allowed = {
            'quest/net/spudzware/launcher/quest/BuildConfig.class',
            'shared/net/spudzware/nativecore/NativeCatalog.class',
            'shared/net/spudzware/nativecore/runtime/ModpackReleasePolicy.class',
        }
        assert changed|added == allowed, sorted(changed|added)
        return sorted(changed|added)
    if QUICK:
        allowed = {
            'quest/net/spudzware/launcher/quest/BuildConfig.class',
            'shared/net/spudzware/nativecore/runtime/QuestReceiptRecovery.class',
            'shared/net/spudzware/nativecore/runtime/vr/QuestHeldItemPose.class',
            'shared/net/spudzware/nativecore/runtime/vr/QuestQuickSettings.class',
            'shared/net/spudzware/nativecore/runtime/vr/VrArchivePort.class',
        }
        assert changed|added == allowed, sorted(changed|added)
        return sorted(changed|added)
    if LAUNCH:
        allowed = {
            'quest/net/spudzware/launcher/quest/BuildConfig.class',
            'shared/net/spudzware/nativecore/runtime/SpudzwareMinecraftRuntime.class',
            'shared/net/spudzware/nativecore/runtime/QuestRuntimeComponentUpgrade.class',
        }
        observed = {name.split('$')[0]+'.class' if '$' in name else name for name in changed|added}
        assert observed == allowed, sorted(observed)
        return sorted(changed|added)
    if GRIP:
        allowed = {
            'quest/net/spudzware/launcher/quest/BuildConfig.class',
            'quest/net/spudzware/launcher/quest/QuestHotbarLayout.class',
            'quest/net/spudzware/launcher/quest/QuestItemGrip.class',
            'shared/net/spudzware/nativecore/runtime/SpudzwareMinecraftRuntime.class',
            'shared/net/spudzware/nativecore/runtime/vr/VrArchivePort.class',
            'shared/net/spudzware/nativecore/runtime/vr/VrRepairPlanner.class',
            'shared/net/spudzware/nativecore/runtime/vr/SpudzwareVrRuntime.class',
            'shared/net/spudzware/nativecore/runtime/vr/QuestHeldItemPose.class',
        }
        observed = {name.split('$')[0]+'.class' if '$' in name else name for name in changed|added}
        assert observed == allowed, sorted(observed)
        return sorted(changed|added)
    if MODPACK:
        allowed = {
            'quest/net/spudzware/launcher/quest/BuildConfig.class',
            'shared/net/spudzware/nativecore/NativeCatalog.class',
            'shared/net/spudzware/nativecore/runtime/ModpackReleasePolicy.class',
        }
        assert changed|added == allowed, sorted(changed|added)
        return sorted(changed|added)
    if IDENTITY:
        allowed = {
            'quest/net/spudzware/launcher/quest/BuildConfig.class',
            'quest/net/spudzware/launcher/quest/QuestActivity.class',
            'shared/net/spudzware/nativecore/NativeCatalog.class',
            'shared/net/spudzware/nativecore/PackPresentation.class',
            'shared/net/spudzware/nativecore/runtime/ModpackImport.class',
            'shared/net/spudzware/nativecore/runtime/ModpackReleasePolicy.class',
            'shared/net/spudzware/nativecore/runtime/RuntimeFiles.class',
            'shared/net/spudzware/nativecore/runtime/RuntimeFiles$Progress.class',  # Shifted source lines.
        }
        assert changed|added == allowed, sorted(changed|added)
        return sorted(changed|added)
    for name in changed|added:
        short = name.rsplit('/',1)[-1].split('$')[0].removesuffix('.class')
        if name.startswith('quest/net/spudzware/launcher/quest/'):
            assert short in {'BuildConfig','QuestActivity','QuestCreationPolicy','QuestReleasePolicy','QuestVersionBrowser'}, name
        elif name.startswith('shared/net/spudzware/nativecore/update/'):
            assert short in {'LauncherUpdateClient','UpdatePolicy'}, name
        else:
            assert name == 'shared/net/spudzware/nativecore/R.class', name
    return sorted(changed|added)


def verify():
    assert sha(BASE)==BASE_HASH
    changed = class_changes()
    with zipfile.ZipFile(BASE) as old, zipfile.ZipFile(APK) as new:
        assert new.testzip() is None
        previous, current = payload(old), payload(new)
        added_libraries = {DEFLATE_HELPER} if FORGE_PATCH else set()
        assert set(previous) | added_libraries == set(current)
        assert {name for name in previous if previous[name] != current[name]} == CATALOGS | PROCESSOR_ASSETS
        for name in CATALOGS:
            assert new.read(name) == (ROOT/'native/quest/src/main'/name).read_bytes()
        if FORGE_SPLIT:
            generated = BUILD/'shared/generated/loader-assets/runtime/loader-processor-bootstrap.jar'
            assert new.read(PROCESSOR) == generated.read_bytes()
            assert new.read(PROCESSOR+'.sha256').decode().strip() == sha(generated)
        if FORGE_PATCH:
            helper = ROOT/'Build'/WORKSPACE/'forge-deflate-android/libspudzware_forge_deflate.so'
            assert current[DEFLATE_HELPER] == sha(helper)
            import io
            with zipfile.ZipFile(io.BytesIO(new.read(PROCESSOR))) as boot:
                license_file = ROOT/'native/shared/src/processor/c/zlib/LICENSE'
                assert boot.read('META-INF/licenses/zlib-1.3.2.txt') == license_file.read_bytes()
        libraries = sum(name.startswith('lib/') for name in previous)
        assert libraries == (21 if FORGE_CLASSPATH else 20)
    signature = run(JAVA,'-Xmx128m','-jar',SDK/'lib/apksigner.jar','verify','--verbose','--print-certs',APK)
    assert f'Signer #1 certificate SHA-256 digest: {CERT}' in signature and 'Number of signers: 1' in signature
    badging = run(SDK/'aapt2.exe','dump','badging',APK)
    assert f"name='net.spudzware.launcher.quest' versionCode='{CODE}' versionName='{VERSION}'" in badging
    assert "application-label:'SPUDZWARE Launcher Meta'" in badging and "native-code: 'arm64-v8a'" in badging
    assert manifest(BASE) == manifest(APK)
    run(SDK/'zipalign.exe','-c','4',APK)
    tests = skipped = 0
    suites = (
        ('quest','net.spudzware.launcher.quest.QuestLoaderReview4114Test'),
        ('quest','net.spudzware.launcher.quest.QuestUpdates4113Test'),
        ('quest','net.spudzware.launcher.quest.QuestVersionBrowserTest'),
        ('shared','net.spudzware.nativecore.update.UpdatePolicyTest'),
    )
    if MODPACK:
        suites = (
            ('quest','net.spudzware.launcher.quest.QuestModpack4115Test'),
            ('quest','net.spudzware.launcher.quest.QuestLoaderReview4114Test'),
            ('shared','net.spudzware.nativecore.PosttestPackSelectionTest'),
            ('shared','net.spudzware.nativecore.PosttestPackPresentationTest'),
        )
    if IDENTITY:
        suites = (
            ('quest','net.spudzware.launcher.quest.QuestModpack4115Test'),
            ('quest','net.spudzware.launcher.quest.QuestLoaderReview4114Test'),
            ('shared','net.spudzware.nativecore.PosttestPackStateTest'),
            ('shared','net.spudzware.nativecore.PosttestPackSelectionTest'),
            ('shared','net.spudzware.nativecore.PosttestPackPresentationTest'),
            ('shared','net.spudzware.nativecore.runtime.ModpackImport4116Test'),
            ('shared','net.spudzware.nativecore.runtime.QuestManualMods4113Test'),
        )
    if GRIP:
        suites = (
            ('quest','net.spudzware.launcher.quest.QuestHotbar4107Test'),
            ('quest','net.spudzware.launcher.quest.QuestItemGrip4103Test'),
            ('quest','net.spudzware.launcher.quest.QuestModpack4115Test'),
            ('quest','net.spudzware.launcher.quest.QuestLoaderReview4114Test'),
            ('shared','net.spudzware.nativecore.runtime.vr.QuestHeldItemPose4117Test'),
        )
    if LAUNCH or QUICK:
        suites = (
            ('shared','net.spudzware.nativecore.runtime.QuestRuntimeComponentUpgradeTest'),
            ('shared','net.spudzware.nativecore.runtime.vr.QuestHeldItemPose4117Test'),
            ('quest','net.spudzware.launcher.quest.QuestHotbar4107Test'),
            ('quest','net.spudzware.launcher.quest.QuestItemGrip4103Test'),
            ('quest','net.spudzware.launcher.quest.QuestLaunchAttempt4104Test'),
        )
    if PACK_NAME:
        suites = (
            ('shared','net.spudzware.nativecore.runtime.ModpackImport4116Test'),
            ('shared','net.spudzware.nativecore.PosttestPackSelectionTest'),
            ('shared','net.spudzware.nativecore.runtime.QuestRuntimeComponentUpgradeTest'),
            ('quest','net.spudzware.launcher.quest.QuestModpack4115Test'),
            ('quest','net.spudzware.launcher.quest.QuestLoaderReview4114Test'),
        )
    if PACK_AUTO or PACK_ARCHIVE or PACK_NATIVE or PACK_EMI or PACK_ZOMBIE or PACK_BRIDGE or FORGE_RESUME or FORGE_SPLIT or FORGE_CLASSPATH:
        suites = (
            ('shared','net.spudzware.nativecore.runtime.ModpackImport4116Test'),
            ('shared','net.spudzware.nativecore.PosttestPackSelectionTest'),
            ('quest','net.spudzware.launcher.quest.QuestModpack4115Test'),
            ('quest','net.spudzware.launcher.quest.QuestPickerRenderTest'),
            ('quest','net.spudzware.launcher.quest.QuestLoaderReview4114Test'),
        )
    if PACK_ARCHIVE or PACK_NATIVE or PACK_EMI or PACK_ZOMBIE or PACK_BRIDGE or FORGE_RESUME or FORGE_SPLIT or FORGE_CLASSPATH:
        suites += (('shared','net.spudzware.nativecore.runtime.InstallTransactionTest'),)
    if PACK_NATIVE or PACK_EMI or PACK_ZOMBIE or PACK_BRIDGE or FORGE_RESUME or FORGE_SPLIT or FORGE_CLASSPATH:
        suites += (('shared','net.spudzware.nativecore.PosttestPackStateTest'),)
    if PACK_ZOMBIE or PACK_BRIDGE or FORGE_RESUME or FORGE_SPLIT or FORGE_CLASSPATH:
        suites += (('shared','net.spudzware.nativecore.runtime.QuestZombiePack4125Test'),)
    if FORGE_SPLIT or FORGE_CLASSPATH:
        suites += (('shared','net.spudzware.nativecore.runtime.LoaderProcessorJvmArgumentsTest'),)
    if FORGE_PATCH or FORGE_CLASSPATH:
        suites += (('shared','net.spudzware.nativecore.runtime.loader.LoaderInstallerForgePatchPinTest'),)
    if FORGE_CLASSPATH:
        suites += (('shared','net.spudzware.nativecore.runtime.loader.ForgeLibraryNamesTest'),)
    for project, suite in suites:
        path = BUILD/project/'test-results/testReleaseUnitTest'/f'TEST-{suite}.xml'
        results = ET.parse(path).getroot()
        row = results.attrib
        skip = int(row['skipped'])
        if FORGE_SPLIT and suite.endswith('.LoaderProcessorJvmArgumentsTest') and skip:
            assert [case.get('name') for case in results.findall('testcase') if case.find('skipped') is not None] == [
                'selectedModernOptionsPermitActualHostJava25Startup'
            ], row
        else:
            assert skip == 0, row
        assert int(row['tests']) > skip and all(row[key] == '0' for key in ('errors','failures')), row
        tests += int(row['tests']) - skip
        skipped += skip
        shutil.copy2(path, REPORT/path.name)
    target = ROOT/f'Output/Meta-{CODE}/SPUDZWARE Launcher Meta.apk'
    target.parent.mkdir(exist_ok=True)
    digest = sha(APK)
    if not target.exists():
        shutil.copy2(APK,target)
    assert sha(target)==digest, 'Preserve an existing delivered APK'
    (target.parent/'SHA256SUMS.txt').write_text(f'{digest}  {target.name}\n')
    (target.parent/'RELEASE-NOTES.txt').write_text(NOTES+'\n',encoding='utf-8')
    result = {
        'platform':'quest-arm64','version':VERSION,'versionCode':CODE,'packageId':'net.spudzware.launcher.quest',
        'signerSha256':CERT,'sha256':digest,'size':target.stat().st_size,'artifact':str(target),
        'unchangedNativeLibraries':libraries,'changedClasses':changed,'passedTests':tests,
        'installed':False,'published':False,'headsetVerifiedThisBuild':False,
    }
    if FORGE_SPLIT:
        result.update(changedAssets=sorted(PROCESSOR_ASSETS), skippedTests=skipped)
    if FORGE_PATCH:
        result['addedInstallerLibrary'] = DEFLATE_HELPER
    (REPORT/'VERIFIED.json').write_text(json.dumps(result,indent=2))
    print(json.dumps(result),flush=True)
    return result


def open_publisher(result):
    base = ROOT/'Output/SPUDZWARE-Mobile-Meta-Update-Publisher-4047-4113'
    out = ROOT/f'Output/SPUDZWARE-Mobile-Meta-Update-Publisher-4047-{CODE}-STABLE'
    hashes = json.loads((base/'SHA256SUMS.json').read_text())
    for name, digest in hashes.items():
        origin = base/name
        assert origin.resolve().is_relative_to(base.resolve()) and sha(origin)==digest, name
        target = out/name
        target.parent.mkdir(parents=True,exist_ok=True)
        shutil.copy2(origin,target)
    catalog_path = out/'publisher/apk-builds.json'
    catalog = json.loads(catalog_path.read_text())
    catalog.pop('mobileChannel',None)
    catalog['questChannel'] = 'stable'
    row = next(row for row in catalog['builds'] if row['platform']=='quest-arm64')
    for key in ('version','versionCode','packageId','signerSha256','sha256','size'):
        row[key] = result[key]
    row['artifact'] = f'../../Meta-{CODE}/SPUDZWARE Launcher Meta.apk'
    row['notes'] = NOTES
    catalog_path.write_text(json.dumps(catalog,indent=2),encoding='utf-8')
    publisher = out/'publisher/SPUDZWARE-APK-Publisher.ps1'
    shutil.copy2(ROOT/'serverpc/updater/publisher'/publisher.name,publisher)
    (out/'README.txt').write_text(
        f'Opens on Meta / Stable with the {CODE} update required before Play.\n'
        'Upload stages the file. Publish makes it live for the selected channel.\n'
        'After publication, select Stable in the Quest launcher updater and check for updates.\n',
        encoding='utf-8')
    sums = {p.relative_to(out).as_posix():sha(p) for p in out.rglob('*') if p.is_file() and p.name!='SHA256SUMS.json'}
    (out/'SHA256SUMS.json').write_text(json.dumps(sums,indent=2))
    check = run('powershell.exe','-NoProfile','-ExecutionPolicy','Bypass','-STA','-File',publisher,'-StartupCheck')
    (REPORT/'PUBLISHER-CHECK.txt').write_text(check,encoding='utf-8')
    print(check.strip(),flush=True)
    entry = out/'OPEN SPUDZWARE APK PUBLISHER.vbs'
    subprocess.Popen([r'C:\Windows\System32\wscript.exe',str(entry)],stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL)
    print(entry,flush=True)


if __name__ == '__main__':
    result = verify()
    if '--verify-only' not in sys.argv[1:]:
        open_publisher(result)
