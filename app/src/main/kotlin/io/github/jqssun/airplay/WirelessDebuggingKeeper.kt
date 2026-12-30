package io.github.jqssun.airplay

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import androidx.core.content.ContextCompat

/**
 * Turns Android's wireless debugging on again each time the Wi-Fi comes back.
 *
 * Android turns it off at every loss of the Wi-Fi, hence at every restart, and then waits for someone in front of the TV:
 * a computer that looks after the box over adb loses it for good.
 *
 * Does nothing without WRITE_SECURE_SETTINGS, which only adb can grant: that grant is the opt-in, `pm revoke` the way out.
 * Android still asks on the screen before it debugs over a network that was never allowed.
 */
class WirelessDebuggingKeeper(private val context: Context) : ConnectivityManager.NetworkCallback() {

    private val connectivity = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private val handler = Handler(Looper.getMainLooper())

    fun start() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return // no wireless debugging before Android 11
        val wifi = NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build()
        connectivity.registerNetworkCallback(wifi, this)
    }

    fun stop() {
        handler.removeCallbacksAndMessages(null)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        connectivity.unregisterNetworkCallback(this)
    }

    override fun onAvailable(network: Network) {
        // several times: while the connection settles, Android may still turn it off after us
        TRY_AFTER_MS.forEach { handler.postDelayed(::turnOn, it) }
    }

    override fun onLost(network: Network) {
        handler.removeCallbacksAndMessages(null)
    }

    private fun turnOn() {
        val permission = ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_SECURE_SETTINGS)
        if (permission != PackageManager.PERMISSION_GRANTED) return
        val resolver = context.contentResolver
        if (Settings.Global.getInt(resolver, ADB_WIFI_ENABLED, 0) == 1) return
        Settings.Global.putInt(resolver, ADB_WIFI_ENABLED, 1)
        Log.i(TAG, "wireless debugging turned on again")
    }

    private companion object {
        const val TAG = "WirelessDebugging"
        const val ADB_WIFI_ENABLED = "adb_wifi_enabled" // Settings.Global.ADB_WIFI_ENABLED, hidden from the SDK
        val TRY_AFTER_MS = longArrayOf(2_000, 15_000, 60_000)
    }
}
