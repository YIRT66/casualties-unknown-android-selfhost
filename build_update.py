"""从自建服的安卓 6.6.0（9）生成可覆盖安装的更新。密钥和产物仅存于本机。"""
import argparse
import getpass
import hashlib
import json
import os
from pathlib import Path
import re
import secrets
import struct
import subprocess
import tempfile
from zipfile import ZipFile, ZIP_STORED

import UnityPy
from PIL import Image
from UnityPy.enums import TextureFormat
from cryptography import x509
from cryptography.hazmat.primitives import serialization as ser, hashes
from cryptography.hazmat.primitives.serialization import pkcs12
from cryptography.hazmat.primitives.ciphers import Cipher, algorithms, modes

from game_fixes import fix_game

ROOT = Path(__file__).resolve().parent
BASE_HASH = "73d8c9abb0a5ff65eb33450c9fa0b21c290f3da7700defa28eb0d3e7b39f3a57"
SIGNER = "ed239a490ad44aee49ae3e95f39c65a3165b4c5047910ad7fe20eed8c23f9460"
UNITY = "assets/bin/Data/data.unity3d"
LIB = "lib/arm64-v8a/libil2cpp.so"
LOCALES = "assets/cu-language/"
PACKAGE = "com.Orsoniks.CasualtiesUnknown.webpreview"
VERSION = 16


def version_manifest(raw):
    # 二进制 XML 的 manifest 根节点。按资源 ID 定位 android:versionCode。
    data = bytearray(raw)
    pos = 8
    resources = ()
    while pos < len(data):
        kind, header, length = struct.unpack_from("<HHI", data, pos)
        if length < header or length == 0:
            raise ValueError("清单区块损坏")
        if kind == 0x180:
            resources = struct.unpack_from(f"<{(length-header)//4}I", data, pos + header)
        if kind == 0x102:
            ext = pos + header
            start, step, count = struct.unpack_from("<HHH", data, ext + 8)
            for attribute in range(ext + start, ext + start + step * count, step):
                name = struct.unpack_from("<I", data, attribute + 4)[0]
                if name < len(resources) and resources[name] == 0x0101021B:
                    if struct.unpack_from("<I", data, attribute + 16)[0] != 9:
                        raise ValueError("需要版本号为 9 的安装包")
                    struct.pack_into("<I", data, attribute + 16, VERSION)
                    old = "6.6.0".encode("utf-16le")
                    if data.count(old) != 1:
                        raise ValueError("版本名不匹配")
                    return bytes(data.replace(old, "6.6.7".encode("utf-16le")))
            break
        pos += length
    raise ValueError("无法定位 versionCode")


def languages(base):
    def read(name):
        return json.loads(base.read(LOCALES + name + ".json").decode("utf-8-sig"))
    en, zh, wiki = map(read, ("EN", "zh-CN", "WikiChinese"))
    updates = {}
    for source in sorted((ROOT / "translations").glob("Android*-zh-CN.json")):
        updates.update(json.loads(source.read_text(encoding="utf-8-sig")))
    for key, value in updates.items():
        fmt = r"\{\d+[^}]*\}"
        if sorted(re.findall(fmt, en["other"][key])) != sorted(re.findall(fmt, value)):
            raise ValueError(f"翻译占位符不匹配 {key}")
    out = {}
    for name, lang in (("WikiChinese", wiki), ("zh-CN", zh)):
        merged = dict(lang)
        for section in ("main", "buildings", "moodles", "other"):
            merged[section] = zh[section] | wiki[section] | lang[section]
        merged["other"].update(updates)
        for key, value in en["other"].items():
            if value and key.startswith(("gameset", "tab", "pad", "skin", "touch", "runset", "save", "music",
                                         "multiplayer", "mp", "spectate", "ogoffer", "voice")):
                if merged["other"].get(key, value) == value:
                    raise ValueError("缺少设置翻译 " + key)
        body = json.dumps(merged, ensure_ascii=False, separators=(",", ":"))
        if "\ufffd" in body:
            raise ValueError("语言包中存在无效字符")
        out[LOCALES + name + ".json"] = (body + "\n").encode("utf-8")
    return out


