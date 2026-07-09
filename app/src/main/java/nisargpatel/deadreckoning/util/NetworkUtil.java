package nisargpatel.deadreckoning.util;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.Enumeration;

public final class NetworkUtil {

    private NetworkUtil() {
    }

    public static String localWifiIpv4() {
        try {
            for (Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();
                 interfaces.hasMoreElements(); ) {
                NetworkInterface iface = interfaces.nextElement();
                if (!iface.isUp() || iface.isLoopback()) {
                    continue;
                }
                for (Enumeration<InetAddress> addresses = iface.getInetAddresses();
                     addresses.hasMoreElements(); ) {
                    InetAddress address = addresses.nextElement();
                    if (!(address instanceof Inet4Address) || address.isLoopbackAddress()) {
                        continue;
                    }
                    String ip = address.getHostAddress();
                    if (ip != null && (ip.startsWith("192.168.") || ip.startsWith("10."))) {
                        return ip;
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }
}
