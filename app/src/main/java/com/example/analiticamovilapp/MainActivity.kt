package com.example.analiticamovilapp

import android.graphics.Color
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
import com.github.mikephil.charting.charts.LineChart
import com.github.mikephil.charting.components.XAxis
import com.github.mikephil.charting.data.Entry
import com.github.mikephil.charting.data.LineData
import com.github.mikephil.charting.data.LineDataSet
import com.github.mikephil.charting.formatter.IndexAxisValueFormatter
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        // Instancia de Room 
        val medicionDao = AppDatabase.getDatabase(this).medicionDao()

        // Referencias visuales (incluyendo el nuevo LineChart)
        val tvEstadoModelo = findViewById<TextView>(R.id.tvEstadoModelo)
        val btnSincronizar = findViewById<Button>(R.id.btnSincronizar)
        val progressBar = findViewById<ProgressBar>(R.id.progressBar)
        val tvResultadosApi = findViewById<TextView>(R.id.tvResultadosApi)
        val btnLimpiarHistorial = findViewById<Button>(R.id.btnLimpiarHistorial)
        val tvHistorialLocal = findViewById<TextView>(R.id.tvHistorialLocal)
        val lineChartTelemetria = findViewById<LineChart>(R.id.lineChartTelemetria)

        // Cargar historial y gráfica al abrir la app
        actualizarVistaHistorial(medicionDao, tvHistorialLocal, lineChartTelemetria)

        // Botón Sincronizar
        btnSincronizar.setOnClickListener {
            progressBar.visibility = View.VISIBLE
            btnSincronizar.isEnabled = false
            tvEstadoModelo.text = "Estado: Consultando API REST..."

            lifecycleScope.launch {
                try {
                    val respuesta = RetrofitClient.apiService.obtenerTelemetriaClima()
                    if (respuesta.isSuccessful && respuesta.body() != null) {
                        val datos = respuesta.body()!!.climaActual

                        val fechaActual = java.text.SimpleDateFormat(
                            "dd/MM/yyyy HH:mm:ss",
                            java.util.Locale.getDefault()
                        ).format(java.util.Date())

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

                        // Refrescar historial y gráfica
                        actualizarVistaHistorial(medicionDao, tvHistorialLocal, lineChartTelemetria)
                    } else {
                        tvEstadoModelo.text = "Error del servidor: Código ${respuesta.code()}"
                    }
                } catch (e: Exception) {
                    // Modo Offline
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
                actualizarVistaHistorial(medicionDao, tvHistorialLocal, lineChartTelemetria)
                tvEstadoModelo.text = "Estado: Base de datos local vaciada"
                tvResultadosApi.text = "Sin datos descargados"
            }
        }
    }

    // Función auxiliar para refrescar lista y gráfica
    private fun actualizarVistaHistorial(dao: MedicionDao, tvHistorial: TextView, lineChart: LineChart) {
        lifecycleScope.launch {
            val listaLocal = dao.obtenerHistorial()
            if (listaLocal.isEmpty()) {
                tvHistorial.text = "Sin registros locales almacenados."
                lineChart.clear()
                lineChart.setNoDataText("Sin datos en SQLite para graficar.")
                lineChart.invalidate()
            } else {
                val textoFormateado = listaLocal.joinToString("\n----------------------------------\n") { item ->
                    "ID #${item.id} | Temp: ${item.temperatura} °C | Viento: ${item.velocidadViento} km/h\nGuardado: ${item.fechaGuardadoLocal}"
                }
                tvHistorial.text = textoFormateado

                // Llamar a la función de la gráfica
                renderizarGrafica(listaLocal, lineChart)
            }
        }
    }

    // Función para renderizar MPAndroidChart
    private fun renderizarGrafica(listaLocal: List<MedicionEntity>, lineChart: LineChart) {
        if (listaLocal.isEmpty()) {
            lineChart.clear()
            lineChart.setNoDataText("Sin datos en SQLite para graficar.")
            lineChart.invalidate()
            return
        }

        // Invertir la lista (viene DESC) para graficar cronológicamente de izq a der
        val datosCronologicos = listaLocal.reversed()
        val entradasTemperatura = ArrayList<Entry>()
        val entradasViento = ArrayList<Entry>()
        val etiquetasEjeX = ArrayList<String>()

        datosCronologicos.forEachIndexed { indice, medicion ->
            entradasTemperatura.add(Entry(indice.toFloat(), medicion.temperatura.toFloat()))
            entradasViento.add(Entry(indice.toFloat(), medicion.velocidadViento.toFloat()))

            // Extraer hora corta (HH:mm:ss) para el eje X
            val horaCorta = medicion.fechaGuardadoLocal.substringAfter(" ")
            etiquetasEjeX.add(horaCorta)
        }

        // Serie 1: Temperatura
        val serieTemperatura = LineDataSet(entradasTemperatura, "Temperatura (°C)").apply {
            color = Color.parseColor("#EF4444")
            setCircleColor(Color.parseColor("#B91C1C"))
            lineWidth = 2.5f
            circleRadius = 4f
            valueTextSize = 10f
            mode = LineDataSet.Mode.CUBIC_BEZIER
        }

        // Serie 2: Viento
        val serieViento = LineDataSet(entradasViento, "Viento (km/h)").apply {
            color = Color.parseColor("#3B82F6")
            setCircleColor(Color.parseColor("#1D4ED8"))
            lineWidth = 2.5f
            circleRadius = 4f
            valueTextSize = 10f
        }

        lineChart.data = LineData(serieTemperatura, serieViento)

        lineChart.xAxis.apply {
            valueFormatter = IndexAxisValueFormatter(etiquetasEjeX)
            position = XAxis.XAxisPosition.BOTTOM
            granularity = 1f
            setDrawGridLines(false)
        }

        lineChart.axisRight.isEnabled = false
        lineChart.description.text = "Historial de Telemetría"
        lineChart.setTouchEnabled(true)
        lineChart.isDragEnabled = true
        lineChart.setScaleEnabled(true)
        lineChart.animateX(500)
        lineChart.invalidate() // Forzar redibujado
    }
}