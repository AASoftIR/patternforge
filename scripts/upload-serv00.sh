#!/usr/bin/env bash
# BuildHub HTTP uploader. No credentials, raw response bodies or query strings in logs.
set -euo pipefail
: "${SERV00_UPLOAD_URL:?Configure SERV00_UPLOAD_URL}" "${SERV00_UPLOAD_TOKEN:?Configure SERV00_UPLOAD_TOKEN}"
[[ $# -gt 0 ]] || { echo 'No files specified' >&2; exit 1; }
endpoint=$(python - <<'PY'
import os, urllib.parse as u, re
raw=os.environ['SERV00_UPLOAD_URL'].strip()
try:
    v=u.urlsplit(raw)
    if v.scheme!='https' or not v.hostname or v.username is not None or v.password is not None or v.fragment or re.search(r'\s',raw):
        raise ValueError()
    _=v.port
    path=v.path.rstrip('/')
    if not path: path='/ci.php'
    if not path.endswith('.php') or any(p in ('.','..') for p in path.split('/')) or '%' in path:
        raise ValueError()
    if v.query and u.parse_qsl(v.query,keep_blank_values=True)!=[('api','upload')]:
        raise ValueError()
    if not os.environ['SERV00_UPLOAD_TOKEN'].strip() or any(c in os.environ['SERV00_UPLOAD_TOKEN'] for c in '\r\n'):
        raise ValueError()
except ValueError:
    raise SystemExit('Invalid Serv00 configuration. Use an HTTPS PHP endpoint such as https://files.aasoft-com.serv00.net/ci.php (or its root); optional ?api=upload only.')
print(u.urlunsplit((v.scheme,v.netloc,path,'api=upload','')))
PY
)
# Relative paths also work with native curl/Python under Windows Git Bash.
tmp=$(mktemp -d .serv00-upload.XXXXXX)
trap 'rm -rf -- "$tmp"' EXIT
headers="$tmp/headers"; response="$tmp/body"
# Give the binary priority over checksum files; validate the complete set first.
files=(); checksums=()
for file in "$@"; do
  [[ -f "$file" && -s "$file" ]] || { echo 'Missing/empty build file' >&2; exit 1; }
  case "$file" in *.txt|*.sha256) checksums+=("$file");; *) files+=("$file");; esac
done
common=(--proto '=https' --tlsv1.2 --silent --show-error --connect-timeout 25 --dump-header "$headers" --output "$response" --write-out '%{http_code}')
report_response() {
  python - "$headers" "$response" "$1" "$2" <<'PY'
import json,re,sys
from pathlib import Path
headers,body,phase,code=sys.argv[1:]
# Only the last response header block (not proxy CONNECT or 100 Continue).
h={}
for line in Path(headers).read_text(encoding='latin-1').splitlines():
    if line.startswith('HTTP/'): h={}
    elif ':' in line:
        k,v=line.split(':',1); h[k.lower()]=v.strip()
api=h.get('x-buildhub-api','')
rid=h.get('x-request-id','')
if not re.fullmatch(r'[0-9]{1,3}(?:\.[0-9]{1,3}){0,3}',api): api='absent'
if not re.fullmatch(r'[a-fA-F0-9-]{8,64}',rid): rid='absent'
# Avoid dumping arbitrary server text (which can contain credentials or private paths).
try:
    data=json.loads(Path(body).read_bytes()[:262144])
except (OSError,ValueError): data=None
err=data.get('error','') if isinstance(data,dict) else ''
err=err.lower() if isinstance(err,str) else ''
known={'post required':'POST required','repository required':'repository required','unauthorized':'unauthorized','forbidden':'forbidden','not found':'not found','invalid token':'invalid token','file required':'file required','request rejected':'request rejected','insufficient storage':'insufficient storage','disk quota exceeded':'disk quota exceeded','storage quota exceeded':'storage quota exceeded','not enough free space':'not enough free space','no space left on device':'no space left on device'}
classification=known.get(err,'JSON error (details withheld)' if err else ('JSON response' if isinstance(data,dict) else 'non-JSON response'))
print(f'Serv00 {phase}: HTTP {code}; BuildHub API={api}; request-id={rid}; {classification}')
if phase=='upload' and code.startswith('2'):
    if not isinstance(data,dict) or not (data.get('ok') is True or data.get('success') is True) or data.get('ok') is False or data.get('success') is False or data.get('error'):
        raise SystemExit('Serv00 did not explicitly acknowledge success; upload not verified')
PY
}
# Preflight is GET without the token. BuildHub 4.1 returns 405 POST required.
# Never follow redirects or attempt uploads at guessed alternative endpoints.
if ! code=$(curl "${common[@]}" --max-time 30 "$endpoint"); then
  echo 'Serv00 preflight transport failed (DNS/TLS/connection); no upload attempted' >&2; exit 1
fi
report_response preflight "$code"
case "$code" in
  200|204|400|401|403|405|422) ;;
  404) echo 'Serv00 endpoint returned 404 to GET; check the configured PHP path or runner-side routing' >&2; exit 1;;
  3??) echo 'Serv00 redirected the request; configure the final HTTPS PHP URL directly' >&2; exit 1;;
  *) echo "Serv00 preflight failed: HTTP $code" >&2; exit 1;;
esac
for file in "${files[@]}" "${checksums[@]}"; do
  hash=$(sha256sum "$file" | awk '{print $1}')
  bytes=$(python -c 'import os,sys; print(os.path.getsize(sys.argv[1]))' "$file")
  printf 'Uploading %s (%s bytes)\n' "$(basename "$file")" "$bytes"
  # curl sends multipart POST. Do not automatically repeat a potentially committed POST.
  if ! code=$(curl "${common[@]}" --max-time 1800 \
    -H "Authorization: Bearer ${SERV00_UPLOAD_TOKEN}" \
    -F "file=@$file" --form-string "repository=${GITHUB_REPOSITORY:?}" --form-string "branch=${GITHUB_REF_NAME:-}" \
    --form-string "commit=${GITHUB_SHA:-}" --form-string "run_id=${GITHUB_RUN_ID:-}" --form-string "run_number=${GITHUB_RUN_NUMBER:-}" \
    --form-string "workflow=${GITHUB_WORKFLOW:-}" --form-string "job=${GITHUB_JOB:-}" --form-string "tag=${GITHUB_REF_NAME:-}" \
    --form-string "sha256=$hash" "$endpoint"); then
    echo 'Serv00 upload transport failed; server commit unknown. Check BuildHub before retrying.' >&2; exit 1
  fi
  report_response upload "$code"
  if [[ ! "$code" =~ ^2[0-9][0-9]$ ]]; then
    case "$code" in
      404) echo 'POST returned 404; compare the preflight and upload API/request-id above to distinguish routing from BuildHub rejection.' >&2;;
      507) echo 'BuildHub reports insufficient storage (507). Check account quota, upload storage policy and PHP temporary storage. No automatic retry or deletion.' >&2;;
      413) echo 'Upload too large (413). Check BuildHub and PHP request size limits.' >&2;;
      401|403) echo 'Check token validity and repository upload permissions.' >&2;;
      3??) echo 'Upload redirect refused; configure the final PHP URL.' >&2;;
      *) echo "Serv00 upload rejected: HTTP $code" >&2;;
    esac
    exit 1
  fi
  printf 'Serv00 accepted %s (SHA256 %s)\n' "$(basename "$file")" "$hash"
done
