#include <jni.h>
#include <stdint.h>
#include <stdlib.h>
#include <string.h>

#include "dhakaflix_blood.h"

static jbyteArray bytes_to_jbytearray(JNIEnv *env, const uint8_t *buf, uint64_t len) {
    if (len > (uint64_t)INT32_MAX) {
        return NULL;
    }
    jbyteArray arr = (*env)->NewByteArray(env, (jsize)len);
    if (arr != NULL && len > 0) {
        (*env)->SetByteArrayRegion(env, arr, 0, (jsize)len, (const jbyte *)buf);
    }
    return arr;
}

static const uint8_t *pin_bytes(JNIEnv *env, jbyteArray arr, jsize *out_len) {
    if (arr == NULL) {
        *out_len = 0;
        return NULL;
    }
    *out_len = (*env)->GetArrayLength(env, arr);
    if (*out_len <= 0) {
        return NULL;
    }
    return (const uint8_t *)(*env)->GetByteArrayElements(env, arr, NULL);
}

static void unpin_bytes(JNIEnv *env, jbyteArray arr, const uint8_t *ptr) {
    if (arr != NULL && ptr != NULL) {
        (*env)->ReleaseByteArrayElements(env, arr, (jbyte *)ptr, JNI_ABORT);
    }
}

JNIEXPORT jint JNICALL
Java_com_dhakaflix_app_data_BloodBridge_nativeVersion(JNIEnv *env, jclass clazz) {
    (void)env;
    (void)clazz;
    blood_thread_enter();
    uint32_t ver = dhakaflix_blood_version();
    int32_t trap = blood_last_trap_code();
    blood_thread_leave();
    return trap == 0 ? (jint)ver : 0;
}

