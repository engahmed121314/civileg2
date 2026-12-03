#include "napi/native_api.h"

// Kotlin side must export:  @kotlin.native.CName("civileg_ping") fun civileg_ping(): Int = 1
extern "C" int civileg_ping(void);

static napi_value Ping(napi_env env, napi_callback_info info) {
    napi_value out;
    napi_create_int32(env, civileg_ping(), &out);
    return out;
}

EXTERN_C_START
static napi_value Init(napi_env env, napi_value exports) {
    napi_property_descriptor desc[] = { { "ping", nullptr, Ping, nullptr, nullptr, nullptr, napi_default, nullptr } };
    napi_define_properties(env, exports, sizeof(desc) / sizeof(desc[0]), desc);
    return exports;
}
EXTERN_C_END

static napi_module demoModule = { 1, 0, nullptr, Init, "entry", nullptr, {0} };
extern "C" __attribute__((constructor)) void RegisterEntryModule(void) { napi_module_register(&demoModule); }
