#!/usr/bin/env python3
"""Upload the same verified dist files to one destination. No deletion, clobber or retries.
Failures are nonzero; CI marks only publishing steps continue-on-error.
"""
import hashlib, os, pathlib, re, subprocess, sys

def digest(path):
    h=hashlib.sha256()
    with path.open('rb') as f:
        for chunk in iter(lambda:f.read(1024*1024),b''): h.update(chunk)
    return h.hexdigest()

def run(args):
    return subprocess.run(args, text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, errors='replace')

def safe_error(result):
    # Only bounded, known diagnostics; never print raw HTTP body or secrets.
    out=result.stdout or ''
    codes=re.findall(r'HTTP\s+([1-5]\d\d)',out)
    rid=re.findall(r'request-id=([a-fA-F0-9-]{8,64})',out)
    return f'exit {result.returncode}'+(f'; HTTP {codes[-1]}' if codes else '')+(f'; request ID {rid[-1]}' if rid else '')

def main():
    destination=sys.argv[1]; platform=sys.argv[2]
    if destination not in ('serv00','github','verify') or platform not in ('android','arch','windows'): raise SystemExit('Invalid destination/platform')
    files=sorted(pathlib.Path('dist').iterdir(),key=lambda p:(p.suffix in ('.txt','.sha256'),p.name))
    if not files or any(not p.is_file() or not p.stat().st_size or not re.fullmatch(r'[A-Za-z0-9._-]+',p.name) for p in files): raise SystemExit('Invalid build output')
    sums={p.name:digest(p) for p in files}
    manifest=next((p for p in files if p.name.lower().endswith('sha256sums.txt')),None)
    if manifest is None: raise SystemExit('Missing SHA-256 manifest')
    entries={}
    for line in manifest.read_text(encoding='utf-8-sig').splitlines():
        h,name=line.split(maxsplit=1); name=name.removeprefix('*').removeprefix('./'); entries[name]=h.lower()
    if entries!={n:h for n,h in sums.items() if n!=manifest.name}: raise SystemExit('Manifest mismatch')
    if destination=='verify':
        for n,h in sums.items(): print(f'{n}: {h}')
        return 0
    tag=f"ci-{os.environ.get('GITHUB_RUN_ID','local')}-{os.environ.get('GITHUB_RUN_ATTEMPT','1')}-{platform}"
    summary=[f'### {platform} — {destination}', '', '| File | SHA-256 | Result |','|---|---|---|']
    failed=False; create=None; link=''
    if destination=='github':
        create=run(['gh','release','create',tag,'--target',os.environ['GITHUB_SHA'],'--draft','--prerelease','--title',f'PatternForge {platform} CI {tag}','--notes','Unpublished test build; requires manual review.'])
        # No reuse of an existing tag or release, no overwrites.
        if create.returncode==0:
            view=run(['gh','release','view',tag,'--json','url,isDraft','--jq','if .isDraft then .url else "" end'])
            if view.returncode==0 and re.fullmatch(r'https://github\.com/[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+/releases/[^\s|]+',view.stdout.strip()): link=view.stdout.strip()
            else: failed=True;create=None
    for p in files:
        if digest(p)!=sums[p.name]: result='Failed: file changed after validation'; failed=True
        elif destination=='github' and (create is None or create.returncode or not link):
            result='Failed: draft creation/verification '+(safe_error(create) if create else 'unavailable');failed=True
        else:
            try:
                r=run(['bash','scripts/upload-serv00.sh',p.as_posix()] if destination=='serv00' else ['gh','release','upload',tag,p.as_posix()])
                if r.returncode: result='Failed: '+safe_error(r);failed=True
                else: result='Accepted'+(f' ([draft]({link}))' if link else ' by BuildHub; no verified download URL returned')
            except OSError as e: result='Failed: executable unavailable';failed=True
        summary.append(f'| {p.name} | `{sums[p.name]}` | {result} |')
        print(f'{p.name}: {result}')
    summary.append('')
    if os.getenv('GITHUB_STEP_SUMMARY'):
        with open(os.environ['GITHUB_STEP_SUMMARY'],'a',encoding='utf-8') as f:f.write('\n'.join(summary)+'\n')
    return int(failed)

if __name__=='__main__':
    try: sys.exit(main())
    except (OSError,ValueError,KeyError,SystemExit) as e:
        if isinstance(e,SystemExit) and isinstance(e.code,int): raise
        # No arbitrary subprocess stderr, paths or secrets in summary.
        message=str(e) if isinstance(e,SystemExit) else type(e).__name__
        print('Publication preparation failed: '+message,file=sys.stderr)
        if os.getenv('GITHUB_STEP_SUMMARY'):
            with open(os.environ['GITHUB_STEP_SUMMARY'],'a',encoding='utf-8') as f:
                f.write(f'\n### {sys.argv[1]}\nPublication preparation failed: {message}\n')
        sys.exit(1)
