# PatternForge 0.9.0 CI hotfix — Arch + Android + Windows

- SDK installation is delegated to android-actions/setup-android@v4 (`packages` includes platform-tools, android-35, build-tools 35.0.0). No standalone sdkmanager Bash calls remain.
- Windows installer steps use PowerShell. Serv00 uploader is unchanged; its existing Bash script is used on both hosts.
- Linux outputs are limited to native x86-64 Arch `.pkg.tar.zst` and its checksum. Ubuntu is only a GitHub-hosted build environment; makepkg runs in an Arch Linux container. No Ubuntu self-hosted runner is needed.
- Application version, package ID, and Kotlin source are unchanged. No data migration is required by this patch.

Apply the patch from the repository root, commit and push a new revision. Do not rerun the old failed commit.

## Verification performed

- All four workflow YAML documents parsed successfully.
- Bash syntax checks for workflow steps and package script passed.
- Confirmed no standalone sdkmanager, DEB/RPM tasks, AppImage downloads or GitHub artifact uploads in active workflows.
- Staging test with a temporary fixture verified all four source SHA-256 entries and the expected archive layout. This was not an actual compiled desktop application.
- Docker/makepkg, Gradle, Windows PowerShell, Android build and Serv00 upload were not executed here. Real CI and installation remain necessary.