def font_atlases(bundle):
    for obj in bundle.objects:
        if obj.type.name == "Texture2D" and (obj.peek_name() or "").startswith("unifont-17.0.04 Atlas"):
            yield obj.read()


def fix_fonts(data):
    bundle = UnityPy.load(data)
    expected = {}
    for atlas in font_atlases(bundle):
        if atlas.m_TextureFormat != TextureFormat.ETC2_RGBA8 or not atlas.m_IsReadable or atlas.m_MipCount != 1:
            raise ValueError("需要原版可读的 ETC2 字体图集")
        channel = atlas.image.getchannel("A")
        expected[atlas.m_Name] = channel.tobytes()
        # Unity 的纹理从左下角开始。直接写 Alpha8，避免 RGB 全黑导致字形丢失。
        atlas.image_data = channel.transpose(Image.Transpose.FLIP_TOP_BOTTOM).tobytes()
        atlas.m_TextureFormat = int(TextureFormat.Alpha8)
        atlas.m_CompleteImageSize = len(atlas.image_data)
        if atlas.m_StreamData:
            atlas.m_StreamData.offset = atlas.m_StreamData.size = 0
            atlas.m_StreamData.path = ""
        atlas.save()
    saved = bundle.file.save(packer="lz4")
    checked = {a.m_Name: a.image.getchannel("A").tobytes() for a in font_atlases(UnityPy.load(saved))
               if a.m_TextureFormat == TextureFormat.Alpha8 and a.m_IsReadable}
    if len(expected) != 6 or expected != checked:
        raise ValueError("字体图集转换后字形不一致")
    return saved


def compile_java(sdk, build, tmp):
    jar = sdk / "platforms/android-36/android.jar"
    classes, dex = tmp / "classes", tmp / "dex"
    classes.mkdir()
    dex.mkdir()
    subprocess.run(["javac", "-encoding", "UTF-8", "--release", "8", "-Xlint:-options", "-cp", jar,
                    "-d", classes, *sorted((ROOT / "android").glob("*.java"))], check=True)
    subprocess.run(["java", "-cp", build / "lib/d8.jar", "com.android.tools.r8.D8", "--release",
                    "--min-api", "23", "--lib", jar, "--output", dex, *sorted(classes.rglob("*.class"))], check=True)
    return (dex / "classes.dex").read_bytes()


def compile_playback(sdk, tmp):
    platform = "windows-x86_64" if os.name == "nt" else "linux-x86_64"
    executable = "clang.exe" if os.name == "nt" else "clang"
    compilers = sorted((sdk / "ndk").glob(f"*/toolchains/llvm/prebuilt/{platform}/bin/{executable}"))
    if not compilers:
        raise ValueError("需要 Android NDK 27 或更高版本编译联机音频")
    out = tmp / "libcuplayback.so"
    subprocess.run([compilers[-1], "--target=aarch64-linux-android23", "-std=c17", "-Os", "-fPIC", "-shared",
                    "-Wl,-soname,libcuplayback.so", "-Wl,-z,max-page-size=16384", "-fvisibility=hidden",
                    "-Wall", "-Wextra", "-Werror", "-o", out, ROOT / "android/room_music.c"], check=True)
    return out.read_bytes()


