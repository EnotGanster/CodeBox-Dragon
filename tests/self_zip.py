"""Build the offline phone project from tracked sources. Run from a clean checkout."""
from hashlib import sha256
from pathlib import Path
import subprocess,sys,zipfile
root=Path(__file__).resolve().parents[1]
jars=Path(sys.argv[1])
files=subprocess.check_output(['git','ls-files','app/src/main','app/build.gradle','build.gradle','settings.gradle'],cwd=root,text=True).splitlines()
with zipfile.ZipFile(sys.argv[2],'x',zipfile.ZIP_DEFLATED,compresslevel=3) as out:
    for name in sorted(files):
        if name.endswith(('.p12','.jks','.keystore','.apk','.aab')):raise ValueError(name)
        data=(root/name).read_bytes()
        if name in ('app/src/main/AndroidManifest.xml','app/build.gradle'):
            data=data.replace(b'com.example.codeboxtest.enginetest7',b'com.example.codeboxtest.selfbuild').replace(b'CodeBox Dragon RC7',b'Dragon SelfBuild')
        if name=='app/build.gradle':
            data=data.split(b'dependencies {')[0]+b"dependencies {\n    implementation fileTree(dir: 'libs', include: ['*.jar'])\n}\n"
        out.writestr(name,data)
    for name,digest in [('asm.jar','8cadd43ac5eb6d09de05faecca38b917a040bb9139c7edeb4cc81c740b713281'),('apksig.jar','c070ed1394629d74641aa0906f60b2ffa1ee77e6366a1f93437f59717b1aeb89')]:
        data=(jars/name).read_bytes()
        if sha256(data).hexdigest()!=digest:raise ValueError(name)
        out.writestr('app/libs/'+name,data)
    out.writestr('dragon.properties','mode=debug\nautoVersionCode=true\n')
