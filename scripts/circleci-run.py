#!/usr/bin/env python3
"""CircleCI-only orchestration; no artifact service, no shell interpolation of credentials."""
import datetime, hashlib, json, os, pathlib, re, shutil, subprocess, sys, tempfile, traceback, urllib.parse, urllib.request, zipfile
from pathlib import Path

ROOT=Path(__file__).resolve().parent.parent
os.chdir(ROOT)
if hasattr(sys.stdout,"reconfigure"): sys.stdout.reconfigure(encoding="utf-8",errors="replace")
if hasattr(sys.stderr,"reconfigure"): sys.stderr.reconfigure(encoding="utf-8",errors="replace")
WINDOWS=os.name=='nt'
SECRET_KEYS=('SERV00_UPLOAD_TOKEN','SERV00_UPLOAD_URL','CI_RELEASE_GITHUB_TOKEN','CIRCLECI_API_TOKEN','CIRCLE_TOKEN','GH_TOKEN','GITHUB_TOKEN','PF_KEYSTORE_PASSWORD','PF_KEY_PASSWORD')
SECRETS=sorted({v for k,v in os.environ.items() if len(v)>=4 and (k in SECRET_KEYS or re.search(r'(TOKEN|PASSWORD|SECRET|PRIVATE_KEY|API_KEY)',k,re.I))},key=len,reverse=True)
DELIVER=os.getenv('PF_DELIVERY','false').lower()=='true'
REPO=os.getenv('CIRCLE_PROJECT_USERNAME','')+'/'+os.getenv('CIRCLE_PROJECT_REPONAME','')
if REPO=='/':
    match=re.search(r'github\.com[:/]([A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+?)(?:\.git)?$',os.getenv('CIRCLE_REPOSITORY_URL',''))
    if match: REPO=match.group(1)
RUN=os.getenv('CIRCLE_WORKFLOW_ID','local')
JOB=os.getenv('CIRCLE_BUILD_NUM','local')
BASE_ENV=os.environ.copy()
for k in list(BASE_ENV):
    if k in SECRET_KEYS or re.search(r'(TOKEN|PASSWORD|SECRET|PRIVATE_KEY|API_KEY)',k,re.I): BASE_ENV.pop(k,None)
# Do not pass delivery secrets into Gradle or installers.
META={k:os.getenv(k,'') for k in ('CIRCLE_BUILD_NUM','CIRCLE_BUILD_URL','CIRCLE_JOB','CIRCLE_WORKFLOW_ID','CIRCLE_WORKFLOW_JOB_ID','CIRCLE_PIPELINE_ID','CIRCLE_PIPELINE_NUMBER','CIRCLE_SHA1','CIRCLE_BRANCH','CIRCLE_PROJECT_USERNAME','CIRCLE_PROJECT_REPONAME','CIRCLE_NODE_INDEX','CIRCLE_NODE_TOTAL')}

def redact(s):
    for v in SECRETS: s=s.replace(v,'[REDACTED]')
    return s

def sha(p):
    h=hashlib.sha256()
    with Path(p).open('rb') as f:
        for chunk in iter(lambda:f.read(1024*1024),b''): h.update(chunk)
    return h.hexdigest()

def executable(name):
    return shutil.which(name,path=BASE_ENV.get('PATH'))

def run(args,log,env=None,check=True,input_bytes=None):
    args=[str(a) for a in args]; env=BASE_ENV if env is None else env
    if WINDOWS and args[0].lower().endswith(('.bat','.cmd')):
        args=['cmd.exe','/d','/c',*args]
    with log.open('a',encoding='utf-8') as f:
        header='\n>>> '+redact(' '.join(args))+'\n'; f.write(header);f.flush();print(header,flush=True)
        with subprocess.Popen(args,stdout=subprocess.PIPE,stderr=subprocess.STDOUT,stdin=subprocess.PIPE if input_bytes is not None else subprocess.DEVNULL,env=env) as p:
            if input_bytes is not None:
                try: p.stdin.write(input_bytes);p.stdin.close()
                except BrokenPipeError: pass
            for raw in iter(p.stdout.readline,b''):
                line=redact(raw.decode('utf-8',errors='replace')); f.write(line);f.flush();print(line,end='',flush=True)
            code=p.wait()
        f.write(f'\nEXIT={code}\n'); print(f'EXIT={code}',flush=True)
    if check and code: raise RuntimeError(f'Command failed ({code}): {Path(args[0]).name}')
    return code

