#!/usr/bin/env python3
"""Parse changed Java and execute actual lifecycle logger with explicit Android stubs."""
import argparse
import json
from pathlib import Path
import subprocess

HERE = Path(__file__).resolve().parent
JAVA = HERE.parents[1] / "shared/src/main/java/net/spudzware/nativecore/runtime"


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("--java", default="java")
    p.add_argument("--output", type=Path, required=True)
    a = p.parse_args()
    a.output.mkdir(parents=True, exist_ok=False)
    parse = subprocess.run([a.java, str(HERE / "JavaSyntaxCheck.java"), str(JAVA / "LaunchSession.java"),
                            str(JAVA / "RuntimeLifecycleLog.java")], capture_output=True, text=True)
    (a.output / "java-parse.txt").write_text(parse.stdout + parse.stderr)
    assert parse.returncode == 0, parse.stdout + parse.stderr
    sources = {
        "android/content/Intent.java": '''package android.content;
public class Intent {public String session; public String getStringExtra(String key){return session;} public int getFlags(){return 42;}}''',
        "android/app/Activity.java": '''package android.app;
public class Activity {public android.content.Intent intent=new android.content.Intent(); public android.content.Intent getIntent(){return intent;} public int getTaskId(){return 3;} public boolean isFinishing(){return false;} public boolean isChangingConfigurations(){return false;}}''',
        "android/os/Process.java": '''package android.os; public class Process {public static int myPid(){return 7;} public static int myTid(){return 8;}}''',
        "android/os/SystemClock.java": '''package android.os; public class SystemClock {public static long elapsedRealtime(){return 123;}}''',
        "android/util/Log.java": '''package android.util; public class Log {public static String last; public static int i(String tag,String value){last=value; return 0;} public static int i(String tag,String value,Throwable error){return 0;}}''',
        "Probe.java": '''public class Probe {public static void main(String[] args){
android.app.Activity activity=new android.app.Activity();
activity.intent.session="20261018-010000-00000000-0000-0000-0000-000000000001";
net.spudzware.nativecore.runtime.RuntimeLifecycleLog.event(activity,"surfaceDestroyed","no exit inferred");
String line=android.util.Log.last;
if(!line.contains("sessionId="+activity.intent.session)||!line.contains("monotonicMs=123 clock=CLOCK_BOOTTIME tid=8 pid=7")||!line.contains("surfaceDestroyed")||!line.contains("no exit inferred"))throw new AssertionError(line);
activity.intent.session="private-invalid-intent";
net.spudzware.nativecore.runtime.RuntimeLifecycleLog.event(activity,"onPause","");
if(!android.util.Log.last.contains("sessionId=UNATTRIBUTED")||android.util.Log.last.contains("private-invalid-intent"))throw new AssertionError(android.util.Log.last);
activity.intent=null;
net.spudzware.nativecore.runtime.RuntimeLifecycleLog.event(activity,"onResume","");
if(!android.util.Log.last.contains("sessionId=UNATTRIBUTED"))throw new AssertionError(android.util.Log.last);
System.out.println("PASS: actual lifecycle logger correlation, clock/thread and invalid/missing ID handling with explicit Android API stubs.");}}''',
    }
    paths = []
    for name, value in sources.items():
        path = a.output / "stubs" / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(value)
        paths.append(str(path))
    classes = a.output / "classes"
    classes.mkdir()
    compile_result = subprocess.run([a.java, "com.sun.tools.javac.Main", "-d", str(classes),
                                    str(JAVA / "RuntimeLifecycleLog.java"), *paths], capture_output=True, text=True)
    (a.output / "lifecycle-compile.txt").write_text(compile_result.stdout + compile_result.stderr)
    assert compile_result.returncode == 0, compile_result.stderr
    run = subprocess.run([a.java, "-cp", str(classes), "Probe"], capture_output=True, text=True)
    (a.output / "lifecycle-run.txt").write_text(run.stdout + run.stderr)
    assert run.returncode == 0, run.stderr
    result = {"status": "PASS", "parsedChangedJavaFiles": 2, "lifecycleChecks": 3,
              "scope": "Java17 compiler/parser; actual lifecycle logger with explicit host Android stubs. Full LaunchSession Android type-check/build NOT RUN."}
    (a.output / "result.json").write_text(json.dumps(result, indent=2))
    print(json.dumps(result, indent=2))


if __name__ == "__main__":
    main()