JNIEXPORT jboolean JNICALL
Java_com_dhakaflix_app_data_BloodBridge_nativeIsBucketFolder(
    JNIEnv *env,
    jclass clazz,
    jbyteArray name_arr,
    jint depth,
    jboolean has_year_folders
) {
    (void)clazz;
    jsize name_len = 0;
    const uint8_t *name_ptr = pin_bytes(env, name_arr, &name_len);
    blood_thread_enter();
    uint32_t res = dhakaflix_is_bucket_folder(
        name_ptr,
        (size_t)name_len,
        depth < 0 ? 0 : (uint64_t)depth,
        has_year_folders ? 1u : 0u
    );
    int32_t trap = blood_last_trap_code();
    blood_thread_leave();
    unpin_bytes(env, name_arr, name_ptr);
    return (trap == 0 && res != 0u) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jbyteArray JNICALL
Java_com_dhakaflix_app_data_BloodBridge_nativeParseTitle(
    JNIEnv *env,
    jclass clazz,
    jbyteArray input_arr
) {
    (void)clazz;
    jsize in_len = 0;
    const uint8_t *in_ptr = pin_bytes(env, input_arr, &in_len);

    uint8_t stack_buf[1024];
    blood_thread_enter();
    uint64_t needed = dhakaflix_parse_title(in_ptr, (size_t)in_len, stack_buf, sizeof(stack_buf));
    int32_t trap = blood_last_trap_code();
    jbyteArray result = NULL;
    if (trap == 0 && needed > 0) {
        if (needed <= sizeof(stack_buf)) {
            result = bytes_to_jbytearray(env, stack_buf, needed);
        } else {
            uint8_t *heap_buf = (uint8_t *)malloc((size_t)needed);
            if (heap_buf != NULL) {
                uint64_t written = dhakaflix_parse_title(in_ptr, (size_t)in_len, heap_buf, (size_t)needed);
                if (blood_last_trap_code() == 0 && written <= needed) {
                    result = bytes_to_jbytearray(env, heap_buf, written);
                }
                free(heap_buf);
            }
        }
    }
    blood_thread_leave();
    unpin_bytes(env, input_arr, in_ptr);
    return result;
}

JNIEXPORT jbyteArray JNICALL
Java_com_dhakaflix_app_data_BloodBridge_nativeNormalizeSearch(
    JNIEnv *env,
    jclass clazz,
    jbyteArray input_arr
) {
    (void)clazz;
    jsize in_len = 0;
    const uint8_t *in_ptr = pin_bytes(env, input_arr, &in_len);

    uint8_t stack_buf[512];
    blood_thread_enter();
    uint64_t needed = dhakaflix_normalize_search(in_ptr, (size_t)in_len, stack_buf, sizeof(stack_buf));
    int32_t trap = blood_last_trap_code();
    jbyteArray result = NULL;
    if (trap == 0) {
        if (needed <= sizeof(stack_buf)) {
            result = bytes_to_jbytearray(env, stack_buf, needed);
        } else {
            uint8_t *heap_buf = (uint8_t *)malloc((size_t)needed);
            if (heap_buf != NULL) {
                uint64_t written = dhakaflix_normalize_search(in_ptr, (size_t)in_len, heap_buf, (size_t)needed);
                if (blood_last_trap_code() == 0 && written <= needed) {
                    result = bytes_to_jbytearray(env, heap_buf, written);
                }
                free(heap_buf);
            }
        }
    }
    blood_thread_leave();
    unpin_bytes(env, input_arr, in_ptr);
    return result;
}

JNIEXPORT jbyteArray JNICALL
Java_com_dhakaflix_app_data_BloodBridge_nativeParseH5aiJson(
    JNIEnv *env,
    jclass clazz,
    jbyteArray body_arr,
    jbyteArray origin_arr,
    jbyteArray path_arr,
    jboolean is_search
) {
    (void)clazz;
    jsize body_len = 0, origin_len = 0, path_len = 0;
    const uint8_t *body_ptr = pin_bytes(env, body_arr, &body_len);
    const uint8_t *origin_ptr = pin_bytes(env, origin_arr, &origin_len);
    const uint8_t *path_ptr = pin_bytes(env, path_arr, &path_len);

    blood_thread_enter();
    uint64_t needed = is_search
        ? dhakaflix_parse_h5ai_search_json(body_ptr, (size_t)body_len, origin_ptr, (size_t)origin_len, path_ptr, (size_t)path_len, NULL, 0)
        : dhakaflix_parse_h5ai_json(body_ptr, (size_t)body_len, origin_ptr, (size_t)origin_len, path_ptr, (size_t)path_len, NULL, 0);
    int32_t trap = blood_last_trap_code();
    jbyteArray result = NULL;
    if (trap == 0 && needed > 0) {
        uint8_t *heap_buf = (uint8_t *)malloc((size_t)needed);
        if (heap_buf != NULL) {
            uint64_t written = is_search
                ? dhakaflix_parse_h5ai_search_json(body_ptr, (size_t)body_len, origin_ptr, (size_t)origin_len, path_ptr, (size_t)path_len, heap_buf, (size_t)needed)
                : dhakaflix_parse_h5ai_json(body_ptr, (size_t)body_len, origin_ptr, (size_t)origin_len, path_ptr, (size_t)path_len, heap_buf, (size_t)needed);
            if (blood_last_trap_code() == 0 && written <= needed) {
                result = bytes_to_jbytearray(env, heap_buf, written);
            }
            free(heap_buf);
        }
    }
    blood_thread_leave();

    unpin_bytes(env, path_arr, path_ptr);
    unpin_bytes(env, origin_arr, origin_ptr);
    unpin_bytes(env, body_arr, body_ptr);
    return result;
}

JNIEXPORT jbyteArray JNICALL
Java_com_dhakaflix_app_data_BloodBridge_nativeParseH5aiHtml(
    JNIEnv *env,
    jclass clazz,
    jbyteArray html_arr,
    jbyteArray origin_arr,
    jbyteArray norm_url_arr,
    jbyteArray path_arr
) {
    (void)clazz;
    jsize html_len = 0, origin_len = 0, url_len = 0, path_len = 0;
    const uint8_t *html_ptr = pin_bytes(env, html_arr, &html_len);
    const uint8_t *origin_ptr = pin_bytes(env, origin_arr, &origin_len);
    const uint8_t *url_ptr = pin_bytes(env, norm_url_arr, &url_len);
    const uint8_t *path_ptr = pin_bytes(env, path_arr, &path_len);

    blood_thread_enter();
    uint64_t needed = dhakaflix_parse_h5ai_html(
        html_ptr, (size_t)html_len,
        origin_ptr, (size_t)origin_len,
        url_ptr, (size_t)url_len,
        path_ptr, (size_t)path_len,
        NULL, 0
    );
    int32_t trap = blood_last_trap_code();
    jbyteArray result = NULL;
    if (trap == 0 && needed > 0) {
        uint8_t *heap_buf = (uint8_t *)malloc((size_t)needed);
        if (heap_buf != NULL) {
            uint64_t written = dhakaflix_parse_h5ai_html(
                html_ptr, (size_t)html_len,
                origin_ptr, (size_t)origin_len,
                url_ptr, (size_t)url_len,
                path_ptr, (size_t)path_len,
                heap_buf, (size_t)needed
            );
            if (blood_last_trap_code() == 0 && written <= needed) {
                result = bytes_to_jbytearray(env, heap_buf, written);
            }
            free(heap_buf);
        }
    }
    blood_thread_leave();

    unpin_bytes(env, path_arr, path_ptr);
    unpin_bytes(env, norm_url_arr, url_ptr);
    unpin_bytes(env, origin_arr, origin_ptr);
    unpin_bytes(env, html_arr, html_ptr);
    return result;
}

JNIEXPORT jlong JNICALL
Java_com_dhakaflix_app_data_BloodBridge_nativeScoreMatch(
    JNIEnv *env,
    jclass clazz,
    jbyteArray req_json_arr
) {
    (void)clazz;
    jsize len = 0;
    const uint8_t *ptr = pin_bytes(env, req_json_arr, &len);
    blood_thread_enter();
    int64_t score = dhakaflix_score_match(ptr, (size_t)len);
    int32_t trap = blood_last_trap_code();
    blood_thread_leave();
    unpin_bytes(env, req_json_arr, ptr);
    return trap == 0 ? (jlong)score : 0;
}
