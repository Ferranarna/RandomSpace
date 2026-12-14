package com.bugbusters.randomspace.data.repository

import com.bugbusters.randomspace.data.remote.BoteApi
import io.reactivex.rxjava3.core.Single
import retrofit2.HttpException
import com.google.firebase.FirebaseNetworkException
import java.io.IOException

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

    /** Suma [cantidad] al bote en el servidor (al perder una partida). Devuelve el bote resultante. */
    fun sumar(cantidad: Int): Single<Int> =
        sesion.token().flatMap { token ->
            api.sumar(token, mapOf(".sv" to mapOf("increment" to cantidad)))
        }

    /**
     * Se lleva el bote: lo deja en [boteInicial] solo si nadie lo ha cambiado desde que se leyó.
     * Si otro jugador lo cambia entre la lectura y la escritura (412), se repite desde la lectura.
     * Devuelve la cantidad realmente cobrada.
     */
    fun cobrar(boteInicial: Int): Single<Int> =
        sesion.token().flatMap { token ->
            api.leerConVersion(token).flatMap { lectura ->
                val cobrado = lectura.body()
                val version = lectura.headers()["ETag"]
                if (!lectura.isSuccessful || cobrado == null || version == null) {
                    throw HttpException(lectura)
                }
                api.cobrar(token, version, boteInicial).map { escritura ->
                    when {
                        escritura.isSuccessful -> cobrado
                        escritura.code() == HTTP_VERSION_CAMBIADA -> throw BoteCambiado()
                        else -> throw HttpException(escritura)
                    }
                }
            }
        }.retry(MAX_REINTENTOS) { error -> error is BoteCambiado }

    /** Otro jugador cambió el bote entre la lectura y la escritura. */
    private class BoteCambiado : Exception("El bote ha cambiado; se vuelve a leer")

    companion object {
        private const val HTTP_VERSION_CAMBIADA = 412
        private const val MAX_REINTENTOS = 5L

        /** true si el error es por no poder llegar al servidor (sin red, sin DNS, tiempo agotado...). */
        fun esSinConexion(error: Throwable): Boolean =
            error is IOException || error is FirebaseNetworkException
    }
}