package com.proprince.proxy

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.textfield.TextInputEditText

class MainActivity : AppCompatActivity() {

    private lateinit var statusDot: View
    private lateinit var tvStatus: TextView
    private lateinit var tvUptime: TextView
    private lateinit var tvActiveConns: TextView
    private lateinit var tvActiveEndpoint: TextView
    private lateinit var switchMaster: MaterialSwitch

    private lateinit var tvDownSpeed: TextView
    private lateinit var tvUpSpeed: TextView
    private lateinit var tvTotalDown: TextView
    private lateinit var tvTotalUp: TextView
    private lateinit var btnResetStats: MaterialButton

    private lateinit var tvIpAddress: TextView
    private lateinit var tvOtherIps: TextView
    private lateinit var btnCopyIp: MaterialButton
    private lateinit var btnRefreshIp: MaterialButton

    private lateinit var switchHttp: MaterialSwitch
    private lateinit var etHttpPort: TextInputEditText
    private lateinit var switchSocks: MaterialSwitch
    private lateinit var etSocksPort: TextInputEditText

    private lateinit var switchAuth: MaterialSwitch
    private lateinit var authFieldsContainer: LinearLayout
    private lateinit var etUsername: TextInputEditText
    private lateinit var etPassword: TextInputEditText

    private lateinit var tvLogs: TextView
    private lateinit var btnClearLogs: MaterialButton

    private var isUpdatingSwitch = false
    private var pendingStart = false
    private var currentPrimaryIp = "Unavailable"

    private val stateListener: () -> Unit = {
        syncUiWithService()
        ProxyService.lastError?.let { errorMsg ->
            Toast.makeText(this, errorMsg, Toast.LENGTH_LONG).show()
            ProxyService.clearLastError()
        }
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ ->
        if (pendingStart) {
            pendingStart = false
            startProxyService()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        bindViews()
        loadSavedConfigIntoUi()
        setupListeners()
        refreshIpDisplay()
        syncUiWithService()
    }

    private fun bindViews() {
        statusDot = findViewById(R.id.statusDot)
        tvStatus = findViewById(R.id.tvStatus)
        tvUptime = findViewById(R.id.tvUptime)
        tvActiveConns = findViewById(R.id.tvActiveConns)
        tvActiveEndpoint = findViewById(R.id.tvActiveEndpoint)
        switchMaster = findViewById(R.id.switchMaster)

        tvDownSpeed = findViewById(R.id.tvDownSpeed)
        tvUpSpeed = findViewById(R.id.tvUpSpeed)
        tvTotalDown = findViewById(R.id.tvTotalDown)
        tvTotalUp = findViewById(R.id.tvTotalUp)
        btnResetStats = findViewById(R.id.btnResetStats)

        tvIpAddress = findViewById(R.id.tvIpAddress)
        tvOtherIps = findViewById(R.id.tvOtherIps)
        btnCopyIp = findViewById(R.id.btnCopyIp)
        btnRefreshIp = findViewById(R.id.btnRefreshIp)

        switchHttp = findViewById(R.id.switchHttp)
        etHttpPort = findViewById(R.id.etHttpPort)
        switchSocks = findViewById(R.id.switchSocks)
        etSocksPort = findViewById(R.id.etSocksPort)

        switchAuth = findViewById(R.id.switchAuth)
        authFieldsContainer = findViewById(R.id.authFieldsContainer)
        etUsername = findViewById(R.id.etUsername)
        etPassword = findViewById(R.id.etPassword)

        tvLogs = findViewById(R.id.tvLogs)
        btnClearLogs = findViewById(R.id.btnClearLogs)
    }

    private fun loadSavedConfigIntoUi() {
        val cfg = ProxyPrefs.load(this)
        switchHttp.isChecked = cfg.httpEnabled
        etHttpPort.setText(cfg.httpPort.toString())
        switchSocks.isChecked = cfg.socksEnabled
        etSocksPort.setText(cfg.socksPort.toString())
        switchAuth.isChecked = cfg.authEnabled
        authFieldsContainer.visibility = if (cfg.authEnabled) View.VISIBLE else View.GONE
        etUsername.setText(cfg.username)
        etPassword.setText(cfg.password)
    }

    private fun setupListeners() {
        switchAuth.setOnCheckedChangeListener { _, isChecked ->
            authFieldsContainer.visibility = if (isChecked) View.VISIBLE else View.GONE
        }

        btnRefreshIp.setOnClickListener {
            refreshIpDisplay()
            if (ProxyService.isRunning) {
                val intent = Intent(this, ProxyService::class.java).apply {
                    action = ProxyService.ACTION_REFRESH_NOTIFICATION
                }
                startService(intent)
            }
            Toast.makeText(this, "IP refreshed", Toast.LENGTH_SHORT).show()
        }

        btnCopyIp.setOnClickListener {
            if (currentPrimaryIp != "Unavailable" && currentPrimaryIp != "Not connected") {
                val port = etHttpPort.text?.toString()?.trim().orEmpty().ifEmpty { "8080" }
                val value = "$currentPrimaryIp:$port"
                val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("Pro Prince Proxy", value))
                Toast.makeText(this, "Copied $value", Toast.LENGTH_SHORT).show()
            }
        }

        btnResetStats.setOnClickListener {
            TrafficStats.resetCounters()
            updateTrafficMetrics()
            Toast.makeText(this, "Stats reset", Toast.LENGTH_SHORT).show()
        }

        btnClearLogs.setOnClickListener {
            TrafficStats.clearLogs()
            tvLogs.text = TrafficStats.getLogsText()
        }

        switchMaster.setOnCheckedChangeListener { _, isChecked ->
            if (isUpdatingSwitch) return@setOnCheckedChangeListener
            if (isChecked) {
                handleStartRequested()
            } else {
                stopProxyService()
            }
        }
    }

