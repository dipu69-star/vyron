package io.github.dipu69_star.vyron;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;

/**
 * How raw TCP connections are opened for the network clients (2.4).
 * Production uses real sockets; desktop tests substitute an in-memory
 * transport so the wire protocols can be exercised without a network.
 * The provider is null in production and is never set by app code.
 */
public final class NetSockets {

    public interface Provider {
        Socket open(String host, int port, int timeoutMs) throws IOException;
    }

    static volatile Provider provider;

    private NetSockets() { }

    public static Socket open(String host, int port, int timeoutMs)
            throws IOException {
        Provider p = provider;
        if (p != null) return p.open(host, port, timeoutMs);
        Socket s = new Socket();
        s.connect(new InetSocketAddress(host, port), timeoutMs);
        return s;
    }
}
