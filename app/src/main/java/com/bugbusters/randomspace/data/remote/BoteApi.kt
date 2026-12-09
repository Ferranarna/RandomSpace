package com.bugbusters.randomspace.data.remote

import io.reactivex.rxjava3.core.Single
import retrofit2.http.GET
import retrofit2.http.Query
import retrofit2.http.Body
import retrofit2.http.PUT
import retrofit2.Response
import retrofit2.http.Header
import retrofit2.http.Headers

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

    /** Lee el bote y pide su versión: Firebase la devuelve en la cabecera ETag de la respuesta. */
    @Headers("X-Firebase-ETag: true")
    @GET("bote/cantidad.json")
    fun leerConVersion(@Query("auth") token: String): Single<Response<Int>>

    /**
     * Escribe [nuevo] solo si el bote sigue en la [version] leída (cabecera if-match).
     * 200: escrito. 412: otro jugador lo cambió antes y no se ha escrito nada.
     */
    @PUT("bote/cantidad.json")
    fun cobrar(
        @Query("auth") token: String,
        @Header("if-match") version: String,
        @Body nuevo: Int
    ): Single<Response<Int>>
}

