package com.bugbusters.randomspace.data.remote

import io.reactivex.rxjava3.core.Single
import retrofit2.http.GET
import retrofit2.http.Query
import retrofit2.http.Body
import retrofit2.http.PUT

/** Llamadas REST al bote común, guardado en /bote/cantidad de la Realtime Database. */
interface BoteApi {

    /** Lee la cantidad actual del bote. El token va en la URL como ?auth=... */
    @GET("bote/cantidad.json")
    fun leer(@Query("auth") token: String): Single<Int>

    /**
     * Suma en el servidor sin leer antes: {".sv": {"increment": N}}.
     * Firebase aplica las sumas de todos los jugadores una a una, así que no se pierde ninguna.
     * Responde con la cantidad ya sumada.
     */
    @JvmSuppressWildcards
    @PUT("bote/cantidad.json")
    fun sumar(
        @Query("auth") token: String,
        @Body incremento: Map<String, Map<String, Int>>
    ): Single<Int>
}

