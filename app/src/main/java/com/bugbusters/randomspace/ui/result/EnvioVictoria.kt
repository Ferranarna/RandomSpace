package com.bugbusters.randomspace.ui.result

import android.app.Activity
import android.util.Log
import com.bugbusters.randomspace.RandomSpaceApp
import com.bugbusters.randomspace.model.Victoria

/**
 * Envía la victoria a Firebase para el top 10 de todos los jugadores.
 * No se cancela al cerrar la pantalla de victoria: tiene que llegar aunque el jugador salga.
 */
class EnvioVictoria(private val activity: Activity) {

    fun enviar(datos: DatosVictoria) {
        // Solo la Application: la petición puede acabar después de cerrar la pantalla
        val app = activity.application as RandomSpaceApp
        val uid = app.sesion.sesionActual()?.uid ?: run {
            Log.w(TAG, "Victoria sin sesión: no se envía")
            return
        }
        app.repositorio.obtenerJugador()
            .flatMapCompletable { jugador ->
                app.victorias.guardar(
                    Victoria(
                        uid = uid,
                        nombre = jugador.nombre,
                        saldo = datos.saldoFinal,
                        premio = datos.premio,
                        apuesta = datos.multiplicador * 10,
                        fecha = datos.fecha
                    )
                )
            }
            .subscribe(
                { Log.d(TAG, "Victoria enviada al top 10") },
                { error -> Log.e(TAG, "No se pudo enviar la victoria", error) }
            )
    }

    companion object {
        private const val TAG = "EnvioVictoria"
    }
}