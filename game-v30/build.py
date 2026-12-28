"""用本地 v28 基包构建 v30。私钥、资源和临时文件不写入仓库。"""
import argparse, hashlib, os, shutil, subprocess, sys, tempfile, zipfile
from pathlib import Path

here = Path(__file__).resolve().parent
parser = argparse.ArgumentParser()
for flag in ['base', 'apktool', 'android-jar', 'build-tools', 'out']:
    parser.add_argument('--' + flag, type=Path, required=True)
parser.add_argument('--keystore', type=Path)
parser.add_argument('--alias', default='cu-account')
args = parser.parse_args()
base, apktool, android, bt, out = [p.resolve() for p in
    (args.base, args.apktool, args.android_jar, args.build_tools, args.out)]
if out.exists():
    parser.error('输出文件已存在，请改用新路径')
if hashlib.sha256(base.read_bytes()).hexdigest() != 'a13f29d70cd2624c4b75cbc78d7b1071896830af35097610a96ea9659202d9e5':
    parser.error('需要指定版本的 v28 Furuwu 基包')
if args.keystore and not os.getenv('CU_STORE_PASS'):
    parser.error('签名时请配置 CU_STORE_PASS')
java_bin = Path(os.environ['JAVA_HOME']) / 'bin'
java = java_bin / 'java'
with tempfile.TemporaryDirectory(prefix='cu-v30-') as folder:
    tmp = Path(folder)
    def run(*cmd):
        subprocess.run(list(map(str, cmd)), cwd=tmp, check=True)
    with zipfile.ZipFile(base) as source, zipfile.ZipFile(tmp/'mini.apk','w') as mini:
        for name in source.namelist():
            if name.startswith('res/') or name in ('resources.arsc','AndroidManifest.xml'):
                mini.writestr(name,source.read(name))
    run(java,'-jar',apktool,'d','-p','frames','-o','decoded','mini.apk')
    for f in ['AndroidManifest.xml','apktool.yml']:
        shutil.copyfile(here/f,tmp/'decoded'/f)
    run(java,'-jar',apktool,'b','-p','frames','-o','manifest.apk','decoded')
    (tmp/'classes30').mkdir()
    (tmp/'dex30').mkdir()
    run(java_bin/'javac','--release','8','-encoding','UTF-8','-cp',android,'-d','classes30',
        *sorted((here/'android').glob('*.java')))
    run(java,'-cp',bt/'lib/d8.jar','com.android.tools.r8.D8','--release','--min-api','24',
        '--lib',android,'--output','dex30',*sorted((tmp/'classes30').rglob('*.class')))
    run(sys.executable,here/'pack30.py',base)
    run(bt/'zipalign','-P','16','-f','4','raw.apk','aligned.apk')
    if args.keystore:
        signer = bt/'lib/apksigner.jar'
        run(java,'-jar',signer,'sign','--v4-signing-enabled','false','--ks',args.keystore.resolve(),
            '--ks-pass','env:CU_STORE_PASS','--ks-key-alias',args.alias,'--out','signed.apk','aligned.apk')
        run(java,'-jar',signer,'verify','--verbose','signed.apk')
    result = tmp/('signed.apk' if args.keystore else 'aligned.apk')
    run(bt/'zipalign','-c','-P','16','4',result)
    out.parent.mkdir(parents=True,exist_ok=True)
    shutil.copyfile(result,out)
    print(out,hashlib.sha256(out.read_bytes()).hexdigest())
