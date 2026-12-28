#ifdef CU_LOCAL_QA
#define _GNU_SOURCE
#endif
#include <jni.h>
#include <stdbool.h>
#include <stdint.h>
#include <stdatomic.h>
#include <fcntl.h>
#include <time.h>
#include <unistd.h>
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
static jclass diagnostics;
static jmethodID record_sample;
static jmethodID confirm_renderer;
static jclass presence;
static jmethodID record_world;
static atomic_uint sample_control;
static atomic_int breadcrumb_file = -1;
static atomic_flag breadcrumb_write = ATOMIC_FLAG_INIT;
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

static void *relay_link(bool host) {
    if (!GAME(host ? 0x1b93e60 : 0x1ab7298, bool (*)(void *))(NULL)) return NULL;
    void **type_slot = FIELD((void *)unity, host ? 0x39be7d0 : 0x39bdcb8, void **);
    if (type_slot == NULL) return NULL;
    void *klass = *type_slot;
    if (klass == NULL) return NULL;
    void *fields = FIELD(klass, 0xb8, void *);
    return fields == NULL ? NULL : FIELD(fields, host ? 0x38 : 0x60, void *);
}

static int game_mode(void) {
    if (GAME(0x1b3be1c, bool (*)(void *))(NULL)) return 1;
    return GAME(0x1b3bd4c, bool (*)(void *))(NULL) ? 2 : 0;
}

static bool room_id(char *room) {
    int mode = game_mode();
    if (mode == 0) return false;
    void *link = relay_link(mode == 1);
    if (link == NULL) return false;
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
    if (request == NULL) {
        clear_download(env);
        return;
    }
    if (!GAME(0x37e4f24, bool (*)(void *, void *))(request, NULL)) return;
    if (GAME(0x37e4d68, int (*)(void *, void *))(request, NULL) == 1) {
        void *item = GAME(0x1b3bfb4, void *(*)(uint32_t, void *))(incoming.item, NULL);
        void *clip = GAME(0x37e1d74, void *(*)(void *, void *))(request, NULL);
        if (item != NULL && clip != NULL)
            GAME(0x18ed4ec, void (*)(void *, void *, void *))(item, clip, NULL);
    }
    clear_download(env);
}

JNIEXPORT void JNICALL Java_com_casualtiesport_selfhost_GameDiagnostics_setSamplingEnabled(
        JNIEnv *env, jclass type, jboolean enabled) {
    (void)env;
    (void)type;
    if ((atomic_load(&sample_control) & 1u) != (unsigned)enabled)
        atomic_fetch_add(&sample_control, 1u);
}

JNIEXPORT void JNICALL Java_com_casualtiesport_selfhost_GameDiagnostics_openBreadcrumbs(
        JNIEnv *env, jclass type, jstring path) {
    (void)type;
    const char *name = (*env)->GetStringUTFChars(env, path, NULL);
    if (name == NULL) return;
    int fd = open(name, O_WRONLY | O_CREAT | O_CLOEXEC, 0600);
    (*env)->ReleaseStringUTFChars(env, path, name);
    if (fd >= 0) atomic_store(&breadcrumb_file, fd);
}

static void record_breadcrumb(unsigned event, const void *object) {
    if (!(atomic_load(&sample_control) & 1u)) return;
    int fd = atomic_load(&breadcrumb_file);
    if (fd < 0 || atomic_flag_test_and_set(&breadcrumb_write)) return;
    static int64_t previous[6];
    static unsigned index;
    static uint64_t last_item;
    struct timespec now;
    if (clock_gettime(CLOCK_REALTIME, &now) != 0) goto done;
    struct {
        int64_t at;
        uint32_t code, reserved;
        char item[40];
    } record = { .at = (int64_t)now.tv_sec * 1000 + now.tv_nsec / 1000000, .code = event };
    int64_t delay = event == 6 ? 100 : event < 6 ? 1000 : 300;
    if (record.at >= previous[event - 4] && record.at - previous[event - 4] < delay) goto done;
    if (event == 6 && object != NULL) {
        const GameString *id = FIELD(object, 0x20, const GameString *);
        if (id != NULL && id->length > 0 && id->length < (int)sizeof(record.item)) {
            uint64_t fingerprint = 5381;
            for (int i = 0; i < id->length; i++) {
                unsigned ch = id->chars[i];
                if (!((ch >= 'a' && ch <= 'z') || (ch >= '0' && ch <= '9') || ch == '_')) {
                    record.item[0] = 0;
                    break;
                }
                record.item[i] = (char)ch;
                fingerprint = fingerprint * 33u + ch;
            }
            if (record.item[0] && fingerprint == last_item && record.at >= previous[2] &&
                    record.at - previous[2] < 3000) goto done;
            last_item = fingerprint;
        }
    }
    previous[event - 4] = record.at;
    unsigned bucket = event == 6 ? index++ % 24 : 24 + event - 4;
    (void)pwrite(fd, &record, sizeof(record), (off_t)bucket * (off_t)sizeof(record));
done:
    atomic_flag_clear(&breadcrumb_write);
}

