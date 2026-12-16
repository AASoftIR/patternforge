#!/usr/bin/env python3
"""Offline contract checks. No real HTTP requests or secrets."""
import json, os, pathlib, subprocess, sys, tempfile, unittest

SCRIPT = pathlib.Path(__file__).resolve().with_name('upload-serv00.sh')
MOCK = '''#!/usr/bin/env python3
import json, os, sys, pathlib
args=sys.argv[1:]
post='-F' in args
phase='post' if post else 'get'
with open(os.environ['MOCK_LOG'],'a') as f: f.write(json.dumps(args)+'\\n')
mode=os.environ.get('MOCK_MODE','success')
code=201 if post else 405
body={'ok':True} if post else {'ok':False,'error':'POST required'}
api='4.1'
if mode=='get404' and not post: code=404;body='not found';api=''
if mode=='post404' and post: code=404;body={'ok':False,'error':'not found'}
if mode=='post404html' and post: code=404;body='not found';api=''
if mode=='storage' and post: code=507;body={'ok':False,'error':'storage quota exceeded'}
if mode=='storageprivate' and post: code=507;body={'ok':False,'error':'private '+os.environ['SERV00_UPLOAD_TOKEN']}
if mode=='unauthorized' and post: code=401;body={'ok':False,'error':'unauthorized'}
if mode=='redirect' and not post: code=301;body='redirect'
if mode=='unverified' and post: body={}
if mode=='false' and post: body={'ok':False}
if mode=='html' and post: body='html success'
if mode=='secret' and post: code=422;body={'ok':False,'error':'private '+os.environ['SERV00_UPLOAD_TOKEN']}
if mode=='transport' and post: sys.exit(28)
headers='HTTP/1.1 200 Connection established\\r\\n\\r\\nHTTP/2 '+str(code)+'\\r\\n'
if api: headers+='x-buildhub-api: '+api+'\\r\\nx-request-id: 988eaffa00a9b209ec46b8f509317a60\\r\\n'
pathlib.Path(args[args.index('--dump-header')+1]).write_text(headers+'\\r\\n')
pathlib.Path(args[args.index('--output')+1]).write_text(json.dumps(body) if isinstance(body,dict) else body)
print(code,end='')
'''
class Tests(unittest.TestCase):
    def invoke(self, mode='success', url='https://example.invalid/ci.php', token='private-mock-token', missing=False):
        with tempfile.TemporaryDirectory() as td:
            p=pathlib.Path(td); curl=p/'curl'; curl.write_text(MOCK);curl.chmod(0o755)
            (p/'dist').mkdir(); (p/'dist/checksums.txt').write_text('checksum');(p/'dist/app.apk').write_bytes(b'fake apk')
            log=p/'requests.jsonl'
            env={**os.environ,'PATH':str(p)+os.pathsep+os.environ['PATH'],'MOCK_LOG':str(log),'MOCK_MODE':mode,'SERV00_UPLOAD_URL':url,'SERV00_UPLOAD_TOKEN':token,'GITHUB_REPOSITORY':'AASoftIR/patternforge'}
            args=['bash',str(SCRIPT),'dist/checksums.txt','dist/app.apk']+(['dist/missing'] if missing else [])
            r=subprocess.run(args,cwd=p,env=env,capture_output=True,text=True,timeout=15)
            self.assertNotIn(token,r.stdout+r.stderr)
            self.assertFalse(list(p.glob('.serv00-upload.*')))
            req=[json.loads(x) for x in log.read_text().splitlines()] if log.exists() else []
            return r,req
    def test_success_binary_first(self):
        r,req=self.invoke(); self.assertEqual(r.returncode,0,r.stderr);self.assertEqual(len(req),3)
        self.assertNotIn('-H',req[0]);self.assertIn('file=@dist/app.apk',req[1]);self.assertIn('file=@dist/checksums.txt',req[2]);self.assertIn('repository=AASoftIR/patternforge',req[1]);self.assertIn('BuildHub API=4.1',r.stdout)
        for a in req: self.assertEqual(a[-1],'https://example.invalid/ci.php?api=upload');self.assertNotIn('-L',a)
    def test_url_forms(self):
        for url in ('https://example.invalid','https://example.invalid/','https://example.invalid/ci.php/','https://example.invalid/ci.php?api=upload'):
            with self.subTest(url=url):
                r,req=self.invoke(url=url);self.assertEqual(r.returncode,0,r.stderr);self.assertEqual(req[0][-1],'https://example.invalid/ci.php?api=upload')
    def test_bad_configuration(self):
        for url in ('http://example.invalid/ci.php','https://example.invalid/wrong/path','https://example.invalid/ci.php?token=secret','https://u:p@example.invalid/ci.php','https://example.invalid/ci.php#x','https://example.invalid/ci.php?api=other'):
            with self.subTest(url=url):
                r,req=self.invoke(url=url);self.assertNotEqual(r.returncode,0);self.assertEqual(req,[])
    def test_get404(self):
        r,req=self.invoke('get404');self.assertNotEqual(r.returncode,0);self.assertEqual(len(req),1);self.assertIn('HTTP 404',r.stdout);self.assertIn('BuildHub API=absent',r.stdout)
    def test_post404(self):
        r,req=self.invoke('post404');self.assertNotEqual(r.returncode,0);self.assertEqual(len(req),2);self.assertIn('upload: HTTP 404; BuildHub API=4.1',r.stdout)
    def test_post404_html(self):
        r,req=self.invoke('post404html');self.assertNotEqual(r.returncode,0);self.assertIn('upload: HTTP 404; BuildHub API=absent',r.stdout)
    def test_auth(self):
        r,req=self.invoke('unauthorized');self.assertNotEqual(r.returncode,0);self.assertIn('HTTP 401',r.stdout)
    def test_redirect(self):
        r,req=self.invoke('redirect');self.assertNotEqual(r.returncode,0);self.assertEqual(len(req),1)
    def test_unverified_success(self):
        for mode in ('unverified','false','html'):
            with self.subTest(mode=mode):
                r,req=self.invoke(mode);self.assertNotEqual(r.returncode,0);self.assertEqual(len(req),2);self.assertNotIn('Serv00 accepted',r.stdout)
    def test_error_redaction(self):
        r,req=self.invoke('secret');self.assertNotEqual(r.returncode,0);self.assertIn('details withheld',r.stdout)
    def test_no_retry_after_transport_failure(self):
        r,req=self.invoke('transport');self.assertNotEqual(r.returncode,0);self.assertEqual(len(req),2);self.assertIn('commit unknown',r.stderr)
    def test_storage_failure(self):
        for mode in ('storage','storageprivate'):
            with self.subTest(mode=mode):
                r,req=self.invoke(mode);self.assertNotEqual(r.returncode,0);self.assertEqual(len(req),2)
                self.assertIn('HTTP 507',r.stdout);self.assertIn('insufficient storage (507)',r.stderr)
                self.assertIn('8 bytes',r.stdout);self.assertNotIn('Serv00 accepted',r.stdout)
        r,req=self.invoke('storage');self.assertIn('storage quota exceeded',r.stdout)
    def test_missing_file(self):
        r,req=self.invoke(missing=True);self.assertNotEqual(r.returncode,0);self.assertEqual(req,[])
if __name__=='__main__': unittest.main(verbosity=2)
