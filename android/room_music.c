#include <jni.h>
#include <stdbool.h>
#include <stdint.h>
#include <stdio.h>
#include <string.h>

typedef struct {
    void *klass, *monitor;
    int length;
    uint16_t chars[];
} GameString;

static JavaVM *vm;
static jclass bridge;
static jmethodID upload, download, result, cancel;
static uintptr_t unity;
static struct {
    uint32_t item;
    char room[17];
    bool waiting;
} outgoing, incoming;
static void *request_handle;
static char local_key[37];
static void clear_download(JNIEnv *env);

#define GAME(address, type) ((type)(unity + (address)))
#define FIELD(object, offset, type) (*(type *)((char *)(object) + (offset)))

static bool has_prefix(const GameString *text, const char *prefix) {
    if (text == NULL || text->length < (int)strlen(prefix)) return false;
    for (int i = 0; prefix[i]; i++) {
        if (text->chars[i] != (uint8_t)prefix[i]) return false;
    }
    return true;
}

static JNIEnv *environment(void) {
    JNIEnv *env = NULL;
    if (vm == NULL) return NULL;
    jint status = (*vm)->GetEnv(vm, (void **)&env, JNI_VERSION_1_6);
    if (status == JNI_EDETACHED && (*vm)->AttachCurrentThread(vm, &env, NULL) != JNI_OK) return NULL;
    return env;
}

static bool jni_error(JNIEnv *env) {
    if (!(*env)->ExceptionCheck(env)) return false;
    (*env)->ExceptionClear(env);
    return true;
}

static jstring ascii_string(JNIEnv *env, const char *value) {
    jstring string = (*env)->NewStringUTF(env, value);
    return jni_error(env) ? NULL : string;
}

static GameString *string_new(const char *text) {
    return GAME(0x178da80, GameString *(*)(const char *))(text);
}

static bool room_id(char *room) {
    bool host = GAME(0x1b3be1c, bool (*)(void *))(NULL);
    if (!host && !GAME(0x1b3bd4c, bool (*)(void *))(NULL)) return false;
    if (!GAME(host ? 0x1b93e60 : 0x1ab7298, bool (*)(void *))(NULL)) return false;
    void *klass = FIELD((void *)unity, host ? 0x39be7d0 : 0x39bdcb8, void *);
    void *fields = FIELD(klass, 0xb8, void *);
    void *link = FIELD(fields, host ? 0x38 : 0x60, void *);
    GameString *id = FIELD(link, 0x38, GameString *);
    if (id == NULL || id->length != 16) return false;
    for (int i = 0; i < 16; i++) {
        unsigned ch = id->chars[i];
        if (!((ch >= '0' && ch <= '9') || (ch >= 'a' && ch <= 'f'))) return false;
        room[i] = (char)ch;
    }
    room[16] = 0;
    return true;
}

static void *mark_import(void *request, const GameString *path) {
    void *clip = GAME(0x37e1d74, void *(*)(void *, void *))(request, NULL);
    const char prefix[] = "@cu-local/";
    int prefix_length = (int)sizeof(prefix) - 1;
    uint16_t name[1024];
    if (clip == NULL || path == NULL || path->length <= 0 ||
        path->length > (int)(sizeof(name) / sizeof(*name)) - prefix_length) return clip;
    for (int i = 0; i < prefix_length; i++) name[i] = (uint8_t)prefix[i];
    memcpy(name + prefix_length, path->chars, path->length * sizeof(uint16_t));
    GameString *marked = GAME(0x178da88, GameString *(*)(const uint16_t *, int))(
        name, prefix_length + path->length);
    GAME(0x35b2a98, void (*)(void *, GameString *, void *))(clip, marked, NULL);
    return clip;
}

