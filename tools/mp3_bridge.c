// ViSave JNI bridge to LAME 3.100. See tools/MP3.md.
#include <jni.h>
#include <stdint.h>
#include <lame.h>
#define JNI(name) Java_dev_shahrear_visave_Mp3Encoder_##name

JNIEXPORT jlong JNICALL JNI(openEncoder)(JNIEnv *env, jclass cls, jint rate, jint channels) {
    if ((channels != 1 && channels != 2) || rate < 8000 || rate > 192000) return 0;
    lame_t g = lame_init();
    if (!g) return 0;
    if (lame_set_in_samplerate(g, rate) || lame_set_num_channels(g, channels) ||
        lame_set_out_samplerate(g, 44100) || lame_set_brate(g, 128) ||
        lame_set_quality(g, 4) || lame_set_bWriteVbrTag(g, 0) || lame_init_params(g) < 0) {
        lame_close(g);
        return 0;
    }
    return (jlong)(intptr_t)g;
}
JNIEXPORT jint JNICALL JNI(encode)(JNIEnv *env, jclass cls, jlong handle, jshortArray pcm, jint count, jbyteArray out) {
    lame_t g = (lame_t)(intptr_t)handle;
    if (!g || count < 0 || count > (*env)->GetArrayLength(env, pcm)) return -1;
    int channels = lame_get_num_channels(g);
    if (count % channels) return -1;
    int size = (*env)->GetArrayLength(env, out);
    jbyte *bytes = (*env)->GetByteArrayElements(env, out, NULL);
    if (!bytes) return -1;
    int n = -1;
    if (count == 0) {
        n = lame_encode_flush(g, (unsigned char *)bytes, size);
    } else {
        jshort *samples = (*env)->GetShortArrayElements(env, pcm, NULL);
        if (samples) {
            n = channels == 1 ? lame_encode_buffer(g, samples, samples, count, (unsigned char *)bytes, size)
                : lame_encode_buffer_interleaved(g, samples, count / 2, (unsigned char *)bytes, size);
            (*env)->ReleaseShortArrayElements(env, pcm, samples, JNI_ABORT);
        }
    }
    (*env)->ReleaseByteArrayElements(env, out, bytes, 0);
    return n;
}
JNIEXPORT void JNICALL JNI(closeEncoder)(JNIEnv *env, jclass cls, jlong handle) {
    if (handle) lame_close((lame_t)(intptr_t)handle);
}
