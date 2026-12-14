package hospital.util;

import javax.net.SocketFactory;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;

/**
 * 为 openGauss / PostgreSQL JDBC 提供的可选本机网卡绑定 SocketFactory。
 * 在本机开启代理/TUN 虚拟网卡时，通过 -Dhospital.localAddress 绑定物理网卡出口，
 * 避免远端数据库 TLS 握手绕行代理而抖动或超时；访问本机回环地址时自动跳过绑定。
 */
public final class BoundSocketFactory extends SocketFactory {

    private static final int CONNECT_TIMEOUT_MS = 15_000;

    public BoundSocketFactory() {
    }

    private static String localAddress() {
        String addr = System.getProperty("hospital.localAddress", "");
        return addr == null ? "" : addr.trim();
    }

    private static void tryBind(Socket socket, InetAddress target) {
        String addr = localAddress();
        if (addr.isEmpty() || (target != null && target.isLoopbackAddress())) {
            return;
        }
        try {
            socket.bind(new InetSocketAddress(InetAddress.getByName(addr), 0));
        } catch (Exception ignored) {
            // 指定出口不可用时自动退回系统默认路由，不阻塞连接
        }
    }

    @Override
    public Socket createSocket() throws IOException {
        Socket socket = new Socket();
        // DBUtil 仅在目标非回环地址时才挂载 BoundSocketFactory，此处直接绑定物理网卡出口
        tryBind(socket, null);
        return socket;
    }

    @Override
    public Socket createSocket(String host, int port) throws IOException {
        return connect(InetAddress.getByName(host), port);
    }

    @Override
    public Socket createSocket(String host, int port, InetAddress localHost, int localPort) throws IOException {
        return new Socket(host, port, localHost, localPort);
    }

    @Override
    public Socket createSocket(InetAddress host, int port) throws IOException {
        return connect(host, port);
    }

    @Override
    public Socket createSocket(InetAddress address, int port, InetAddress localAddress, int localPort)
            throws IOException {
        return new Socket(address, port, localAddress, localPort);
    }

    private Socket connect(InetAddress target, int port) throws IOException {
        Socket socket = new Socket();
        tryBind(socket, target);
        socket.connect(new InetSocketAddress(target, port), CONNECT_TIMEOUT_MS);
        return socket;
    }
}
