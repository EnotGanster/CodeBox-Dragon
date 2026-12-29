"""Run with the built APK, SelfBuild ZIP and optionally previous signed APK."""
from pathlib import Path
from subprocess import check_output, check_call
from zipfile import ZipFile
import sys
import xml.etree.ElementTree as ET

root = Path(__file__).resolve().parents[2]
main = root/'app/src/main'
identity = ET.parse(main/'AndroidManifest.xml').getroot()
android = '{http://schemas.android.com/apk/res/android}'
apk, offline = sys.argv[1:3]

def inspect(path):
    output = check_output(['apksigner','verify','--verbose','--print-certs',path],text=True)
    for scheme in ['v2','v3']:
        assert any(f'using {scheme} ' in line and line.endswith('true') for line in output.splitlines())
    digest = next(line for line in output.splitlines() if 'certificate SHA-256 digest:' in line)
    header = check_output(['aapt','dump','badging',path],text=True).splitlines()[0]
    assert "name='"+identity.attrib['package']+"'" in header
    return digest, int(header.split("versionCode='")[1].split("'")[0])

cert, version = inspect(apk)
assert version == int(identity.attrib[android+'versionCode'])
if len(sys.argv)>3:
    previous, old = inspect(sys.argv[3])
    assert previous == cert and old < version
    print('PASS matching package, signing certificate and higher version')
check_call(['zipalign','-c','4',apk])
with ZipFile(apk) as app, ZipFile(offline) as project:
    for archive in (app,project):
        assert archive.testzip() is None
        assert len(archive.namelist())==len(set(archive.namelist()))
        assert not any(n.endswith(('.jks','.p12','.keystore')) for n in archive.namelist())
    assert app.read('classes.dex').startswith(b'dex\n')
    for folder,prefix in [('assets','assets'),('res/raw','res/raw'),('jniLibs','lib')]:
        for f in (main/folder).rglob('*'):
            if f.is_file():
                assert app.read(prefix+'/'+str(f.relative_to(main/folder)))==f.read_bytes(), f
    for f in main.rglob('*'):
        if f.is_file() and f.name!='AndroidManifest.xml':
            assert project.read(str(f.relative_to(root)))==f.read_bytes(), f
    manifest=ET.fromstring(project.read('app/src/main/AndroidManifest.xml'))
    assert manifest.attrib['package']=='com.example.codeboxtest.selfbuild'
    assert int(manifest.attrib[android+'versionCode'])==version
    assert b'com.example.codeboxtest.selfbuild' in project.read('app/build.gradle')
    print('PASS APK assets, native binaries, raw tools, SelfBuild sources and CRC')
