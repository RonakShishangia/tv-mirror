package local.tvmirror;

import android.content.Context;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.util.Log;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Sends the TV remote's play/pause, next and previous back to the iPhone, iPad or Mac playing music (DACP, the
 * protocol Apple's own remotes use). The sender gives an id and a token with its stream; it announces a
 * "_dacp._tcp" service named iTunes_Ctrl_{id} on the network, and accepts "GET /ctrl-int/1/{command}" with the
 * token in an Active-Remote header. Plain HTTP on the home network, sent over a socket (no HTTP library).
 */
final class DacpClient {
    private static final String TAG = "TVMirror/remote";
    private static final String SERVICE_TYPE = "_dacp._tcp.";

    static final String PLAY_PAUSE = "playpause";
    static final String NEXT = "nextitem";
    static final String PREVIOUS = "previtem";

    private final NsdManager nsd;
    private final ExecutorService sender = Executors.newSingleThreadExecutor(r -> new Thread(r, "TVMirror-dacp"));
    private NsdManager.DiscoveryListener discovery;

    private volatile String dacpId, activeRemote;
    private volatile InetAddress host;
    private volatile int port;

    DacpClient(Context context) {
        nsd = (NsdManager) context.getSystemService(Context.NSD_SERVICE);
    }

    /** The sender of the current music. Starts looking for it on the network. */
    synchronized void setRemote(String id, String token) {
        if (id.equals(dacpId) && token.equals(activeRemote)) return;
        dacpId = id;
        activeRemote = token;
        host = null;
        startDiscovery();
    }

    /** The music ended: forget the sender. */
    synchronized void clear() {
        dacpId = activeRemote = null;
        host = null;
        stopDiscovery();
    }

    boolean ready() {
        return host != null && activeRemote != null;
    }

    void send(String command) {
        InetAddress h = host;
        int p = port;
        String token = activeRemote;
        if (h == null || token == null) {
            Log.i(TAG, "can't send " + command + ": the sender's remote control wasn't found on the network");
            return;
        }
        sender.execute(() -> {
            try (Socket s = new Socket()) {
                s.connect(new InetSocketAddress(h, p), 3000);
                s.setSoTimeout(3000);
                OutputStream out = s.getOutputStream();
                out.write(request(command, h.getHostAddress(), p, token).getBytes(StandardCharsets.US_ASCII));
                out.flush();
                InputStream in = s.getInputStream();
                byte[] buf = new byte[64];
                int n = in.read(buf);
                String status = n > 0 ? new String(buf, 0, n, StandardCharsets.US_ASCII).split("\r\n", 2)[0] : "?";
                Log.i(TAG, command + ": " + status);
            } catch (Exception e) {
                Log.w(TAG, command + " failed: " + e);
            }
        });
    }

    static String serviceName(String dacpId) {
        return "iTunes_Ctrl_" + dacpId;
    }

    static String request(String command, String host, int port, String activeRemote) {
        return "GET /ctrl-int/1/" + command + " HTTP/1.1\r\n"
                + "Host: " + host + ":" + port + "\r\n"
                + "Active-Remote: " + activeRemote + "\r\n"
                + "Connection: close\r\n\r\n";
    }

    // ---- finding the sender's DACP service -------------------------------------------------------------------

    private void startDiscovery() {
        if (discovery != null || nsd == null) return;
        discovery = new NsdManager.DiscoveryListener() {
            @Override
            public void onServiceFound(NsdServiceInfo info) {
                String id = dacpId;
                if (id != null && serviceName(id).equalsIgnoreCase(info.getServiceName())) resolve(info);
            }

            @Override public void onServiceLost(NsdServiceInfo info) {}
            @Override public void onDiscoveryStarted(String type) {}
            @Override public void onDiscoveryStopped(String type) {}

            @Override
            public void onStartDiscoveryFailed(String type, int error) {
                Log.w(TAG, "looking for the sender's remote control failed: " + error);
                synchronized (DacpClient.this) {
                    discovery = null;
                }
            }

            @Override public void onStopDiscoveryFailed(String type, int error) {}
        };
        try {
            nsd.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, discovery);
        } catch (RuntimeException e) {
            Log.w(TAG, "can't look for the sender's remote control", e);
            discovery = null;
        }
    }

    private void stopDiscovery() {
        if (discovery == null || nsd == null) return;
        try {
            nsd.stopServiceDiscovery(discovery);
        } catch (RuntimeException ignored) {
            // already stopped
        }
        discovery = null;
    }

    @SuppressWarnings("deprecation")   // resolveService: its replacement needs Android 14
    private void resolve(NsdServiceInfo info) {
        nsd.resolveService(info, new NsdManager.ResolveListener() {
            @Override
            public void onServiceResolved(NsdServiceInfo r) {
                host = r.getHost();
                port = r.getPort();
                Log.i(TAG, "found the sender's remote control");
                synchronized (DacpClient.this) {
                    stopDiscovery();
                }
            }

            @Override
            public void onResolveFailed(NsdServiceInfo r, int error) {
                Log.w(TAG, "couldn't reach the sender's remote control: " + error);
            }
        });
    }
}
