"""Create a portable Dragon project without Gradle caches, signing keys or APKs."""
from pathlib import Path
from hashlib import sha256
from zipfile import ZipFile, ZIP_DEFLATED
from tempfile import TemporaryDirectory
import re

ROOT = Path(__file__).resolve().parents[1]
LIBS = {
    "app/libs/asm.jar": "8cadd43ac5eb6d09de05faecca38b917a040bb9139c7edeb4cc81c740b713281",
    "app/libs/apksig.jar": "c070ed1394629d74641aa0906f60b2ffa1ee77e6366a1f93437f59717b1aeb89",
}


def main():
    files = ["build.gradle", "settings.gradle", "dragon.properties", "app/build.gradle", *LIBS]
    files.extend(sorted(p.relative_to(ROOT).as_posix() for p in (ROOT / "app/src/main").rglob("*") if p.is_file()))
    gradle = (ROOT / "app/build.gradle").read_text(encoding="utf-8")
    version = re.search(r"versionName '([0-9A-Za-z.-]+)'", gradle).group(1)
    package = re.search(r"applicationId '([a-zA-Z0-9_.]+)'", gradle).group(1)
    output = ROOT / "build" / ("Dragon_" + version.replace("-rc", "_RC") + "_SelfBuild.zip")
    output.parent.mkdir(exist_ok=True)
    with TemporaryDirectory(dir=output.parent) as temp:
        archive = Path(temp) / output.name
        with ZipFile(archive, "w", ZIP_DEFLATED) as z:
            for name in files:
                path = ROOT / name
                if path.resolve() != path or path.suffix.lower() in {".apk", ".aab", ".jks", ".keystore", ".p12", ".pem", ".key"}:
                    raise ValueError(name)
                data = path.read_bytes()
                if name in LIBS and sha256(data).hexdigest() != LIBS[name]:
                    raise ValueError("Checksum mismatch " + name)
                if name in ("app/build.gradle", "app/src/main/AndroidManifest.xml"):
                    if package.encode() not in data or version.encode() not in data:
                        raise ValueError("Inconsistent package or version in " + name)
                    data = data.replace(package.encode(), b"com.example.codeboxtest.selfbuild")
                    if name.endswith(".xml"):
                        data = re.sub(rb'android:label="[^"]+"', b'android:label="Dragon SelfBuild"', data, count=1)
                z.writestr(name, data)
        archive.replace(output)
    print(output, len(files), "files")


if __name__ == "__main__":
    main()