    override fun onStart() {
        super.onStart()
        ProxyService.addStateListener(stateListener)
        refreshIpDisplay()
        syncUiWithService()
    }

    override fun onStop() {
        ProxyService.removeStateListener(stateListener)
        super.onStop()
    }

    private fun handleStartRequested() {
        val httpOn = switchHttp.isChecked
        val socksOn = switchSocks.isChecked
        if (!httpOn && !socksOn) {
            Toast.makeText(this, "Enable HTTP/HTTPS or SOCKS5 first", Toast.LENGTH_SHORT).show()
            setMasterSwitchSilently(false)
            return
        }

        val httpPort = etHttpPort.text?.toString()?.trim()?.toIntOrNull()
        val socksPort = etSocksPort.text?.toString()?.trim()?.toIntOrNull()

        if (httpOn && (httpPort == null || httpPort !in 1024..65535)) {
            Toast.makeText(this, "Enter valid HTTP port (1024–65535)", Toast.LENGTH_SHORT).show()
            setMasterSwitchSilently(false)
            return
        }
        if (socksOn && (socksPort == null || socksPort !in 1024..65535)) {
            Toast.makeText(this, "Enter valid SOCKS5 port (1024–65535)", Toast.LENGTH_SHORT).show()
            setMasterSwitchSilently(false)
            return
        }
        if (httpOn && socksOn && httpPort == socksPort) {
            Toast.makeText(this, "HTTP and SOCKS5 ports must be different", Toast.LENGTH_SHORT).show()
            setMasterSwitchSilently(false)
            return
        }

        val authOn = switchAuth.isChecked
        val user = etUsername.text?.toString()?.trim().orEmpty()
        val pass = etPassword.text?.toString().orEmpty()
        if (authOn && (user.isEmpty() || pass.isEmpty())) {
            Toast.makeText(this, "Enter both username and password for auth", Toast.LENGTH_SHORT).show()
            setMasterSwitchSilently(false)
            return
        }

        val config = ProxyConfig(
            httpEnabled = httpOn,
            httpPort = httpPort ?: 8080,
            socksEnabled = socksOn,
            socksPort = socksPort ?: 1080,
            authEnabled = authOn,
            username = user,
            password = pass
        )
        ProxyPrefs.save(this, config)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            pendingStart = true
            setMasterSwitchSilently(false)
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            return
        }

