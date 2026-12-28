
import java.nio.ByteBuffer; import javax.net.ssl.*; import javax.net.ssl.SSLEngineResult.*;
import net.officefloor.server.ssl.*;
public class Eng { public static void main(String[] a) throws Exception {
  SSLEngine c = OfficeFloorDefaultSslContextSource.createClientSslContext(null).createSSLEngine(); c.setUseClientMode(true);
  SSLEngine s = OfficeFloorDefaultSslContextSource.createServerSslContext(null).createSSLEngine(); s.setUseClientMode(false);
  ByteBuffer c2s = ByteBuffer.allocate(70000), s2c = ByteBuffer.allocate(70000), app = ByteBuffer.allocate(70000), empty = ByteBuffer.allocate(0);
  c.beginHandshake(); s.beginHandshake();
  for (int i = 0; i < 50; i++) {
    for (SSLEngine e : new SSLEngine[] { c, s }) { Runnable t; while ((t = e.getDelegatedTask()) != null) t.run(); }
    if (c.getHandshakeStatus() == HandshakeStatus.NEED_WRAP) c.wrap(empty, c2s);
    if (s.getHandshakeStatus() == HandshakeStatus.NEED_WRAP) s.wrap(empty, s2c);
    c2s.flip(); if (c2s.hasRemaining()) s.unwrap(c2s, app); c2s.compact();
    s2c.flip(); if (s2c.hasRemaining()) c.unwrap(s2c, app); s2c.compact();
  }
  System.out.println("handshake c=" + c.getHandshakeStatus() + " s=" + s.getHandshakeStatus() + " proto=" + s.getSession().getProtocol() + " packetBufferSize=" + s.getSession().getPacketBufferSize() + " appBufferSize=" + s.getSession().getApplicationBufferSize());
  ByteBuffer dst = ByteBuffer.allocateDirect(8192);
  SSLEngineResult r = s.wrap(ByteBuffer.wrap(new byte[100]), dst);
  System.out.println("server wrap of 100 bytes into 8192-byte dst: " + r.getStatus() + " produced=" + r.bytesProduced());
  // client sends 100 bytes; server unwraps into 8192 dst
  c2s.clear(); c.wrap(ByteBuffer.wrap(new byte[100]), c2s); c2s.flip(); dst.clear();
  r = s.unwrap(c2s, dst); System.out.println("server unwrap of 100-byte record into 8192-byte dst: " + r.getStatus());
  c2s.clear(); c.wrap(ByteBuffer.wrap(new byte[12000]), c2s); c2s.flip(); dst.clear();
  r = s.unwrap(c2s, dst); System.out.println("server unwrap of 12000-byte record into 8192-byte dst: " + r.getStatus());
}}