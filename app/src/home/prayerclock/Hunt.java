package home.prayerclock;

import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;

/** A base station gives each camera a name such as live0 or live3, and many send only while something moves. This asks for all the
    likely names, over one connection, every few seconds, until one is there that no camera of ours uses yet. */
final class Hunt extends Thread {
  interface Found { void path(String url); void nothing(int rounds); }
  static final int NAMES = 12;
  private final String url, user, pass;
  private final Found out;
  private volatile boolean on = true;
  private final boolean[] no = new boolean[NAMES];

  Hunt(String url, String user, String pass, Found f) { super("hunt"); this.url = url; this.user = user; this.pass = pass; out = f; setDaemon(true); }
  void end() { on = false; interrupt(); }

  @Override public void run() {
    for (int round = 1; on; round++) {
      try { look(); out.nothing(round); } catch (InterruptedException e) { return; } catch (Exception e) { /* again soon */ }
      try { Thread.sleep(3500); } catch (InterruptedException e) { return; }
    }
  }

  private void look() throws Exception {
    URI u = new URI(url);
    String front = "rtsp://" + u.getHost() + (u.getPort() < 0 ? "" : ":" + u.getPort()) + "/live";
    Socket s = null;
    try {
      for (int i = 0; i < NAMES && on; i++) {
        if (no[i]) continue;
        if (s == null || s.isClosed()) { s = new Socket(); s.connect(new InetSocketAddress(u.getHost(), u.getPort() < 0 ? 554 : u.getPort()), 4000); s.setTcpNoDelay(true); s.setSoTimeout(300); }
        Socket c = s;
        boolean[] over = {false, false, false}; // finished, there, stop altogether
        Rtsp r = new Rtsp(front + i, user, pass, new Rtsp.Events() {
          public void send(byte[] d) {
            if (d.length > 6 && d[0] == 'S' && d[1] == 'E' && d[2] == 'T' && d[3] == 'U') { over[0] = over[1] = true; return; }
            try { c.getOutputStream().write(d); } catch (Exception e) { over[0] = true; try { c.close(); } catch (Exception x) { /* closed */ } }
          }
          public void playing() { }
          public void frame(Rtsp.Frame f) { }
          public void failed(Rtsp.Problem p) { over[0] = true; if (p == Rtsp.Problem.SIGN_IN) over[2] = true; }
        });
        r.start();
        byte[] b = new byte[8192];
        long until = System.nanoTime() + 3_000_000_000L;
        while (on && !over[0] && System.nanoTime() < until) {
          try { int n = c.getInputStream().read(b); if (n < 0) { c.close(); break; } r.take(b, n); } catch (SocketTimeoutException e) { /* a moment more */ }
        }
        if (over[2]) { no[i] = true; c.close(); continue; } // another camera with its own password: not to be tried again and again
        if (!over[0] && !c.isClosed()) c.close();
        if (over[1]) { c.close(); out.path(front + i); }
      }
    } finally { if (s != null) s.close(); }
  }
}
