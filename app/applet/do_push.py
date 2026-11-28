import os
import subprocess
import sys

def run(cmd):
    print("Running:", cmd)
    result = subprocess.run(cmd, shell=True, capture_output=True, text=True)
    print("STDOUT:", result.stdout)
    print("STDERR:", result.stderr)
    return result

token = os.environ.get("GITHUB_TOKEN", "").strip()
if not token:
    print("NO_TOKEN_FOUND")
    sys.exit(1)

run("git config --global user.email 'agent@aistudio.google.com'")
run("git config --global user.name 'AI Studio Agent'")
run("git init")
run("git checkout -B main")
run("git rm -rf --cached . 2>/dev/null || true")
run("git add .")
run("git commit -m 'Initial commit from AI Studio'")
run("git remote remove origin 2>/dev/null || true")

repo_url = f"https://oauth2:{token}@github.com/oukaxy/Kamusidnew.git"
run(f"git remote add origin {repo_url}")
res = run("git push -u origin main --force")

if res.returncode == 0:
    print("SUCCESS_PUSH")
else:
    print("FAILED_PUSH")
