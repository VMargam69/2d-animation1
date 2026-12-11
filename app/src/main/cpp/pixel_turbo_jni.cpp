#include <android/bitmap.h>
#include <jni.h>

#include <algorithm>
#include <cmath>
#include <cstdint>
#include <cstring>
#include <vector>

namespace {

// RAII guard guaranteeing AndroidBitmap_unlockPixels is always invoked on every exit path.
class LockedBitmapGuard {
public:
    LockedBitmapGuard(JNIEnv* env, jobject bitmap) : env_(env), bitmap_(bitmap) {
        if (env_ == nullptr || bitmap_ == nullptr) return;
        if (AndroidBitmap_getInfo(env_, bitmap_, &info_) != ANDROID_BITMAP_RESULT_SUCCESS) return;
        if (info_.format != ANDROID_BITMAP_FORMAT_RGBA_8888) return;
        if (info_.width == 0 || info_.height == 0) return;
        if (info_.stride < info_.width * 4u) return;
        if (AndroidBitmap_lockPixels(env_, bitmap_, &pixels_) != ANDROID_BITMAP_RESULT_SUCCESS ||
            pixels_ == nullptr) {
            pixels_ = nullptr;
            return;
        }
        locked_ = true;
    }

    ~LockedBitmapGuard() {
        if (locked_) {
            AndroidBitmap_unlockPixels(env_, bitmap_);
        }
    }

    LockedBitmapGuard(const LockedBitmapGuard&) = delete;
    LockedBitmapGuard& operator=(const LockedBitmapGuard&) = delete;

    bool ok() const { return locked_; }
    uint32_t width() const { return info_.width; }
    uint32_t height() const { return info_.height; }
    uint32_t strideBytes() const { return info_.stride; }
    uint8_t* rawBytes() const { return static_cast<uint8_t*>(pixels_); }

