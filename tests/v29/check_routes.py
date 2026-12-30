"""Check static wiring. Android instrumentation is still required for navigation."""
from pathlib import Path
import re
import xml.etree.ElementTree as ET
base = Path("app/src/main")
package = base / "java/com/example/codeboxtest"
manifest = ET.parse(base / "AndroidManifest.xml")
android = "{http://schemas.android.com/apk/res/android}"
for kind in ("activity","service","application"):
    for element in manifest.iter(kind):
        path = base / "java" / (element.get(android+"name").replace(".","/")+".java")
        assert path.is_file(),path
job = next(x for x in manifest.iter("service") if x.get(android+"name").endswith("DragonBackupJob"))
assert job.get(android+"permission")=="android.permission.BIND_JOB_SERVICE"
def read(name):
    return (package/(name+".java")).read_text(encoding="utf8")
build=read("DragonBuildWindow")
buttons=set(re.findall(r'button\(\w+,"[^"]+",\w+,(\d+)\)',build))
for pair in re.findall(r'pair\(\w+,"[^"]+",\w+,(\d+),"[^"]+",\w+,(\d+)\)',build):
    buttons.update(pair)
cases=set(re.findall(r'case (\d+):',build))
assert len(buttons)>=19 and not buttons-cases,buttons-cases
assert not set(re.findall(r'case (\d+):',read("DragonRecoveryCenter").split("private void info")[0])) ^ set("0123456")
remote=read("DragonRemotePanel")
for method in ("r.remove(","this::compare","this::batch","r.push(","this::artifacts","r.draft(","r.publish("):
    assert method in remote,method
assert "DragonControl.open(a)" in read("DragonHome")
assert "DragonControl.audit(a,f)" in read("DragonMenu")
assert "DragonRescue.read(" in read("DragonMobileCodeEditor")
print("PASS manifest, build commands",len(buttons),"recovery menu, remote and maintenance entry points")
