package com.djalimen.vpn

import android.app.Activity
import android.net.VpnService
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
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
    private lateinit var connect: Button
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
                busy = false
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
            profileText = text
            preferences.edit().putString(KEY_PROFILE, text).apply()
            profileLabel.text = "Profil: berhasil diimpor"
            showMessage("Konfigurasi WireGuard siap")
        } catch (error: Exception) {
            showMessage("Konfigurasi tidak valid: ${error.message ?: "periksa file"}")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        backend = GoBackend(applicationContext)
        profileText = preferences.getString(KEY_PROFILE, null)
        buildScreen()
        profileLabel.text = if (profileText.isNullOrBlank()) {
            "Profil: belum ada"
        } else {
            "Profil: tersimpan di penyimpanan privat aplikasi"
        }
        render()
    }

    private fun buildScreen() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(24), dp(36), dp(24), dp(24))
            setBackgroundColor(0xFF07111F.toInt())
        }

        val brand = TextView(this).apply {
            text = "DJALIMEN VPN"
            textSize = 28f
            gravity = Gravity.CENTER
            setTextColor(0xFF54D9FF.toInt())
        }
        val subtitle = TextView(this).apply {
            text = "WIREGUARD SECURE TUNNEL"
            textSize = 12f
            gravity = Gravity.CENTER
            setTextColor(0xFF91A8C0.toInt())
        }
        status = TextView(this).apply {
            textSize = 19f
            gravity = Gravity.CENTER
            setPadding(0, dp(48), 0, dp(26))
            setTextColor(0xFFFFFFFF.toInt())
        }
        connect = Button(this).apply {
            text = "CONNECT"
            isAllCaps = false
            textSize = 18f
            setOnClickListener { onConnectClicked() }
        }
        val import = Button(this).apply {
            text = "Import WireGuard .conf"
            isAllCaps = false
            setOnClickListener { profilePicker.launch(arrayOf("text/plain", "application/octet-stream", "*/*")) }
        }
        val delete = Button(this).apply {
            text = "Hapus profil tersimpan"
            isAllCaps = false
            setOnClickListener {
                if (tunnelUp || busy) {
                    showMessage("Putuskan VPN sebelum menghapus profil")
                } else {
                    profileText = null
                    preferences.edit().remove(KEY_PROFILE).apply()
                    profileLabel.text = "Profil: belum ada"
                    showMessage("Profil dihapus dari penyimpanan aplikasi")
                }
            }
        }
        profileLabel = TextView(this).apply {
            textSize = 13f
            gravity = Gravity.CENTER
            setTextColor(0xFFB7C7D8.toInt())
            setPadding(0, dp(18), 0, dp(12))
        }
        val info = TextView(this).apply {
            text = "Gunakan profil dari server WireGuard yang Anda miliki atau diizinkan untuk digunakan. Djalimen VPN tidak menyediakan server."
            textSize = 12f
            gravity = Gravity.CENTER
            setTextColor(0xFF8498AD.toInt())
            setPadding(dp(8), dp(28), dp(8), 0)
        }

        root.addView(brand, matchWidth())
        root.addView(subtitle, matchWidth())
        root.addView(status, matchWidth())
        root.addView(connect, matchWidth())
        root.addView(import, matchWidth())
        root.addView(delete, matchWidth())
        root.addView(profileLabel, matchWidth())
        root.addView(info, matchWidth())
        setContentView(root)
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
            showMessage("Profil tidak valid: ${error.message}")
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
                    showMessage("Perintah koneksi dikirim. Verifikasi handshake di server.")
                }
            } catch (error: Exception) {
                runOnUiThread {
                    busy = false
                    tunnelUp = false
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
                    showMessage("Gagal memutus VPN: ${error.message}")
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

    private fun render() {
        if (!::connect.isInitialized || !::status.isInitialized) return
        connect.isEnabled = !busy
        connect.text = when {
            busy -> "PLEASE WAIT…"
            tunnelUp -> "DISCONNECT"
            else -> "CONNECT"
        }
        status.text = when {
            busy -> "MENYAMBUNGKAN…"
            tunnelUp -> "● TUNNEL AKTIF"
            else -> "○ TIDAK TERHUBUNG"
        }
        status.setTextColor(
            if (tunnelUp) 0xFF45E6A2.toInt() else 0xFFFFFFFF.toInt()
        )
    }

    private fun showMessage(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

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