    uint32_t* rowPtr(uint32_t y) const {
        return reinterpret_cast<uint32_t*>(rawBytes() + static_cast<size_t>(y) * info_.stride);
    }

private:
    JNIEnv* env_ = nullptr;
    jobject bitmap_ = nullptr;
    AndroidBitmapInfo info_{};
    void* pixels_ = nullptr;
    bool locked_ = false;
};

inline int clampByte(int v) {
    return v < 0 ? 0 : (v > 255 ? 255 : v);
}

inline float clampFloat(float v, float lo, float hi) {
    return v < lo ? lo : (v > hi ? hi : v);
}

inline int unpremultiplyChannel(int c, int a) {
    if (a >= 255) return c;
    if (a <= 0) return 0;
    const int v = (c * 255 + (a >> 1)) / a;
    return v > 255 ? 255 : v;
}

inline int premultiplyChannel(int c, int a) {
    if (a >= 255) return c;
    if (a <= 0) return 0;
    return (c * a + 127) / 255;
}

inline uint32_t packRgba(int r, int g, int b, int a) {
    return static_cast<uint32_t>(r & 0xFF) |
           (static_cast<uint32_t>(g & 0xFF) << 8) |
           (static_cast<uint32_t>(b & 0xFF) << 16) |
           (static_cast<uint32_t>(a & 0xFF) << 24);
}

// =========================================================================
// KERNEL 1: Zero-Copy 2-Row Rolling Edge-Preserving Luminance Unsharp Mask
// =========================================================================
inline int lumaFromRgba(uint32_t px) {
    const int r = static_cast<int>(px & 0xFFu);
    const int g = static_cast<int>((px >> 8) & 0xFFu);
    const int b = static_cast<int>((px >> 16) & 0xFFu);
    return (77 * r + 150 * g + 29 * b) >> 8;
}

bool sharpenRgbaInPlace(LockedBitmapGuard& bmp, float strength, int threshold, int maxHalo) {
    const uint32_t w = bmp.width();
    const uint32_t h = bmp.height();
    if (w < 3 || h < 3) return true;

    const float clampedStrength = clampFloat(strength, 0.0f, 1.2f);
    const int gainFixed = static_cast<int>(std::lround(clampedStrength * 256.0f));
    if (gainFixed <= 0) return true;

    const int thresh = std::max(0, std::min(64, threshold));
    const int haloLimit = std::max(4, std::min(64, maxHalo));

    // Only 2 scratch rows (~15 KB for 1080p) instead of 16-32 MB full-frame pixel copies!
    std::vector<uint32_t> prevRow(w);
    std::vector<uint32_t> currRow(w);
    std::memcpy(prevRow.data(), bmp.rowPtr(0), static_cast<size_t>(w) * sizeof(uint32_t));
    std::memcpy(currRow.data(), bmp.rowPtr(1), static_cast<size_t>(w) * sizeof(uint32_t));

    for (uint32_t y = 1; y < h - 1; ++y) {
        const uint32_t* nextRow = bmp.rowPtr(y + 1);
        uint32_t* outRow = bmp.rowPtr(y);

        // Save nextRow before next iteration swaps buffers (outRow is row y, nextRow is untouched y+1).
        for (uint32_t x = 1; x < w - 1; ++x) {
            const uint32_t c = currRow[x];
            const int aC = static_cast<int>((c >> 24) & 0xFFu);
            if (aC < 16) continue;

            const int rC = static_cast<int>(c & 0xFFu);
            const int gC = static_cast<int>((c >> 8) & 0xFFu);
            const int bC = static_cast<int>((c >> 16) & 0xFFu);
            const int yC = (77 * rC + 150 * gC + 29 * bC) >> 8;

            const int yL = lumaFromRgba(currRow[x - 1]);
            const int yR = lumaFromRgba(currRow[x + 1]);
            const int yU = lumaFromRgba(prevRow[x]);
            const int yD = lumaFromRgba(nextRow[x]);

            const int avgNeighbor = (yL + yR + yU + yD) >> 2;
            const int detail = yC - avgNeighbor;
            const int absDetail = detail < 0 ? -detail : detail;

            if (absDetail <= thresh) continue;

            const int effectiveDetail = detail > 0 ? (detail - thresh) : (detail + thresh);
            int delta = (effectiveDetail * gainFixed) >> 8;
            if (delta > haloLimit) delta = haloLimit;
            else if (delta < -haloLimit) delta = -haloLimit;

            // Dark-ink protection: never lift black hair/eyes/outlines toward grey
            if (delta > 0 && yC < 24) {
                delta = (delta * yC) / 24;
            }

            // Preserve premultiplied-alpha invariant (RGB <= A) for semi-transparent pixels
            const int maxC = aC;
            const int nR = std::max(0, std::min(maxC, rC + delta));
            const int nG = std::max(0, std::min(maxC, gC + delta));
            const int nB = std::max(0, std::min(maxC, bC + delta));

            outRow[x] = packRgba(nR, nG, nB, aC);
        }

        if (y + 1 < h - 1) {
            prevRow.swap(currRow);
            std::memcpy(currRow.data(), nextRow, static_cast<size_t>(w) * sizeof(uint32_t));
        }
    }
    return true;
}

// =========================================================================
// KERNEL 2: Zero-Copy GIF 6x6x6+Grayscale Quantizer + LZW Sub-Block Encoder
// =========================================================================
inline uint8_t quantizeRgb(int r, int g, int b) {
    const int drg = std::abs(r - g);
    const int dgb = std::abs(g - b);
    const int drb = std::abs(r - b);
    const int maxDiff = std::max(drg, std::max(dgb, drb));
    if (maxDiff <= 10) {
        const int lum = (r * 3 + g * 6 + b) / 10;
        int gi = (lum * 39) / 255;
        if (gi < 0) gi = 0;
        else if (gi > 39) gi = 39;
        return static_cast<uint8_t>(216 + gi);
    }
    int ri = (r * 5 + 127) / 255;
    int gi = (g * 5 + 127) / 255;
    int bi = (b * 5 + 127) / 255;
    if (ri > 5) ri = 5;
    if (gi > 5) gi = 5;
    if (bi > 5) bi = 5;
    return static_cast<uint8_t>(ri * 36 + gi * 6 + bi);
}

void encodeLzwSubBlocks(const uint8_t* indexed, size_t length, std::vector<uint8_t>& out) {
    constexpr int kMinCodeSize = 8;
    constexpr int kClearCode = 1 << kMinCodeSize;
    constexpr int kEofCode = kClearCode + 1;
    constexpr int kMaxTableSize = 4096;
    constexpr int kHashSize = 8192;
    constexpr int kHashMask = kHashSize - 1;

    int hashKeys[kHashSize];
    int hashVals[kHashSize];
    std::fill_n(hashKeys, kHashSize, -1);

    uint8_t subBlock[255];
    int subPos = 0;
    uint32_t bitBuf = 0;
    int bitCount = 0;
    int codeSize = kMinCodeSize + 1;
    int nextCode = kEofCode + 1;

    out.clear();
    out.reserve(std::max<size_t>(1024, length / 2));

    auto flushSubBlock = [&]() {
        if (subPos > 0) {
            out.push_back(static_cast<uint8_t>(subPos));
            out.insert(out.end(), subBlock, subBlock + subPos);
            subPos = 0;
        }
    };

    auto emitCode = [&](int code) {
        bitBuf |= static_cast<uint32_t>(code) << bitCount;
        bitCount += codeSize;
        while (bitCount >= 8) {
            subBlock[subPos++] = static_cast<uint8_t>(bitBuf & 0xFFu);
            bitBuf >>= 8;
            bitCount -= 8;
            if (subPos == 255) flushSubBlock();
        }
    };

    emitCode(kClearCode);
    if (length == 0) {
        emitCode(kEofCode);
        if (bitCount > 0) subBlock[subPos++] = static_cast<uint8_t>(bitBuf & 0xFFu);
        flushSubBlock();
        return;
    }

    int prefix = static_cast<int>(indexed[0]);
    for (size_t i = 1; i < length; ++i) {
        const int k = static_cast<int>(indexed[i]);
        const int key = (prefix << 8) | k;

        uint32_t slot = (static_cast<uint32_t>(key) * 2654435761u >> 19) & static_cast<uint32_t>(kHashMask);
        int found = -1;
        for (;;) {
            const int existingKey = hashKeys[slot];
            if (existingKey == key) {
                found = hashVals[slot];
                break;
            }
            if (existingKey == -1) break;
            slot = (slot + 1u) & static_cast<uint32_t>(kHashMask);
        }

        if (found != -1) {
            prefix = found;
        } else {
            emitCode(prefix);
            if (nextCode < kMaxTableSize) {
                hashKeys[slot] = key;
                hashVals[slot] = nextCode++;
                if (nextCode > (1 << codeSize) && codeSize < 12) {
                    codeSize++;
                }
            } else {
                emitCode(kClearCode);
                std::fill_n(hashKeys, kHashSize, -1);
                codeSize = kMinCodeSize + 1;
                nextCode = kEofCode + 1;
            }
            prefix = k;
        }
    }

    emitCode(prefix);
    emitCode(kEofCode);
    if (bitCount > 0) {
        subBlock[subPos++] = static_cast<uint8_t>(bitBuf & 0xFFu);
    }
    flushSubBlock();
}

// =========================================================================
// KERNEL 3: Zero-Copy Hue-Cone + Power-Curve Character Skin & Garment Recolor
// =========================================================================
struct Hsl {
    float h;
    float s;
    float l;
};

constexpr float kSkinHueConeDeg = 26.0f;
constexpr float kSkinMinSat = 0.09f;
constexpr float kSkinMinLum = 0.09f;
constexpr float kSkinMaxLum = 0.955f;
constexpr int kOutlineLumThreshold = 105;
constexpr int kGarmentOutlineLumThreshold = 36;
constexpr int kOutlineAlphaThreshold = 225;
constexpr int kDefaultBaseSkinRgb = 0xE8B48A;

inline int luminance255(int r, int g, int b) {
    return (299 * r + 587 * g + 114 * b) / 1000;
}

inline Hsl rgbToHsl(int rInt, int gInt, int bInt) {
    const float r = static_cast<float>(rInt) / 255.0f;
    const float g = static_cast<float>(gInt) / 255.0f;
    const float b = static_cast<float>(bInt) / 255.0f;
    const float maxC = std::max(r, std::max(g, b));
    const float minC = std::min(r, std::min(g, b));
    const float l = (maxC + minC) * 0.5f;
    const float d = maxC - minC;
    if (d < 1e-5f) return {0.0f, 0.0f, l};

    const float s = (l > 0.5f) ? (d / (2.0f - maxC - minC)) : (d / (maxC + minC));
    float h;
    if (maxC == r) {
        h = (g - b) / d + (g < b ? 6.0f : 0.0f);
    } else if (maxC == g) {
        h = (b - r) / d + 2.0f;
    } else {
        h = (r - g) / d + 4.0f;
    }
    h *= 60.0f;
    if (h < 0.0f) h += 360.0f;
    if (h >= 360.0f) h -= 360.0f;
    return {h, clampFloat(s, 0.0f, 1.0f), clampFloat(l, 0.0f, 1.0f)};
}

inline float hue2rgb(float p, float q, float t) {
    if (t < 0.0f) t += 1.0f;
    if (t > 1.0f) t -= 1.0f;
    if (t < 1.0f / 6.0f) return p + (q - p) * 6.0f * t;
    if (t < 0.5f) return q;
    if (t < 2.0f / 3.0f) return p + (q - p) * (2.0f / 3.0f - t) * 6.0f;
    return p;
}

inline void hslToRgb(float h, float s, float l, int& outR, int& outG, int& outB) {
    float hc = std::fmod(std::fmod(h, 360.0f) + 360.0f, 360.0f);
    const float sc = clampFloat(s, 0.0f, 1.0f);
    const float lc = clampFloat(l, 0.0f, 1.0f);
    if (sc <= 1e-5f) {
        const int g = clampByte(static_cast<int>(std::lround(lc * 255.0f)));
        outR = g;
        outG = g;
        outB = g;
        return;
    }
    const float q = (lc < 0.5f) ? (lc * (1.0f + sc)) : (lc + sc - lc * sc);
    const float p = 2.0f * lc - q;
    const float hk = hc / 360.0f;
    outR = clampByte(static_cast<int>(std::lround(hue2rgb(p, q, hk + 1.0f / 3.0f) * 255.0f)));
    outG = clampByte(static_cast<int>(std::lround(hue2rgb(p, q, hk) * 255.0f)));
    outB = clampByte(static_cast<int>(std::lround(hue2rgb(p, q, hk - 1.0f / 3.0f) * 255.0f)));
}

inline float hueDifferenceDeg(float h1, float h2) {
    const float rem = std::fmod(std::fmod(h1 - h2, 360.0f) + 540.0f, 360.0f) - 180.0f;
    return std::fabs(rem);
}

inline bool isInSkinHueCone(const Hsl& p, const Hsl& baseSkin) {
    if (p.s <= kSkinMinSat) return false;
    const float maxSat = (p.l >= 0.68f) ? 1.0f : 0.86f;
    if (p.s > maxSat) return false;
    if (p.l < kSkinMinLum || p.l > kSkinMaxLum) return false;
    return hueDifferenceDeg(p.h, baseSkin.h) < kSkinHueConeDeg;
}

inline bool isProtectedSkinInGarment(const Hsl& p, const Hsl& baseSkin) {
    if (p.s <= kSkinMinSat) return false;
    const float maxSat = (p.l >= 0.68f) ? 1.0f : 0.82f;
    if (p.s > maxSat) return false;
    if (p.l < 0.14f || p.l > 0.955f) return false;
    const float satTol = (p.l >= 0.68f) ? 0.42f : 0.25f;
    return hueDifferenceDeg(p.h, baseSkin.h) < 20.0f &&
           std::fabs(p.s - baseSkin.s) <= satTol &&
           std::fabs(p.l - baseSkin.l) <= 0.26f;
}

inline float computeProportionalPowerLightness(float pixelL, float baseL, float targetL) {
    const float safeBL = clampFloat(baseL, 0.12f, 0.92f);
    if (targetL < safeBL) {
        const float ratio = std::max(0.0f, pixelL / safeBL);
        return clampFloat(targetL * std::pow(ratio, 1.05f), 0.05f, 0.96f);
    }
    const float liftDenom = std::max(0.08f, 1.0f - safeBL);
    const float relOffset = (pixelL - safeBL) / liftDenom;
    if (pixelL >= safeBL) {
        return clampFloat(targetL + relOffset * (1.0f - targetL), 0.05f, 0.96f);
    }
    const float ratio = std::max(0.0f, pixelL / safeBL);
    return clampFloat(targetL * std::pow(ratio, 0.95f), 0.05f, 0.96f);
}

int detectDominantSkinRgbFromBitmap(const LockedBitmapGuard& bmp) {
    const uint32_t w = bmp.width();
    const uint32_t h = bmp.height();
    const size_t total = static_cast<size_t>(w) * static_cast<size_t>(h);
    const uint32_t step = total > 160000u ? 4u : 1u;

    int64_t rSum = 0;
    int64_t gSum = 0;
    int64_t bSum = 0;
    int64_t count = 0;

    for (uint32_t y = 0; y < h; ++y) {
        const uint32_t* row = bmp.rowPtr(y);
        for (uint32_t x = 0; x < w; x += step) {
            const uint32_t px = row[x];
            const int a = static_cast<int>((px >> 24) & 0xFFu);
            if (a < 180) continue;
            const int r = unpremultiplyChannel(static_cast<int>(px & 0xFFu), a);
            const int g = unpremultiplyChannel(static_cast<int>((px >> 8) & 0xFFu), a);
            const int b = unpremultiplyChannel(static_cast<int>((px >> 16) & 0xFFu), a);
            if (luminance255(r, g, b) < kOutlineLumThreshold) continue;
            const Hsl hsl = rgbToHsl(r, g, b);
            const float maxSat = (hsl.l >= 0.68f) ? 1.0f : 0.85f;
            if (hsl.h >= 4.0f && hsl.h <= 46.0f &&
                hsl.s >= 0.12f && hsl.s <= maxSat &&
                hsl.l >= 0.16f && hsl.l <= 0.955f) {
                rSum += r;
                gSum += g;
                bSum += b;
                count++;
            }
        }
    }
    if (count < 8) return kDefaultBaseSkinRgb;
    const int avgR = clampByte(static_cast<int>(rSum / count));
    const int avgG = clampByte(static_cast<int>(gSum / count));
    const int avgB = clampByte(static_cast<int>(bSum / count));
    return (avgR << 16) | (avgG << 8) | avgB;
}

}  // namespace

