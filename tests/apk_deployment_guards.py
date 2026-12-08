from pathlib import Path
import importlib.util,hashlib,json,tempfile,unittest,zipfile
from unittest.mock import patch
ROOT=Path(__file__).resolve().parents[1]
spec=importlib.util.spec_from_file_location('apk_deploy',ROOT/'serverpc/updater/prepare_apk_updates.py');m=importlib.util.module_from_spec(spec);spec.loader.exec_module(m)
class DeployGuards(unittest.TestCase):
    def archive(self,folder,change=None):
        data={name:(b'{"schema":1,"enabled":true}' if name=='apk-updates.json' else b'// fixture') for name in m.TARGETS}
        manifest={'schema':1,'previous':m.EXPECTED,'files':{name:m.digest(value) for name,value in data.items()}}
        if change:change(data,manifest)
        p=Path(folder)/'package.zip'
        with zipfile.ZipFile(p,'w') as z:
            for name,value in data.items():z.writestr(name,value)
            z.writestr('MANIFEST.json',json.dumps(manifest))
        return p
    def test_exact_source_and_explicit_mode_package(self):
        with tempfile.TemporaryDirectory(dir=ROOT/'Build') as folder:self.assertEqual(set(m.package(self.archive(folder))),m.TARGETS)
    def test_unexpected_paths_cannot_be_written(self):
        with tempfile.TemporaryDirectory(dir=ROOT/'Build') as folder:
            p=self.archive(folder,lambda data,manifest:data.update({'../escape':b'bad'}))
            with self.assertRaises(RuntimeError):m.package(p)
    def test_tampered_source_hash_is_rejected(self):
        with tempfile.TemporaryDirectory(dir=ROOT/'Build') as folder:
            p=self.archive(folder,lambda data,manifest:data.update({'serverpc/updater/windows-service.mjs':b'changed'}))
            with self.assertRaises(RuntimeError):m.package(p)
    def test_wrong_live_baseline_is_rejected(self):
        with tempfile.TemporaryDirectory(dir=ROOT/'Build') as folder:
            p=self.archive(folder,lambda data,manifest:manifest.update({'previous':{}}))
            with self.assertRaises(RuntimeError):m.package(p)
    def test_disabled_or_unexpected_configuration_is_rejected(self):
        def change(data,manifest):data['apk-updates.json']=b'{"schema":1,"enabled":false}';manifest['files']['apk-updates.json']=m.digest(data['apk-updates.json'])
        with tempfile.TemporaryDirectory(dir=ROOT/'Build') as folder:
            with self.assertRaises(RuntimeError):m.package(self.archive(folder,change))
    def test_atomic_write_refuses_a_symlink_or_path_outside_updater(self):
        with tempfile.TemporaryDirectory(dir=ROOT/'Build') as folder:
            base=Path(folder)/'updater';base.mkdir();outside=Path(folder)/'outside.txt';outside.write_text('preserve')
            with patch.object(m,'BASE',base):
                with self.assertRaises(RuntimeError):m.atomic(outside,b'do not write')
                self.assertEqual(outside.read_text(),'preserve');m.atomic(base/'inside.txt',b'new source');self.assertEqual((base/'inside.txt').read_bytes(),b'new source')
    def test_expected_live_hashes_match_the_protected_before_copy(self):
        for name,expected in m.EXPECTED.items():self.assertEqual(m.digest((ROOT/'Reports/mobile-meta-live4043-4113/before'/name).read_bytes()),expected)
    def fixture_container(self):
        return {'Name':'/bridge','Id':'same-container','Image':'same-image','State':{'StartedAt':'same-start'},'Mounts':[{'Destination':'/servers','Source':'/data/servers','RW':True},{'Destination':'/mc-router','Source':'/data/router','RW':True}],'HostConfig':{'NetworkMode':'host','RestartPolicy':{'Name':'unless-stopped'}}}
    def test_docker_mount_order_is_not_a_container_configuration_change(self):
        row=self.fixture_container()
        with patch.object(m,'command',return_value=json.dumps([row])):first=m.container_facts()
        row['Mounts'].reverse()
        with patch.object(m,'command',return_value=json.dumps([row])):second=m.container_facts()
        self.assertEqual(first,second)
    def test_real_identity_restart_mount_or_permission_changes_still_fail_comparison(self):
        original=self.fixture_container()
        with patch.object(m,'command',return_value=json.dumps([original])):first=m.container_facts()
        for change in [lambda r:r.update({'Id':'other-container'}),lambda r:r.update({'Image':'other-image'}),lambda r:r['State'].update({'StartedAt':'new-start'}),lambda r:r['Mounts'][0].update({'Source':'/other'}),lambda r:r['Mounts'][0].update({'RW':False})]:
            row=json.loads(json.dumps(original));change(row)
            with patch.object(m,'command',return_value=json.dumps([row])):self.assertNotEqual(first,m.container_facts())
if __name__=='__main__':unittest.main()
