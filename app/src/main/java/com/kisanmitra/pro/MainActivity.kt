package com.kisanmitra.pro

import android.Manifest
import android.content.*
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.telephony.SmsManager
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

class MainActivity : AppCompatActivity() {

    private var useWifiMode = false
    private val espIp = "http://192.168.4.1"
    private lateinit var prefs: SharedPreferences

    private lateinit var tvConnMode: TextView
    private lateinit var swConnType: Switch
    private lateinit var etSimNumber: EditText
    private lateinit var tvPumpStatus: TextView
    private lateinit var tvVoltages: TextView
    private lateinit var tvCurrentRuntime: TextView
    private lateinit var tvFaultStatus: TextView
    private lateinit var tvLastSmsLog: TextView

    private val smsUpdateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val body = intent?.getStringExtra("body") ?: return
            parseAndShowSmsOnDashboard(body)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        prefs = getSharedPreferences("KisanMitraPrefs", Context.MODE_PRIVATE)
        requestSmsPermissions()

        tvConnMode = findViewById(R.id.tvConnMode)
        swConnType = findViewById(R.id.swConnType)
        etSimNumber = findViewById(R.id.etSimNumber)
        tvPumpStatus = findViewById(R.id.tvPumpStatus)
        tvVoltages = findViewById(R.id.tvVoltages)
        tvCurrentRuntime = findViewById(R.id.tvCurrentRuntime)
        tvFaultStatus = findViewById(R.id.tvFaultStatus)
        tvLastSmsLog = findViewById(R.id.tvLastSmsLog)

        etSimNumber.setText(prefs.getString("sim_number", ""))

        findViewById<Button>(R.id.btnSaveSim).setOnClickListener {
            val num = etSimNumber.text.toString().trim()
            prefs.edit().putString("sim_number", num).apply()
            Toast.makeText(this, "Controller Number Saved!", Toast.LENGTH_SHORT).show()
        }

        swConnType.setOnCheckedChangeListener { _, isChecked ->
            useWifiMode = isChecked
            tvConnMode.text = if (useWifiMode) "MODE: LOCAL WI-FI (192.168.4.1)" else "MODE: SMS (REMOTE)"
            if (useWifiMode) startWifiPolling()
        }

        findViewById<Button>(R.id.btnPumpOn).setOnClickListener { sendCommand("PUMPON") }
        findViewById<Button>(R.id.btnPumpOff).setOnClickListener { sendCommand("PUMPOFF") }
        findViewById<Button>(R.id.btnAuto).setOnClickListener { sendCommand("AUTO") }
        findViewById<Button>(R.id.btnManual).setOnClickListener { sendCommand("MANUAL") }
        findViewById<Button>(R.id.btnBypassOn).setOnClickListener { sendCommand("BYPASSON") }
        findViewById<Button>(R.id.btnBypassOff).setOnClickListener { sendCommand("BYPASSOFF") }
        findViewById<Button>(R.id.btnStatus).setOnClickListener { sendCommand("STATUS") }
        findViewById<Button>(R.id.btnReset).setOnClickListener { sendCommand("RESET") }
        findViewById<Button>(R.id.btnWifiOn).setOnClickListener { sendCommand("WIFION") }
        findViewById<Button>(R.id.btnWifiOff).setOnClickListener { sendCommand("WIFIOFF") }

        findViewById<Button>(R.id.btnSetRun).setOnClickListener {
            val mins = findViewById<EditText>(R.id.etTimerMins).text.toString().trim()
            if (mins.isNotEmpty()) {
                sendCommand("SETRUN $mins")
            } else {
                Toast.makeText(this, "Enter minutes first", Toast.LENGTH_SHORT).show()
            }
        }

