#!/usr/bin/env bash
# Publish only the standalone account APK and metadata to the dedicated update feed.
set -euo pipefail
cd "$(dirname "$0")"
version=$(sed -n 's/.*android:versionName="\([^"]*\)".*/\1/p' AndroidManifest.xml)
code=$(sed -n 's/.*android:versionCode="\([0-9]*\)".*/\1/p' AndroidManifest.xml)
[[ "$version" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ && "$code" =~ ^[0-9]+$ ]]
name="CU-Account-$version.apk"
git fetch origin refs/heads/account-v3-apk
parent=$(git rev-parse FETCH_HEAD)
if git cat-file -e "$parent:update.json" 2>/dev/null; then
  git show "$parent:update.json" | python3 -c 'import sys,json
if int(sys.argv[1])<=json.load(sys.stdin)["code"]: sys.exit("Increment versionCode before publishing")' "$code"
fi
apk=$(git hash-object -w "bin/$name")
readme=$(git hash-object -w README.md)
files(){
  printf '100644 blob %s\t%s\n100644 blob %s\tREADME.md\n' "$apk" "$name" "$readme"
}
tree=$(files | git mktree)
asset=$(git commit-tree "$tree" -p "$parent" -m "CU Account $version APK")
meta=$(python3 - "bin/$name" "$version" "$code" "$asset" "${1:-}" <<'PY' | git hash-object -w --stdin
import hashlib,json,sys,pathlib
_,path,version,code,commit,notes=sys.argv
data=pathlib.Path(path).read_bytes()
print(json.dumps(dict(package="com.yirt66.cu.furuwu",version=version,code=int(code),
    commit=commit,sha256=hashlib.sha256(data).hexdigest(),size=len(data),notes=notes),ensure_ascii=False,indent=2))
PY
)
index=$({ files; printf '100644 blob %s\tupdate.json\n' "$meta"; } | git mktree)
release=$(git commit-tree "$index" -p "$asset" -m "Publish account feed $version")
git push origin "$release:refs/heads/account-v3-apk"
echo "https://raw.githubusercontent.com/YIRT66/casualties-unknown-android-selfhost/$asset/$name"