static uintptr_t play_selected(void *item, GameString *name, void *clip) {
    JNIEnv *env = environment();
    if (env != NULL && outgoing.item != 0) {
        outgoing.item = 0;
        (*env)->CallStaticVoidMethod(env, bridge, cancel, 0);
        jni_error(env);
    }
    if (!has_prefix(name, "@cu-local/")) {
        return GAME(0x1b3c0b8, bool (*)(void *, GameString *, void *))(item, name, NULL);
    }
    if (incoming.item != 0) clear_download(env);
    GAME(0x18ed4ec, void (*)(void *, void *, void *))(item, clip, NULL);
    if (env == NULL || !room_id(outgoing.room)) return 1;
    uint32_t net_id = GAME(0x1b3beec, uint32_t (*)(void *, void *))(item, NULL);
    if (net_id == 0) return 1;

    GameString *folder = GAME(0x1c2d410, GameString *(*)(void *))(NULL);
    if (folder == NULL) return 1;
    jstring java_folder = (*env)->NewString(env, folder->chars, folder->length);
    if (jni_error(env) || java_folder == NULL) return 1;
    jstring path = (*env)->NewString(env, name->chars + 10, name->length - 10);
    if (!jni_error(env) && path != NULL) {
        jstring room = ascii_string(env, outgoing.room);
        if (room != NULL) {
            (*env)->CallStaticVoidMethod(env, bridge, upload, room, java_folder, path);
            if (!jni_error(env)) outgoing.item = net_id;
            (*env)->DeleteLocalRef(env, room);
        }
    }
    (*env)->DeleteLocalRef(env, path);
    (*env)->DeleteLocalRef(env, java_folder);
    return 1;
}

static void clear_download(JNIEnv *env) {
    if (request_handle != NULL) {
        void *request = GAME(0x178d8f0, void *(*)(void *))(request_handle);
        if (request != NULL) {
            GAME(0x37e4120, void (*)(void *, void *))(request, NULL);
            GAME(0x37e47ac, void (*)(void *, void *))(request, NULL);
        }
        GAME(0x178d938, void (*)(void *))(request_handle);
        request_handle = NULL;
    }
    incoming.item = 0;
    incoming.waiting = false;
    if (env != NULL) {
        (*env)->CallStaticVoidMethod(env, bridge, cancel, 1);
        jni_error(env);
    }
}

static void play_by_name(void *item, GameString *name) {
    JNIEnv *env = environment();
    if (!has_prefix(name, "@cu-share/")) {
        if (incoming.item != 0) clear_download(env);
        GAME(0x18ed990, void (*)(void *, GameString *, void *))(item, name, NULL);
        return;
    }
    if (env == NULL || name->length != 46) return;
    char key[37];
    for (int i = 0; i < 36; i++) {
        unsigned ch = name->chars[10 + i];
        if (ch >= 128) return;
        key[i] = (char)ch;
    }
    key[36] = 0;
    if (strcmp(local_key, key) == 0 || !room_id(incoming.room)) return;
    uint32_t id = GAME(0x1b3beec, uint32_t (*)(void *, void *))(item, NULL);
    if (id == 0) return;

    clear_download(env);
    jstring room = ascii_string(env, incoming.room);
    jstring track = ascii_string(env, key);
    if (room != NULL && track != NULL) {
        (*env)->CallStaticVoidMethod(env, bridge, download, room, track);
        if (!jni_error(env)) {
            incoming.item = id;
            incoming.waiting = true;
        }
    }
    (*env)->DeleteLocalRef(env, room);
    (*env)->DeleteLocalRef(env, track);
}

static jstring take_result(JNIEnv *env, int job) {
    jstring value = (*env)->CallStaticObjectMethod(env, bridge, result, job);
    return jni_error(env) ? NULL : value;
}

static void finish_upload(JNIEnv *env) {
    jstring transferred = take_result(env, 0);
    if (transferred == NULL) return;
    uint32_t id = outgoing.item;
    outgoing.item = 0;
    if ((*env)->GetStringLength(env, transferred) == 36) {
        const char *key = (*env)->GetStringUTFChars(env, transferred, NULL);
        if (key != NULL) {
            char name[47];
            snprintf(name, sizeof(name), "@cu-share/%s", key);
            memcpy(local_key, key, sizeof(local_key));
            (*env)->ReleaseStringUTFChars(env, transferred, key);
            void *item = GAME(0x1b3bfb4, void *(*)(uint32_t, void *))(id, NULL);
            if (item != NULL) {
                GameString *shared = string_new(name);
                if (GAME(0x1b3be1c, bool (*)(void *))(NULL))
                    GAME(0x1b3c7a0, void (*)(void *, GameString *, void *))(item, shared, NULL);
                else
                    GAME(0x1b3c0b8, bool (*)(void *, GameString *, void *))(item, shared, NULL);
            }
        }
    }
    (*env)->DeleteLocalRef(env, transferred);
    (*env)->CallStaticVoidMethod(env, bridge, cancel, 0);
    jni_error(env);
}