def download(url,dst,expected=None,log=None):
    message='Downloading '+url
    print(message,flush=True)
    if log:
        with log.open('a',encoding='utf-8') as f:f.write(message+'\n')
    with urllib.request.urlopen(url,timeout=90) as r, dst.open('wb') as f: shutil.copyfileobj(r,f)
    if expected and sha(dst)!=expected: raise RuntimeError('Tool SHA-256 mismatch')

def unzip(src,dst):
    with zipfile.ZipFile(src) as z:
        for entry in z.infolist():
            p=(dst/entry.filename).resolve()
            if not p.is_relative_to(dst.resolve()): raise ValueError('Unsafe ZIP entry')
            z.extract(entry,dst)
            if not WINDOWS and p.is_file():
                mode=(entry.external_attr>>16)&0o777
                if mode: p.chmod(mode)

def prepare(platform,log,tools):
    if platform=='arch':
        run(['pacman','-Syu','--noconfirm','--needed','jdk17-openjdk','fontconfig','freetype2','libx11','libxext','libxi','libxrender','libxtst','alsa-lib','mesa','unzip','zip','ca-certificates'],log)
        java=Path('/usr/lib/jvm/java-17-openjdk')
    elif WINDOWS:
        candidates=[Path(os.environ.get('JAVA_HOME','/nonexistent'))]+list(Path('C:/Program Files/Eclipse Adoptium').glob('jdk-17*'))+list(Path('C:/Program Files/Java').glob('jdk-17*'))+list(Path('C:/Program Files/Microsoft').glob('jdk-17*'))
        def jdk17(p): return (p/'release').is_file() and re.search(r'JAVA_VERSION="17(?:\.|\")',(p/'release').read_text(errors='replace')) and (p/'bin/jpackage.exe').is_file()
        java=next((p for p in candidates if jdk17(p)),None)
        if java is None:
            run(['choco','install','temurin17','-y','--no-progress'],log)
            java=next((p for p in Path('C:/Program Files/Eclipse Adoptium').glob('jdk-17*') if jdk17(p)),None)
        if java is None: raise RuntimeError('JDK 17 not found')
    else:
        java=Path(os.environ.get('JAVA_HOME','/nonexistent'))
        if not (java/'release').is_file() or not re.search(r'JAVA_VERSION="17(?:\.|\")',(java/'release').read_text(errors='replace')):
            run(['sudo','apt-get','update'],log);run(['sudo','apt-get','install','-y','openjdk-17-jdk'],log)
            java=Path('/usr/lib/jvm/java-17-openjdk-amd64')
    BASE_ENV['JAVA_HOME']=str(java)
    BASE_ENV['PATH']=str(java/'bin')+os.pathsep+BASE_ENV['PATH']
    if not executable('gh'):
        # Release delivery dependency is deliberately best-effort; compilation must not depend on it.
        print('GitHub CLI absent; GitHub upload will be reported separately if unavailable.',flush=True)
    run([java/'bin'/('java.exe' if WINDOWS else 'java'),'-version'],log)
    gradle_zip=tools/'gradle.zip'; gradle=tools/'gradle-8.14.3'
    download('https://services.gradle.org/distributions/gradle-8.14.3-bin.zip',gradle_zip,'bd71102213493060956ec229d946beee57158dbd89d0e62b91bca0fa2c5f3531',log)
    unzip(gradle_zip,tools);gradle_zip.unlink()
    if not WINDOWS:(gradle/'bin/gradle').chmod(0o755)
    BASE_ENV['PATH']=str(gradle/'bin')+os.pathsep+BASE_ENV['PATH']
    sdk=Path(os.environ.get('ANDROID_HOME') or os.environ.get('ANDROID_SDK_ROOT') or str(tools/'sdk'))
    # On Windows an MSYS path from the shell is not a native Python path.
    if WINDOWS and re.match(r'^/[a-zA-Z]/',str(sdk)): sdk=Path(str(sdk)[1]+':'+str(sdk)[2:])
    sdk.mkdir(parents=True,exist_ok=True)
    manager_name='sdkmanager.bat' if WINDOWS else 'sdkmanager'
    managers=list((sdk/'cmdline-tools').glob('*/bin/'+manager_name))
    if not managers:
        z=tools/'sdk.zip'; platform_name='win' if WINDOWS else 'linux'
        expected='98b565cb657b012dae6794cefc0f66ae1efb4690c699b78a614b4a6305b003' if WINDOWS else '7ec965280a073311c339e571cd5de778b9975026cfbe79f2b1cdcb1e15317ee'
        download(f'https://dl.google.com/android/repository/commandlinetools-{platform_name}-13114758_latest.zip',z,expected,log)
        extracted=tools/'sdk-extract';unzip(z,extracted);z.unlink()
        dest=sdk/'cmdline-tools'/'19.0';dest.parent.mkdir(parents=True,exist_ok=True);shutil.move(str(extracted/'cmdline-tools'),str(dest));managers=[dest/'bin'/manager_name]
    manager=next((x for x in managers if x.parent.parent.name=='latest'),managers[-1])
    if not WINDOWS: manager.chmod(0o755)
    BASE_ENV.update(ANDROID_HOME=str(sdk),ANDROID_SDK_ROOT=str(sdk),PF_TOOL_DIR=str(tools))
    if not (sdk/'platforms/android-35/android.jar').is_file() or not (sdk/'build-tools/35.0.0').is_dir():
        run([manager,'--sdk_root='+str(sdk),'--licenses'],log,input_bytes=b'y\n'*200)
        run([manager,'--sdk_root='+str(sdk),'platform-tools','platforms;android-35','build-tools;35.0.0'],log,input_bytes=b'y\n'*200)
    return gradle/'bin'/('gradle.bat' if WINDOWS else 'gradle'),sdk

