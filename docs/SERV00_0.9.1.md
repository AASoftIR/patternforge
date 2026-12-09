# PatternForge 0.9.1 — Serv00 CI hotfix

Existing repository secrets (no additional secrets):

- `SERV00_UPLOAD_URL`: `https://files.aasoft-com.serv00.net/ci.php`
- `SERV00_UPLOAD_TOKEN`: existing working token; never commit it.

On push to main or manual dispatch, `.github/workflows/serv00.yml` builds Android and independent Arch/Windows jobs. Ubuntu is the hosted Linux build machine only, not a supported installer format. Automatic uploads use Serv00, not GitHub artifact storage. Manual GitHub prereleases and tag-based official releases are unchanged.

The upload script first performs an unauthenticated GET of the normalized endpoint. BuildHub 4.1 normally returns 405 POST required. GET 404, redirect, network error, or unexpected HTTP status stops the upload. It then sends binary files before checksum files via authenticated multipart POST, retaining the existing field names. No guessed alternate endpoint, automatic redirects or automatic POST retry. Only explicit `ok: true` or `success: true` JSON acknowledges upload. If your server uses a different success schema, the uploader deliberately reports an unverified upload rather than guessing. The response body is not printed. API version, request ID and allowlisted error classes are logged.

- GET 404: endpoint or routing issue before POST.
- GET 405 / POST 404 with BuildHub API header: request reached BuildHub; use request ID to inspect server logs.
- GET 405 / POST 404 without header: possible proxy, web server or routing issue; absence of header is not proof.
- POST 401/403: investigate token and permissions.
- POST transport failure: commit state unknown, inspect BuildHub before retrying.

Run offline tests: `python scripts/test-serv00-uploader.py` on Linux with Bash and Python. The mock never contacts the live server. All 12 test methods passed across separate runs; no live GitHub Actions build or Serv00 upload was performed for 0.9.1. Kotlin application source is unchanged. Preview package ID remains `.preview09`; Android only accepts an in-place upgrade if signing certificates match. Development signing is not stable across clean CI runners unless separately configured.
