"""Check dispatch shell routing locally without running Gradle or accessing a repository."""
import os
from pathlib import Path
import subprocess
import tempfile
import yaml

workflow = yaml.safe_load(Path('app/src/main/assets/dragon-build.yml').read_text())
job = workflow['jobs']['android']['steps']
script = next(row['run'] for row in job if row.get('id') == 'build')
tasks = workflow.get('on', workflow.get(True))['workflow_dispatch']['inputs']['task']['options']
with tempfile.TemporaryDirectory() as path:
    d = Path(path)
    (d / 'gradlew').write_text('echo "$@" > args')
    for task in tasks + ['badTask']:
        env = dict(os.environ, GITHUB_OUTPUT=str(d / 'out'), TASK=task, MODULE='mobile:app')
        run = subprocess.run(['bash','-c',script],cwd=d,env=env)
        if task == 'badTask':
            assert run.returncode == 2
            continue
        assert run.returncode == 0
        assert (d/'args').read_text().strip().endswith(':mobile:app:'+task)
        expected = 'dragon-gradle.log'
        if task.startswith('assemble'):
            expected = 'mobile/app/build/outputs/apk/**/*.apk'
        if task.startswith('bundle'):
            expected = 'mobile/app/build/outputs/bundle/**/*.aab'
        assert (d/'out').read_text().splitlines()[-1] == 'path='+expected
    print('PASS',len(tasks),'task routes and invalid task')
