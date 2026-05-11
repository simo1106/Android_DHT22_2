package com.example.dht22_2

import android.os.Bundle
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat


import android.widget.Button
import android.widget.TextView

import com.github.mikephil.charting.charts.LineChart
import com.github.mikephil.charting.components.XAxis
import com.github.mikephil.charting.data.Entry
import com.github.mikephil.charting.data.LineData
import com.github.mikephil.charting.data.LineDataSet
import com.hivemq.client.mqtt.MqttGlobalPublishFilter
import com.hivemq.client.mqtt.datatypes.MqttQos
import com.hivemq.client.mqtt.mqtt5.Mqtt5AsyncClient
import com.hivemq.client.mqtt.mqtt5.Mqtt5Client
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.nio.charset.StandardCharsets
import java.util.UUID

class MainActivity : AppCompatActivity() {

    private lateinit var txtTemperature: TextView
    private lateinit var txtHumidity: TextView
    private lateinit var btnReload: Button
    private lateinit var lineChart: LineChart

    private lateinit var mqttClient: Mqtt5AsyncClient

    private val mqttHost = "192.168.58.121"
    private val mqttPort = 1883
    private val mqttUsername = "cubie"
    private val mqttPassword = "1234"
    private val mqttTopic = "dht22/305"

    private val historyApiUrl = "http://192.168.58.21:8080/api/chart/305/"

    private val httpClient = OkHttpClient()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        txtTemperature = findViewById(R.id.txtTemperature)
        txtHumidity = findViewById(R.id.txtHumidity)
        btnReload = findViewById(R.id.btnReload)
        lineChart = findViewById(R.id.lineChart)

        setupChart()
        connectMqtt()
        loadHistoryData()

        btnReload.setOnClickListener {
            loadHistoryData()
        }
    }

    private fun connectMqtt() {
        mqttClient = Mqtt5Client.builder()
            .identifier("android-${UUID.randomUUID()}")
            .serverHost(mqttHost)
            .serverPort(mqttPort)
            .simpleAuth()
            .username(mqttUsername)
            .password(mqttPassword.toByteArray())
            .applySimpleAuth()
            .buildAsync()

        mqttClient.connect()
            .thenRun {
                mqttClient.subscribeWith()
                    .topicFilter(mqttTopic)
                    .qos(MqttQos.AT_LEAST_ONCE)
                    .send()

                mqttClient.publishes(MqttGlobalPublishFilter.ALL) { publish ->
                    val message = String(publish.payloadAsBytes, StandardCharsets.UTF_8)
                    handleMqttMessage(message)
                }
            }
            .exceptionally { error ->
                runOnUiThread {
                    txtTemperature.text = "MQTT 連線失敗"
                    txtHumidity.text = error.message
                }
                null
            }
    }

    private fun handleMqttMessage(message: String) {
        try {
            val json = JSONObject(message)
            val temperature = json.getDouble("temperature")
            val humidity = json.getDouble("humidity")

            runOnUiThread {
                txtTemperature.text = "溫度：$temperature °C"
                txtHumidity.text = "濕度：$humidity %"
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun loadHistoryData() {
        Thread {
            try {
                val request = Request.Builder()
                    .url(historyApiUrl)
                    .build()

                val response = httpClient.newCall(request).execute()
                val body = response.body?.string() ?: return@Thread

                val json = JSONObject(body)
                val labelsArray = json.getJSONArray("labels")
                val tempArray = json.getJSONArray("temperatures")

                val labels = ArrayList<String>()
                val entries = ArrayList<Entry>()

                for (i in 0 until tempArray.length()) {
                    labels.add(labelsArray.getString(i))
                    entries.add(Entry(i.toFloat(), tempArray.getDouble(i).toFloat()))
                }

                runOnUiThread {
                    showChart(entries, labels)
                }

            } catch (e: Exception) {
                e.printStackTrace()
            }
        }.start()
    }

    private fun setupChart() {
        lineChart.description.text = "歷史溫度"
        lineChart.setTouchEnabled(true)
        lineChart.setPinchZoom(true)

        lineChart.xAxis.position = XAxis.XAxisPosition.BOTTOM
        lineChart.xAxis.granularity = 1f
        lineChart.axisRight.isEnabled = false
    }

    private fun showChart(entries: ArrayList<Entry>, labels: ArrayList<String>) {
        val dataSet = LineDataSet(entries, "溫度 °C")
        dataSet.lineWidth = 2f
        dataSet.circleRadius = 4f
        dataSet.setDrawValues(true)

        lineChart.xAxis.valueFormatter =
            com.github.mikephil.charting.formatter.IndexAxisValueFormatter(labels)

        lineChart.data = LineData(dataSet)
        lineChart.invalidate()
    }

    override fun onDestroy() {
        super.onDestroy()

        if (::mqttClient.isInitialized) {
            mqttClient.disconnect()
        }
    }
}