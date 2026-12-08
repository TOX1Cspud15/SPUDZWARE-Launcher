from pathlib import Path
import sys
R=Path('D:/SPUDZWARE/New')
src=(R/'Build/build-quest-radial4135.py').read_text()
src=src.replace('"mobile-controls4049" if mobile else "quest-radial4135"','"cross-mobile4051" if mobile else "cross-quest4136"')
src=src.replace('Mobile-4048/','Mobile-4050/').replace('Meta-4134/','Meta-4135/')
src=src.replace('ee091541dc9846b38d3a9646066aba00f84974e032656a00d3d1c9ca56b3c0b9','0ce9a032b5ab6be4efdf5fc207baa8993e49655063d62511102b664296e5d864')
src=src.replace('d96be9fa117f26769ebd87e1d0dae705b440680ee432d4c72ecf2aced4a70149','17d497a28c612a20283dfa663e09af3441d18944b46a5052d6e6a4aa6fb8c344')
start=src.index('config = root /');end=src.index('frozen_activity =',start)
src=src[:start]+src[end:]
src=src.replace('-PspudzwareMobileRelease=controls','-PspudzwareMobileRelease=improvements')
src=src.replace('sys.argv = [str(runner), "--init-script", str(init), f":{module}:assembleRelease", *flags,','sys.argv = [str(runner), "--init-script", str(init), *(sys.argv[2:] or [f":{module}:assembleRelease"]), *flags,') if False else src
# Keep the existing native payload and Quest Activity baseline freeze; expose targeted test tasks too.
src=src.replace('sys.argv = [str(runner), "--init-script", str(init), ":shared:testReleaseUnitTest", "--tests", "net.spudzware.nativecore.runtime.QuestRuntimeComponentUpgradeTest", f":{module}:assembleRelease", *flags,', 'sys.argv = [str(runner), "--init-script", str(init), *(sys.argv[2:] or [f":{module}:assembleRelease"]), *flags,')
anchor='sys.argv = [str(runner),'
pos=src.index(anchor)
last=src.index('\nast.fix_missing_locations(tree)',pos)
src=src[:pos]+'''sys.argv = [str(runner), "--init-script", str(init), *(sys.argv[2:] or [f":{module}:assembleRelease"]), *flags,
    "-PspudzwareVisualTests=true", "--offline", "-Dorg.gradle.jvmargs=-Xmx768m -XX:MaxMetaspaceSize=384m -XX:ActiveProcessorCount=2 -XX:+UseSerialGC -XX:ReservedCodeCacheSize=64m -Dfile.encoding=UTF-8"]
'''+src[last:]
exec(compile(src,str(R/'scripts/cross-platform115/build_native.py'),'exec'),{'__name__':'__main__','__file__':str(R/'scripts/cross-platform115/build_native.py')})
