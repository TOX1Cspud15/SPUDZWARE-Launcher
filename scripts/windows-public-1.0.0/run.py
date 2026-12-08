"""Single-worker release checks/build. No installation, upload or publication."""
from pathlib import Path
import ast, os, sys

root = Path(__file__).resolve().parents[2]
source = root / 'scripts/desktop-speed0413/run.py'
code = source.read_text().replace('Reports/desktop-speed0413', 'Reports/windows-public-1.0.0')
code = code.replace("assert mode in (", "assert mode in ('core-tests', 'app-tests', ")
code = code.replace("commands = {", "commands = {\n 'core-tests': [cargo,'test','--offline','--locked','-p','launcher-core','--lib','--jobs','1','--','--test-threads=1'],\n 'app-tests': [cargo,'test','--offline','--locked','-p','spudzware-launcher','--bin','spudzware-launcher','--jobs','1','--','--test-threads=1'],\n 'hosting-memory-test': [cargo,'test','--offline','--locked','-p','launcher-core','--test','local_host','available_memory_refusal_reports_the_real_prestart_requirement','--jobs','1'],")
code = code.replace("'core-tests', 'app-tests', ", "'core-tests', 'app-tests', 'hosting-memory-test', ")
code = code.replace("'build','--bundles','nsis','--no-sign'", "'build','--bundles','nsis','--no-sign','--','--locked'")
code = code.replace("env['SPUDZWARE_TEST_JAVA']", "env['SPUDZWARE_DEVELOPMENT_BUILD']='false'\nenv['CARGO_PROFILE_RELEASE_DEBUG_ASSERTIONS']='false'\nenv['SPUDZWARE_MICROSOFT_CLIENT_ID']='bc47c2df-bfa1-4ae4-8968-51e5a424ac21'\nenv['SPUDZWARE_MICROSOFT_AUTHORITY']='consumers'\nif mode == 'build': env['NODE_ENV']='production'\nenv['SPUDZWARE_TEST_JAVA']")
ast.parse(code)
exec(compile(code, str(source), 'exec'))
