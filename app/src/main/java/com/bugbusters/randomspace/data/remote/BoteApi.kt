package com.bugbusters.randomspace.data.remote

import io.reactivex.rxjava3.core.Single
import retrofit2.http.GET
import retrofit2.http.Query

/** Llamadas REST al bote común, guardado en /bote/cantidad de la Realtime Database. */
interface BoteApi {

    /** Lee la cantidad actual del bote. El token va en la URL como ?auth=... */
    @GET("bote/cantidad.json")
    fun leer(@Query("auth") token: String): Single<Int>
}