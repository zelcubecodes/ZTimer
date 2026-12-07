# ZTimer release signing

Releases are signed with the ZTimer release key. The key, its passwords and the keystore are **never** stored in this repository.
The previous key (`app/ztimer.jks`, certificate SHA-256 `A0:14:AB:30:...:72:9C`) was published by accident and is **revoked**.
It must never sign another ZTimer release. The release workflow refuses an APK that carries it.

Current release certificate SHA-256 (public):
`1F:10:BE:37:07:11:25:7F:F3:09:67:46:EA:43:BE:6D:4D:D2:BF:48:AA:E8:D5:75:93:DF:43:E3:4C:C4:01:B4`

## GitHub secrets (Settings > Secrets and variables > Actions > New repository secret)
| Secret | What it is |
|---|---|
| `ZT_KEYSTORE_B64` | the whole text of `ZT_KEYSTORE_B64.txt` (the keystore, base64, one line) |
| `ZT_STOREPASSWORD` | the keystore password |
| `ZT_KEYALIAS` | the key alias (`ztimer-release`) |
| `ZT_KEYPASSWORD` | the key password |

## How a release is built
`.github/workflows/build-apk.yml` (push to master, or Run workflow):
1. stops with a clear error if any of the four secrets is missing (no debug-key fallback, ever);
2. decodes the keystore into the runner's temporary folder (nothing is printed) and deletes it at the end;
3. runs `./gradlew assembleRelease`;
4. checks the APK with `apksigner verify --print-certs`: it must carry the certificate above and must not carry the revoked one;
5. uploads `ZTimer.apk` as the build artifact.

`./gradlew assembleRelease` on your own computer needs `keystore.properties` (git-ignored) or the `ZT_*` variables:
```
storeFile=/safe/place/ztimer-release.jks
storePassword=...
keyAlias=ztimer-release
keyPassword=...
```
Without them the build fails on purpose. Debug builds (`assembleDebug`) need no key.

## Check an APK yourself
```
apksigner verify --print-certs ZTimer.apk
```
`Signer #1 certificate SHA-256 digest` must equal the fingerprint above (without the colons, lower case).

## Cleaning the old key out of Git history (manual: it rewrites shared history)
Deleting `app/ztimer.jks` from the newest commit does not remove it from older commits, forks or clones. The key is revoked, so this is only hygiene,
but it keeps the password out of search results. It cannot be undone and everyone must re-clone afterwards:
1. `git clone --mirror https://github.com/zelcubecodes/ZTimer.git` (keep this folder as a backup)
2. `pip install git-filter-repo`, then inside a fresh mirror clone: `git filter-repo --invert-paths --path app/ztimer.jks --path-glob '*.jks'`
3. Remove the old password from every file that held it: `git filter-repo --replace-text replacements.txt` with a line `ztimer123==>REMOVED` (and the same for any other password you used)
4. `git push --force --all` and `git push --force --tags`
5. GitHub still keeps old commits reachable by their hash and in forks until you ask GitHub Support to run garbage collection and clear cached views.
Until you do these steps the old key is still reachable in the history. Treat it as exposed either way.
