#!/usr/bin/env python3
"""Execute actual production JNI snapshot merger with explicit host JNI/dlopen stubs.

The stub calls only NewStringUTF. It is not an Android JNI/ABI/device test.
"""
import argparse
import json
from pathlib import Path
import subprocess

HERE = Path(__file__).resolve().parent
CPP = HERE.parents[1] / "shared/src/main/cpp"
JNI = r'''#pragma once
#define JNIEXPORT
#define JNICALL
#define JNI_OK 0
#define JNI_VERSION_1_6 0x00010006
#define JNI_TRUE 1
#define JNI_FALSE 0
typedef int jint; typedef long long jlong; typedef unsigned char jboolean;
typedef void* jobject; typedef void* jclass; typedef void* jmethodID; typedef char* jstring;
struct JNINativeInterface_; typedef const struct JNINativeInterface_* JNIEnv;
struct JNIInvokeInterface_; typedef const struct JNIInvokeInterface_* JavaVM;
struct JNINativeInterface_ {
 jint (*GetJavaVM)(JNIEnv*,JavaVM**);
 void (*DeleteGlobalRef)(JNIEnv*,jobject);
 jobject (*NewGlobalRef)(JNIEnv*,jobject);
 jclass (*GetObjectClass)(JNIEnv*,jobject);
 jmethodID (*GetMethodID)(JNIEnv*,jclass,const char*,const char*);
 void (*DeleteLocalRef)(JNIEnv*,jobject);
 void (*CallVoidMethod)(JNIEnv*,jobject,jmethodID,...);
 jboolean (*ExceptionCheck)(JNIEnv*);
 void (*ExceptionClear)(JNIEnv*);
 jstring (*NewStringUTF)(JNIEnv*,const char*);
};
struct JNIInvokeInterface_ {
 jint (*GetEnv)(JavaVM*,void**,jint);
 jint (*AttachCurrentThread)(JavaVM*,JNIEnv**,void*);
 jint (*DetachCurrentThread)(JavaVM*);
};
'''
FIXTURE = r'''
#include <assert.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <dlfcn.h>
#include "PRODUCTION_SOURCE"
static int mode;
static const char* xr_snapshot(void){static char text[256];if(mode==2)return "{}";snprintf(text,sizeof(text),"{\"schema\":1,\"pid\":%d,\"sessionRunning\":true,\"acceptedStereoFrames\":7}",(int)getpid());return text;}
void* dlopen(const char* path,int flags){(void)path;(void)flags;return mode?(void*)1:NULL;}
void* dlsym(void* handle,const char* name){(void)handle;(void)name;return (void*)xr_snapshot;}
int dlclose(void* handle){(void)handle;return 0;}
void spudzware_egl_snapshot(char* out,size_t length){snprintf(out,length,"{\"swapInFlight\":true,\"swapStarted\":1,\"swapCompleted\":0}");}
static jstring new_utf(JNIEnv* env,const char* text){(void)env;return strdup(text);}
int main(int argc,char** argv){assert(argc==2);mode=atoi(argv[1]);setenv("POJAV_NATIVEDIR","/explicit-host-fixture",1);
struct JNINativeInterface_ table={0};table.NewStringUTF=new_utf;JNIEnv env=&table;
char* value=Java_net_spudzware_nativecore_runtime_RuntimeNativeBridge_nativeXrVisualSnapshot(&env,NULL);
assert(value);printf("%d\n%s\n",(int)getpid(),value);free(value);return 0;}
'''


def run(cpp, output, patched):
    output.mkdir(parents=True, exist_ok=False)
    (output / "jni.h").write_text(JNI)
    source = output / "snapshot_fixture.c"
    source.write_text(FIXTURE.replace("PRODUCTION_SOURCE", str((cpp / "spudzware_frames.c").resolve())))
    binary = output / "snapshot_fixture"
    result = subprocess.run(["gcc", "-D_GNU_SOURCE", "-std=c11", "-ffunction-sections", "-fdata-sections",
                             "-I" + str(output), "-I" + str(cpp), str(source), "-Wl,--gc-sections", "-o", str(binary)],
                            capture_output=True, text=True)
    (output / "compile.txt").write_text(result.stdout + result.stderr)
    assert result.returncode == 0, result.stderr
    rows = []
    for mode in (0, 1, 2):
        result = subprocess.run([str(binary), str(mode)], capture_output=True, text=True, timeout=5)
        assert result.returncode == 0, result.stderr
        pid, value = result.stdout.split("\n", 1)
        observed = json.loads(value)
        assert observed["eglBridge"]["swapInFlight"] is True
        assert observed["eglBridge"]["swapStarted"] == 1 and observed["eglBridge"]["swapCompleted"] == 0
        if mode == 1:
            assert observed["schema"] == 1 and observed["pid"] == int(pid)
            assert observed["sessionRunning"] is True and observed["acceptedStereoFrames"] == 7
        elif patched:
            assert observed["schema"] == 1 and observed["pid"] == int(pid)
            assert observed["lastSuccessfulMilestone"] == "XR_NOT_INITIALIZED"
            assert not observed.get("sessionRunning") and not observed.get("acceptedStereoFrames")
        else:
            assert "schema" not in observed and "pid" not in observed
        (output / f"mode-{mode}.json").write_text(json.dumps(observed, indent=2))
        rows.append({"mode": ("XR library not loaded", "real XR root merged", "loaded library returns empty root")[mode],
                     "launchSessionVisualAcceptsOwnershipSchema": mode == 1 or patched,
                     "status": "PASS" if mode == 1 or patched else "BASELINE_DIAGNOSTIC_GAP_REPRODUCED"})
    return rows


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("--output", type=Path, required=True)
    p.add_argument("--baseline-cpp", type=Path)
    a = p.parse_args()
    a.output.mkdir(parents=True, exist_ok=False)
    report = {"scope": "Actual production snapshot merger; explicit host JNI/dlopen doubles, not Android ABI/headset", "status": "PASS"}
    if a.baseline_cpp:
        report["before"] = run(a.baseline_cpp.resolve(), a.output / "before", False)
    report["after"] = run(CPP, a.output / "after", True)
    (a.output / "result.json").write_text(json.dumps(report, indent=2))
    print(json.dumps(report, indent=2))


if __name__ == "__main__":
    main()