def delivery_env(target):
    if REPO.lower()!='aasoftir/patternforge': raise RuntimeError('CircleCI repository identity does not match PatternForge')
    e=BASE_ENV.copy()
    if target=='serv00': e.update({k:os.environ[k] for k in ('SERV00_UPLOAD_URL','SERV00_UPLOAD_TOKEN') if k in os.environ})
    e.update(GITHUB_REPOSITORY=REPO,GH_REPO=REPO,GITHUB_SHA=os.getenv('CIRCLE_SHA1',''),GITHUB_REF_NAME=os.getenv('CIRCLE_BRANCH',''),GITHUB_RUN_ID='circle-'+RUN+'-'+JOB,GITHUB_RUN_ATTEMPT='1',GITHUB_RUN_NUMBER=JOB,GITHUB_WORKFLOW='CircleCI PatternForge',GITHUB_JOB=os.getenv('CIRCLE_JOB',''),GH_TOKEN=os.getenv('CI_RELEASE_GITHUB_TOKEN','') if target=='github' else '',GH_PROMPT_DISABLED='1')
    return e

def upload_bundle(bundle,log):
    code=run(['bash','scripts/upload-serv00.sh',bundle.relative_to(ROOT).as_posix()],log,env=delivery_env('serv00'),check=False)
    print('Diagnostics delivery: '+('accepted' if code==0 else f'failed (exit {code})'),flush=True)
    return code

def pack(folder,archive):
    with zipfile.ZipFile(archive,'w',zipfile.ZIP_DEFLATED,allowZip64=True) as z:
        for p in sorted(folder.rglob('*')):
            if p.is_file() and not p.is_symlink(): z.write(p,p.relative_to(folder).as_posix())

def gather(logdir):
    errors=[]
    roots=[ROOT/'composeApp/build/compose/logs',ROOT/'composeApp/build/compose/tmp',ROOT/'composeApp/build/reports',ROOT/'composeApp/build/test-results',ROOT/'build/reports',Path(BASE_ENV.get('GRADLE_USER_HOME',str(Path.home()/'.gradle')))/'daemon',Path('/home/pfbuild/.gradle/daemon')]
    for n,root in enumerate(roots):
        if not root.exists(): continue
        for p in root.rglob('*'):
            if not p.is_file() or p.is_symlink() or p.suffix.lower() not in ('.txt','.log','.xml','.json','.html','.csv','.properties'):continue
            try:
                dest=logdir/'diagnostics'/str(n)/p.relative_to(root);dest.parent.mkdir(parents=True,exist_ok=True);dest.write_text(redact(p.read_text(encoding='utf-8',errors='replace')),encoding='utf-8')
            except OSError: errors.append(str(p))
    for p in ROOT.glob('hs_err_pid*.log'):
        try: (logdir/p.name).write_text(redact(p.read_text(encoding='utf-8',errors='replace')),encoding='utf-8')
        except OSError: errors.append(str(p))
    (logdir/'metadata.json').write_text(redact(json.dumps({'run':META,'unreadable_files':errors},indent=2)),encoding='utf-8')

