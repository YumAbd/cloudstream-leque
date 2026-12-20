#!/usr/bin/env python3
"""CloudXtream 5.0.28: a background thread that cannot start another thread no longer closes the app.

Crash report (5.0.25, box with little memory, extension OneTouchTV loading):
  Fatal exception on thread OkHttp TaskRunner
  java.lang.OutOfMemoryError: pthread_create (1040KB stack) failed: Try again
The device ran out of room for new threads for a moment; only that background network task fails.
The app's crash handler used to end the whole app for it. Now, for this error on a thread other
than the main one, it is written to the log and the app keeps running (the task is simply lost,
as if the network request had failed). Every other error still goes to the normal crash screen.

5.0.29: also "FinalizerWatchdogDaemon: ...finalize() timed out after 10 seconds" (Android 7 tablet,
2 GB): Android's own clean-up thread was too slow while memory was being freed; ignored the same way.
"""
from pathlib import Path
import sys

ROOT = Path(sys.argv[1]).resolve() if len(sys.argv) > 1 else Path("upstream").resolve()
p = ROOT / "app/src/main/java/com/lagradost/cloudstream3/CloudStreamApp.kt"
s = p.read_text(encoding="utf8")
before = """    override fun uncaughtException(thread: Thread, error: Throwable) {
        try {"""
after = """    override fun uncaughtException(thread: Thread, error: Throwable) {
        // CloudXtream: no room for one more thread on a background thread (low-memory boxes):
        // that task is lost, the app keeps running.
        if (error is OutOfMemoryError && error.message?.contains("pthread_create") == true &&
            thread !== android.os.Looper.getMainLooper().thread) {
            android.util.Log.e("CxCrashGuard", "Background thread could not start a thread: " + thread.name, error)
            return
        }
        // 5.0.29: Android's own clean-up watchdog on slow, low-memory devices (an object's clean-up
        // took over 10 seconds while memory was being freed). Not an app fault; the app keeps running.
        if (error is java.util.concurrent.TimeoutException && thread.name == "FinalizerWatchdogDaemon") {
            android.util.Log.e("CxCrashGuard", "Finalizer timed out (slow device)", error)
            return
        }
        try {"""
if s.count(before) != 1:
    sys.exit("FAIL: 5.0.28 crash guard anchor not found")
p.write_text(s.replace(before, after, 1), encoding="utf8")
print("PASS: 5.0.28 crash guard")
