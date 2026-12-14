package com.bugbusters.randomspace.data.repository

import com.bugbusters.randomspace.data.remote.VictoriasApi
import com.bugbusters.randomspace.model.Victoria
import io.reactivex.rxjava3.core.Completable
import io.reactivex.rxjava3.core.Single
import retrofit2.HttpException

/**
 * Victorias de todos los jugadores, guardadas en Firebase.
 * Las pantallas solo hablan con esta clase; ella pide el token y hace la llamada.
 */
class VictoriasRepository(
    private val api: VictoriasApi,
    private val sesion: SesionRepository
) {

    /** Envía una victoria. El token se pide en cada llamada porque caduca a la hora. */
    fun guardar(victoria: Victoria): Completable =
        sesion.token()
            .flatMap { token -> api.guardar(token, victoria) }
            .ignoreElement()

    /** Las 10 victorias con mayor saldo, ya ordenadas de mayor a menor. */
    fun top10(): Single<List<Victoria>> =
        sesion.token()
            .flatMap { token -> api.mejores(token, ORDEN_SALDO, TAMANO_TOP) }
            .map { respuesta ->
                if (!respuesta.isSuccessful) throw HttpException(respuesta)
                // Firebase filtra las 10 mejores pero no las devuelve ordenadas
                respuesta.body().orEmpty().values.sortedByDescending { it.saldo }
            }

    companion object {
        private const val ORDEN_SALDO = "\"saldo\""
        const val TAMANO_TOP = 10
    }
}