static void tick_diagnostics(void) {
    static unsigned epoch;
    static int frames, hitches, mode;
    static float seconds, worst;
    unsigned control = atomic_load(&sample_control);
    if (!(control & 1u) || record_sample == NULL) return;
    float delta = GAME(0x35b63d8, float (*)(void *))(NULL);
    if (!(delta > 0.0f && delta < 60.0f)) return;
    if (control != epoch) {
        epoch = control;
        mode = game_mode();
        seconds = worst = 0.0f;
        frames = hitches = 0;
        return;
    }
    frames++;
    seconds += delta;
    if (delta > worst) worst = delta;
    if (delta >= 0.1f) hitches++;
    if (seconds < 30.0f) return;

    JNIEnv *env = environment();
    int current_mode = game_mode();
    if (env != NULL && current_mode == mode) {
        void *link = mode == 0 ? NULL : relay_link(mode == 1);
        int players = mode == 1 ? GAME(0x1a430bc, int (*)(void *))(NULL) : -1;
        int objects = mode == 0 ? -1 : GAME(0x1a42fc4, int (*)(void *))(NULL);
        int ping = link == NULL ? -1 : GAME(0x1b79228, int (*)(void *, void *))(link, NULL);
        (*env)->CallStaticVoidMethod(env, diagnostics, record_sample, mode, players, objects, ping,
                (int)(frames / seconds + 0.5f), (int)(worst * 1000.0f + 0.5f), hitches);
        jni_error(env);
    }
    mode = current_mode;
    seconds = worst = 0.0f;
    frames = hitches = 0;
}

static void *static_instance(uintptr_t type_offset) {
    void **type_slot = FIELD((void *)unity, type_offset, void **);
    void *klass = type_slot == NULL ? NULL : *type_slot;
    void *fields = klass == NULL || ((uintptr_t)klass & 1u) ? NULL : FIELD(klass, 0xb8, void *);
    return fields == NULL ? NULL : FIELD(fields, 8, void *);
}

static bool world_ready(void) {
    void *world = static_instance(0x39b5fb8);
    return world != NULL && GAME(0x19d7064, bool (*)(void *, void *))(world, NULL);
}

static void tick_presence(void) {
    static time_t last;
    static bool was_playing;
    struct timespec now;
    if (clock_gettime(CLOCK_MONOTONIC, &now) != 0 || now.tv_sec == last) return;
    last = now.tv_sec;
    if (confirm_renderer != NULL) {
        // Unity 已完成初始化，使用实际图形设备类型校正启动请求，避免驱动回退后误判。
        int api = GAME(0x35b576c, int (*)(void *))(NULL);
        JNIEnv *env = environment();
        if (env != NULL && (api == 11 || api == 21)) {
            (*env)->CallStaticVoidMethod(env, diagnostics, confirm_renderer, api);
            if (!jni_error(env)) confirm_renderer = NULL;
        }
    }
    if (record_world == NULL) return;
    bool playing = world_ready();
    if (playing == was_playing) return;
    JNIEnv *env = environment();
    if (env == NULL) return;
    (*env)->CallStaticVoidMethod(env, presence, record_world, (jboolean)playing);
    if (!jni_error(env)) was_playing = playing;
}

#ifdef CU_LOCAL_QA
#include "../tests/qa_bridge.h"
#endif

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
    if (!upload || !download || !result || !cancel) return JNI_ERR;
    jclass local_diagnostics = (*env)->FindClass(env, "com/casualtiesport/selfhost/GameDiagnostics");
    if (local_diagnostics != NULL) {
        diagnostics = (*env)->NewGlobalRef(env, local_diagnostics);
        if (diagnostics != NULL) {
            record_sample = (*env)->GetStaticMethodID(env, diagnostics, "recordSample", "(IIIIIII)V");
            if (!jni_error(env))
                confirm_renderer = (*env)->GetStaticMethodID(env, diagnostics, "rendererConfirmed", "(I)V");
        }
    }
    jni_error(env);
    jclass local_presence = (*env)->FindClass(env, "com/casualtiesport/selfhost/GamePresence");
    if (local_presence != NULL) {
        presence = (*env)->NewGlobalRef(env, local_presence);
        if (presence != NULL)
            record_world = (*env)->GetStaticMethodID(env, presence, "recordWorld", "(Z)V");
    }
    jni_error(env);
    return JNI_VERSION_1_6;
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
            tick_diagnostics();
            tick_presence();
#ifdef CU_LOCAL_QA
            qa_tick();
#endif
            break;
        default:
            if (operation >= 4 && operation <= 9) record_breadcrumb(operation, first);
            break;
    }
    return 0;
}
