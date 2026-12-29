#include <jni.h>
#include <cstdint>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <string>

namespace {

constexpr uint8_t kMask = 0x5A;
constexpr uint8_t kExpectedMasked[64] = {
    0x6c, 0x6a, 0x3b, 0x6a, 0x68, 0x63, 0x6a, 0x69, 0x39, 0x68, 0x38, 0x6c, 0x3f, 0x39, 0x39, 0x6c,
    0x6f, 0x39, 0x63, 0x6c, 0x6b, 0x68, 0x69, 0x6c, 0x6d, 0x68, 0x3e, 0x62, 0x68, 0x6f, 0x3e, 0x6b,
    0x3c, 0x6d, 0x63, 0x62, 0x3e, 0x62, 0x6a, 0x3b, 0x6a, 0x6e, 0x69, 0x3f, 0x6f, 0x3c, 0x6a, 0x69,
    0x69, 0x6d, 0x6d, 0x6c, 0x69, 0x3b, 0x63, 0x6a, 0x68, 0x6f, 0x62, 0x3c, 0x62, 0x3e, 0x3e, 0x6d,
};

bool constantTimeCertMatch(const char* input, size_t len) {
    if (input == nullptr || len != 64) {
        return false;
    }
    uint8_t diff = 0;
    for (size_t i = 0; i < 64; ++i) {
        uint8_t a = static_cast<uint8_t>(input[i]);
        if (a >= 'A' && a <= 'F') {
            a = static_cast<uint8_t>(a + ('a' - 'A'));
        }
        uint8_t expected = static_cast<uint8_t>(kExpectedMasked[i] ^ kMask);
        diff |= static_cast<uint8_t>(a ^ expected);
    }
    return diff == 0;
}

bool checkTracerAttached() {
    FILE* f = std::fopen("/proc/self/status", "r");
    if (!f) {
        return false;
    }
    char line[256];
    int tracer = 0;
    while (std::fgets(line, sizeof(line), f)) {
        if (std::strncmp(line, "TracerPid:", 10) == 0) {
            tracer = std::atoi(line + 10);
            break;
        }
    }
    std::fclose(f);
    return tracer > 0;
}

bool checkInjectedMaps() {
    FILE* f = std::fopen("/proc/self/maps", "r");
    if (!f) {
        return false;
    }
    char line[512];
    const char* markers[] = {"frida", "xposed", "lsposed", "substrate", "libgadget"};
    bool found = false;
    while (std::fgets(line, sizeof(line), f)) {
        for (size_t i = 0; i < sizeof(line) && line[i] != '\0'; ++i) {
            if (line[i] >= 'A' && line[i] <= 'Z') {
                line[i] = static_cast<char>(line[i] + ('a' - 'A'));
            }
        }
        for (const char* m : markers) {
            if (std::strstr(line, m) != nullptr) {
                found = true;
                break;
            }
        }
        if (found) {
            break;
        }
    }
    std::fclose(f);
    return found;
}

uint64_t computeApkDigest(const char* path) {
    if (!path || path[0] == '\0') {
        return 0;
    }
    FILE* f = std::fopen(path, "rb");
    if (!f) {
        return 0;
    }
    uint8_t hdr[4] = {0, 0, 0, 0};
    if (std::fread(hdr, 1, 4, f) != 4 || hdr[0] != 0x50 || hdr[1] != 0x4B || hdr[2] != 0x03 || hdr[3] != 0x04) {
        std::fclose(f);
        return 0;
    }
    std::fseek(f, 0, SEEK_END);
    long sz = std::ftell(f);
    uint64_t hash = 14695981039346656037ULL;
    const uint64_t prime = 1099511628211ULL;
    hash ^= static_cast<uint64_t>(sz);
    hash *= prime;
    long sampleOffsets[] = {0L, sz > 8192 ? 4096L : 0L, sz > 65536 ? sz / 2 : 0L, sz > 4096 ? sz - 4096L : 0L};
    uint8_t buf[1024];
    for (long off : sampleOffsets) {
        if (std::fseek(f, off, SEEK_SET) == 0) {
            size_t got = std::fread(buf, 1, sizeof(buf), f);
            for (size_t i = 0; i < got; ++i) {
                hash ^= buf[i];
                hash *= prime;
            }
        }
    }
    std::fclose(f);
    return hash;
}

}

extern "C" JNIEXPORT jint JNICALL
Java_app_automotion_aiassistant_SecurityGuard_nativeVerifyIntegrity(
    JNIEnv* env,
    jobject,
    jstring jSourceDir,
    jstring jCertSha256
) {
    jint flags = 0;
    if (!jCertSha256) {
        flags |= 1;
    } else {
        const char* cert = env->GetStringUTFChars(jCertSha256, nullptr);
        jsize len = env->GetStringUTFLength(jCertSha256);
        if (!constantTimeCertMatch(cert, static_cast<size_t>(len))) {
            flags |= 1;
        }
        env->ReleaseStringUTFChars(jCertSha256, cert);
    }
    if (checkTracerAttached()) {
        flags |= 2;
    }
    if (checkInjectedMaps()) {
        flags |= 4;
    }
    if (!jSourceDir) {
        flags |= 8;
    } else {
        const char* src = env->GetStringUTFChars(jSourceDir, nullptr);
        if (computeApkDigest(src) == 0) {
            flags |= 8;
        }
        env->ReleaseStringUTFChars(jSourceDir, src);
    }
    return flags;
}

extern "C" JNIEXPORT jstring JNICALL
Java_app_automotion_aiassistant_SecurityGuard_nativeDexDigest(
    JNIEnv* env,
    jobject,
    jstring jSourceDir
) {
    if (!jSourceDir) {
        return env->NewStringUTF("");
    }
    const char* src = env->GetStringUTFChars(jSourceDir, nullptr);
    uint64_t digest = computeApkDigest(src);
    env->ReleaseStringUTFChars(jSourceDir, src);
    char out[24];
    std::snprintf(out, sizeof(out), "%016llx", static_cast<unsigned long long>(digest));
    return env->NewStringUTF(out);
}