static void start_decode(JNIEnv *env) {
    jstring transferred = take_result(env, 1);
    if (transferred == NULL) return;
    incoming.waiting = false;
    int length = (*env)->GetStringLength(env, transferred);
    if (length > 4) {
        const jchar *path = (*env)->GetStringChars(env, transferred, NULL);
        if (path != NULL) {
            int format = path[length - 1] == '3' ? 13 : (path[length - 1] == 'g' ? 14 : 20);
            GameString *file = GAME(0x178da88, GameString *(*)(const uint16_t *, int))(path, length);
            (*env)->ReleaseStringChars(env, transferred, path);
            void *request = GAME(0x37e1df0, void *(*)(GameString *, int, void *))(file, format, NULL);
            if (request != NULL) {
                request_handle = GAME(0x178d8b0, void *(*)(void *, bool))(request, false);
                GAME(0x37e4868, void *(*)(void *, void *))(request, NULL);
            }
        }
    }
    (*env)->DeleteLocalRef(env, transferred);
    if (request_handle == NULL) clear_download(env);
}

static void tick_music(void) {
    if (incoming.item == 0 && outgoing.item == 0) return;
    JNIEnv *env = environment();
    if (env == NULL) return;
    char room[17] = "";
    room_id(room);
    if (outgoing.item != 0) {
        if (strcmp(room, outgoing.room) == 0) finish_upload(env);
        else {
            outgoing.item = 0;
            (*env)->CallStaticVoidMethod(env, bridge, cancel, 0);
            jni_error(env);
        }
    }
    if (incoming.item == 0) return;
    if (strcmp(room, incoming.room) != 0) {
        clear_download(env);
        return;
    }
    if (incoming.waiting) {
        start_decode(env);
        return;
    }
    void *request = GAME(0x178d8f0, void *(*)(void *))(request_handle);
    if (!GAME(0x37e4f24, bool (*)(void *, void *))(request, NULL)) return;
    if (GAME(0x37e4d68, int (*)(void *, void *))(request, NULL) == 1) {
        void *item = GAME(0x1b3bfb4, void *(*)(uint32_t, void *))(incoming.item, NULL);
        void *clip = GAME(0x37e1d74, void *(*)(void *, void *))(request, NULL);
        if (item != NULL && clip != NULL)
            GAME(0x18ed4ec, void (*)(void *, void *, void *))(item, clip, NULL);
    }
    clear_download(env);
}

JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM *java_vm, void *reserved) {
    (void)reserved;
    vm = java_vm;
    JNIEnv *env = environment();
    if (env == NULL) return JNI_ERR;
    jclass local = (*env)->FindClass(env, "com/casualtiesport/selfhost/RoomMusic");
    if (local == NULL) return JNI_ERR;
    bridge = (*env)->NewGlobalRef(env, local);
    if (bridge == NULL) return JNI_ERR;
    upload = (*env)->GetStaticMethodID(env, bridge, "upload", "(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)V");
    download = (*env)->GetStaticMethodID(env, bridge, "download", "(Ljava/lang/String;Ljava/lang/String;)V");
    result = (*env)->GetStaticMethodID(env, bridge, "result", "(I)Ljava/lang/String;");
    cancel = (*env)->GetStaticMethodID(env, bridge, "cancel", "(I)V");
    return upload && download && result && cancel ? JNI_VERSION_1_6 : JNI_ERR;
}

// 依次对应打包脚本中的四个游戏线程入口。
__attribute__((visibility("default")))
uintptr_t cu_playback(void *first, void *second, void *third, uintptr_t game_base, unsigned operation) {
    unity = game_base;
    switch (operation) {
        case 0: return (uintptr_t)mark_import(first, second);
        case 1: return play_selected(first, second, third);
        case 2: play_by_name(first, second); break;
        case 3:
            GAME(0x1a827e8, void (*)(void *))(NULL);
            tick_music();
            break;
    }
    return 0;
}
