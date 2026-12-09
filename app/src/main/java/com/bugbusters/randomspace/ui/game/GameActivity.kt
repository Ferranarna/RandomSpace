package com.bugbusters.randomspace.ui.game

import android.Manifest                                        // NUEVO (paso 3)
import android.content.Intent
import android.os.Build                                         // NUEVO (paso 3)
import androidx.activity.result.contract.ActivityResultContracts  // NUEVO (paso 3)
import com.bugbusters.randomspace.ui.result.NotificacionVictoria // NUEVO (paso 3)
import com.bugbusters.randomspace.ui.result.UbicacionVictoria
import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.bugbusters.randomspace.R
import com.bugbusters.randomspace.RandomSpaceApp
import com.bugbusters.randomspace.game.ReglasJuego
import com.bugbusters.randomspace.game.ResultadoTirada
import com.bugbusters.randomspace.game.Tragaperras
import com.bugbusters.randomspace.model.EstadoPartida
import com.bugbusters.randomspace.model.Partida
import com.bugbusters.randomspace.ui.menu.MenuDesplegable
import com.bugbusters.randomspace.ui.result.DefeatActivity
import com.bugbusters.randomspace.ui.result.VictoryActivity
import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers
import io.reactivex.rxjava3.core.Single
import io.reactivex.rxjava3.disposables.CompositeDisposable
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import com.bugbusters.randomspace.ui.welcome.MainActivity
import com.bugbusters.randomspace.model.Simbolo
import android.view.animation.OvershootInterpolator
import android.animation.ValueAnimator
import androidx.core.animation.doOnEnd
import android.animation.Animator
import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.view.ViewGroup
import androidx.annotation.ColorRes
import androidx.lifecycle.Lifecycle
import com.bugbusters.randomspace.game.GeneradorSimbolos
import com.bugbusters.randomspace.ui.EstrellasView
import com.bugbusters.randomspace.audio.SonidosRodillos
import android.text.format.DateUtils
import androidx.core.content.edit
import androidx.appcompat.app.AlertDialog
import com.bugbusters.randomspace.data.repository.BoteRepository


/**
 * Pantalla de la partida: bote, rodillos, saldo, apuesta y botón de girar.
 * Toda la lógica está en game/Tragaperras; esta pantalla solo la usa, pinta el resultado
 * y pide al repositorio que lo guarde.
 */
class GameActivity : AppCompatActivity() {

    private val repositorio by lazy { (application as RandomSpaceApp).repositorio }

    private val bote by lazy { (application as RandomSpaceApp).bote }

    // Lecturas en marcha: se cancelan en onDestroy para no tocar una pantalla ya cerrada
    private val suscripciones = CompositeDisposable()

    // Se crea con el saldo y el bote guardados cuando llegan de la BD
    private lateinit var tragaperras: Tragaperras

    // Partida EN_CURSO en la BD. null mientras se carga o mientras se cierra una partida
    private var partida: Partida? = null

    private lateinit var rodillos: List<ImageView>
    private lateinit var botonesJuego: List<View>

    private lateinit var animador: AnimadorRodillos

    // NUEVO (paso 2): efectos de sonido de los rodillos
    private lateinit var sonidos: SonidosRodillos

    // Permisos que usan las acciones al ganar (ubicación y notificaciones): se piden al entrar a jugar,
    // en un solo diálogo, para que no choquen con el del calendario, que se pide al ganar
    private val pedirPermisos =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { }

