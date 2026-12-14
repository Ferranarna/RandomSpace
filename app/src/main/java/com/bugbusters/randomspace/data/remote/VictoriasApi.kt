package com.bugbusters.randomspace.data.remote

import com.bugbusters.randomspace.model.Victoria
import io.reactivex.rxjava3.core.Single
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Query

/** Respuesta de Firebase a un POST: el identificador que ha creado para la victoria. */
data class IdCreado(val name: String)

/** Llamadas REST a las victorias, guardadas en /victorias de la Realtime Database. */
interface VictoriasApi {

    /** Guarda una victoria nueva. Firebase le da un identificador único. */
    @POST("victorias.json")
    fun guardar(
        @Query("auth") token: String,
        @Body victoria: Victoria
    ): Single<IdCreado>

    /**
     * Las [limite] victorias con mayor saldo. Firebase las devuelve como un objeto sin orden
     * (id → victoria); hay que ordenarlas en la app. Necesita ".indexOn": ["saldo"] en las reglas.
     * Response porque, si aún no hay victorias, el cuerpo puede llegar vacío (null).
     */
    @GET("victorias.json")
    fun mejores(
        @Query("auth") token: String,
        @Query("orderBy") orden: String,
        @Query("limitToLast") limite: Int
    ): Single<Response<Map<String, Victoria>>>
}