def publish(platform,log):
    # Verify once before either destination, then independently reverify via the existing publisher.
    run([sys.executable,'scripts/publish-build.py','verify',platform],log)
    if not DELIVER: print('Delivery disabled by pipeline parameter. No remote writes.');return
    results={}
    try: envs={target:delivery_env(target) for target in ('serv00','github')}
    except Exception as e:
        print('Both delivery destinations unavailable: '+type(e).__name__);return
    for target in ('serv00','github'):
        if target=='github' and not envs[target].get('GH_TOKEN'):
            results[target]=1;print('GitHub delivery unavailable: CI_RELEASE_GITHUB_TOKEN missing');continue
        if target=='serv00' and not all(envs[target].get(k) for k in ('SERV00_UPLOAD_URL','SERV00_UPLOAD_TOKEN')):
            results[target]=1;print('Serv00 delivery unavailable: context URL or token missing');continue
        if target=='github' and not executable('gh'):
            try:
                if WINDOWS:
                    run(['choco','install','gh','-y','--no-progress'],log,check=False)
                    envs['github']['PATH']=r'C:\Program Files\GitHub CLI'+os.pathsep+envs['github']['PATH']
                elif platform=='arch':
                    run(['pacman','-S','--noconfirm','--needed','github-cli'],log,check=False)
                else:
                    run(['sudo','apt-get','update'],log,check=False)
                    run(['sudo','apt-get','install','-y','gh'],log,check=False)
            except Exception: print('GitHub CLI installation failed; attempting both destinations anyway.')
        try: results[target]=run([sys.executable,'scripts/publish-build.py',target,platform],log,env=envs[target],check=False)
        except Exception as e: results[target]=1;print(f'{target} unavailable: {type(e).__name__}')
    print('Delivery status (0=accepted): '+json.dumps(results),flush=True)

def build(platform,logdir,tools):
    log=logdir/'build.log'
    gradle,sdk=prepare(platform,log,tools)
    run([sys.executable,'scripts/test-publish-build.py'],log)
    run([sys.executable,'scripts/test-circleci.py'],log)
    if platform=='android':
        run([gradle,'--no-daemon','--stacktrace',':composeApp:assemblePreview',':composeApp:desktopTest'],log)
        files=list((ROOT/'composeApp/build/outputs/apk/preview').glob('*.apk'))
        if len(files)!=1: raise RuntimeError('Expected exactly one APK')
        run([sdk/'build-tools/35.0.0/apksigner','verify','--verbose',files[0]],log)
        dist=ROOT/'dist';dist.mkdir(exist_ok=False)
        version=re.search(r'versionName = "([0-9.]+)"',(ROOT/'composeApp/build.gradle.kts').read_text()).group(1)
        p=dist/f'PatternForge-{version}-Android-preview.apk';shutil.copy2(files[0],p);(dist/'Android-SHA256SUMS.txt').write_text(f'{sha(p)}  {p.name}\n')
    elif platform=='arch':
        tools.parent.chmod(0o711)
        logdir.chmod(0o700)
        run(['bash','scripts/circleci-arch-build.sh'],log)
        shutil.copytree(ROOT/'composeApp/build/arch/dist',ROOT/'dist')
    else:
        run([gradle,'--no-daemon','--stacktrace',':composeApp:desktopTest'],log)
        run(['pwsh','-NoProfile','-File','scripts/package-windows.ps1'],log)
    publish(platform,log)

# API collector is a separate terminal job so checkout/setup/runner failure can be reported.
def get_json(url,token=None):
    if urllib.parse.urlsplit(url).scheme!='https': raise ValueError('Non-HTTPS API URL')
    req=urllib.request.Request(url,headers={'Circle-Token':token} if token else {})
    with urllib.request.urlopen(req,timeout=90) as r: return json.load(r)

