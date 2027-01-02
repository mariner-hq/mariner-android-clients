package blue.mariner.mariner.core.api

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import java.net.Inet6Address
import java.net.InetAddress
import java.net.UnknownHostException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A permission hint for the selected server. Android enforces access on the actual route. */
object LocalNetwork {
    suspend fun needsAccess(context: Context, server: String): Boolean {
        if (Build.VERSION.SDK_INT < 37) return false
        val permission = context.checkSelfPermission(Manifest.permission.ACCESS_LOCAL_NETWORK)
        if (permission == PackageManager.PERMISSION_GRANTED) return false
        val host = ServerAddress.host(server)?.removeSuffix(".") ?: return false
        if (host in setOf("localhost", "127.0.0.1", "::1")) return false
        return withContext(Dispatchers.IO) {
            val manager = context.getSystemService(ConnectivityManager::class.java)
            val network = manager?.activeNetwork
            val capabilities = network?.let { manager.getNetworkCapabilities(it) }
            if (capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true ||
                capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true
            ) {
                return@withContext false
            }
            val routes = network?.let { manager.getLinkProperties(it)?.routes }.orEmpty()
            isLocal(server) { address ->
                routes.any { !it.hasGateway() && !it.isDefaultRoute && it.matches(address) }
            }
        }
    }

    internal fun isLocal(
        server: String,
        resolve: (String) -> Array<InetAddress> = InetAddress::getAllByName,
        directlyConnected: (InetAddress) -> Boolean = { false }
    ): Boolean {
        val host = ServerAddress.host(server)?.removeSuffix(".") ?: return false
        if (host == "localhost" || host.endsWith(".localhost")) return false
        // mDNS itself may require permission. Never probe a partially typed hostname.
        if (host.endsWith(".local") || host.endsWith(".home.arpa")) return true
        val addresses = try {
            resolve(host)
        } catch (_: UnknownHostException) {
            // Let the normal sign-in path report DNS failures for Internet names.
            return '.' !in host && ':' !in host
        }
        if (addresses.isEmpty()) return false
        return addresses.all { address ->
            val bytes = address.address
            val first = bytes[0].toInt() and 0xff
            when {
                address.isLoopbackAddress || address.isAnyLocalAddress -> false
                address.isLinkLocalAddress || address.isSiteLocalAddress -> true
                address is Inet6Address -> first in 0xfc..0xfd || directlyConnected(address)
                else -> first == 100 && bytes[1].toInt() in 64..127
            }
        }
    }
}
