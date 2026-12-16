#!/usr/bin/env python3
"""Offline publication tests: same local bytes, independent destinations, draft only."""
import importlib.util, os, pathlib, tempfile, unittest, subprocess, sys
from unittest.mock import patch
spec=importlib.util.spec_from_file_location('publish',pathlib.Path(__file__).with_name('publish-build.py'));pub=importlib.util.module_from_spec(spec);spec.loader.exec_module(pub)
class PublishTests(unittest.TestCase):
    def setUp(self):
        self.t=tempfile.TemporaryDirectory(); self.old=os.getcwd();os.chdir(self.t.name)
        pathlib.Path('dist').mkdir();self.apk=pathlib.Path('dist/app.apk');self.apk.write_bytes(b'build bytes');self.hash=pub.digest(self.apk)
        pathlib.Path('dist/Android-SHA256SUMS.txt').write_text(self.hash+'  app.apk\n')
        self.calls=[];self.env=patch.dict(os.environ,{'GITHUB_SHA':'a'*40,'GITHUB_RUN_ID':'123','GITHUB_RUN_ATTEMPT':'2','GITHUB_STEP_SUMMARY':'summary.md'});self.env.start()
    def tearDown(self):self.env.stop();os.chdir(self.old);self.t.cleanup()
    def call(self,dest,fn):
        with patch.object(sys,'argv',['publish',dest,'android']),patch.object(pub,'run',side_effect=fn): return pub.main()
    def test_independent_507_and_github_success(self):
        def fake(args):
            self.calls.append(args)
            if args[0]=='bash':return subprocess.CompletedProcess(args,1,'HTTP 507; request-id=abc123456789\n')
            if args[:3]==['gh','release','view']:return subprocess.CompletedProcess(args,0,'https://github.com/AASoftIR/patternforge/releases/tag/ci-123-2-android\n')
            return subprocess.CompletedProcess(args,0,'ok')
        self.assertEqual(self.call('serv00',fake),1);self.assertEqual(self.call('github',fake),0)
        self.assertIn('--draft',self.calls[2]); self.assertNotIn('--clobber',str(self.calls))
        self.assertEqual([a[-1] for a in self.calls if a[0]=='bash'],[a[-1] for a in self.calls if a[:3]==['gh','release','upload']])
        text=pathlib.Path('summary.md').read_text();self.assertIn('HTTP 507',text);self.assertIn(self.hash,text);self.assertIn('[draft]',text)
    def test_bad_manifest_blocks_both(self):
        self.apk.write_bytes(b'changed')
        with self.assertRaisesRegex(SystemExit,'Manifest mismatch'):self.call('verify',lambda a:self.fail('No network expected'))
    def test_github_failure_does_not_mutate_files(self):
        def fake(args):return subprocess.CompletedProcess(args,1,'HTTP 403')
        self.assertEqual(self.call('github',fake),1);self.assertEqual(pub.digest(self.apk),self.hash)
        self.assertIn('HTTP 403',pathlib.Path('summary.md').read_text())
if __name__=='__main__':unittest.main()
