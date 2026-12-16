#!/usr/bin/env python3
"""No external calls: regression tests of orchestration and diagnostic collection."""
import importlib.util, json, os, pathlib, tempfile, unittest, zipfile
from unittest.mock import patch
spec=importlib.util.spec_from_file_location('ci',pathlib.Path(__file__).with_name('circleci-run.py'))
ci=importlib.util.module_from_spec(spec);spec.loader.exec_module(ci)
class Tests(unittest.TestCase):
    def setUp(self): self.temp=tempfile.TemporaryDirectory();self.folder=pathlib.Path(self.temp.name);self.log=self.folder/'log'
    def tearDown(self):self.temp.cleanup()
    def test_delivery_both_even_when_first_fails(self):
        calls=[]
        def fake(args,*a,**kw):
            calls.append(args[2]);return 1 if args[2]=='serv00' else 0
        with patch.object(ci,'DELIVER',True),patch.object(ci,'run',side_effect=fake),patch.object(ci,'delivery_env',return_value={'GH_TOKEN':'test','SERV00_UPLOAD_URL':'https://example.invalid','SERV00_UPLOAD_TOKEN':'test'}),patch.object(ci,'executable',return_value='gh'):
            ci.publish('arch',self.log)
        self.assertEqual(calls,['verify','serv00','github'])
    def test_github_failure_not_build_failure(self):
        calls=[]
        def fake(args,*a,**kw):
            calls.append(args[2]);return 1 if args[2]=='github' else 0
        with patch.object(ci,'DELIVER',True),patch.object(ci,'run',side_effect=fake),patch.object(ci,'delivery_env',return_value={'GH_TOKEN':'test','SERV00_UPLOAD_URL':'https://example.invalid','SERV00_UPLOAD_TOKEN':'test'}),patch.object(ci,'executable',return_value='gh'):
            ci.publish('windows',self.log)
        self.assertEqual(calls,['verify','serv00','github'])
    def test_dry_run(self):
        with patch.object(ci,'DELIVER',False),patch.object(ci,'run') as run,patch.object(ci,'delivery_env') as env:
            ci.publish('android',self.log)
            self.assertEqual(run.call_count,1);env.assert_not_called()
    def test_invalid_manifest_is_fatal(self):
        with patch.object(ci,'run',side_effect=RuntimeError('manifest invalid')),patch.object(ci,'delivery_env') as env:
            with self.assertRaises(RuntimeError):ci.publish('arch',self.log)
            env.assert_not_called()
    def test_credentials_separate(self):
        with patch.object(ci,'REPO','AASoftIR/patternforge'),patch.dict(os.environ,{'SERV00_UPLOAD_URL':'https://example.invalid/ci.php','SERV00_UPLOAD_TOKEN':'serv-secret','CI_RELEASE_GITHUB_TOKEN':'gh-secret'}):
            serv=ci.delivery_env('serv00');github=ci.delivery_env('github')
            self.assertEqual(serv['SERV00_UPLOAD_TOKEN'],'serv-secret');self.assertFalse(serv['GH_TOKEN']);self.assertEqual(github['GH_TOKEN'],'gh-secret');self.assertNotIn('SERV00_UPLOAD_TOKEN',github)
    def test_failure_logs_full_no_github(self):
        with patch.object(ci,'ROOT',self.folder),patch.object(ci,'DELIVER',True),patch.object(ci,'build',side_effect=RuntimeError('test failure')),patch.object(ci,'gather') as gather,patch.object(ci,'upload_bundle') as upload,patch.object(ci.sys,'argv',['ci','arch']):
            def check_zip(p,log):
                with zipfile.ZipFile(p) as z:self.assertIn('test failure',z.read('failure.txt').decode())
                return 0
            upload.side_effect=check_zip
            self.assertEqual(ci.main(),1);gather.assert_called_once();upload.assert_called_once()
    def test_collect_failed_steps_and_gaps(self):
        folder=self.folder/'logs';folder.mkdir();calls=[]
        def fake(url,token=None):
            calls.append((url,token))
            if '/api/v2/' in url:return {'items':[{'name':'arch','status':'failed','job_number':123},{'name':'android','status':'success','job_number':124}]}
            if '/api/v1.1/' in url:return {'steps':[{'actions':[{'output_url':'https://example.invalid/log'},{'has_output':False}]}]}
            return [{'message':'complete output\n'}]
        def upload(p,log):
            with zipfile.ZipFile(p) as z:
                self.assertEqual(json.loads(z.read('job-123/step-0-0.json')),[{'message':'complete output\n'}]);self.assertNotIn('output_url',z.read('job-123/steps.json').decode());self.assertIn('no exposed output URL',z.read('availability.txt').decode())
            return 0
        with patch.dict(os.environ,{'CIRCLECI_API_TOKEN':'circle-secret'}),patch.object(ci,'DELIVER',True),patch.object(ci,'REPO','AASoftIR/patternforge'),patch.object(ci,'get_json',side_effect=fake),patch.object(ci,'upload_bundle',side_effect=upload):ci.collect(folder)
        self.assertEqual(calls[-1],('https://example.invalid/log',None));self.assertFalse(any('124' in x[0] for x in calls))
    def test_redaction(self):
        with patch.object(ci,'SECRETS',['secret-token']):self.assertEqual(ci.redact('whole log secret-token after'),'whole log [REDACTED] after')
if __name__=='__main__':unittest.main()
