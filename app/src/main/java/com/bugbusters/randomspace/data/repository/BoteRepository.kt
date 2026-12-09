package com.bugbusters.randomspace.data.repository

import com.bugbusters.randomspace.data.remote.BoteApi
import io.reactivex.rxjava3.core.Single

/**
 * Bote común de todos los jugadores, guardado en Firebase.
 * Las pantallas solo hablan con esta clase; ella pide el token y hace la llamada.
 */
class BoteRepository(
    private val api: BoteApi,
    private val sesion: SesionRepository
) {

    /** Cantidad actual del bote. El token se pide en cada llamada porque caduca a la hora. */
    fun leer(): Single<Int> =
        sesion.token().flatMap { token -> api.leer(token) }
}