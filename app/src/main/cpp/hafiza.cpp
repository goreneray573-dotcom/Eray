// Hafıza – cihaz üzerinde yapay zekâ çekirdeği (JNI)
// LLM: llama.cpp (Qwen3), Ses: whisper.cpp. Her iş için bellek ayrılır ve iş bitince hemen geri verilir.

#include <jni.h>

#include <algorithm>
#include <atomic>
#include <cstring>
#include <mutex>
#include <random>
#include <string>
#include <vector>

#include "ggml-backend.h"
#include "llama.h"
#include "whisper.h"

#ifdef __ANDROID__
#include <android/log.h>
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, "Hafiza", __VA_ARGS__)
#else
#include <cstdio>
#define LOGI(...) (std::fprintf(stderr, __VA_ARGS__), std::fputc('\n', stderr))
#endif

namespace {

std::once_flag g_init_once;
std::atomic<bool> g_cancel_llm{false};
std::atomic<bool> g_cancel_whisper{false};
std::mutex g_llm_mutex;      // aynı anda tek üretim
std::mutex g_whisper_mutex;  // aynı anda tek yazıya dökme

void quiet_log(ggml_log_level level, const char *text, void *) {
    if (level == GGML_LOG_LEVEL_ERROR) LOGI("%s", text);
}

bool abort_llm(void *) { return g_cancel_llm.load(std::memory_order_relaxed); }
bool abort_whisper(void *) { return g_cancel_whisper.load(std::memory_order_relaxed); }

std::string jstr(JNIEnv *env, jstring s) {
    if (!s) return {};
    // Java String -> UTF-8 (4 baytlık karakterler dahil doğru dönüşüm)
    jclass str_cls = env->FindClass("java/lang/String");
    jmethodID get_bytes = env->GetMethodID(str_cls, "getBytes", "(Ljava/lang/String;)[B");
    jstring enc = env->NewStringUTF("UTF-8");
    auto arr = (jbyteArray) env->CallObjectMethod(s, get_bytes, enc);
    jsize n = env->GetArrayLength(arr);
    std::string out((size_t) n, '\0');
    if (n > 0) env->GetByteArrayRegion(arr, 0, n, reinterpret_cast<jbyte *>(&out[0]));
    env->DeleteLocalRef(arr);
    env->DeleteLocalRef(enc);
    env->DeleteLocalRef(str_cls);
    return out;
}

jbyteArray jbytes(JNIEnv *env, const std::string &s) {
    jbyteArray arr = env->NewByteArray((jsize) s.size());
    if (!s.empty()) env->SetByteArrayRegion(arr, 0, (jsize) s.size(), reinterpret_cast<const jbyte *>(s.data()));
    return arr;
}

// Bir UTF-8 tamponunun sonunda yarım kalmış karakterin başladığı yeri bulur.
size_t utf8_complete_prefix(const std::string &s) {
    size_t n = s.size();
    size_t i = n;
    int back = 0;
    while (i > 0 && back < 4) {
        unsigned char c = (unsigned char) s[i - 1];
        if ((c & 0xC0) != 0x80) {  // başlangıç baytı
            size_t need = (c < 0x80) ? 1 : (c >> 5) == 0x6 ? 2 : (c >> 4) == 0xE ? 3 : (c >> 3) == 0x1E ? 4 : 1;
            return (n - (i - 1) >= need) ? n : i - 1;
        }
        --i;
        ++back;
    }
    return n;
}

std::vector<llama_token> tokenize(const llama_vocab *vocab, const std::string &text, bool add_special) {
    int n = -llama_tokenize(vocab, text.data(), (int32_t) text.size(), nullptr, 0, add_special, true);
    std::vector<llama_token> toks((size_t) std::max(n, 0));
    if (n > 0) {
        int got = llama_tokenize(vocab, text.data(), (int32_t) text.size(), toks.data(), n, add_special, true);
        toks.resize((size_t) std::max(got, 0));
    }
    return toks;
}

std::string piece(const llama_vocab *vocab, llama_token t) {
    char buf[256];
    int n = llama_token_to_piece(vocab, t, buf, sizeof(buf), 0, true);
    if (n < 0) {
        std::string big((size_t) -n, '\0');
        n = llama_token_to_piece(vocab, t, &big[0], (int32_t) big.size(), 0, true);
        big.resize((size_t) std::max(n, 0));
        return big;
    }
    return std::string(buf, (size_t) n);
}

struct Llm {
    llama_model *model = nullptr;
    const llama_vocab *vocab = nullptr;
};

// Belirteçleri n_batch'lik parçalar hâlinde işler; sadece en son belirtecin çıktısı istenir.
int feed(llama_context *ctx, llama_batch_ext *batch, const std::vector<llama_token> &toks, llama_pos &pos, int n_batch) {
    for (size_t i = 0; i < toks.size(); i += (size_t) n_batch) {
        size_t n = std::min(toks.size() - i, (size_t) n_batch);
        llama_batch_ext_clear(batch);
        for (size_t j = 0; j < n; ++j) {
            int32_t idx = llama_batch_ext_add_token(batch, 0, toks[i + j]);
            llama_pos p = pos + (llama_pos) j;
            llama_batch_ext_set_pos(batch, idx, &p);
        }
        if (i + n == toks.size()) llama_batch_ext_set_output_logits(batch, (int32_t) n - 1, true);
        int rc = llama_process(ctx, LLAMA_PROCESS_TYPE_DECODE, batch);
        if (rc != 0) return rc;
        pos += (llama_pos) n;
    }
    return 0;
}

}  // namespace

