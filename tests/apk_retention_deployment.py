from pathlib import Path
import importlib.util,json,hashlib,tempfile,unittest,zipfile
ROOT=Path(__file__).resolve().parents[1]
spec=importlib.util.spec_from_file_location('retention',ROOT/'serverpc/updater/prepare_apk_retention.py');m=importlib.util.module_from_spec(spec);spec.loader.exec_module(m)
ZIP=ROOT/'Output/SPUDZWARE-APK-Retention-Server-20261106/apk-retention-service.zip'
class Guards(unittest.TestCase):
    def test_package_matches_current_three_exact_sources(self):
        content=m.package(ZIP);self.assertEqual(set(content),m.TARGETS)
        for name,value in content.items():self.assertEqual(value,(ROOT/name).read_bytes())
    def test_preconditions_match_the_pre_change_server_checkpoint(self):
        before=json.loads((ROOT/'Reports/apk-retention-20261106/BASELINE.json').read_text())
        for name,expected in m.EXPECTED.items():self.assertEqual(expected,before[name])
        self.assertEqual(m.ADDED,{'serverpc/updater/apk-retention.mjs'})
    def altered(self,mutate):
        with tempfile.TemporaryDirectory(dir=ROOT/'Build') as folder:
            p=Path(folder)/'bad.zip'
            with zipfile.ZipFile(ZIP) as old,zipfile.ZipFile(p,'w') as new:
                content={n:old.read(n) for n in old.namelist()};mutate(content)
                for name,data in content.items():new.writestr(name,data)
            with self.assertRaises(RuntimeError):m.package(p)
    def test_wrong_module_hash_is_rejected(self):self.altered(lambda c:c.update({'serverpc/updater/apk-retention.mjs':b'changed'}))
    def test_unrelated_or_escaping_paths_are_rejected(self):self.altered(lambda c:c.update({'../outside':b'bad'}))
    def test_registry_and_secret_files_are_never_deployment_targets(self):
        self.assertTrue(all(n.startswith('serverpc/updater/') and n.endswith('.mjs') for n in m.TARGETS));self.assertNotIn('launcher-releases.json',m.TARGETS)
if __name__=='__main__':unittest.main()
