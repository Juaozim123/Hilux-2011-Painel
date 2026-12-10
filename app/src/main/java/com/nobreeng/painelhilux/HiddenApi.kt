package com.nobreeng.painelhilux

import android.os.Build
import java.lang.reflect.Method

/** Android 9–11: libera o uso das funções de janela escondidas (janela livre), sem precisar de ADB. */
object HiddenApi {
    private var done = false
    fun unseal() {
        if (done || Build.VERSION.SDK_INT < 28) return
        done = true
        try {
            val forName = Class::class.java.getDeclaredMethod("forName", String::class.java)
            val getDecl = Class::class.java.getDeclaredMethod("getDeclaredMethod", String::class.java, arrayOf<Class<*>>()::class.java)
            val vmc = forName.invoke(null, "dalvik.system.VMRuntime") as Class<*>
            val getRuntime = getDecl.invoke(vmc, "getRuntime", null) as Method
            val setEx = getDecl.invoke(vmc, "setHiddenApiExemptions", arrayOf<Class<*>>(Array<String>::class.java)) as Method
            val rt = getRuntime.invoke(null)
            setEx.invoke(rt, arrayOf("L"))
        } catch (e: Throwable) { }
    }
}
