"""Build the offline phone project from tracked sources. Run from a clean checkout."""
from hashlib import sha256
from pathlib import Path
import subprocess,sys,zipfile
from xml.etree import ElementTree
root=Path(__file__).resolve().parents[1]
jars=Path(sys.argv[1])
manifest=ElementTree.parse(root/'app/src/main/AndroidManifest.xml').getroot()
package=manifest.attrib['package'].encode()
label=manifest.find('application').attrib['{http://schemas.android.com/apk/res/android}label'].encode()
if not package.startswith(b'com.example.codeboxtest.') or not label.startswith(b'CodeBox Dragon'):
    raise ValueError("Unexpected application identity")
files=subprocess.check_output(['git','ls-files','app/src/main','app/build.gradle','build.gradle','settings.gradle'],cwd=root,text=True).splitlines()
with zipfile.ZipFile(sys.argv[2],'x',zipfile.ZIP_DEFLATED,compresslevel=3) as out:
    for name in sorted(files):
        if name.endswith(('.p12','.jks','.keystore','.apk','.aab')):raise ValueError(name)
        data=(root/name).read_bytes()
        if name in ('app/src/main/AndroidManifest.xml','app/build.gradle'):
            if package not in data:raise ValueError("Package mismatch: "+name)
            data=data.replace(package,b'com.example.codeboxtest.selfbuild')
            if name.endswith('.xml'):data=data.replace(label,b'Dragon SelfBuild')
        if name=='app/build.gradle':
            data=data.split(b'dependencies {')[0]+b"dependencies {\n    implementation fileTree(dir: 'libs', include: ['*.jar'])\n}\n"
        out.writestr(name,data)
    for name,digest in [('asm.jar','8cadd43ac5eb6d09de05faecca38b917a040bb9139c7edeb4cc81c740b713281'),('apksig.jar','c070ed1394629d74641aa0906f60b2ffa1ee77e6366a1f93437f59717b1aeb89')]:
        data=(jars/name).read_bytes()
        if sha256(data).hexdigest()!=digest:raise ValueError(name)
        out.writestr('app/libs/'+name,data)
    out.writestr('dragon.properties','mode=debug\nautoVersionCode=true\n')
