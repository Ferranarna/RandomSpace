package com.bugbusters.randomspace.ui.ranking

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.bugbusters.randomspace.R
import com.bugbusters.randomspace.model.Victoria
import com.bugbusters.randomspace.ui.game.GameActivity

/** Pinta el top 10: posición, nombre y saldo final de cada victoria. */
class RankingAdapter(private val victorias: List<Victoria>) :
    RecyclerView.Adapter<RankingAdapter.FilaViewHolder>() {

    class FilaViewHolder(vista: View) : RecyclerView.ViewHolder(vista) {
        val tvPosicion: TextView = vista.findViewById(R.id.tvPosicion)
        val tvNombre: TextView = vista.findViewById(R.id.tvNombre)
        val tvSaldo: TextView = vista.findViewById(R.id.tvSaldo)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): FilaViewHolder {
        val vista = LayoutInflater.from(parent.context).inflate(R.layout.item_ranking, parent, false)
        return FilaViewHolder(vista)
    }

    override fun onBindViewHolder(holder: FilaViewHolder, position: Int) {
        val victoria = victorias[position]
        holder.tvPosicion.text = holder.itemView.context.getString(R.string.ranking_posicion, position + 1)
        holder.tvNombre.text = victoria.nombre
        holder.tvSaldo.text = GameActivity.formatear(victoria.saldo)
    }

    override fun getItemCount(): Int = victorias.size
}