extern "C" {

JNIEXPORT jboolean JNICALL
Java_com_example_engine_NativePixelTurbo_nativeSharpenBitmapInPlace(
    JNIEnv* env,
    jobject /* thiz */,
    jobject bitmap,
    jfloat strength,
    jint threshold,
    jint maxHalo
) {
    LockedBitmapGuard bmp(env, bitmap);
    if (!bmp.ok()) return JNI_FALSE;
    return sharpenRgbaInPlace(bmp, strength, threshold, maxHalo) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jbyteArray JNICALL
Java_com_example_engine_NativePixelTurbo_nativeEncodeGifFrameBitmap(
    JNIEnv* env,
    jobject /* thiz */,
    jobject bitmap
) {
    LockedBitmapGuard bmp(env, bitmap);
    if (!bmp.ok()) return nullptr;

    const uint32_t w = bmp.width();
    const uint32_t h = bmp.height();
    const size_t total = static_cast<size_t>(w) * static_cast<size_t>(h);
    std::vector<uint8_t> indexed(total);

    size_t idx = 0;
    for (uint32_t y = 0; y < h; ++y) {
        const uint32_t* row = bmp.rowPtr(y);
        for (uint32_t x = 0; x < w; ++x) {
            const uint32_t px = row[x];
            const int a = static_cast<int>((px >> 24) & 0xFFu);
            const int r = unpremultiplyChannel(static_cast<int>(px & 0xFFu), a);
            const int g = unpremultiplyChannel(static_cast<int>((px >> 8) & 0xFFu), a);
            const int b = unpremultiplyChannel(static_cast<int>((px >> 16) & 0xFFu), a);
            indexed[idx++] = quantizeRgb(r, g, b);
        }
    }

    std::vector<uint8_t> encoded;
    encodeLzwSubBlocks(indexed.data(), total, encoded);

    jbyteArray result = env->NewByteArray(static_cast<jsize>(encoded.size()));
    if (result == nullptr) return nullptr;
    if (!encoded.empty()) {
        env->SetByteArrayRegion(
            result,
            0,
            static_cast<jsize>(encoded.size()),
            reinterpret_cast<const jbyte*>(encoded.data())
        );
    }
    return result;
}

JNIEXPORT jbyteArray JNICALL
Java_com_example_engine_NativePixelTurbo_nativeEncodeGifFrameArgb(
    JNIEnv* env,
    jobject /* thiz */,
    jintArray pixels,
    jint count
) {
    if (pixels == nullptr || count < 0) return nullptr;
    const jsize arrLen = env->GetArrayLength(pixels);
    const size_t safeCount = static_cast<size_t>(std::min<jint>(count, arrLen));

    jint* ptr = env->GetIntArrayElements(pixels, nullptr);
    if (ptr == nullptr) return nullptr;

    std::vector<uint8_t> indexed(safeCount);
    for (size_t i = 0; i < safeCount; ++i) {
        const uint32_t argb = static_cast<uint32_t>(ptr[i]);
        const int r = static_cast<int>((argb >> 16) & 0xFFu);
        const int g = static_cast<int>((argb >> 8) & 0xFFu);
        const int b = static_cast<int>(argb & 0xFFu);
        indexed[i] = quantizeRgb(r, g, b);
    }
    env->ReleaseIntArrayElements(pixels, ptr, JNI_ABORT);

    std::vector<uint8_t> encoded;
    encodeLzwSubBlocks(indexed.data(), safeCount, encoded);

    jbyteArray result = env->NewByteArray(static_cast<jsize>(encoded.size()));
    if (result == nullptr) return nullptr;
    if (!encoded.empty()) {
        env->SetByteArrayRegion(
            result,
            0,
            static_cast<jsize>(encoded.size()),
            reinterpret_cast<const jbyte*>(encoded.data())
        );
    }
    return result;
}

JNIEXPORT jboolean JNICALL
Java_com_example_engine_NativePixelTurbo_nativeRecolorBitmapSkinInPlace(
    JNIEnv* env,
    jobject /* thiz */,
    jobject bitmap,
    jint targetSkinRgb,
    jint baseSkinRgb
) {
    LockedBitmapGuard bmp(env, bitmap);
    if (!bmp.ok()) return JNI_FALSE;

    const int resolvedBaseRgb = (baseSkinRgb >= 0) ? (baseSkinRgb & 0xFFFFFF) : detectDominantSkinRgbFromBitmap(bmp);
    const Hsl baseHsl = rgbToHsl(
        (resolvedBaseRgb >> 16) & 0xFF,
        (resolvedBaseRgb >> 8) & 0xFF,
        resolvedBaseRgb & 0xFF
    );
    const Hsl targetHsl = rgbToHsl(
        (targetSkinRgb >> 16) & 0xFF,
        (targetSkinRgb >> 8) & 0xFF,
        targetSkinRgb & 0xFF
    );
    const float safeBS = std::max(0.15f, baseHsl.s);

    const uint32_t w = bmp.width();
    const uint32_t h = bmp.height();

    for (uint32_t y = 0; y < h; ++y) {
        uint32_t* row = bmp.rowPtr(y);
        for (uint32_t x = 0; x < w; ++x) {
            const uint32_t px = row[x];
            const int a = static_cast<int>((px >> 24) & 0xFFu);
            if (a < 16) continue;

            const int r = unpremultiplyChannel(static_cast<int>(px & 0xFFu), a);
            const int g = unpremultiplyChannel(static_cast<int>((px >> 8) & 0xFFu), a);
            const int b = unpremultiplyChannel(static_cast<int>((px >> 16) & 0xFFu), a);

            if (a >= kOutlineAlphaThreshold && luminance255(r, g, b) < kOutlineLumThreshold) {
                continue;
            }
            const Hsl pHsl = rgbToHsl(r, g, b);
            if (!isInSkinHueCone(pHsl, baseHsl)) continue;

            const float newL = computeProportionalPowerLightness(pHsl.l, baseHsl.l, targetHsl.l);
            const float satRatio = clampFloat(pHsl.s / safeBS, 0.55f, 1.35f);
            const float newS = clampFloat(targetHsl.s * satRatio, 0.08f, 0.94f);
            const float hueOffset = std::fmod(pHsl.h - baseHsl.h + 540.0f, 360.0f) - 180.0f;
            const float newH = std::fmod(targetHsl.h + hueOffset * 0.35f + 360.0f, 360.0f);

            int outR = 0, outG = 0, outB = 0;
            hslToRgb(newH, newS, newL, outR, outG, outB);

            row[x] = packRgba(
                premultiplyChannel(outR, a),
                premultiplyChannel(outG, a),
                premultiplyChannel(outB, a),
                a
            );
        }
    }
    return JNI_TRUE;
}

JNIEXPORT jboolean JNICALL
Java_com_example_engine_NativePixelTurbo_nativeRecolorBitmapGarmentRegionInPlace(
    JNIEnv* env,
    jobject /* thiz */,
    jobject bitmap,
    jint rx,
    jint ry,
    jint rw,
    jint rh,
    jint targetGarmentRgb,
    jboolean protectSkin,
    jint baseSkinRgb
) {
    LockedBitmapGuard bmp(env, bitmap);
    if (!bmp.ok()) return JNI_FALSE;

    const int w = static_cast<int>(bmp.width());
    const int h = static_cast<int>(bmp.height());
    const int x0 = std::max(0, std::min(w - 1, static_cast<int>(rx)));
    const int y0 = std::max(0, std::min(h - 1, static_cast<int>(ry)));
    const int x1 = std::max(x0, std::min(w, x0 + std::max(0, static_cast<int>(rw))));
    const int y1 = std::max(y0, std::min(h, y0 + std::max(0, static_cast<int>(rh))));
    if (x1 <= x0 || y1 <= y0) return JNI_TRUE;

    const Hsl targetHsl = rgbToHsl(
        (targetGarmentRgb >> 16) & 0xFF,
        (targetGarmentRgb >> 8) & 0xFF,
        targetGarmentRgb & 0xFF
    );
    const bool doProtectSkin = (protectSkin == JNI_TRUE);
    const int resolvedSkinRgb = (baseSkinRgb >= 0) ? (baseSkinRgb & 0xFFFFFF) : kDefaultBaseSkinRgb;
    const Hsl skinBaseHsl = rgbToHsl(
        (resolvedSkinRgb >> 16) & 0xFF,
        (resolvedSkinRgb >> 8) & 0xFF,
        resolvedSkinRgb & 0xFF
    );

    // Pass 1: Estimate mean garment luminance for fold/highlight preservation
    double lumSum = 0.0;
    int lumCount = 0;
    for (int y = y0; y < y1; ++y) {
        const uint32_t* row = bmp.rowPtr(static_cast<uint32_t>(y));
        for (int x = x0; x < x1; ++x) {
            const uint32_t px = row[x];
            const int a = static_cast<int>((px >> 24) & 0xFFu);
            if (a < 120) continue;
            const int r = unpremultiplyChannel(static_cast<int>(px & 0xFFu), a);
            const int g = unpremultiplyChannel(static_cast<int>((px >> 8) & 0xFFu), a);
            const int b = unpremultiplyChannel(static_cast<int>((px >> 16) & 0xFFu), a);
            if (a >= kOutlineAlphaThreshold && luminance255(r, g, b) < kGarmentOutlineLumThreshold) {
                continue;
            }
            const Hsl pHsl = rgbToHsl(r, g, b);
            if (doProtectSkin && isProtectedSkinInGarment(pHsl, skinBaseHsl)) continue;
            lumSum += static_cast<double>(pHsl.l);
            lumCount++;
        }
    }
    const float baseL = (lumCount > 0) ? clampFloat(static_cast<float>(lumSum / lumCount), 0.14f, 0.90f) : 0.50f;

    // Pass 2: Dye garment pixels in place
    for (int y = y0; y < y1; ++y) {
        uint32_t* row = bmp.rowPtr(static_cast<uint32_t>(y));
        for (int x = x0; x < x1; ++x) {
            const uint32_t px = row[x];
            const int a = static_cast<int>((px >> 24) & 0xFFu);
            if (a < 16) continue;
            const int r = unpremultiplyChannel(static_cast<int>(px & 0xFFu), a);
            const int g = unpremultiplyChannel(static_cast<int>((px >> 8) & 0xFFu), a);
            const int b = unpremultiplyChannel(static_cast<int>((px >> 16) & 0xFFu), a);
            if (a >= kOutlineAlphaThreshold && luminance255(r, g, b) < kGarmentOutlineLumThreshold) {
                continue;
            }
            const Hsl pHsl = rgbToHsl(r, g, b);
            if (doProtectSkin && isProtectedSkinInGarment(pHsl, skinBaseHsl)) continue;

            const float newL = computeProportionalPowerLightness(pHsl.l, baseL, targetHsl.l);
            const float newS = (targetHsl.s < 0.06f)
                ? targetHsl.s
                : clampFloat(targetHsl.s * (0.76f + 0.24f * clampFloat(pHsl.s, 0.0f, 1.0f)), 0.08f, 0.96f);

            int outR = 0, outG = 0, outB = 0;
            hslToRgb(targetHsl.h, newS, newL, outR, outG, outB);

            row[x] = packRgba(
                premultiplyChannel(outR, a),
                premultiplyChannel(outG, a),
                premultiplyChannel(outB, a),
                a
            );
        }
    }
    return JNI_TRUE;
}

JNIEXPORT jint JNICALL
Java_com_example_engine_NativePixelTurbo_nativeRemoveSolidCornerBackgroundArgb(
    JNIEnv* env,
    jobject /* thiz */,
    jintArray pixels,
    jint width,
    jint height,
    jint tolerance
) {
    if (pixels == nullptr || width < 4 || height < 4) return 0;
    const size_t total = static_cast<size_t>(width) * static_cast<size_t>(height);
    if (static_cast<size_t>(env->GetArrayLength(pixels)) < total) return 0;

    jint* ptr = env->GetIntArrayElements(pixels, nullptr);
    if (ptr == nullptr) return -1;

    const uint32_t corners[4] = {
        static_cast<uint32_t>(ptr[0]),
        static_cast<uint32_t>(ptr[width - 1]),
        static_cast<uint32_t>(ptr[static_cast<size_t>(height - 1) * static_cast<size_t>(width)]),
        static_cast<uint32_t>(ptr[static_cast<size_t>(height - 1) * static_cast<size_t>(width) + static_cast<size_t>(width - 1)])
    };

    uint32_t opaqueCorners[4];
    int opaqueCount = 0;
    for (int i = 0; i < 4; ++i) {
        if (((corners[i] >> 24) & 0xFFu) >= 220u) {
            opaqueCorners[opaqueCount++] = corners[i];
        }
    }
    if (opaqueCount < 3) {
        env->ReleaseIntArrayElements(pixels, ptr, JNI_ABORT);
        return 0;
    }

    const uint32_t ref = opaqueCorners[0];
    const int refR = static_cast<int>((ref >> 16) & 0xFFu);
    const int refG = static_cast<int>((ref >> 8) & 0xFFu);
    const int refB = static_cast<int>(ref & 0xFFu);

    int agreeCount = 0;
    for (int i = 0; i < opaqueCount; ++i) {
        const uint32_t px = opaqueCorners[i];
        const int r = static_cast<int>((px >> 16) & 0xFFu);
        const int g = static_cast<int>((px >> 8) & 0xFFu);
        const int b = static_cast<int>(px & 0xFFu);
        if (std::abs(r - refR) + std::abs(g - refG) + std::abs(b - refB) <= tolerance * 2) {
            agreeCount++;
        }
    }
    if (agreeCount < 3) {
        env->ReleaseIntArrayElements(pixels, ptr, JNI_ABORT);
        return 0;
    }

    std::vector<uint8_t> visited(total, 0u);
    std::vector<int32_t> queue;
    queue.reserve(total / 2);

    auto matchesBg = [&](size_t idx) -> bool {
        const uint32_t px = static_cast<uint32_t>(ptr[idx]);
        if (((px >> 24) & 0xFFu) <= 4u) return false;
        const int r = static_cast<int>((px >> 16) & 0xFFu);
        const int g = static_cast<int>((px >> 8) & 0xFFu);
        const int b = static_cast<int>(px & 0xFFu);
        return std::abs(r - refR) <= tolerance &&
               std::abs(g - refG) <= tolerance &&
               std::abs(b - refB) <= tolerance;
    };

    auto enqueueIfBg = [&](int x, int y) {
        const size_t idx = static_cast<size_t>(y) * static_cast<size_t>(width) + static_cast<size_t>(x);
        if (visited[idx] == 0u && matchesBg(idx)) {
            visited[idx] = 1u;
            queue.push_back(static_cast<int32_t>(idx));
        }
    };

    for (int x = 0; x < width; ++x) {
        enqueueIfBg(x, 0);
        enqueueIfBg(x, height - 1);
    }
    for (int y = 0; y < height; ++y) {
        enqueueIfBg(0, y);
        enqueueIfBg(width - 1, y);
    }

    int removed = 0;
    size_t head = 0;
    while (head < queue.size()) {
        const int32_t idx = queue[head++];
        ptr[idx] = 0;
        removed++;
        const int x = idx % width;
        const int y = idx / width;
        if (x > 0) enqueueIfBg(x - 1, y);
        if (x + 1 < width) enqueueIfBg(x + 1, y);
        if (y > 0) enqueueIfBg(x, y - 1);
        if (y + 1 < height) enqueueIfBg(x, y + 1);
    }

    env->ReleaseIntArrayElements(pixels, ptr, removed > 0 ? 0 : JNI_ABORT);
    return removed;
}

JNIEXPORT jboolean JNICALL
Java_com_example_engine_NativePixelTurbo_nativeRemoveSolidBackgroundBitmapInPlace(
    JNIEnv* env,
    jobject /* thiz */,
    jobject bitmap,
    jint tolerance
) {
    LockedBitmapGuard bmp(env, bitmap);
    if (!bmp.ok()) return JNI_FALSE;

    const uint32_t w = bmp.width();
    const uint32_t h = bmp.height();
    const uint32_t ref = bmp.rowPtr(0)[0];
    const int refA = static_cast<int>((ref >> 24) & 0xFFu);
    if (refA < 16) return JNI_TRUE;

    const int refR = unpremultiplyChannel(static_cast<int>(ref & 0xFFu), refA);
    const int refG = unpremultiplyChannel(static_cast<int>((ref >> 8) & 0xFFu), refA);
    const int refB = unpremultiplyChannel(static_cast<int>((ref >> 16) & 0xFFu), refA);

    const int tol = std::max(8, std::min(120, static_cast<int>(tolerance)));
    const int feather = std::min(150, tol + 18);
    const float featherSpan = static_cast<float>(std::max(1, feather - tol));

    for (uint32_t y = 0; y < h; ++y) {
        uint32_t* row = bmp.rowPtr(y);
        for (uint32_t x = 0; x < w; ++x) {
            const uint32_t px = row[x];
            const int a = static_cast<int>((px >> 24) & 0xFFu);
            if (a == 0) continue;
            const int r = unpremultiplyChannel(static_cast<int>(px & 0xFFu), a);
            const int g = unpremultiplyChannel(static_cast<int>((px >> 8) & 0xFFu), a);
            const int b = unpremultiplyChannel(static_cast<int>((px >> 16) & 0xFFu), a);
            const int diff = (std::abs(r - refR) + std::abs(g - refG) + std::abs(b - refB)) / 3;
            if (diff <= tol) {
                row[x] = 0u;
            } else if (diff < feather) {
                const int newAlpha = clampByte(
                    static_cast<int>((static_cast<float>(diff - tol) / featherSpan) * static_cast<float>(a))
                );
                row[x] = packRgba(
                    premultiplyChannel(r, newAlpha),
                    premultiplyChannel(g, newAlpha),
                    premultiplyChannel(b, newAlpha),
                    newAlpha
                );
            }
        }
    }
    return JNI_TRUE;
}

}  // extern "C"
