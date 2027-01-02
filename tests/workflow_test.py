"""Exercise the workflow shell with an argument recorder, without contacting GitHub."""
from pathlib import Path
import tempfile, subprocess, os, yaml
workflow=Path(__file__).resolve().parents[1]/"app/src/main/assets/dragon-build.yml"
spec=yaml.safe_load(workflow.read_text())
steps=spec["jobs"]["android"]["steps"]
script=next(s["run"] for s in steps if s.get("id")=="build")
with tempfile.TemporaryDirectory() as work:
    root=Path(work)
    (root/"gradlew").write_text('printf "%s" "$2" > invocation')
    def execute(module,task):
        return subprocess.run(["bash","-c",script],cwd=root,env=dict(os.environ,MODULE=module,TASK=task,GITHUB_OUTPUT="out")).returncode
    for task in ("assembleDebug","assembleRelease","bundleDebug","bundleRelease"):
        assert not execute("mobile:app",task)
        assert (root/"invocation").read_text()==":mobile:app:"+task
        ext="apk" if task.startswith("assemble") else "aab"
        folder="apk" if ext=="apk" else "bundle"
        assert (root/"out").read_text().splitlines()[-1]==f"path=mobile/app/build/outputs/{folder}/**/*.{ext}"
    assert execute("app;false","assembleDebug")!=0
    assert execute("app","tasks")!=0
    print("PASS workflow shell argument and output paths, four tasks, nested module, invalid inputs (simulated wrapper)")