        startProxyService()
    }

    private fun startProxyService() {
        val intent = Intent(this, ProxyService::class.java).apply {
            action = ProxyService.ACTION_START
        }
        ContextCompat.startForegroundService(this, intent)
    }

    private fun stopProxyService() {
        val intent = Intent(this, ProxyService::class.java).apply {
            action = ProxyService.ACTION_STOP
        }
        startService(intent)
    }

    private fun refreshIpDisplay() {
        val ipInfo = NetworkUtils.getLocalIpInfo()
        currentPrimaryIp = ipInfo.primaryIp
        tvIpAddress.text = ipInfo.primaryIp

        val others = ipInfo.allInterfaces.drop(1)
        if (others.isNotEmpty()) {
            tvOtherIps.visibility = View.VISIBLE
            tvOtherIps.text = "Other IPs: " + others.joinToString(", ") { "${it.second} (${it.first})" }
        } else {
            tvOtherIps.visibility = View.GONE
        }
    }

    private fun syncUiWithService() {
        val running = ProxyService.isRunning
        setMasterSwitchSilently(running)

        // Lock config controls while proxy is running
        val editable = !running
        switchHttp.isEnabled = editable
        etHttpPort.isEnabled = editable
        switchSocks.isEnabled = editable
        etSocksPort.isEnabled = editable
        switchAuth.isEnabled = editable
        etUsername.isEnabled = editable
        etPassword.isEnabled = editable

        if (running) {
            tvStatus.text = getString(R.string.status_running)
            tvStatus.setTextColor(ContextCompat.getColor(this, R.color.accent_green))
            setStatusDotColor(R.color.accent_green)

            val cfg = ProxyService.activeConfig
            val endpoints = mutableListOf<String>()
            if (cfg.httpEnabled) endpoints.add("HTTP/S $currentPrimaryIp:${cfg.httpPort}")
            if (cfg.socksEnabled) endpoints.add("SOCKS5 $currentPrimaryIp:${cfg.socksPort}")
            tvActiveEndpoint.visibility = View.VISIBLE
            tvActiveEndpoint.text = endpoints.joinToString("  •  ")
        } else {
            tvStatus.text = getString(R.string.status_stopped)
            tvStatus.setTextColor(ContextCompat.getColor(this, R.color.text_muted))
            setStatusDotColor(R.color.text_muted)
            tvActiveEndpoint.visibility = View.GONE
        }

        updateTrafficMetrics()
        tvLogs.text = TrafficStats.getLogsText()
    }

    private fun updateTrafficMetrics() {
        tvDownSpeed.text = TrafficStats.formatSpeed(TrafficStats.rxBytesPerSec)
        tvUpSpeed.text = TrafficStats.formatSpeed(TrafficStats.txBytesPerSec)
        tvTotalDown.text = TrafficStats.formatBytes(TrafficStats.getTotalRx())
        tvTotalUp.text = TrafficStats.formatBytes(TrafficStats.getTotalTx())
        tvActiveConns.text = "${TrafficStats.getActiveConnections()} active"
        tvUptime.text = TrafficStats.formatDuration(TrafficStats.getUptimeMs())
    }

    private fun setStatusDotColor(colorRes: Int) {
        val drawable = statusDot.background as? GradientDrawable
        drawable?.setColor(ContextCompat.getColor(this, colorRes))
    }

    private fun setMasterSwitchSilently(checked: Boolean) {
        isUpdatingSwitch = true
        switchMaster.isChecked = checked
        isUpdatingSwitch = false
    }
}