    // Lo que hay que hacer cuando paren los rodillos (enseñar el resultado).
    private var pendiente: (() -> Unit)? = null
    // Saldo que se está viendo en pantalla (para contar desde ahí hasta el nuevo)
    private var saldoMostrado = 0
    // Tras una victoria o derrota los carteles quedan ocultos
    private var bienvenidaPendiente = false
    private var contador: ValueAnimator? = null


    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Pantalla completa, con margen para que las barras del sistema no tapen nada
        enableEdgeToEdge()
        setContentView(R.layout.activity_game)
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main)) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        // Botón de menú de la barra superior
        findViewById<View>(R.id.btnMenu).setOnClickListener { v -> MenuDesplegable.mostrar(this, v) }

        rodillos = listOf(
            findViewById(R.id.rodillo1),
            findViewById(R.id.rodillo2),
            findViewById(R.id.rodillo3)
        )

        animador = AnimadorRodillos(rodillos)
        animador.mostrar(listOf(Simbolo.NEPTUNO, Simbolo.HAMBURGUESA, Simbolo.SATURNO))

        // NUEVO (paso 2)
        sonidos = SonidosRodillos(this)

        // Botones + y -: la tragaperras decide si se puede cambiar la apuesta
        findViewById<View>(R.id.btnMas).setOnClickListener {
            tragaperras.aumentarApuesta()
            actualizarMarcadores()
        }
        findViewById<View>(R.id.btnMenos).setOnClickListener {
            tragaperras.disminuirApuesta()
            actualizarMarcadores()
        }

        findViewById<View>(R.id.btnGirar).setOnClickListener { girar() }

        // Hasta que no llegan los datos de la BD no se puede jugar
        botonesJuego = listOf(findViewById(R.id.btnMas), findViewById(R.id.btnMenos), findViewById(R.id.btnGirar))
        activarJuego(false)

        // Botón VOLVER: cierra la pantalla y vuelve al inicio
        findViewById<View>(R.id.btnVolver).setOnClickListener {
            if (!animador.girando) MainActivity.irAlInicio(this)
        }

        // Estado inicial: "¡BIENVENIDO!" arriba, "¡PULSA GIRAR!" abajo y sin moneda
        findViewById<TextView>(R.id.tvMensaje).setText(R.string.mensaje_bienvenida)
        findViewById<TextView>(R.id.tvResultadoTitulo).setText(R.string.mensaje_pulsa_girar)
        findViewById<TextView>(R.id.tvResultado).text = ""
        findViewById<View>(R.id.ivMonedaResultado).visibility = View.INVISIBLE

        cargarPartida()

        // Solo la primera vez: al girar el móvil la petición en curso se conserva, no hay que lanzarla otra vez
        if (savedInstanceState == null) pedirPermisosQueFaltan()
    }

    // Al volver desde Victoria o Derrota se muestran ya el bote y el saldo de la partida nueva
    override fun onResume() {
        super.onResume()
        if (::tragaperras.isInitialized) {
            actualizarMarcadores()
            refrescarBote()
        }
        mostrarBienvenida()
        // Si se cortó un giro al salir de la pantalla, ahora se enseña su resultado
        // Si se cortó un giro al salir de la pantalla, ahora se enseña su resultado
        val accion = pendiente
        pendiente = null
        accion?.invoke()
    }

    // Si se sale a mitad del giro se corta la animación (la tirada ya está guardada en la BD)
    override fun onPause() {
        animador.cancelar()
        sonidos.terminar()        // NUEVO (paso 2): si se sale a mitad del giro, que no siga sonando
        super.onPause()
    }

    override fun onDestroy() {
        animador.cancelar()
        sonidos.liberar()         // NUEVO (paso 2)
        suscripciones.clear()
        super.onDestroy()
    }

    // Recupera la partida en curso (o crea una) y arranca la tragaperras con su saldo y el bote activo
    // Recupera la partida en curso (o crea una) de SQLite y el bote común de Firebase, a la vez
    private fun cargarPartida() {
        suscripciones.add(
            Single.zip(
                repositorio.cargarPartida(ReglasJuego.SALDO_INICIAL),
                bote.leer()
            ) { datos, cantidad -> datos to cantidad }
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(
                    { (datos, cantidad) ->
                        partida = datos.partida
                        tragaperras = Tragaperras(
                            saldoInicial = datos.partida.saldoFinal,
                            boteInicial = cantidad,
                            generador = GeneradorSimbolos { Simbolo.HAMBURGUESA } // PARA PODER PROBAR
                        )
                        actualizarMarcadores()
                        activarJuego(true)
                    },
                    { error ->
                        if (BoteRepository.esSinConexion(error)) avisarSinConexion { cargarPartida() }
                        else mostrarError("No se pudo cargar la partida", error)
                    }
                )
        )
    }

    // Vuelve a leer el bote común: otro jugador puede haberlo cambiado desde la última vez
    private fun refrescarBote() {
        if (!::tragaperras.isInitialized) return
        suscripciones.add(
            bote.leer()
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(
                    { cantidad ->
                        tragaperras.actualizarBote(cantidad)
                        findViewById<TextView>(R.id.tvBote).text = formatear(cantidad)
                    },
                    { error -> Log.e(TAG, "No se pudo actualizar el bote", error) }
                )
        )
    }

    // Solo los permisos que faltan; el de notificaciones solo existe desde Android 13. Lista vacía: no se pide nada
    private fun pedirPermisosQueFaltan() {
        val faltan = buildList {
            if (!UbicacionVictoria.tienePermiso(this@GameActivity)) {
                add(Manifest.permission.ACCESS_COARSE_LOCATION)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                !NotificacionVictoria.puedeNotificar(this@GameActivity)
            ) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        if (faltan.isNotEmpty()) pedirPermisos.launch(faltan.toTypedArray())
    }

    // Hora de la primera tirada de una partida: se guarda la primera vez que se pide y se recuerda
    // aunque se cierre la app. Con ella se calcula cuánto se ha tardado en ganar
    private fun horaPrimeraTirada(partidaId: Long): Long {
        val preferencias = getSharedPreferences(PREFERENCIAS_TIEMPO, MODE_PRIVATE)
        val clave = "inicio_$partidaId"
        val guardada = preferencias.getLong(clave, 0L)
        if (guardada != 0L) return guardada

        val ahora = System.currentTimeMillis()
        preferencias.edit { putLong(clave, ahora) }
        return ahora
    }

    // Antes de cada tirada se lee el bote: comprueba que hay conexión con Firebase y parte del bote real
    private fun girar() {
        if (partida == null || animador.girando) return
        activarJuego(false)   // evita dobles pulsaciones mientras llega la respuesta
        suscripciones.add(
            bote.leer()
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(
                    { cantidad ->
                        tragaperras.actualizarBote(cantidad)
                        findViewById<TextView>(R.id.tvBote).text = formatear(cantidad)
                        activarJuego(true)
                        tirar()
                    },
                    { error ->
                        activarJuego(true)
                        if (BoteRepository.esSinConexion(error)) avisarSinConexion { girar() }
                        else mostrarError("No se pudo leer el bote", error)
                    }
                )
        )
    }

    private fun tirar() {
        val partidaActual = partida ?: return
        if (animador.girando) return

        // En la primera tirada de la partida se apunta la hora (en las siguientes no cambia)
        horaPrimeraTirada(partidaActual.id)

        // Se guarda antes de girar porque si hay victoria o derrota la tragaperras reinicia el bote
        val boteAntes = tragaperras.bote
        val resultado = tragaperras.girar()

        // La BD se guarda ya: si se sale a mitad de la animación, la tirada no se pierde
        guardar(partidaActual, resultado)

        // Victoria: el bote se cobra YA en el servidor, mientras giran los rodillos (otro podría llevárselo antes)
        val cobro = if (resultado.estado == EstadoPartida.VICTORIA) cobrarVictoria(partidaActual, resultado) else null

        // Mientras giran no se puede tocar nada, y el resultado se enseña cuando paren los rodillos
        activarJuego(false)
        ocultarMensajes()
        pendiente = { terminarGiro(resultado, boteAntes, partidaActual, cobro) }
        animador.girar(resultado.rodillos, object : EscuchaGiro {
            // suena al empezar y al parar cada rodillo
            override fun alEmpezar() = sonidos.empezarGiro()

            override fun alPararRodillo(indice: Int) = sonidos.pararRodillo(indice)

            override fun alTerminar() {
                sonidos.terminar()   // NUEVO (paso 2)
                val accion = pendiente
                pendiente = null
                accion?.invoke()
            }
        })
    }
    private fun terminarGiro(
        resultado: ResultadoTirada, boteAntes: Int, partidaActual: Partida,
        cobro: Single<Pair<ResultadoTirada, Int>>?
    ) {
        // En victoria o derrota no hacen falta los carteles: esos datos ya se ven en su pantalla
        if (resultado.estado == EstadoPartida.EN_CURSO) mostrarResultado(resultado) else prepararBienvenida()
        // En victoria o derrota la tragaperras ya se ha reiniciado: esos marcadores se actualizan al volver a esta pantalla
        if (resultado.estado == EstadoPartida.EN_CURSO) actualizarMarcadores(animarSaldo = true)
        // En victoria o derrota los botones se activan cuando llega la partida nueva de la BD
        if (partida != null) activarJuego(true)

        when (resultado.estado) {
            EstadoPartida.VICTORIA -> esperarCobro(cobro, partidaActual)
            EstadoPartida.DERROTA -> efectoPantalla(R.color.red, sacudir = true, intensidad = 0.5f) { abrirDerrota(resultado, boteAntes) }
            // Una tirada normal en la que se pierden monedas también "duele", pero más suave
            EstadoPartida.EN_CURSO -> {
                when {
                    resultado.variacion < 0 -> efectoPantalla(R.color.red, sacudir = true, intensidad = 0.3f)
                    resultado.variacion > 0 -> lanzarEstrellas()
                }
                refrescarBote()
            }
        }
    }

    /**
     * Guarda la tirada en la BD. Las escrituras NO van a [suscripciones]: si se sale de la pantalla
     * deben terminar igualmente (cancelarlas perdería el saldo).
     */
    private fun guardar(partidaActual: Partida, resultado: ResultadoTirada) {
        when (resultado.estado) {
            EstadoPartida.EN_CURSO -> {
                // La copia en memoria se actualiza al momento: la siguiente tirada ya parte de ella
                val actualizada = repositorio.aplicarTirada(partidaActual, resultado.saldoDespues)
                partida = actualizada
                repositorio.guardarTirada(actualizada)
                    .subscribe({}, { error -> Log.e(TAG, "No se pudo guardar la tirada", error) })
            }
            EstadoPartida.DERROTA -> {
                terminarPartida(
                    repositorio.terminarConDerrota(partidaActual, resultado.saldoDespues, ReglasJuego.SALDO_INICIAL)
                )
                // Bote común: +100 en el servidor. Tampoco va a [suscripciones]: aunque se salga, la suma debe llegar
                bote.sumar(ReglasJuego.INCREMENTO_BOTE)
                    .observeOn(AndroidSchedulers.mainThread())
                    .subscribe(
                        { nuevo -> tragaperras.actualizarBote(nuevo) },
                        { error -> Log.e(TAG, "No se pudo sumar la derrota al bote", error) }
                    )
            }
            // La victoria se guarda en cobrarVictoria: hasta que responde el servidor no se sabe el premio real
            EstadoPartida.VICTORIA -> Unit
        }
    }

    // Cierra la partida en la BD; hasta que no llega la nueva (con su id) no se puede volver a girar
    private fun terminarPartida(operacion: Single<Partida>) {
        partida = null
        activarJuego(false)
        operacion
            .observeOn(AndroidSchedulers.mainThread())
            .subscribe(
                { nueva ->
                    partida = nueva
                    if (!animador.girando) activarJuego(true)
                },
                { error -> mostrarError("No se pudo cerrar la partida", error) }
            )
    }

    /**
     * Se lleva el bote común. La petición se lanza ya y, con lo cobrado de verdad, se recalcula el premio
     * y se cierra la partida en SQLite.
     * cache(): la petición se hace UNA sola vez; terminarGiro se suscribe después y recibe el mismo resultado.
     */
    private fun cobrarVictoria(
        partidaActual: Partida,
        resultado: ResultadoTirada
    ): Single<Pair<ResultadoTirada, Int>> {
        partida = null
        activarJuego(false)
        val saldoAntes = resultado.saldoDespues - resultado.variacion

        val cobro = bote.cobrar(ReglasJuego.BOTE_INICIAL)
            .map { cobrado ->
                val premio = Tragaperras.premioGordo(cobrado, resultado.apuesta)
                resultado.copy(variacion = premio, saldoDespues = saldoAntes + premio) to cobrado
            }
            .observeOn(AndroidSchedulers.mainThread())
            .cache()

        // Escritura: no va a [suscripciones], debe terminar aunque se salga de la pantalla
        cobro.subscribe(
            { (real, _) ->
                terminarPartida(
                    repositorio.terminarConVictoria(
                        partidaActual, real.saldoDespues,
                        ReglasJuego.SALDO_INICIAL, ReglasJuego.BOTE_INICIAL, ReglasJuego.INCREMENTO_BOTE
                    )
                )
            },
            { error -> Log.e(TAG, "No se pudo cobrar el bote", error) }
        )
        return cobro
    }

    // Abre la pantalla de victoria cuando el servidor confirma el cobro (si ya respondió, al momento)
    private fun esperarCobro(cobro: Single<Pair<ResultadoTirada, Int>>?, partidaActual: Partida) {
        if (cobro == null) return
        suscripciones.add(
            cobro.subscribe(
                { (real, cobrado) -> abrirVictoria(real, cobrado, partidaActual) },
                {
                    // No se pudo cobrar: la victoria no cuenta y se recarga la partida tal como estaba
                    Toast.makeText(this, R.string.error_cobrar_bote, Toast.LENGTH_LONG).show()
                    cargarPartida()
                }
            )
        )
    }

    private fun activarJuego(activo: Boolean) {
        botonesJuego.forEach { it.isEnabled = activo }
    }

    private fun mostrarError(mensaje: String, error: Throwable) {
        Log.e(TAG, mensaje, error)
        if (!isDestroyed) Toast.makeText(this, R.string.error_base_datos, Toast.LENGTH_SHORT).show()
    }

    /**
     * Sin conexión no se juega: con un bote común, jugar offline daría datos contradictorios.
     * Reintentar repite lo que falló; Volver lleva al inicio.
     */
    private fun avisarSinConexion(reintentar: () -> Unit) {
        if (isFinishing || isDestroyed) return
        AlertDialog.Builder(this)
            .setTitle(R.string.sin_conexion_titulo)
            .setMessage(R.string.sin_conexion_mensaje)
            .setCancelable(false)
            .setPositiveButton(R.string.btn_reintentar) { _, _ -> reintentar() }
            .setNegativeButton(R.string.btn_volver) { _, _ -> MainActivity.irAlInicio(this) }
            .show()
    }

    //Bote, saldo y apuesta actuales.
    private fun actualizarMarcadores(animarSaldo: Boolean = false) {
        findViewById<TextView>(R.id.tvBote).text = formatear(tragaperras.bote)
        findViewById<TextView>(R.id.tvApuesta).text = tragaperras.apuesta.toString()

        val saldo = findViewById<TextView>(R.id.tvSaldo)
        contador?.cancel()
        if (animarSaldo && saldoMostrado != tragaperras.saldo) {
            contarSaldo(saldo, saldoMostrado, tragaperras.saldo)
            // La moneda gira cuando termina de contar el saldo
            girarMoneda(findViewById(R.id.ivMonedaSaldo), RETRASO_SEGUNDO_MENSAJE + DURACION_CUENTA)
        } else {
            saldo.text = formatear(tragaperras.saldo)
        }
        saldoMostrado = tragaperras.saldo
    }

    // Frase de la combinación y monedas ganadas (amarillo) o perdidas (rojo).
    private fun mostrarResultado(resultado: ResultadoTirada) {
        findViewById<TextView>(R.id.tvMensaje).setText(resultado.combinacion.texto())

        val (titulo, color) = when {
            resultado.variacion > 0 -> R.string.resultado_ganaste to R.color.yellow
            resultado.variacion < 0 -> R.string.resultado_perdiste to R.color.red
            else -> R.string.resultado_empate to R.color.white
        }
        findViewById<TextView>(R.id.tvResultadoTitulo).setText(titulo)
        findViewById<TextView>(R.id.tvResultado).apply {
            text = if (resultado.variacion == 0) "" else formatearConSigno(resultado.variacion)
            setTextColor(ContextCompat.getColor(this@GameActivity, color))
        }
        findViewById<View>(R.id.ivMonedaResultado).visibility =
            if (resultado.variacion == 0) View.INVISIBLE else View.VISIBLE

        // Animaciones del resultado: primero el panel 1 y, un momento después, el panel 2
        aparecer(findViewById(R.id.panelMensaje))
        aparecer(findViewById(R.id.panelResultado), RETRASO_SEGUNDO_MENSAJE)
    }

    // Deja los carteles ocultos, pero con el mensaje de bienvenida listo para cuando se vuelva a esta pantalla
    private fun prepararBienvenida() {
        findViewById<TextView>(R.id.tvMensaje).setText(R.string.mensaje_bienvenida)
        findViewById<TextView>(R.id.tvResultadoTitulo).setText(R.string.mensaje_pulsa_girar)
        findViewById<TextView>(R.id.tvResultado).text = ""
        findViewById<View>(R.id.ivMonedaResultado).visibility = View.INVISIBLE
        bienvenidaPendiente = true
    }

    // Al volver a esta pantalla, los carteles de bienvenida aparecen con el mismo "pop"
    private fun mostrarBienvenida() {
        if (!bienvenidaPendiente) return
        bienvenidaPendiente = false
        aparecer(findViewById(R.id.panelMensaje))
        aparecer(findViewById(R.id.panelResultado), RETRASO_SEGUNDO_MENSAJE)
    }

    // Mientras giran los rodillos, los dos paneles se desvanecen
    private fun ocultarMensajes() {
        listOf(R.id.panelMensaje, R.id.panelResultado).forEach { id ->
            findViewById<View>(id).animate().cancel()
            findViewById<View>(id).animate()
                .alpha(0f).setStartDelay(0).setDuration(150).setInterpolator(null).start()
        }
    }

    // El panel aparece creciendo desde pequeño, con un pequeño rebote, tras [retraso] ms
    private fun aparecer(vista: View, retraso: Long = 0) {
        vista.animate().cancel()
        vista.scaleX = 0.6f
        vista.scaleY = 0.6f
        vista.alpha = 0f
        vista.animate()
            .scaleX(1f).scaleY(1f).alpha(1f)
            .setStartDelay(retraso).setDuration(300)
            .setInterpolator(OvershootInterpolator(2f))
            .start()
    }

    // La moneda da una vuelta completa sobre su eje vertical, tras [retraso] ms
    private fun girarMoneda(moneda: View, retraso: Long) {
        moneda.animate().cancel()
        moneda.rotationY = 0f
        moneda.animate().rotationY(360f).setStartDelay(retraso).setDuration(500).start()
    }

    // El saldo cuenta desde [desde] hasta [hasta]: en verde si sube, en rojo si baja
    private fun contarSaldo(vista: TextView, desde: Int, hasta: Int) {
        vista.text = formatear(desde)
        vista.setTextColor(ContextCompat.getColor(this, if (hasta > desde) R.color.green else R.color.red))
        contador = ValueAnimator.ofInt(desde, hasta).apply {
            startDelay = RETRASO_SEGUNDO_MENSAJE
            duration = DURACION_CUENTA
            addUpdateListener { vista.text = formatear(it.animatedValue as Int) }
            doOnEnd {
                vista.text = formatear(hasta)
                vista.setTextColor(ContextCompat.getColor(this@GameActivity, R.color.yellow))
            }
            start()
        }
    }

    // Destello de color sobre toda la pantalla (y sacudida si se pierde). Al acabar ejecuta [alTerminar]
    private fun efectoPantalla(@ColorRes color: Int, sacudir: Boolean, intensidad: Float, alTerminar: () -> Unit = {}) {
        val contenido = findViewById<ViewGroup>(android.R.id.content)
        val destello = View(this).apply {
            setBackgroundColor(ContextCompat.getColor(this@GameActivity, color))
            alpha = 0f
            // Se "come" los toques: mientras dura el efecto no se puede pulsar nada de lo que hay debajo
            isClickable = true
        }
        contenido.addView(
            destello,
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )

        val animaciones = mutableListOf<Animator>(
            ObjectAnimator.ofFloat(destello, View.ALPHA, 0f, intensidad, 0f).apply { duration = 700 }
        )
        if (sacudir) {
            val dp = resources.displayMetrics.density
            val principal = findViewById<View>(R.id.main)
            animaciones.add(
                ObjectAnimator.ofFloat(
                    principal, View.TRANSLATION_X,
                    0f, -12 * dp, 12 * dp, -8 * dp, 8 * dp, -4 * dp, 4 * dp, 0f
                ).apply { duration = 500 }
            )
        }

        AnimatorSet().apply {
            playTogether(animaciones)
            doOnEnd {
                contenido.removeView(destello)
                // Si el usuario ha salido de la pantalla mientras tanto, se abre cuando vuelva
                if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) alTerminar() else pendiente = alTerminar
            }
            start()
        }
    }

    // Pequeña explosión de estrellas desde los rodillos cuando se ganan monedas
    private fun lanzarEstrellas() {
        val estrellas = EstrellasView(this)
        findViewById<ViewGroup>(android.R.id.content).addView(
            estrellas,
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
        estrellas.lanzar(findViewById(R.id.contenedorRodillos))
    }

    private fun abrirVictoria(resultado: ResultadoTirada, boteAntes: Int, partidaActual: Partida) {
        val intent = Intent(this, VictoryActivity::class.java)
            .putExtra(EXTRA_PARTIDA_ID, partidaActual.id)
            .putExtra(EXTRA_INICIO_PARTIDA, horaPrimeraTirada(partidaActual.id))
            .putExtra(EXTRA_BOTE_BASE, boteAntes)
            .putExtra(EXTRA_MULTIPLICADOR, resultado.variacion / boteAntes)
            .putExtra(EXTRA_PREMIO, resultado.variacion)
            .putExtra(EXTRA_SALDO, resultado.saldoDespues)
            .putExtra(EXTRA_SALDO_ANTES, resultado.saldoDespues - resultado.variacion)
        startActivity(intent)
    }

    private fun abrirDerrota(resultado: ResultadoTirada, boteAntes: Int) {
        val intent = Intent(this, DefeatActivity::class.java)
            .putExtra(EXTRA_BOTE_BASE, boteAntes)
            .putExtra(EXTRA_NUEVO_BOTE, tragaperras.bote)
            .putExtra(EXTRA_SALDO, resultado.saldoDespues)
            .putExtra(EXTRA_SALDO_ANTES, resultado.saldoDespues - resultado.variacion)
        startActivity(intent)
    }

    companion object {
        private const val TAG = "GameActivity"
        // Archivo de preferencias donde se guarda cuándo empezó a jugarse cada partida
        private const val PREFERENCIAS_TIEMPO = "tiempos"

        // Claves de los datos que se pasan a las pantallas de victoria y derrota
        const val EXTRA_BOTE_BASE = "bote_base"
        const val EXTRA_MULTIPLICADOR = "multiplicador"
        const val EXTRA_PREMIO = "premio"
        const val EXTRA_NUEVO_BOTE = "nuevo_bote"
        const val EXTRA_SALDO = "saldo"
        const val EXTRA_SALDO_ANTES = "saldo_antes"
        const val EXTRA_PARTIDA_ID = "partida_id"
        const val EXTRA_INICIO_PARTIDA = "inicio_partida"

        /** 1300 -> "1.300" */
        fun formatear(monedas: Int): String = String.format(Locale.GERMANY, "%,d", monedas)

        /** 600 -> "+600", -150 -> "-150" */
        fun formatearConSigno(monedas: Int): String = String.format(Locale.GERMANY, "%+,d", monedas)

        /** Fecha guardada en la BD (epoch millis) -> "19/10/2026" */
        fun formatearFecha(millis: Long): String =
            SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(Date(millis))

        /** Duración en milisegundos -> "04:32", o "1:04:32" si pasa de una hora */
        fun formatearDuracion(millis: Long): String = DateUtils.formatElapsedTime(millis / 1000)

        // Cuánto después del primer mensaje salen el segundo y el saldo
        private const val RETRASO_SEGUNDO_MENSAJE = 300L

        // Cuánto tarda el saldo en contar hasta su nuevo valor
        private const val DURACION_CUENTA = 600L
    }
}
