#!/usr/bin/env python3
"""CloudXtream V5.0.27: no more crash from a late toast on Android 7.1 (API 25).

Android 7.1 throws BadTokenException from its own toast handler when a toast is shown after its
window token expired, which closed the app (seen on car head units running Android 7.1). Every
toast now goes through CxToast, which drops that one error on API 25 (the toast is just skipped).
"""
from pathlib import Path
import re, sys
ROOT=Path(sys.argv[1]).resolve() if len(sys.argv)>1 else Path("upstream").resolve()
HERE=Path(__file__).resolve().parent
files={}
def read(path):
    return files[path] if path in files else (ROOT/path).read_text(encoding="utf8")
def patch(path,before,after):
    current=read(path)
    count=current.count(before)
    if count!=1: sys.exit("FAIL: V5.0.27 anchor count="+str(count)+" in "+path+": "+before[:70])
    files[path]=current.replace(before,after,1)

src="app/src/main/java/com/lagradost/cloudstream3/"
files[src+"ui/CxToast.kt"]=(HERE/"android"/"CxToast.kt").read_text(encoding="utf8")

# The app's own toast (custom view).
patch(src+"CommonActivity.kt","""            currentToast = toast
            toast.show()""","""            com.lagradost.cloudstream3.ui.CxToast.guard(toast)
            currentToast = toast
            toast.show()""")

# Every other toast in the app.
SAFE="com.lagradost.cloudstream3.ui.CxToast.makeText("
pattern=re.compile(r"(?:android\.widget\.)?(?<![\w.])Toast\.makeText\(|android\.widget\.Toast\.makeText\(")
changed=0
for f in sorted((ROOT/"app/src/main/java").rglob("*.kt")):
    rel=str(f.relative_to(ROOT))
    if rel.endswith("ui/CxToast.kt"): continue
    text=read(rel)
    new,n=pattern.subn(SAFE,text)
    if n:
        files[rel]=new; changed+=n
if changed<10: sys.exit("FAIL: V5.0.27 expected the app's toasts, found "+str(changed))

for path,source in files.items():
    target=ROOT/path
    target.parent.mkdir(parents=True,exist_ok=True)
    target.write_text(source,encoding="utf8")
print("PASS: V5.0.27 toast guard,",changed,"toasts in",len(files)-2,"files")
