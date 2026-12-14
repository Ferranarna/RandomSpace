package com.bugbusters.randomspace.ui.ranking

import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.bugbusters.randomspace.R
import com.bugbusters.randomspace.RandomSpaceApp
import com.bugbusters.randomspace.model.Victoria
import com.bugbusters.randomspace.ui.menu.MenuDesplegable
import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers
import io.reactivex.rxjava3.disposables.CompositeDisposable

/** Pantalla del top 10: las diez victorias con mayor saldo final de todos los jugadores. */
class RankingActivity : AppCompatActivity() {

    private val victorias by lazy { (application as RandomSpaceApp).victorias }

    // Petición en marcha: se cancela en onDestroy para no tocar una pantalla ya cerrada
    private val suscripciones = CompositeDisposable()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_ranking)
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main)) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        findViewById<View>(R.id.btnMenu).setOnClickListener { v -> MenuDesplegable.mostrar(this, v) }
        findViewById<View>(R.id.btnVolver).setOnClickListener { finish() }
        findViewById<TextView>(R.id.tvTitulo).setText(R.string.ranking_titulo)

        // La petición va en segundo plano (Retrofit + Schedulers.io) y el resultado llega al hilo principal
        suscripciones.add(
            victorias.top10()
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(
                    { lista -> mostrar(lista) },
                    { error ->
                        Log.e(TAG, "No se pudo cargar el top 10", error)
                        mostrarMensaje(R.string.ranking_error)
                    }
                )
        )
    }

    override fun onDestroy() {
        suscripciones.clear()
        super.onDestroy()
    }

    private fun mostrar(lista: List<Victoria>) {
        if (lista.isEmpty()) {
            mostrarMensaje(R.string.ranking_vacio)
            return
        }
        val recycler = findViewById<RecyclerView>(R.id.listaRanking)
        recycler.layoutManager = LinearLayoutManager(this)
        recycler.adapter = RankingAdapter(lista)
    }

    private fun mostrarMensaje(texto: Int) {
        findViewById<TextView>(R.id.tvMensaje).apply {
            setText(texto)
            visibility = View.VISIBLE
        }
    }

    companion object {
        private const val TAG = "RankingActivity"
    }
}