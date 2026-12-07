package com.nobreeng.painelhilux

import android.content.Context
import android.view.MotionEvent
import org.osmdroid.views.MapView

/** Mapa que não captura toques: quem recebe o toque é o cartão (expandir). */
class StaticMap(ctx: Context) : MapView(ctx) {
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean = false
}
