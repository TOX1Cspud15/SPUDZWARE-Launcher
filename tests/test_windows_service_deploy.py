import importlib.util
import json
from pathlib import Path
import re
import tempfile
import types
import unittest
from unittest.mock import patch
import zipfile

root=Path(__file__).resolve().parents[1]
spec=importlib.util.spec_from_file_location('deploy',root/'serverpc/updater/prepare_windows_service.py')
deploy=importlib.util.module_from_spec(spec);spec.loader.exec_module(deploy)
ORIGINAL=b'tunnel: example\ningress:\n  - hostname: api.spudzware.net\n    path: ^/api/launcher/local-host/tunnel$\n    service: http://127.0.0.1:3300\n  - hostname: api.spudzware.net\n    service: http://127.0.0.1:3001\n  - service: http_status:404\n'

class Deployment(unittest.TestCase):
    def test_only_new_rule_added(self):
        for old in (ORIGINAL,ORIGINAL.replace(b'\n',b'\r\n')):
            updated=deploy.config_candidate(old)
            newline=b'\r\n' if b'\r\n' in old else b'\n'
            rule=newline.join([b'  - hostname: api.spudzware.net',b'    path: ^/api/launcher/update(/.*)?$',b'    service: http://127.0.0.1:3310',b''])
            self.assertEqual(updated.replace(rule,b'',1),old)

    def test_existing_updater_or_ambiguous_ingress_refused(self):
        for original in (deploy.config_candidate(ORIGINAL),ORIGINAL+ORIGINAL,b'no ingress'):
            with self.assertRaises(RuntimeError):deploy.config_candidate(original)

    def test_regex_does_not_capture_other_apis(self):
        regex=re.compile(deploy.RULE_PATH)
        for p in ('/api/launcher/update/latest','/api/launcher/update/admin/publish','/api/launcher/update/files/setup.exe'):
            self.assertIsNotNone(regex.search(p))
        for p in ('/api/launcher/updater','/api/launcher/local-host/tunnel','/api/auth/me'):
            self.assertIsNone(regex.search(p))

    def validate_fake(self,invalid=False,unrelated=False):
        def run(args):
            if args[-1]=='validate':
                if invalid:raise RuntimeError('invalid')
                return 'valid'
            is_candidate=args[2]=='candidate';url=args[-1]
            if '/api/launcher/update/' in url and url.startswith('https://api.'):
                return 'Matched rule #0\nservice: http://127.0.0.1:3310\n'
            number=1 if not is_candidate else (3 if unrelated else 2)
            return f'Matched rule #{number}\nservice: http://127.0.0.1:3001\n'
        with patch.object(deploy,'run',side_effect=run):deploy.validate_routes('cloudflared','original','candidate')

    def test_route_guards_pass(self):self.validate_fake()
    def test_bad_route_or_validator_refused(self):
        for kwargs in ({'invalid':True},{'unrelated':True}):
            with self.assertRaises(RuntimeError):self.validate_fake(**kwargs)

    def test_bundle_verification(self):
        bundle=root/'Output/SPUDZWARE-Windows-Updater-Server/windows-updater-service.zip'
        self.assertEqual(set(deploy.verify_bundle(bundle)),deploy.FILES)
        with tempfile.TemporaryDirectory() as folder:
            bad=Path(folder)/'bad.zip'
            with zipfile.ZipFile(bundle) as z,zipfile.ZipFile(bad,'w') as altered:
                for name in z.namelist():altered.writestr(name,b'changed' if name.endswith('windows-service.mjs') else z.read(name))
            with self.assertRaises(RuntimeError):deploy.verify_bundle(bad)

    def test_no_existing_container_restart_or_replacement_commands(self):
        source=(root/'serverpc/updater/prepare_windows_service.py').read_text()
        for forbidden in ('docker compose','docker-compose','systemctl restart',"'docker','rm'", "'docker','stop'", "'docker','restart'"):
            self.assertNotIn(forbidden,source)
        self.assertIn("'docker','start',owned_id",source)
        self.assertIn("current['State']['StartedAt'] != expected['startedAt']",source)

if __name__=='__main__':unittest.main()