def signing_store(path, password, tmp):
    if path.suffix.lower() != ".aes":
        return path, password
    # 本项目已有的 AES 导出格式包含证书 PEM 和 PKCS#8 RSA 两个独立的 CBC 数据段。
    data = path.read_bytes()
    if len(data) != 2324 or data[:8].hex() != "acd223aa00000430" or data[1080:1084].hex() != "000004d0":
        raise ValueError("无法识别的密钥容器，请使用原始签名或 PKCS#12 文件")
    key = hashlib.md5(password.encode("utf-8")).digest()
    def decode(block, header):
        # 此格式的第一个明文块是固定的文件头，后面的块用前一密文块作 IV。
        ctx = Cipher(algorithms.AES(key), modes.CBC(block[:16])).decryptor()
        body = header + ctx.update(block[16:]) + ctx.finalize()
        size = body[-1]
        if not (1 <= size <= 16 and body.endswith(bytes([size]) * size)):
            raise ValueError("签名密码或密钥格式有误")
        return body[:-size]
    cert = x509.load_pem_x509_certificate(decode(data[8:1080], b"-----BEGIN CERTI"))
    private = ser.load_der_private_key(decode(data[1084:2316], bytes.fromhex("308204bc020100300d06092a864886f7")), None)
    if cert.fingerprint(hashes.SHA256()).hex() != SIGNER or private.public_key() != cert.public_key():
        raise ValueError("签名与原包不符")
    store = tmp / "local.p12"
    secret = secrets.token_hex(32)
    store.write_bytes(pkcs12.serialize_key_and_certificates(
        b"release", private, cert, None, ser.BestAvailableEncryption(secret.encode())))
    return store, secret


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("base", type=Path)
    parser.add_argument("output", type=Path)
    parser.add_argument("--sdk", type=Path, default=os.environ.get("ANDROID_HOME"))
    parser.add_argument("--keystore", type=Path, required=True)
    args = parser.parse_args()
    if not args.sdk or args.base.resolve() == args.output.resolve() or args.output.suffix.lower() != ".apk":
        parser.error("请指定 Android SDK 和新的 APK 输出路径")
    with args.base.open("rb") as stream:
        if hashlib.file_digest(stream, "sha256").hexdigest() != BASE_HASH:
            parser.error("仅支持已验证的自建服 6.6.0（9）原包")
    build = args.sdk / "build-tools/36.0.0"
    signer = ["java", "-jar", build / "lib/apksigner.jar"]
    align = build / ("zipalign.exe" if os.name == "nt" else "zipalign")
    password = os.environ.pop("CU_SIGN_PASS", None) or getpass.getpass("本地签名密码：")
    with tempfile.TemporaryDirectory(prefix="cu-build-") as folder:
        tmp = Path(folder)
        store, pw = signing_store(args.keystore, password, tmp)
        raw, aligned, signed = (tmp / f"{s}.apk" for s in ("raw", "aligned", "signed"))
        with ZipFile(args.base) as base, ZipFile(raw, "w", compresslevel=6) as apk:
            modified = languages(base)
            modified["AndroidManifest.xml"] = version_manifest(base.read("AndroidManifest.xml"))
            modified[LIB] = fix_game(base.read(LIB))
            modified["classes2.dex"] = compile_java(args.sdk, build, tmp)
            modified[UNITY] = fix_fonts(base.read(UNITY))
            playback = "lib/arm64-v8a/libcuplayback.so"
            modified[playback] = compile_playback(args.sdk, tmp)
            for entry in base.infolist():
                name = entry.filename
                if name.startswith("META-INF/"):
                    continue
                apk.writestr(name, modified[name] if name in modified else base.read(entry),
                             compress_type=entry.compress_type)
            apk.writestr(playback, modified[playback], compress_type=ZIP_STORED)
        subprocess.run([align, "-P", "16", "-f", "4", raw, aligned], check=True)
        subprocess.run([*signer, "sign", "--ks", store, "--ks-pass", "env:LOCAL_BUILD_PASSWORD",
                        "--out", signed, aligned], env={**os.environ, "LOCAL_BUILD_PASSWORD": pw}, check=True)
        result = subprocess.check_output([*signer, "verify", "--verbose", "--print-certs", signed])
        if SIGNER.encode() not in result:
            raise ValueError("签名未通过原包指纹检查")
        subprocess.run([align, "-c", "-P", "16", "4", signed], check=True)
        with ZipFile(signed) as apk, ZipFile(args.base) as base:
            if apk.testzip() is not None or any(apk.read(k) != v for k, v in modified.items()):
                raise ValueError("更新包内容校验失败")
            for entry in base.infolist():
                name = entry.filename
                if name not in modified and not name.startswith("META-INF/") and apk.getinfo(name).CRC != entry.CRC:
                    raise ValueError("原始资源发生意外变化 " + name)
        import shutil
        shutil.copyfile(signed, args.output)
        print(f"签名与资源校验通过，已生成 {args.output.resolve()}")


if __name__ == "__main__":
    main()
