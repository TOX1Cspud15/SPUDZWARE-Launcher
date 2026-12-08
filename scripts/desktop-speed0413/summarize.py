from pathlib import Path
import json,re,statistics
root=Path(__file__).resolve().parents[2];report=root/'Reports/desktop-speed0413'
def samples(name):
 return [json.loads(line.split('BENCH ',1)[1]) for line in (report/name).read_text(encoding='utf-8').splitlines() if line.startswith('BENCH ')]
repeated=samples('benchmark.log');mixed=samples('benchmark-cold-mixed.log')
assert len(repeated)==6 and all(s['readOnly'] and s['fullHashes'] and s['files']==5224 for s in repeated)
times={str(w):[s['verificationMs'] for s in repeated if s['workers']==w] for w in (1,2)}
medians={key:statistics.median(value) for key,value in times.items()}
assert medians['2']<medians['1'],'Do not claim an improvement without a faster comparable median'
counts={}
for name in ['verify-test','test','checksum-test','update-test','mod-test','integrity-test']:
 assert json.loads((report/f'{name}.json').read_text())['exitCode']==0
 text=(report/f'{name}.log').read_text(encoding='utf-8')
 passed=int(re.search(r'test result: ok\. (\d+) passed',text)[1]);assert passed>0
 counts[name]=passed
record={'scope':'Read-only full SHA-256 receipt-file verification only; no Java/game launch and no menu-readiness timing',
 'files':5224,'receiptBytesOfContent':614800457,'unit':'milliseconds','releaseOptimized':True,
 'warmComparison':{'order':[s['workers'] for s in repeated],'samples':times,'median':medians,'percentLessTime':round((1-medians['2']/medians['1'])*100,1)},
 'initialColdMixedRuns':mixed,'initialColdMixedRunsExcludedFromWarmComparison':True,
 'caveats':['Cold/memory-pressured times varied strongly; they are preserved rather than used as a like-for-like speed claim.',
 'This does not establish 10-15 seconds from Play to the usable Minecraft menu or an improvement over another launcher.'],
 'backendTests':counts,'backendPassed':sum(counts.values()),'gameStarted':False,'profileModified':False,'nativeGraphicsChanged':False}
(report/'PERFORMANCE.json').write_text(json.dumps(record,indent=2),encoding='utf-8')
print(json.dumps(record,indent=2))
