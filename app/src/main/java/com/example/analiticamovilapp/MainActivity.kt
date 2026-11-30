package com.example.analiticamovilapp

import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.Button
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.analiticamovilapp.network.RetrofitClient
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        // 1. Referencias a las vistas
        val tvEstadoModelo = findViewById<TextView>(R.id.tvEstadoModelo)
        val btnSincronizar = findViewById<Button>(R.id.btnSincronizar)
        val progressBar = findViewById<ProgressBar>(R.id.progressBar)
        val tvResultadosApi = findViewById<TextView>(R.id.tvResultadosApi)

        btnSincronizar.setOnClickListener {
            // 2. Estado de carga (UI Thread)
            progressBar.visibility = View.VISIBLE
            btnSincronizar.isEnabled = false
            tvEstadoModelo.text = "Estado: Consultando API REST..."
            tvResultadosApi.text = "Esperando respuesta del servidor..."

            // 3. Ejecución asíncrona con Corrutinas
            lifecycleScope.launch {
                try {
                    val respuesta = RetrofitClient.apiService.obtenerTelemetriaClima()

                    if (respuesta.isSuccessful && respuesta.body() != null) {
                        val datos = respuesta.body()!!.climaActual

                        tvEstadoModelo.text = "Estado: Datos sincronizados (HTTP 200)"
                        tvResultadosApi.text = """
                            Temperatura actual: ${datos.temperatura} °C
                            Velocidad del viento: ${datos.velocidadViento} km/h
                            Última medición: ${datos.horaMedicion}
                        """.trimIndent()
                    } else {
                        tvEstadoModelo.text = "Error del servidor: Código ${respuesta.code()}"
                        tvResultadosApi.text = "No se pudieron obtener los datos."
                    }
                } catch (e: Exception) {
                    // 4. Manejo de errores (ej. Modo Avión o sin internet)
                    tvEstadoModelo.text = "Error de conexión"
                    tvResultadosApi.text = "No se pudo conectar con la API: ${e.localizedMessage}"
                } finally {
                    // 5. Restaurar controles visuales
                    progressBar.visibility = View.GONE
                    btnSincronizar.isEnabled = true
                }
            }
        }
    }

    // Ciclo de vida de la práctica anterior
    override fun onStart() {
        super.onStart()
        Log.d("CICLO_VIDA", "La aplicación entró en primer plano (onStart)")
    }

    override fun onPause() {
        super.onPause()
        Log.d("CICLO_VIDA", "La aplicación pasó a segundo plano (onPause)")
    }
}