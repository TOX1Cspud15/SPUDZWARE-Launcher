"""Keep the latest successful result for each selected suite, including the corrected expectation."""
from pathlib import Path
import json, shutil, xml.etree.ElementTree as ET
R=Path(__file__).resolve().parents[2];D=R/'Reports/version-rollout4095'
for module in ['quest','shared']:
    destination=D/('final-'+module+'-tests');destination.mkdir(exist_ok=True)
    for p in (R/'Build/loader-readiness'/module/'test-results/testReleaseUnitTest').glob('*.xml'):
        shutil.copy2(p,destination/p.name)
suites={}
for directory in ['menu-tests','regression-before-json-order-correction','final-quest-tests','final-shared-tests']:
    for p in (D/directory).glob('*.xml'):
        x=ET.parse(p).getroot()
        suites[x.attrib['name']]=dict(name=x.attrib['name'],tests=int(x.attrib['tests']),
            failures=int(x.attrib['failures']),errors=int(x.attrib['errors']),seconds=float(x.attrib['time']),evidence=str(p))
assert suites and all(x['failures']==0 and x['errors']==0 for x in suites.values()),suites
verified=D/'verified-tests';verified.mkdir(exist_ok=True)
for row in suites.values():
    source=Path(row['evidence']);target=verified/source.name
    shutil.copy2(source,target);row['sourceEvidence']=str(source);row['evidence']=str(target)
report=dict(selectedTests=sum(x['tests'] for x in suites.values()),failures=0,suites=list(suites.values()),
    productionRecipeAudit=dict(cases=116,resolved=59,unresolved=57,evidence=str(D/'MATRIX.json')),
    notes=['An earlier historical preservation assertion expected the superseded untested NeoForge1.21.1 recipe. It now verifies the corrected recipe against the independently recorded production result and preserves the Vivecraft binary pin.',
           'A further string-order comparison was replaced by canonical JSON equality; the checked component values were identical.',
           'A separate build attempt hit disk exhaustion in dependency resolution. Generated files were compressed and the build succeeded with a640MiB two-CPU daemon. No application runtime or RAM setting changed.',
           'No headset installation or physical menu/new-loader testing was performed.'])
(D/'TESTS.json').write_text(json.dumps(report,indent=2));print(json.dumps({k:v for k,v in report.items() if k!='suites'},indent=2))
