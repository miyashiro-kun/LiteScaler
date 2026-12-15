#include <jni.h>
#include <vector>
#include <net.h>
#include <gpu.h>

static ncnn::Net* net = nullptr;

extern "C" JNIEXPORT jboolean JNICALL
Java_io_github_liteupscale_Native_load(JNIEnv* env, jobject, jstring param, jstring bin) {
    delete net;
    net = new ncnn::Net();
    net->opt.use_vulkan_compute = ncnn::get_gpu_count() > 0;
    const char* p = env->GetStringUTFChars(param, nullptr);
    const char* b = env->GetStringUTFChars(bin, nullptr);
    bool ok = net->load_param(p) == 0 && net->load_model(b) == 0;
    env->ReleaseStringUTFChars(param, p);
    env->ReleaseStringUTFChars(bin, b);
    return ok;
}

// Upscales one ARGB tile 4x. Returns null on failure.
extern "C" JNIEXPORT jintArray JNICALL
Java_io_github_liteupscale_Native_run(JNIEnv* env, jobject, jintArray pixels, jint w, jint h) {
    std::vector<jint> src(w * h);
    env->GetIntArrayRegion(pixels, 0, w * h, src.data());
    ncnn::Mat in(w, h, 3);
    for (int c = 0; c < 3; c++) {
        float* row = in.channel(c);
        for (int i = 0; i < w * h; i++) row[i] = ((src[i] >> (16 - 8 * c)) & 255) / 255.f;
    }
    ncnn::Mat out;
    ncnn::Extractor ex = net->create_extractor();
    ex.input("data", in);
    if (ex.extract("output", out) != 0 || out.w != w * 4 || out.h != h * 4) return nullptr;
    std::vector<jint> dst(out.w * out.h, (jint)0xff000000);
    for (int c = 0; c < 3; c++) {
        const float* row = out.channel(c);
        for (int i = 0; i < out.w * out.h; i++) {
            float v = row[i] * 255.f + 0.5f;
            int x = v < 0 ? 0 : v > 255 ? 255 : (int)v;
            dst[i] |= x << (16 - 8 * c);
        }
    }
    jintArray result = env->NewIntArray(dst.size());
    if (result) env->SetIntArrayRegion(result, 0, dst.size(), dst.data());
    return result;
}