extern "C" {

JNIEXPORT void JNICALL Java_com_eray_hafiza_Native_init(JNIEnv *env, jclass, jstring lib_dir) {
    std::string dir = jstr(env, lib_dir);
    std::call_once(g_init_once, [&] {
        llama_log_set(quiet_log, nullptr);
        whisper_log_set(quiet_log, nullptr);
        // İşlemciye en uygun (dotprod, i8mm, SVE…) ggml çekirdeği burada seçilir.
        ggml_backend_load_all_from_path(dir.c_str());
        llama_backend_init();
    });
}

JNIEXPORT void JNICALL Java_com_eray_hafiza_Native_cancelLlm(JNIEnv *, jclass, jboolean on) {
    g_cancel_llm.store(on == JNI_TRUE);
}

JNIEXPORT void JNICALL Java_com_eray_hafiza_Native_cancelWhisper(JNIEnv *, jclass, jboolean on) {
    g_cancel_whisper.store(on == JNI_TRUE);
}

// ---------------- LLM ----------------

JNIEXPORT jlong JNICALL Java_com_eray_hafiza_Native_llmLoad(JNIEnv *env, jclass, jstring path) {
    std::string p = jstr(env, path);
    llama_model_params mp = llama_model_default_params();
    mp.n_gpu_layers = 0;
    mp.load_mode = LLAMA_LOAD_MODE_MMAP;  // dosya eşlenir; işlemciye uygun yeniden paketleme açık kalır (hız)
    llama_model *model = llama_model_load_from_file(p.c_str(), mp);
    if (!model) return 0;
    auto *h = new Llm();
    h->model = model;
    h->vocab = llama_model_get_vocab(model);
    return reinterpret_cast<jlong>(h);
}

JNIEXPORT void JNICALL Java_com_eray_hafiza_Native_llmFree(JNIEnv *, jclass, jlong handle) {
    auto *h = reinterpret_cast<Llm *>(handle);
    if (!h) return;
    std::lock_guard<std::mutex> lock(g_llm_mutex);
    llama_model_free(h->model);
    delete h;
}

JNIEXPORT jint JNICALL Java_com_eray_hafiza_Native_llmCount(JNIEnv *env, jclass, jlong handle, jstring text) {
    auto *h = reinterpret_cast<Llm *>(handle);
    if (!h) return -1;
    return (jint) tokenize(h->vocab, jstr(env, text), false).size();
}

/**
 * Metin üretir. think_budget: 0 = düşünme kapalı, >0 = en fazla bu kadar düşünme belirteci, -1 = sınırsız.
 * Her parça sink.onPiece(byte[] utf8, boolean thinking) ile gönderilir; false dönerse üretim durur.
 * Dönüş: 0 tamam, 1 iptal, -1 bağlam açılamadı, -2 istem çok uzun, -3 işleme hatası.
 */
JNIEXPORT jint JNICALL Java_com_eray_hafiza_Native_llmGenerate(JNIEnv *env, jclass, jlong handle, jstring jprompt,
                                                               jint n_ctx, jint n_threads, jint think_budget,
                                                               jint max_answer, jobject sink) {
    auto *h = reinterpret_cast<Llm *>(handle);
    if (!h) return -1;
    std::lock_guard<std::mutex> lock(g_llm_mutex);

    jclass sink_cls = env->GetObjectClass(sink);
    jmethodID on_piece = env->GetMethodID(sink_cls, "onPiece", "([BZ)Z");
    env->DeleteLocalRef(sink_cls);
    if (!on_piece) return -1;

    const bool thinking_enabled = think_budget != 0;
    std::string prompt = jstr(env, jprompt);
    prompt += thinking_enabled ? "<think>\n" : "<think>\n\n</think>\n\n";
    std::vector<llama_token> toks = tokenize(h->vocab, prompt, false);
    if ((int) toks.size() + 64 > n_ctx) return -2;

    const int n_batch = 512;
    llama_context_params cp = llama_context_default_params();
    cp.n_ctx = (uint32_t) n_ctx;
    cp.n_batch = n_batch;
    cp.n_ubatch = n_batch;
    cp.n_seq_max = 1;
    cp.n_threads = n_threads;
    cp.n_threads_batch = n_threads;
    cp.no_perf = true;
    llama_context *ctx = llama_init_from_model(h->model, cp);
    if (!ctx) return -1;
    llama_set_abort_callback(ctx, abort_llm, nullptr);

    llama_batch_ext *batch = llama_batch_ext_init(ctx);
    llama_sampler *smpl = llama_sampler_chain_init(llama_sampler_chain_default_params());
    llama_sampler_chain_add(smpl, llama_sampler_init_penalties(llama_vocab_n_tokens(h->vocab), 256, 1.0f, 0.0f, 0.5f));
    llama_sampler_chain_add(smpl, llama_sampler_init_top_k(20));
    llama_sampler_chain_add(smpl, llama_sampler_init_top_p(thinking_enabled ? 0.95f : 0.8f, 1));
    llama_sampler_chain_add(smpl, llama_sampler_init_temp(thinking_enabled ? 0.6f : 0.7f));
    llama_sampler_chain_add(smpl, llama_sampler_init_dist(std::random_device{}()));

    int status = 0;
    llama_pos pos = 0;
    bool thinking = thinking_enabled;
    int n_think = 0, n_answer = 0;
    std::string pending;  // yarım UTF-8 karakterleri bekletir

    auto emit = [&](const std::string &s, bool is_think) -> bool {
        pending += s;
        size_t ok = utf8_complete_prefix(pending);
        if (ok == 0) return true;
        jbyteArray arr = jbytes(env, pending.substr(0, ok));
        pending.erase(0, ok);
        jboolean go = env->CallBooleanMethod(sink, on_piece, arr, (jboolean) is_think);
        env->DeleteLocalRef(arr);
        if (env->ExceptionCheck()) return false;
        return go == JNI_TRUE && !g_cancel_llm.load();
    };

    int rc = feed(ctx, batch, toks, pos, n_batch);
    if (rc == 2 || g_cancel_llm.load()) status = 1;
    else if (rc != 0) status = -3;

    while (status == 0) {
        if (pos + 8 >= n_ctx) break;  // bağlam doldu
        llama_token t = llama_sampler_sample(smpl, ctx, -1);
        if (llama_vocab_is_eog(h->vocab, t)) break;
        std::string s = piece(h->vocab, t);

        std::vector<llama_token> next{t};
        if (thinking) {
            if (s.find("</think>") != std::string::npos) {
                thinking = false;
            } else {
                ++n_think;
                if (!emit(s, true)) { status = 1; break; }
                if (think_budget > 0 && n_think >= think_budget) {
                    // Düşünme bütçesi doldu: düşünmeyi kibarca kapat, cevaba geç.
                    next = tokenize(h->vocab, s + "\n\nYeterince düşündüm, şimdi cevabı yazıyorum.\n</think>\n\n", false);
                    thinking = false;
                }
            }
        } else {
            if (s.find("<think>") != std::string::npos || s.find("</think>") != std::string::npos) {
                // cevap kısmında düşünme etiketi gösterme
            } else {
                ++n_answer;
                if (!emit(s, false)) { status = 1; break; }
                if (n_answer >= max_answer) break;
            }
        }
        if (pos + (llama_pos) next.size() + 2 >= n_ctx) break;
        rc = feed(ctx, batch, next, pos, n_batch);
        if (rc == 2 || g_cancel_llm.load()) { status = 1; break; }
        if (rc != 0) { status = -3; break; }
    }
    if (!pending.empty() && status == 0) emit(std::string(), thinking);

    llama_sampler_free(smpl);
    llama_batch_ext_free(batch);
    llama_free(ctx);  // KV önbelleği ve geçici tamponlar burada tamamen geri verilir
    return status;
}

// ---------------- Whisper ----------------

JNIEXPORT jlong JNICALL Java_com_eray_hafiza_Native_whisperLoad(JNIEnv *env, jclass, jstring path) {
    std::string p = jstr(env, path);
    whisper_context_params cp = whisper_context_default_params();
    cp.use_gpu = false;
    cp.flash_attn = true;
    whisper_context *ctx = whisper_init_from_file_with_params(p.c_str(), cp);
    return reinterpret_cast<jlong>(ctx);
}

JNIEXPORT void JNICALL Java_com_eray_hafiza_Native_whisperFree(JNIEnv *, jclass, jlong handle) {
    std::lock_guard<std::mutex> lock(g_whisper_mutex);
    if (handle) whisper_free(reinterpret_cast<whisper_context *>(handle));
}

JNIEXPORT jbyteArray JNICALL Java_com_eray_hafiza_Native_whisperRun(JNIEnv *env, jclass, jlong handle, jfloatArray pcm,
                                                                    jint n_threads, jstring jlang) {
    auto *ctx = reinterpret_cast<whisper_context *>(handle);
    if (!ctx) return nullptr;
    std::lock_guard<std::mutex> lock(g_whisper_mutex);
    std::string lang = jstr(env, jlang);

    whisper_full_params wp = whisper_full_default_params(WHISPER_SAMPLING_GREEDY);
    wp.n_threads = n_threads;
    wp.language = lang.empty() ? "auto" : lang.c_str();
    wp.translate = false;
    wp.no_context = true;
    wp.suppress_blank = true;
    wp.print_progress = false;
    wp.print_realtime = false;
    wp.print_special = false;
    wp.print_timestamps = false;
    wp.abort_callback = abort_whisper;
    wp.abort_callback_user_data = nullptr;

    jsize n = env->GetArrayLength(pcm);
    jfloat *data = env->GetFloatArrayElements(pcm, nullptr);
    int rc = whisper_full(ctx, wp, data, n);
    env->ReleaseFloatArrayElements(pcm, data, JNI_ABORT);
    if (rc != 0) return nullptr;

    std::string out;
    int segs = whisper_full_n_segments(ctx);
    for (int i = 0; i < segs; ++i) {
        std::string t = whisper_full_get_segment_text(ctx, i);
        size_t a = t.find_first_not_of(' ');
        if (a == std::string::npos) continue;
        if (!out.empty()) out += '\n';
        out += t.substr(a);
    }
    return jbytes(env, out);
}

}  // extern "C"
