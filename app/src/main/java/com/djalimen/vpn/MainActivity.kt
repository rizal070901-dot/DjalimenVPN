package com.djalimen.vpn

import android.app.Activity
import android.net.VpnService
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import com.wireguard.android.backend.GoBackend
import com.wireguard.android.backend.Tunnel
import com.wireguard.config.Config
import java.io.ByteArrayInputStream
import java.util.concurrent.Executors

class MainActivity : ComponentActivity() {
    private lateinit var backend: GoBackend
    private lateinit var status: TextView
    private lateinit var profileLabel: TextView
    private lateinit var connectButton: Button
    private lateinit var importButton: Button
    private val executor = Executors.newSingleThreadExecutor()
    private val preferences by lazy {
        getSharedPreferences("djalimen_vpn_private", MODE_PRIVATE)
    }

    @Volatile private var profileText: String? = null
    @Volatile private var tunnelUp = false
    @Volatile private var busy = false

    private val tunnel = object : Tunnel {
        override fun getName(): String = "djalimen"

        override fun onStateChange(newState: Tunnel.State) {
            runOnUiThread {
                tunnelUp = newState == Tunnel.State.UP
                if (newState != Tunnel.State.TOGGLE) busy = false
                render()
            }
        }
    }

    private val vpnPermission = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) startTunnel()
        else showMessage("Izin VPN tidak diberikan")
    }

    private val profilePicker = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        try {
            val text = contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                ?: error("File tidak dapat dibaca")
            parseConfig(text)
            if (tunnelUp || busy) {
                showMessage("Putuskan VPN sebelum mengganti profil")
                return@registerForActivityResult
            }
            profileText = text
            preferences.edit().putString(KEY_PROFILE, text).apply()
            updateProfileLabel()
            showMessage("Profil WireGuard berhasil diimpor")
        } catch (error: Exception) {
            showMessage("Profil tidak valid: ${error.message ?: "periksa file .conf"}")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        backend = GoBackend(applicationContext)
        profileText = preferences.getString(KEY_PROFILE, null)
        buildScreen()
        updateProfileLabel()
        render()
    }

    private fun buildScreen() {
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(24), dp(22), dp(24))
            setBackgroundColor(0xFF07111F.toInt())
        }

        val logo = ImageView(this).apply {
            setImageResource(R.drawable.djalimen_logo)
            contentDescription = "Logo Djalimen"
            scaleType = ImageView.ScaleType.FIT_CENTER
            layoutParams = LinearLayout.LayoutParams(dp(112), dp(112)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                bottomMargin = dp(10)
            }
        }
        val brand = TextView(this).apply {
            text = "DJALIMEN VPN"
            textSize = 26f
            gravity = Gravity.CENTER
            setTextColor(0xFF5AD8FF.toInt())
        }
        val subtitle = TextView(this).apply {
            text = "WIREGUARD • PRIVATE CONNECTION"
            textSize = 11f
            letterSpacing = 0.12f
            gravity = Gravity.CENTER
            setTextColor(0xFF91A8C0.toInt())
        }

        val statusCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(22), dp(16), dp(22))
            setBackgroundColor(0xFF102238.toInt())
        }
        status = TextView(this).apply {
            textSize = 18f
            gravity = Gravity.CENTER
            setTextColor(0xFFFFFFFF.toInt())
        }
        val statusHint = TextView(this).apply {
            text = "Status mengikuti kondisi tunnel WireGuard"
            textSize = 11f
            gravity = Gravity.CENTER
            setTextColor(0xFF91A8C0.toInt())
        }
        statusCard.addView(status, matchWidth())
        statusCard.addView(statusHint, matchWidth())

        connectButton = Button(this).apply {
            text = "CONNECT"
            isAllCaps = false
            textSize = 16f
            setOnClickListener { onConnectClicked() }
        }
        importButton = Button(this).apply {
            text = "Import konfigurasi WireGuard (.conf)"
            isAllCaps = false
            setOnClickListener {
                if (tunnelUp || busy) showMessage("Putuskan VPN sebelum mengganti profil")
                else profilePicker.launch(arrayOf("text/plain", "application/octet-stream", "*/*"))
            }
        }
        val deleteButton = Button(this).apply {
            text = "Hapus profil tersimpan"
            isAllCaps = false
            setOnClickListener {
                if (tunnelUp || busy) {
                    showMessage("Putuskan VPN sebelum menghapus profil")
                } else {
                    profileText = null
                    preferences.edit().remove(KEY_PROFILE).apply()
                    updateProfileLabel()
                    showMessage("Profil dihapus")
                }
            }
        }
        profileLabel = TextView(this).apply {
            textSize = 12f
            gravity = Gravity.CENTER
            setTextColor(0xFFB7C7D8.toInt())
            setPadding(dp(8), dp(14), dp(8), dp(8))
        }
        val warning = TextView(this).apply {
            text = "PENTING\nDjalimen VPN adalah aplikasi klien. Untuk tersambung ke internet melalui VPN, impor konfigurasi dari server WireGuard yang Anda miliki atau diizinkan untuk digunakan. Aplikasi ini tidak menyediakan server VPN gratis."
            textSize = 12f
            gravity = Gravity.CENTER
            setTextColor(0xFFFFD28A.toInt())
            setPadding(dp(12), dp(18), dp(12), dp(8))
        }
        val footer = TextView(this).apply {
            text = "DJALIMEN CHANNEL  •  VERSION 1.0.0"
            textSize = 10f
            gravity = Gravity.CENTER
            setTextColor(0xFF627B94.toInt())
            setPadding(0, dp(18), 0, 0)
        }

        page.addView(logo)
        page.addView(brand, matchWidth())
        page.addView(subtitle, matchWidth())
        page.addView(statusCard, matchWidth().apply { topMargin = dp(28); bottomMargin = dp(18) })
        page.addView(connectButton, matchWidth())
        page.addView(importButton, matchWidth())
        page.addView(deleteButton, matchWidth())
        page.addView(profileLabel, matchWidth())
        page.addView(warning, matchWidth())
        page.addView(footer, matchWidth())

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            setBackgroundColor(0xFF07111F.toInt())
            addView(page, ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ))
        }
        setContentView(scroll)
    }

    private fun onConnectClicked() {
        if (busy) return
        if (tunnelUp) {
            stopTunnel()
            return
        }
        if (profileText.isNullOrBlank()) {
            showMessage("Import profil .conf terlebih dahulu")
            return
        }
        val permissionIntent = VpnService.prepare(this)
        if (permissionIntent != null) vpnPermission.launch(permissionIntent)
        else startTunnel()
    }

    private fun startTunnel() {
        val raw = profileText ?: run {
            showMessage("Profil WireGuard belum tersedia")
            return
        }
        val config = try {
            parseConfig(raw)
        } catch (error: Exception) {
            showMessage("Profil tidak valid: ${error.message ?: "periksa file"}")
            return
        }

        busy = true
        render()
        executor.execute {
            try {
                backend.setState(tunnel, Tunnel.State.UP, config)
                runOnUiThread {
                    tunnelUp = true
                    busy = false
                    render()
                    showMessage("Tunnel aktif di perangkat. Pastikan handshake server berhasil.")
                }
            } catch (error: Exception) {
                runOnUiThread {
                    tunnelUp = false
                    busy = false
                    render()
                    showMessage("Koneksi gagal: ${error.message ?: error.javaClass.simpleName}")
                }
            }
        }
    }

    private fun stopTunnel() {
        busy = true
        render()
        executor.execute {
            try {
                backend.setState(tunnel, Tunnel.State.DOWN, null)
                runOnUiThread {
                    tunnelUp = false
                    busy = false
                    render()
                    showMessage("VPN diputus")
                }
            } catch (error: Exception) {
                runOnUiThread {
                    busy = false
                    render()
                    showMessage("Gagal memutus VPN: ${error.message ?: error.javaClass.simpleName}")
                }
            }
        }
    }

    private fun parseConfig(text: String): Config {
        require(text.contains("[Interface]", ignoreCase = true)) {
            "Bagian [Interface] tidak ditemukan"
        }
        require(text.contains("[Peer]", ignoreCase = true)) {
            "Bagian [Peer] tidak ditemukan"
        }
        return Config.parse(ByteArrayInputStream(text.toByteArray(Charsets.UTF_8)))
    }

    private fun updateProfileLabel() {
        if (!::profileLabel.isInitialized) return
        profileLabel.text = if (profileText.isNullOrBlank()) {
            "PROFIL: BELUM DIIMPOR"
        } else {
            "PROFIL: TERSIMPAN DI APLIKASI"
        }
    }

    private fun render() {
        if (!::connectButton.isInitialized || !::status.isInitialized) return
        connectButton.isEnabled = !busy
        importButton.isEnabled = !busy && !tunnelUp
        connectButton.text = when {
            busy -> "MOHON TUNGGU…"
            tunnelUp -> "DISCONNECT"
            else -> "CONNECT"
        }
        status.text = when {
            busy -> "MENYAMBUNGKAN…"
            tunnelUp -> "● TUNNEL AKTIF"
            else -> "○ TIDAK TERHUBUNG"
        }
        status.setTextColor(if (tunnelUp) 0xFF45E6A2.toInt() else 0xFFFFFFFF.toInt())
    }

    private fun showMessage(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private fun matchWidth() = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT
    ).apply {
        bottomMargin = dp(10)
    }

    override fun onDestroy() {
        executor.shutdown()
        super.onDestroy()
    }

    companion object {
        private const val KEY_PROFILE = "wireguard_profile"
    }
}
