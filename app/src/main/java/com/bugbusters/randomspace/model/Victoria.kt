package com.bugbusters.randomspace.model

/**
 * Una victoria del top 10, tal como se guarda en /victorias de Firebase.
 * Moshi la convierte a JSON y al revés usando los nombres de los campos.
 */
data class Victoria(
    val uid: String,
    val nombre: String,
    val saldo: Int,
    val premio: Int,
    val apuesta: Int,
    val fecha: Long
)