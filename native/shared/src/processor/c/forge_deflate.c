#include <jni.h>
#include <stdlib.h>
#include "zlib.h"

static voidpf allocate(voidpf opaque, uInt items, uInt size) {
    (void)opaque;
    return calloc(items, size);
}

static void release(voidpf opaque, voidpf address) {
    (void)opaque;
    free(address);
}

JNIEXPORT jbyteArray JNICALL
Java_net_spudzware_processor_ForgeReferenceDeflate_compress(JNIEnv *env, jclass type, jbyteArray content) {
    (void)type;
    z_stream stream = {0};
    stream.zalloc = allocate;
    stream.zfree = release;
    int status = deflateInit2(&stream, 6, Z_DEFLATED, -MAX_WBITS, 8, Z_DEFAULT_STRATEGY);
    jbyteArray result = NULL;
    unsigned char *buffer = NULL;
    jbyte *bytes = NULL;
    if (status == Z_OK) {
        jsize size = (*env)->GetArrayLength(env, content);
        uLong capacity = deflateBound(&stream, (uLong)size);
        buffer = malloc(capacity);
        if (buffer != NULL) bytes = (*env)->GetByteArrayElements(env, content, NULL);
        if (bytes != NULL) {
            stream.next_in = (Bytef *)bytes;
            stream.avail_in = (uInt)size;
            stream.next_out = buffer;
            stream.avail_out = (uInt)capacity;
            status = deflate(&stream, Z_FINISH);
            if (status == Z_STREAM_END) {
                result = (*env)->NewByteArray(env, (jsize)stream.total_out);
                if (result != NULL) (*env)->SetByteArrayRegion(env, result, 0, (jsize)stream.total_out, (jbyte *)buffer);
            }
            (*env)->ReleaseByteArrayElements(env, content, bytes, JNI_ABORT);
        }
        free(buffer);
        deflateEnd(&stream);
    }
    if (result == NULL && !(*env)->ExceptionCheck(env)) {
        jclass exception = (*env)->FindClass(env, "java/io/IOException");
        if (exception != NULL) (*env)->ThrowNew(env, exception, "Forge reference DEFLATE failed");
    }
    return result;
}
