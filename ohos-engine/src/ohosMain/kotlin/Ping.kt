package eg.civil.core

import kotlin.experimental.ExperimentalNativeApi
import kotlin.native.CName

/** C entry used by the HarmonyOS NAPI shell (ohos-shell/entry/src/main/cpp/napi_init.cpp). */
@OptIn(ExperimentalNativeApi::class)
@CName("civileg_ping")
fun civilegPing(): Int = 1