        val filter = IntentFilter("KISAN_MITRA_SMS_UPDATE")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(smsUpdateReceiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            registerReceiver(smsUpdateReceiver, filter)
        }
    }

    private fun sendCommand(cmd: String) {
        if (useWifiMode) {
            thread {
                try {
                    val url = URL("$espIp/cmd?c=${cmd.replace(" ", "%20")}")
                    val conn = url.openConnection() as HttpURLConnection
                    conn.connectTimeout = 3000
                    conn.inputStream.bufferedReader().readText()
                    runOnUiThread {
                        Toast.makeText(this, "Wi-Fi Sent: $cmd", Toast.LENGTH_SHORT).show()
                    }
                } catch (e: Exception) {
                    runOnUiThread {
                        Toast.makeText(this, "Wi-Fi Failed! Switch to SMS Mode.", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        } else {
            val targetNumber = etSimNumber.text.toString().trim()
            if (targetNumber.length < 10) {
                Toast.makeText(this, "Please enter valid 10-digit SIM Number!", Toast.LENGTH_LONG).show()
                return
            }
            try {
                val smsManager: SmsManager = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    this.getSystemService(SmsManager::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    SmsManager.getDefault()
                }
                smsManager.sendTextMessage(targetNumber, null, cmd, null, null)
                tvLastSmsLog.text = ">> SMS SENT TO $targetNumber:\n$cmd\n\nWaiting for reply..."
                Toast.makeText(this, "SMS Sent: $cmd", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(this, "SMS Permission Required!", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun parseAndShowSmsOnDashboard(smsText: String) {
        tvLastSmsLog.text = smsText

        val pumpState = when {
            smsText.contains("PUMP ON", ignoreCase = true) || smsText.contains("PUMP: ON", ignoreCase = true) -> "ON"
            smsText.contains("PUMP OFF", ignoreCase = true) || smsText.contains("PUMP: OFF", ignoreCase = true) || smsText.contains("PUMP STOPPED", ignoreCase = true) -> "OFF"
            else -> "UNKNOWN"
        }

        val modeMatch = Regex("MODE:\\s*([A-Z]+)").find(smsText)
        val mode = modeMatch?.groupValues?.get(1) ?: "AUTO/MAN"
        tvPumpStatus.text = "PUMP: $pumpState  |  MODE: $mode"

        val ry = Regex("R-Y=(\\d+)").find(smsText)?.groupValues?.get(1) ?: "-"
        val yb = Regex("Y-B=(\\d+)").find(smsText)?.groupValues?.get(1) ?: "-"
        val br = Regex("B-R=(\\d+)").find(smsText)?.groupValues?.get(1) ?: "-"
        if (ry != "-" || yb != "-") {
            tvVoltages.text = "R-Y: ${ry}V  |  Y-B: ${yb}V  |  B-R: ${br}V"
        }

        val load = Regex("LOAD:\\s*([0-9.]+)").find(smsText)?.groupValues?.get(1) ?: "-"
        val runtime = Regex("RUNTIME:\\s*([^\n]+)").find(smsText)?.groupValues?.get(1) ?: "-"
        if (load != "-" || runtime != "-") {
            tvCurrentRuntime.text = "LOAD: ${load} A  |  RUNTIME: $runtime"
        }

        val fault = Regex("FAULT:\\s*([^\n]+)").find(smsText)?.groupValues?.get(1) ?: "NONE"
        val bypass = if (smsText.contains("BYPASS ACTIVE", ignoreCase = true)) "ACTIVE" else "OFF"
        tvFaultStatus.text = "FAULT: $fault  |  BYPASS: $bypass"
    }

    private fun startWifiPolling() {
        thread {
            while (useWifiMode) {
                try {
                    val jsonStr = URL("$espIp/state").readText()
                    val obj = JSONObject(jsonStr)
                    runOnUiThread {
                        val p = if (obj.getBoolean("pump")) "ON" else "OFF"
                        val m = obj.getString("mode")
                        tvPumpStatus.text = "PUMP: $p  |  MODE: $m"
                        tvVoltages.text = "R-Y: ${obj.getInt("ry")}V  |  Y-B: ${obj.getInt("yb")}V  |  B-R: ${obj.getInt("br")}V"
                        tvCurrentRuntime.text = "LOAD: ${obj.getString("amp")} A"
                        val b = if (obj.getBoolean("bypass")) "ACTIVE" else "OFF"
                        tvFaultStatus.text = "FAULT: ${obj.getString("fault")}  |  BYPASS: $b"
                    }
                } catch (_: Exception) {}
                Thread.sleep(1500)
            }
        }
    }

    private fun requestSmsPermissions() {
        val perms = arrayOf(
            Manifest.permission.SEND_SMS,
            Manifest.permission.RECEIVE_SMS,
            Manifest.permission.READ_SMS
        )
        val needed = perms.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (needed.isNotEmpty()) {
            ActivityCompat.requestPermissions(this, needed.toTypedArray(), 101)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        unregisterReceiver(smsUpdateReceiver)
    }
}
