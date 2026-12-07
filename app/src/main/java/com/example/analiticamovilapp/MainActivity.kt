package com.example.analiticamovilapp

import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.Button
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.analiticamovilapp.database.AppDatabase
import com.example.analiticamovilapp.database.MedicionDao
import com.example.analiticamovilapp.database.MedicionEntity
import com.example.analiticamovilapp.network.RetrofitClient
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        // Instancia de Room
        val medicionDao = AppDatabase.getDatabase(this).medicionDao()

        // Referencias visuales
        val tvEstadoModelo = findViewById<TextView>(R.id.tvEstadoModelo)
        val btnSincronizar = findViewById<Button>(R.id.btnSincronizar)
        val progressBar = findViewById<ProgressBar>(R.id.progressBar)
        val tvResultadosApi = findViewById<TextView>(R.id.tvResultadosApi)
        val btnLimpiarHistorial = findViewById<Button>(R.id.btnLimpiarHistorial)
        val tvHistorialLocal = findViewById<TextView>(R.id.tvHistorialLocal)

        // Cargar historial al abrir la app
        actualizarVistaHistorial(medicionDao, tvHistorialLocal)

        // Botón Sincronizar
        btnSincronizar.setOnClickListener {
            progressBar.visibility = View.VISIBLE
            btnSincronizar.isEnabled = false
            tvEstadoModelo.text = "Estado: Consultando API REST..."

            lifecycleScope.launch {
                try {
                    // 1. Consumir API
                    val respuesta = RetrofitClient.apiService.obtenerTelemetriaClima()
                    if (respuesta.isSuccessful && respuesta.body() != null) {
                        val datos = respuesta.body()!!.climaActual

                        val fechaActual = java.text.SimpleDateFormat(
                            "dd/MM/yyyy HH:mm:ss",
                            java.util.Locale.getDefault()
                        ).format(java.util.Date())

                        // 2. Guardar en Room (SQLite)
                        val nuevaMedicion = MedicionEntity(
                            temperatura = datos.temperatura,
                            velocidadViento = datos.velocidadViento,
                            horaMedicion = datos.horaMedicion,
                            fechaGuardadoLocal = fechaActual
                        )
                        medicionDao.insertarMedicion(nuevaMedicion)

                        tvEstadoModelo.text = "Estado: Sincronizado y guardado en SQLite"
                        tvResultadosApi.text = """
                            Temperatura actual: ${datos.temperatura} °C
                            Velocidad del viento: ${datos.velocidadViento} km/h
                            Última medición API: ${datos.horaMedicion}
                        """.trimIndent()

                        // Refrescar historial
                        actualizarVistaHistorial(medicionDao, tvHistorialLocal)
                    } else {
                        tvEstadoModelo.text = "Error del servidor: Código ${respuesta.code()}"
                    }
                } catch (e: Exception) {
                    // 3. Modo Offline (Fallback)
                    val respaldoLocal = medicionDao.obtenerHistorial()
                    if (respaldoLocal.isNotEmpty()) {
                        val ultimo = respaldoLocal.first()
                        tvEstadoModelo.text = "Modo Offline: Datos cargados desde SQLite"
                        tvResultadosApi.text = """
                            Temperatura: ${ultimo.temperatura} °C
                            Velocidad del viento: ${ultimo.velocidadViento} km/h
                            Guardado el: ${ultimo.fechaGuardadoLocal}
                        """.trimIndent()
                    } else {
                        tvEstadoModelo.text = "Error de conexión (Sin caché local)"
                        tvResultadosApi.text = "No hay datos guardados previamente: ${e.localizedMessage}"
                    }
                } finally {
                    progressBar.visibility = View.GONE
                    btnSincronizar.isEnabled = true
                }
            }
        }

        // Botón Limpiar Historial
        btnLimpiarHistorial.setOnClickListener {
            lifecycleScope.launch {
                medicionDao.limpiarHistorial()
                actualizarVistaHistorial(medicionDao, tvHistorialLocal)
                tvEstadoModelo.text = "Estado: Base de datos local vaciada"
                tvResultadosApi.text = "Sin datos descargados"
            }
        }
    }

    // Función auxiliar para refrescar la lista en pantalla
    private fun actualizarVistaHistorial(dao: MedicionDao, tvHistorial: TextView) {
        lifecycleScope.launch {
            val listaLocal = dao.obtenerHistorial()
            if (listaLocal.isEmpty()) {
                tvHistorial.text = "Sin registros locales almacenados."
            } else {
                val textoFormateado = listaLocal.joinToString("\n-------------------------------\n") { item ->
                    "ID #${item.id} | Temp: ${item.temperatura} °C | Viento: ${item.velocidadViento} km/h\nGuardado: ${item.fechaGuardadoLocal}"
                }
                tvHistorial.text = textoFormateado
            }
        }
    }
}