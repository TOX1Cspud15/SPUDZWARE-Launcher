from pathlib import Path
root=Path(__file__).resolve().parents[2]
# Retain the previous published test reports; run the same production-component
# regressions against this candidate in its own report directory.
s=(root/'tests/desktop-browse113.mjs').read_text(encoding='utf-8').replace("Reports/desktop-browse113","Reports/desktop-modpacks114/browse-regression").replace('Preview & install pack','Install modpack')
(root/'tests/desktop-modpacks114-browse.mjs').write_text(s,encoding='utf-8')
p=root/'tests/desktop-browse113-fixture.tsx';s=p.read_text(encoding='utf-8')
s=s.replace('filename:`${projectId}.jar`','filename:projectId===\'fixture-pack\'?`${projectId}.mrpack`:`${projectId}.jar`')
p.write_text(s,encoding='utf-8')
s=(root/'tests/ui_packs.mjs').read_text(encoding='utf-8').replace('Create new instance & import','Install modpack').replace('await dialog.getByLabel("Loader release").isDisabled(),true','await dialog.getByLabel("Loader release").getAttribute("readonly"),""').replace('tests/v04-ui-packs-results.json','Reports/desktop-modpacks114/REVIEW-REGRESSION.json').replace('tests/artifacts/v04-pack-review.png','Reports/desktop-modpacks114/GENERIC-PACK-REVIEW.png')
(root/'tests/desktop-modpacks114-reviews.mjs').write_text(s,encoding='utf-8')