def strip_urls(obj):
    if isinstance(obj,dict):return {k:strip_urls(v) for k,v in obj.items() if k!='output_url'}
    if isinstance(obj,list):return [strip_urls(x) for x in obj]
    return obj

def collect(folder):
    token=os.getenv('CIRCLECI_API_TOKEN') or os.getenv('CIRCLE_TOKEN')
    if not DELIVER: print('Delivery disabled; no collector uploads.');return
    if not token: print('Collector unavailable: optional CIRCLECI_API_TOKEN not configured; runner/checkout logs not exposed to in-job capture.');return
    notes=[];jobs=[];page=None
    while True:
        url=f'https://circleci.com/api/v2/workflow/{RUN}/job'+('?' + urllib.parse.urlencode({'page-token':page}) if page else '')
        try: response=get_json(url,token)
        except Exception as e: notes.append('Workflow job listing unavailable: '+type(e).__name__);break
        jobs.extend(response['items']);page=response.get('next_page_token')
        if not page: break
    for job in jobs:
        if job.get('name') not in ('android','arch','windows') or job.get('status')=='success': continue
        num=job.get('job_number'); sub=folder/f'job-{num}';sub.mkdir(exist_ok=True)
        (sub/'job.json').write_text(redact(json.dumps(strip_urls(job),indent=2)),encoding='utf-8')
        if not num: notes.append(f'{job.get("name")}: no job number; logs unavailable');continue
        try: info=get_json(f'https://circleci.com/api/v1.1/project/github/{REPO}/{num}',token)
        except Exception as e: notes.append(f'{num}: legacy job details unavailable: {type(e).__name__}');continue
        (sub/'steps.json').write_text(redact(json.dumps(strip_urls(info),indent=2)),encoding='utf-8')
        for i,step in enumerate(info.get('steps',[])):
            for j,action in enumerate(step.get('actions',[])):
                url=action.get('output_url')
                if not url: notes.append(f'{num}: step {i}/{j} has no exposed output URL');continue
                try:
                    # Presigned output URL: do not forward API credentials.
                    output=get_json(url)
                    (sub/f'step-{i}-{j}.json').write_text(redact(json.dumps(output,ensure_ascii=False)),encoding='utf-8')
                except Exception as e: notes.append(f'{num}: step {i}/{j} output unavailable: {type(e).__name__}')
    if not any(folder.glob('job-*')) and not notes: print('No failed build jobs found.');return
    (folder/'availability.txt').write_text('\n'.join(notes) or 'All exposed step outputs collected.',encoding='utf-8')
    archive=folder.parent/f'PatternForge-circleci-{RUN}-{JOB}-collector.zip';pack(folder,archive)
    try: upload_bundle(archive,folder.parent/'collector-upload.log')
    except Exception as e: print('Collector delivery failed: '+type(e).__name__)
    for note in notes: print(note)

def main():
    platform=sys.argv[1]
    if platform not in ('android','arch','windows','collect'): return 2
    # Use relative file names for Git Bash/curl on Windows. Never retain credentials in the archive.
    with tempfile.TemporaryDirectory(prefix='pf-circle-',dir=ROOT) as temp:
        base=Path(temp);logdir=base/'logs';logdir.mkdir();tools=base/'tools';tools.mkdir()
        if not WINDOWS and not executable('python'):
            bin_dir=tools/'bin';bin_dir.mkdir();(bin_dir/'python').symlink_to(sys.executable);BASE_ENV['PATH']=str(bin_dir)+os.pathsep+BASE_ENV['PATH']
        if platform=='collect':
            try: collect(logdir)
            except Exception as e: print('Collector unavailable: '+type(e).__name__)
            return 0
        try: build(platform,logdir,tools)
        except Exception:
            detail=redact(traceback.format_exc());print(detail);(logdir/'failure.txt').write_text(detail,encoding='utf-8')
            try:
                gather(logdir); archive=base/f'PatternForge-circleci-{RUN}-{JOB}-{platform}-failed.zip';pack(logdir,archive)
                if DELIVER: upload_bundle(archive,base/'failure-upload.log')
                else: print('Delivery disabled: failure archive not sent.')
            except Exception as e: print('Failed-build diagnostics delivery failed: '+type(e).__name__)
            return 1
        return 0
if __name__=='__main__':sys.exit(main())
