/*
 * Copyright (c) 2026 Ronova
 * SftpServer.java is part of Gryphonis.
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package dev.ronova.gryphonis.ftp;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.math.BigInteger;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.ECParameterSpec;
import java.security.spec.ECPoint;
import java.security.spec.ECPublicKeySpec;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

import javax.crypto.Cipher;
import javax.crypto.KeyAgreement;
import javax.crypto.Mac;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * SFTP-сервер (SSH-2 + подсистема SFTP версии 3) без сторонних библиотек: только стандартная
 * криптография Java/Android. В отличие от FTP весь обмен (логин, пароль, имена и содержимое файлов)
 * шифруется.
 *
 * Поддерживается: обмен ключами ecdh-sha2-nistp256 (с защитой «strict KEX» от Terrapin и пересогласованием
 * ключей), ключ сервера ecdsa-sha2-nistp256, шифры aes128-ctr / aes256-ctr, MAC hmac-sha2-256 / hmac-sha2-512 /
 * hmac-sha1, вход по логину и паролю (password и keyboard-interactive). Корень сервера — [root],
 * выйти за его пределы нельзя.
 */
public final class SftpServer {

    public final AtomicLong bytesSent = new AtomicLong();
    public final AtomicLong bytesReceived = new AtomicLong();

    private static final String SERVER_ID = "SSH-2.0-GryphonisSFTP";
    private static final SecureRandom RNG = new SecureRandom();

    // --- сообщения SSH
    private static final int MSG_DISCONNECT = 1, MSG_IGNORE = 2, MSG_UNIMPLEMENTED = 3, MSG_DEBUG = 4;
    private static final int MSG_SERVICE_REQUEST = 5, MSG_SERVICE_ACCEPT = 6;
    private static final int MSG_KEXINIT = 20, MSG_NEWKEYS = 21, MSG_KEX_ECDH_INIT = 30, MSG_KEX_ECDH_REPLY = 31;
    private static final int MSG_USERAUTH_REQUEST = 50, MSG_USERAUTH_FAILURE = 51, MSG_USERAUTH_SUCCESS = 52;
    private static final int MSG_USERAUTH_INFO_REQUEST = 60, MSG_USERAUTH_INFO_RESPONSE = 61;
    private static final int MSG_GLOBAL_REQUEST = 80, MSG_REQUEST_FAILURE = 82;
    private static final int MSG_CHANNEL_OPEN = 90, MSG_CHANNEL_OPEN_CONFIRMATION = 91, MSG_CHANNEL_OPEN_FAILURE = 92;
    private static final int MSG_CHANNEL_WINDOW_ADJUST = 93, MSG_CHANNEL_DATA = 94, MSG_CHANNEL_EXTENDED_DATA = 95;
    private static final int MSG_CHANNEL_EOF = 96, MSG_CHANNEL_CLOSE = 97, MSG_CHANNEL_REQUEST = 98;
    private static final int MSG_CHANNEL_SUCCESS = 99, MSG_CHANNEL_FAILURE = 100;

    // --- SFTP v3
    private static final int FXP_INIT = 1, FXP_VERSION = 2, FXP_OPEN = 3, FXP_CLOSE = 4, FXP_READ = 5, FXP_WRITE = 6;
    private static final int FXP_LSTAT = 7, FXP_FSTAT = 8, FXP_SETSTAT = 9, FXP_FSETSTAT = 10, FXP_OPENDIR = 11;
    private static final int FXP_READDIR = 12, FXP_REMOVE = 13, FXP_MKDIR = 14, FXP_RMDIR = 15, FXP_REALPATH = 16;
    private static final int FXP_STAT = 17, FXP_RENAME = 18, FXP_READLINK = 19, FXP_SYMLINK = 20;
    private static final int FXP_STATUS = 101, FXP_HANDLE = 102, FXP_DATA = 103, FXP_NAME = 104, FXP_ATTRS = 105;
    private static final int FXP_EXTENDED = 200, FXP_EXTENDED_REPLY = 201;
    private static final int FX_OK = 0, FX_EOF = 1, FX_NO_SUCH_FILE = 2, FX_PERMISSION_DENIED = 3, FX_FAILURE = 4;
    private static final int FX_BAD_MESSAGE = 5, FX_OP_UNSUPPORTED = 8;

    private static final int LOCAL_WINDOW = 2 * 1024 * 1024;
    private static final int LOCAL_MAX_PACKET = 32768;
    private static final int MAX_PACKET = 262144;
    private static final int MAX_SFTP_PACKET = 1024 * 1024;
    private static final int MAX_CHANNELS = 16;
    private static final int MAX_CONNECTIONS = 12;

    private final File root;
    private final String rootCanonical;
    private final int port;
    private final byte[] userBytes;
    private final byte[] passBytes;
    private final boolean readOnly;
    private final File hostKeyFile;
    private final Consumer<String> log;
    private final IntConsumer onClients;

    private KeyPair hostKey;
    private byte[] hostKeyBlob;

    private ServerSocket server;
    private final ExecutorService pool = Executors.newCachedThreadPool();
    private final Set<Conn> conns = Collections.synchronizedSet(new HashSet<Conn>());
    private final Map<String, long[]> failures = new ConcurrentHashMap<String, long[]>();
    private volatile boolean running;

    public SftpServer(File root, int port, String username, String password, boolean readOnly, File hostKeyFile,
                      Consumer<String> log, IntConsumer onClients) {
        this.root = root;
        String rc;
        try {
            rc = root.getCanonicalPath();
        } catch (IOException e) {
            rc = root.getAbsolutePath();
        }
        this.rootCanonical = rc;
        this.port = port;
        this.userBytes = username.getBytes(StandardCharsets.UTF_8);
        this.passBytes = password.getBytes(StandardCharsets.UTF_8);
        this.readOnly = readOnly;
        this.hostKeyFile = hostKeyFile;
        this.log = log;
        this.onClients = onClients;
    }

    /** Отпечаток ключа сервера в том виде, как его показывает OpenSSH: SHA256:... */
    public String fingerprint() {
        try {
            byte[] h = MessageDigest.getInstance("SHA-256").digest(hostKeyBlob);
            return "SHA256:" + Base64.getEncoder().withoutPadding().encodeToString(h);
        } catch (Exception e) {
            return "";
        }
    }

    public void start() throws IOException {
        try {
            loadHostKey();
        } catch (GeneralSecurityException e) {
            throw new IOException("host key: " + e.getMessage(), e);
        }
        ServerSocket s = new ServerSocket();
        s.setReuseAddress(true);
        s.bind(new InetSocketAddress(port));
        server = s;
        running = true;
        pool.execute(new Runnable() {
            @Override
            public void run() {
                while (running) {
                    try {
                        Socket c = server.accept();
                        String ip = c.getInetAddress() != null ? c.getInetAddress().getHostAddress() : "?";
                        if (isBlocked(ip) || conns.size() >= MAX_CONNECTIONS) {
                            try {
                                c.close();
                            } catch (IOException ignored) {
                            }
                            continue;
                        }
                        Conn conn = new Conn(c, ip);
                        conns.add(conn);
                        onClients.accept(conns.size());
                        pool.execute(conn);
                    } catch (IOException e) {
                        if (!running) break;
                        try {
                            Thread.sleep(200);
                        } catch (InterruptedException ie) {
                            break;
                        }
                    }
                }
            }
        });
    }

    public void stop() {
        running = false;
        try {
            if (server != null) server.close();
        } catch (IOException ignored) {
        }
        List<Conn> copy;
        synchronized (conns) {
            copy = new ArrayList<Conn>(conns);
        }
        for (Conn c : copy) c.close();
        pool.shutdownNow();
    }

    // ------------------------------------------------------------------ ключ сервера

    private void loadHostKey() throws GeneralSecurityException, IOException {
        KeyFactory kf = KeyFactory.getInstance("EC");
        KeyPair kp = null;
        if (hostKeyFile != null && hostKeyFile.isFile()) {
            try {
                String[] lines = new String(Files.readAllBytes(hostKeyFile.toPath()), StandardCharsets.US_ASCII).split("\n");
                if (lines.length >= 3 && lines[0].trim().equals("GRYPHONIS-EC-P256")) {
                    PrivateKey priv = kf.generatePrivate(new PKCS8EncodedKeySpec(Base64.getDecoder().decode(lines[1].trim())));
                    PublicKey pub = kf.generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(lines[2].trim())));
                    kp = new KeyPair(pub, priv);
                }
            } catch (Exception ignored) {
                kp = null;
            }
        }
        if (kp == null) {
            KeyPairGenerator g = KeyPairGenerator.getInstance("EC");
            g.initialize(new ECGenParameterSpec("secp256r1"), RNG);
            kp = g.generateKeyPair();
            if (hostKeyFile != null) {
                try {
                    File parent = hostKeyFile.getParentFile();
                    if (parent != null) parent.mkdirs();
                    String text = "GRYPHONIS-EC-P256\n"
                            + Base64.getEncoder().encodeToString(kp.getPrivate().getEncoded()) + "\n"
                            + Base64.getEncoder().encodeToString(kp.getPublic().getEncoded()) + "\n";
                    File tmp = new File(hostKeyFile.getPath() + ".tmp");
                    Files.write(tmp.toPath(), text.getBytes(StandardCharsets.US_ASCII));
                    Files.move(tmp.toPath(), hostKeyFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
                } catch (IOException ignored) {
                    // не смогли сохранить — ключ будет жить до остановки сервера
                }
            }
        }
        hostKey = kp;
        hostKeyBlob = new W().str("ecdsa-sha2-nistp256").str("nistp256").str(encodePoint((ECPublicKey) kp.getPublic())).bytes();
    }

    // ------------------------------------------------------------------ защита от подбора пароля

    private boolean isBlocked(String ip) {
        long[] f = failures.get(ip);
        if (f == null) return false;
        long now = System.currentTimeMillis();
        if (now - f[1] > 10 * 60 * 1000L) {
            failures.remove(ip);
            return false;
        }
        return f[0] >= 10;
    }

    private void noteFailure(String ip) {
        long now = System.currentTimeMillis();
        long[] f = failures.get(ip);
        if (f == null || now - f[1] > 10 * 60 * 1000L) {
            failures.put(ip, new long[]{1, now});
        } else {
            f[0]++;
        }
    }

    // ------------------------------------------------------------------ вспомогательные кодировщики

    private static byte[] encodePoint(ECPublicKey k) {
        ECPoint w = k.getW();
        byte[] x = fixed32(w.getAffineX());
        byte[] y = fixed32(w.getAffineY());
        byte[] out = new byte[65];
        out[0] = 4;
        System.arraycopy(x, 0, out, 1, 32);
        System.arraycopy(y, 0, out, 33, 32);
        return out;
    }

    private static byte[] fixed32(BigInteger v) {
        byte[] b = v.toByteArray();
        byte[] out = new byte[32];
        if (b.length > 32) {
            System.arraycopy(b, b.length - 32, out, 0, 32);
        } else {
            System.arraycopy(b, 0, out, 32 - b.length, b.length);
        }
        return out;
    }

    private static final class W {
        private final ByteArrayOutputStream b = new ByteArrayOutputStream();

        W u8(int v) {
            b.write(v);
            return this;
        }

        W bool(boolean v) {
            b.write(v ? 1 : 0);
            return this;
        }

        W u32(long v) {
            b.write((int) (v >>> 24));
            b.write((int) (v >>> 16));
            b.write((int) (v >>> 8));
            b.write((int) v);
            return this;
        }

        W u64(long v) {
            u32(v >>> 32);
            u32(v & 0xFFFFFFFFL);
            return this;
        }

        W raw(byte[] d) {
            b.write(d, 0, d.length);
            return this;
        }

        W str(byte[] d) {
            u32(d.length);
            return raw(d);
        }

        W str(String s) {
            return str(s.getBytes(StandardCharsets.UTF_8));
        }

        W mpint(BigInteger v) {
            if (v.signum() == 0) return u32(0);
            return str(v.toByteArray());
        }

        byte[] bytes() {
            return b.toByteArray();
        }

        int size() {
            return b.size();
        }
    }

    private static final class R {
        private final byte[] d;
        private int p;

        R(byte[] d) {
            this.d = d;
        }

        int left() {
            return d.length - p;
        }

        private void need(int n) throws IOException {
            if (n < 0 || left() < n) throw new IOException("bad packet");
        }

        int u8() throws IOException {
            need(1);
            return d[p++] & 0xFF;
        }

        boolean bool() throws IOException {
            return u8() != 0;
        }

        long u32() throws IOException {
            need(4);
            long v = ((d[p] & 0xFFL) << 24) | ((d[p + 1] & 0xFFL) << 16) | ((d[p + 2] & 0xFFL) << 8) | (d[p + 3] & 0xFFL);
            p += 4;
            return v;
        }

        long u64() throws IOException {
            long hi = u32();
            long lo = u32();
            return (hi << 32) | lo;
        }

        void skip(int n) throws IOException {
            need(n);
            p += n;
        }

        byte[] str() throws IOException {
            long n = u32();
            if (n > left()) throw new IOException("bad packet");
            byte[] out = Arrays.copyOfRange(d, p, p + (int) n);
            p += (int) n;
            return out;
        }

        String string() throws IOException {
            return new String(str(), StandardCharsets.UTF_8);
        }

        byte[] rest() {
            byte[] out = Arrays.copyOfRange(d, p, d.length);
            p = d.length;
            return out;
        }
    }

    private static List<String> split(String list) {
        if (list.isEmpty()) return new ArrayList<String>();
        return new ArrayList<String>(Arrays.asList(list.split(",")));
    }

    private static String pick(List<String> client, List<String> serverSide) {
        for (String c : client) if (serverSide.contains(c)) return c;
        return null;
    }

    private static byte[] concat(byte[] a, byte[] b) {
        byte[] out = new byte[a.length + b.length];
        System.arraycopy(a, 0, out, 0, a.length);
        System.arraycopy(b, 0, out, a.length, b.length);
        return out;
    }

    // ------------------------------------------------------------------ одно подключение

    private static final List<String> KEX_ALGS = Arrays.asList("ecdh-sha2-nistp256");
    private static final List<String> HOSTKEY_ALGS = Arrays.asList("ecdsa-sha2-nistp256");
    private static final List<String> CIPHERS = Arrays.asList("aes128-ctr", "aes256-ctr");
    private static final List<String> MACS = Arrays.asList("hmac-sha2-256", "hmac-sha2-512", "hmac-sha1");

    private final class Conn implements Runnable {
        private final Socket sock;
        private final String peer;
        private InputStream in;
        private OutputStream out;

        private String clientId = "";
        private byte[] sessionId;
        private boolean strict;
        private boolean authed;
        private boolean kbdPending;
        private int authFails;
        private String authUser = "";

        private int recvSeq;
        private int sendSeq;
        private boolean rxEnc;
        private boolean txEnc;
        private Cipher encC;
        private Cipher decC;
        private Mac macOut;
        private Mac macIn;
        private int macOutLen;
        private int macInLen;

        private final Map<Integer, Channel> channels = new HashMap<Integer, Channel>();
        private int nextChannel = 0;
        private boolean inSftp;

        private final class Channel {
            int local;
            long remote;
            long remoteWindow;
            long remoteMax;
            long localWindow = LOCAL_WINDOW;
            boolean closeSent;
            boolean closeRecv;
            Sftp sftp;
            final ByteArrayOutputStream inBuf = new ByteArrayOutputStream();
        }


        Conn(Socket s, String peer) {
            this.sock = s;
            this.peer = peer;
        }

        void close() {
            try {
                sock.close();
            } catch (IOException ignored) {
            }
        }

        private void say(String s) {
            try {
                log.accept("[" + peer + "] " + s);
            } catch (Exception ignored) {
            }
        }

        @Override
        public void run() {
            try {
                sock.setTcpNoDelay(true);
                sock.setSoTimeout(120 * 1000);
                in = new BufferedInputStream(sock.getInputStream(), 65536);
                out = new BufferedOutputStream(sock.getOutputStream(), 65536);
                say("connected (SFTP)");
                handshake();
                while (true) {
                    byte[] p = readPacket();
                    dispatch(p);
                }
            } catch (Exception e) {
                // обрыв, таймаут или остановка сервера
            } finally {
                for (Channel ch : channels.values()) {
                    if (ch.sftp != null) ch.sftp.closeAll();
                }
                channels.clear();
                close();
                conns.remove(this);
                onClients.accept(conns.size());
                say("disconnected");
            }
        }

        // ---------------- версия и обмен ключами

        private void handshake() throws Exception {
            out.write((SERVER_ID + "\r\n").getBytes(StandardCharsets.US_ASCII));
            out.flush();
            String line;
            int guard = 0;
            while (true) {
                line = readLine();
                if (line.startsWith("SSH-")) break;
                if (++guard > 20) throw new IOException("no ident");
            }
            if (!(line.startsWith("SSH-2.0-") || line.startsWith("SSH-1.99-"))) throw new IOException("bad version");
            clientId = line;

            byte[] serverInit = buildKexInit(true);
            writePacket(serverInit);
            byte[] first = readPacket();
            while (first.length > 0 && (first[0] & 0xFF) != MSG_KEXINIT) {
                int t = first[0] & 0xFF;
                if (t == MSG_IGNORE || t == MSG_DEBUG) {
                    first = readPacket();
                } else {
                    throw new IOException("kexinit expected");
                }
            }
            kex(serverInit, first, true);
        }

        private String readLine() throws IOException {
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            while (true) {
                int c = in.read();
                if (c < 0) throw new IOException("eof");
                if (c == '\n') break;
                if (c != '\r') b.write(c);
                if (b.size() > 255) throw new IOException("line too long");
            }
            return new String(b.toByteArray(), StandardCharsets.ISO_8859_1);
        }

        private byte[] buildKexInit(boolean initial) {
            W w = new W().u8(MSG_KEXINIT);
            byte[] cookie = new byte[16];
            RNG.nextBytes(cookie);
            w.raw(cookie);
            String kexList = initial ? "ecdh-sha2-nistp256,kex-strict-s-v00@openssh.com" : "ecdh-sha2-nistp256";
            w.str(kexList);
            w.str(join(HOSTKEY_ALGS));
            w.str(join(CIPHERS)).str(join(CIPHERS));
            w.str(join(MACS)).str(join(MACS));
            w.str("none").str("none");
            w.str("").str("");
            w.bool(false);
            w.u32(0);
            return w.bytes();
        }

        private String join(List<String> l) {
            StringBuilder sb = new StringBuilder();
            for (String s : l) {
                if (sb.length() > 0) sb.append(',');
                sb.append(s);
            }
            return sb.toString();
        }

        private void kex(byte[] serverInit, byte[] clientInit, boolean initial) throws Exception {
            R r = new R(clientInit);
            r.u8();
            r.skip(16);
            List<String> cKex = split(r.string());
            List<String> cHost = split(r.string());
            List<String> cEncC2S = split(r.string());
            List<String> cEncS2C = split(r.string());
            List<String> cMacC2S = split(r.string());
            List<String> cMacS2C = split(r.string());
            List<String> cCompC2S = split(r.string());
            List<String> cCompS2C = split(r.string());
            r.string();
            r.string();
            boolean guessFollows = r.bool();

            if (initial && cKex.contains("kex-strict-c-v00@openssh.com")) strict = true;

            String kexAlg = pick(cKex, KEX_ALGS);
            String hostAlg = pick(cHost, HOSTKEY_ALGS);
            String encC2S = pick(cEncC2S, CIPHERS);
            String encS2C = pick(cEncS2C, CIPHERS);
            String macC2S = pick(cMacC2S, MACS);
            String macS2C = pick(cMacS2C, MACS);
            String compC2S = pick(cCompC2S, Arrays.asList("none"));
            String compS2C = pick(cCompS2C, Arrays.asList("none"));
            if (kexAlg == null || hostAlg == null || encC2S == null || encS2C == null || macC2S == null
                    || macS2C == null || compC2S == null || compS2C == null) {
                say("no common algorithms");
                disconnect(3, "no matching algorithms");
                throw new IOException("negotiation failed");
            }
            if (guessFollows && !(cKex.get(0).equals(kexAlg) && cHost.get(0).equals(hostAlg))) {
                readPacket(); // неверная догадка клиента: пакет игнорируем
            }

            byte[] m = readPacket();
            if (m.length == 0 || (m[0] & 0xFF) != MSG_KEX_ECDH_INIT) throw new IOException("kex init expected");
            R mr = new R(m);
            mr.u8();
            byte[] qc = mr.str();
            if (qc.length != 65 || qc[0] != 4) throw new IOException("bad client key");

            KeyPairGenerator g = KeyPairGenerator.getInstance("EC");
            g.initialize(new ECGenParameterSpec("secp256r1"), RNG);
            KeyPair eph = g.generateKeyPair();
            ECParameterSpec params = ((ECPublicKey) eph.getPublic()).getParams();
            BigInteger x = new BigInteger(1, Arrays.copyOfRange(qc, 1, 33));
            BigInteger y = new BigInteger(1, Arrays.copyOfRange(qc, 33, 65));
            PublicKey clientPub = KeyFactory.getInstance("EC").generatePublic(new ECPublicKeySpec(new ECPoint(x, y), params));
            KeyAgreement ka = KeyAgreement.getInstance("ECDH");
            ka.init(eph.getPrivate());
            ka.doPhase(clientPub, true);
            BigInteger k = new BigInteger(1, ka.generateSecret());
            byte[] qs = encodePoint((ECPublicKey) eph.getPublic());

            byte[] vc = clientId.getBytes(StandardCharsets.ISO_8859_1);
            byte[] vs = SERVER_ID.getBytes(StandardCharsets.ISO_8859_1);
            byte[] hashInput = new W().str(vc).str(vs).str(clientInit).str(serverInit).str(hostKeyBlob).str(qc).str(qs).mpint(k).bytes();
            MessageDigest sha = MessageDigest.getInstance("SHA-256");
            byte[] h = sha.digest(hashInput);
            if (sessionId == null) sessionId = h;

            Signature sig = Signature.getInstance("SHA256withECDSA");
            sig.initSign(hostKey.getPrivate());
            sig.update(h);
            byte[] sigBlob = ecdsaToSsh(sig.sign());
            byte[] sigField = new W().str("ecdsa-sha2-nistp256").str(sigBlob).bytes();

            writePacket(new W().u8(MSG_KEX_ECDH_REPLY).str(hostKeyBlob).str(qs).str(sigField).bytes());
            writePacket(new byte[]{(byte) MSG_NEWKEYS});
            // ключи для исходящего направления включаем сразу после своего NEWKEYS
            byte[] kEnc = new W().mpint(k).bytes();
            int keyLenS2C = encS2C.equals("aes256-ctr") ? 32 : 16;
            int keyLenC2S = encC2S.equals("aes256-ctr") ? 32 : 16;
            int macLenS2C = macLen(macS2C);
            int macLenC2S = macLen(macC2S);
            byte[] ivC2S = derive(kEnc, h, 'A', 16);
            byte[] ivS2C = derive(kEnc, h, 'B', 16);
            byte[] keyC2S = derive(kEnc, h, 'C', keyLenC2S);
            byte[] keyS2C = derive(kEnc, h, 'D', keyLenS2C);
            byte[] macKeyC2S = derive(kEnc, h, 'E', macLenC2S);
            byte[] macKeyS2C = derive(kEnc, h, 'F', macLenS2C);

            Cipher enc = Cipher.getInstance("AES/CTR/NoPadding");
            enc.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(keyS2C, "AES"), new IvParameterSpec(ivS2C));
            Mac mo = newMac(macS2C, macKeyS2C);
            encC = enc;
            macOut = mo;
            macOutLen = macLenS2C;
            txEnc = true;
            if (strict) sendSeq = 0;

            byte[] nk = readPacket();
            if (nk.length == 0 || (nk[0] & 0xFF) != MSG_NEWKEYS) throw new IOException("newkeys expected");
            Cipher dec = Cipher.getInstance("AES/CTR/NoPadding");
            dec.init(Cipher.DECRYPT_MODE, new SecretKeySpec(keyC2S, "AES"), new IvParameterSpec(ivC2S));
            decC = dec;
            macIn = newMac(macC2S, macKeyC2S);
            macInLen = macLenC2S;
            rxEnc = true;
            if (strict) recvSeq = 0;
        }

        private int macLen(String name) {
            if (name.equals("hmac-sha2-512")) return 64;
            if (name.equals("hmac-sha1")) return 20;
            return 32;
        }

        private Mac newMac(String name, byte[] key) throws GeneralSecurityException {
            String alg = name.equals("hmac-sha2-512") ? "HmacSHA512" : name.equals("hmac-sha1") ? "HmacSHA1" : "HmacSHA256";
            Mac m = Mac.getInstance(alg);
            m.init(new SecretKeySpec(key, alg));
            return m;
        }

        private byte[] derive(byte[] kEnc, byte[] h, char letter, int need) throws GeneralSecurityException {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            md.update(kEnc);
            md.update(h);
            md.update((byte) letter);
            md.update(sessionId);
            byte[] outBytes = md.digest();
            while (outBytes.length < need) {
                md.update(kEnc);
                md.update(h);
                md.update(outBytes);
                outBytes = concat(outBytes, md.digest());
            }
            return Arrays.copyOf(outBytes, need);
        }

        /** DER (SEQUENCE { INTEGER r, INTEGER s }) -> mpint r || mpint s */
        private byte[] ecdsaToSsh(byte[] der) throws IOException {
            int p = 0;
            if ((der[p++] & 0xFF) != 0x30) throw new IOException("bad signature");
            int len = der[p++] & 0xFF;
            if (len == 0x81) p++;
            else if (len == 0x82) p += 2;
            if ((der[p++] & 0xFF) != 0x02) throw new IOException("bad signature");
            int rl = der[p++] & 0xFF;
            BigInteger r = new BigInteger(1, Arrays.copyOfRange(der, p, p + rl));
            p += rl;
            if ((der[p++] & 0xFF) != 0x02) throw new IOException("bad signature");
            int sl = der[p++] & 0xFF;
            BigInteger s = new BigInteger(1, Arrays.copyOfRange(der, p, p + sl));
            return new W().mpint(r).mpint(s).bytes();
        }

        // ---------------- пакеты

        private byte[] readFully(int n) throws IOException {
            byte[] b = new byte[n];
            int off = 0;
            while (off < n) {
                int r = in.read(b, off, n - off);
                if (r < 0) throw new IOException("eof");
                off += r;
            }
            return b;
        }

        private byte[] readPacket() throws IOException {
            int block = rxEnc ? 16 : 8;
            byte[] first = readFully(block);
            if (rxEnc) first = decC.update(first);
            long len = ((first[0] & 0xFFL) << 24) | ((first[1] & 0xFFL) << 16) | ((first[2] & 0xFFL) << 8) | (first[3] & 0xFFL);
            if (len < 12 || len > MAX_PACKET || (len + 4) % block != 0) throw new IOException("bad packet length");
            int restLen = (int) len + 4 - block;
            byte[] packet = new byte[(int) len + 4];
            System.arraycopy(first, 0, packet, 0, block);
            if (restLen > 0) {
                byte[] rest = readFully(restLen);
                if (rxEnc) rest = decC.update(rest);
                System.arraycopy(rest, 0, packet, block, restLen);
            }
            if (rxEnc) {
                byte[] mac = readFully(macInLen);
                macIn.update(new byte[]{(byte) (recvSeq >>> 24), (byte) (recvSeq >>> 16), (byte) (recvSeq >>> 8), (byte) recvSeq});
                macIn.update(packet);
                byte[] expect = macIn.doFinal();
                if (!MessageDigest.isEqual(expect, mac)) throw new IOException("bad mac");
            }
            recvSeq++;
            int pad = packet[4] & 0xFF;
            int payloadLen = (int) len - 1 - pad;
            if (payloadLen < 1 || pad < 4) throw new IOException("bad padding");
            return Arrays.copyOfRange(packet, 5, 5 + payloadLen);
        }

        private synchronized void writePacket(byte[] payload) throws IOException {
            int block = txEnc ? 16 : 8;
            int pad = block - ((5 + payload.length) % block);
            if (pad < 4) pad += block;
            int len = 1 + payload.length + pad;
            byte[] p = new byte[4 + len];
            p[0] = (byte) (len >>> 24);
            p[1] = (byte) (len >>> 16);
            p[2] = (byte) (len >>> 8);
            p[3] = (byte) len;
            p[4] = (byte) pad;
            System.arraycopy(payload, 0, p, 5, payload.length);
            byte[] padding = new byte[pad];
            RNG.nextBytes(padding);
            System.arraycopy(padding, 0, p, 5 + payload.length, pad);
            if (txEnc) {
                macOut.update(new byte[]{(byte) (sendSeq >>> 24), (byte) (sendSeq >>> 16), (byte) (sendSeq >>> 8), (byte) sendSeq});
                macOut.update(p);
                byte[] mac = macOut.doFinal();
                out.write(encC.update(p));
                out.write(mac);
            } else {
                out.write(p);
            }
            out.flush();
            sendSeq++;
        }

        private void disconnect(int code, String text) {
            try {
                writePacket(new W().u8(MSG_DISCONNECT).u32(code).str(text).str("en").bytes());
            } catch (IOException ignored) {
            }
        }

        // ---------------- разбор сообщений

        private void dispatch(byte[] p) throws Exception {
            int type = p[0] & 0xFF;
            R r = new R(p);
            r.u8();
            switch (type) {
                case MSG_IGNORE:
                case MSG_DEBUG:
                    return;
                case MSG_UNIMPLEMENTED:
                    return;
                case MSG_DISCONNECT:
                    throw new IOException("client disconnected");
                case MSG_KEXINIT: {
                    byte[] serverInit = buildKexInit(false);
                    writePacket(serverInit);
                    kex(serverInit, p, false);
                    return;
                }
                case MSG_SERVICE_REQUEST: {
                    String name = r.string();
                    if (name.equals("ssh-userauth")) {
                        writePacket(new W().u8(MSG_SERVICE_ACCEPT).str(name).bytes());
                    } else {
                        disconnect(7, "service not available");
                        throw new IOException("bad service");
                    }
                    return;
                }
                case MSG_USERAUTH_REQUEST:
                    handleAuth(r);
                    return;
                case MSG_USERAUTH_INFO_RESPONSE:
                    handleKbdResponse(r);
                    return;
                default:
                    break;
            }
            if (!authed) {
                if (type >= 80) {
                    disconnect(2, "not authenticated");
                    throw new IOException("not authenticated");
                }
                sendUnimplemented();
                return;
            }
            switch (type) {
                case MSG_GLOBAL_REQUEST: {
                    r.string();
                    boolean want = r.bool();
                    if (want) writePacket(new byte[]{(byte) MSG_REQUEST_FAILURE});
                    return;
                }
                case MSG_CHANNEL_OPEN:
                    handleChannelOpen(r);
                    return;
                case MSG_CHANNEL_REQUEST:
                    handleChannelRequest(r);
                    return;
                case MSG_CHANNEL_DATA:
                    handleChannelData(r);
                    return;
                case MSG_CHANNEL_EXTENDED_DATA:
                    return;
                case MSG_CHANNEL_WINDOW_ADJUST: {
                    Channel ch = channels.get((int) r.u32());
                    if (ch != null) ch.remoteWindow += r.u32();
                    return;
                }
                case MSG_CHANNEL_EOF: {
                    Channel ch = channels.get((int) r.u32());
                    if (ch != null) closeChannel(ch);
                    return;
                }
                case MSG_CHANNEL_CLOSE: {
                    Channel ch = channels.get((int) r.u32());
                    if (ch != null) {
                        ch.closeRecv = true;
                        closeChannel(ch);
                        if (ch.sftp != null) ch.sftp.closeAll();
                        channels.remove(ch.local);
                    }
                    return;
                }
                default:
                    sendUnimplemented();
            }
        }

        private void sendUnimplemented() throws IOException {
            writePacket(new W().u8(MSG_UNIMPLEMENTED).u32((recvSeq - 1) & 0xFFFFFFFFL).bytes());
        }

        // ---------------- вход

        private void authFail() throws IOException {
            authFails++;
            noteFailure(peer);
            say("login failed" + (authUser.isEmpty() ? "" : " (" + authUser + ")"));
            try {
                Thread.sleep(700);
            } catch (InterruptedException ignored) {
            }
            writePacket(new W().u8(MSG_USERAUTH_FAILURE).str("password,keyboard-interactive").bool(false).bytes());
            if (authFails >= 6) {
                disconnect(14, "too many authentication failures");
                throw new IOException("too many failures");
            }
        }

        private boolean check(String user, byte[] pass) {
            boolean u = MessageDigest.isEqual(user.getBytes(StandardCharsets.UTF_8), userBytes);
            boolean pw = MessageDigest.isEqual(pass, passBytes);
            return u & pw;
        }

        private void authOk() throws IOException {
            authed = true;
            failures.remove(peer);
            try {
                sock.setSoTimeout(15 * 60 * 1000);
                sock.setKeepAlive(true);
            } catch (IOException ignored) {
            }
            say("login ok (" + authUser + ")");
            writePacket(new byte[]{(byte) MSG_USERAUTH_SUCCESS});
        }

        private void handleAuth(R r) throws IOException {
            if (authed) {
                return;
            }
            kbdPending = false;
            String user = r.string();
            String service = r.string();
            String method = r.string();
            authUser = user;
            if (!service.equals("ssh-connection")) {
                authFail();
                return;
            }
            if (method.equals("password")) {
                boolean change = r.bool();
                byte[] pw = r.str();
                if (!change && check(user, pw)) authOk();
                else authFail();
            } else if (method.equals("keyboard-interactive")) {
                kbdPending = true;
                writePacket(new W().u8(MSG_USERAUTH_INFO_REQUEST).str("").str("").str("").u32(1).str("Password: ").bool(false).bytes());
            } else if (method.equals("none")) {
                // клиент просто спрашивает, какие способы входа есть — это не считаем неудачей
                writePacket(new W().u8(MSG_USERAUTH_FAILURE).str("password,keyboard-interactive").bool(false).bytes());
            } else {
                writePacket(new W().u8(MSG_USERAUTH_FAILURE).str("password,keyboard-interactive").bool(false).bytes());
            }
        }

        private void handleKbdResponse(R r) throws IOException {
            if (!kbdPending || authed) return;
            kbdPending = false;
            long n = r.u32();
            byte[] pw = n >= 1 ? r.str() : new byte[0];
            if (n == 1 && check(authUser, pw)) authOk();
            else authFail();
        }

        // ---------------- каналы

        private void handleChannelOpen(R r) throws IOException {
            String type = r.string();
            long remote = r.u32();
            long window = r.u32();
            long max = r.u32();
            if (!type.equals("session") || channels.size() >= MAX_CHANNELS) {
                writePacket(new W().u8(MSG_CHANNEL_OPEN_FAILURE).u32(remote).u32(type.equals("session") ? 4 : 3).str("not allowed").str("en").bytes());
                return;
            }
            Channel ch = new Channel();
            ch.local = nextChannel++;
            ch.remote = remote;
            ch.remoteWindow = window;
            ch.remoteMax = Math.max(512, Math.min(max, 262144));
            channels.put(ch.local, ch);
            writePacket(new W().u8(MSG_CHANNEL_OPEN_CONFIRMATION).u32(remote).u32(ch.local).u32(LOCAL_WINDOW).u32(LOCAL_MAX_PACKET).bytes());
        }

        private void handleChannelRequest(R r) throws IOException {
            Channel ch = channels.get((int) r.u32());
            String type = r.string();
            boolean want = r.bool();
            if (ch == null) return;
            boolean ok = false;
            if (type.equals("subsystem")) {
                String name = r.string();
                if (name.equals("sftp") && ch.sftp == null) {
                    ch.sftp = new Sftp(ch);
                    ok = true;
                    say("SFTP session started");
                }
            }
            if (want) {
                writePacket(new W().u8(ok ? MSG_CHANNEL_SUCCESS : MSG_CHANNEL_FAILURE).u32(ch.remote).bytes());
            }
        }

        private void handleChannelData(R r) throws Exception {
            Channel ch = channels.get((int) r.u32());
            byte[] data = r.str();
            if (ch == null) return;
            ch.localWindow -= data.length;
            if (ch.localWindow < LOCAL_WINDOW / 2) {
                long add = LOCAL_WINDOW - ch.localWindow;
                writePacket(new W().u8(MSG_CHANNEL_WINDOW_ADJUST).u32(ch.remote).u32(add).bytes());
                ch.localWindow += add;
            }
            if (ch.sftp == null) return;
            ch.inBuf.write(data, 0, data.length);
            if (!inSftp) pumpSftp(ch);
        }

        private void pumpSftp(Channel ch) throws Exception {
            inSftp = true;
            try {
                while (true) {
                    byte[] buf = ch.inBuf.toByteArray();
                    if (buf.length < 4) return;
                    long len = ((buf[0] & 0xFFL) << 24) | ((buf[1] & 0xFFL) << 16) | ((buf[2] & 0xFFL) << 8) | (buf[3] & 0xFFL);
                    if (len > MAX_SFTP_PACKET || len < 1) throw new IOException("bad sftp packet");
                    if (buf.length < 4 + len) return;
                    byte[] pkt = Arrays.copyOfRange(buf, 4, 4 + (int) len);
                    ch.inBuf.reset();
                    ch.inBuf.write(buf, 4 + (int) len, buf.length - 4 - (int) len);
                    ch.sftp.process(pkt);
                }
            } finally {
                inSftp = false;
            }
        }

        private void closeChannel(Channel ch) throws IOException {
            if (!ch.closeSent) {
                ch.closeSent = true;
                writePacket(new W().u8(MSG_CHANNEL_CLOSE).u32(ch.remote).bytes());
            }
            if (ch.closeRecv) channels.remove(ch.local);
        }

        /** Отправляет данные в канал с учётом окна клиента; пока окно закрыто — обрабатывает входящие пакеты. */
        private void sendChannel(Channel ch, byte[] data) throws Exception {
            int off = 0;
            while (off < data.length) {
                if (ch.closeRecv || ch.closeSent) throw new IOException("channel closed");
                long chunk = Math.min(Math.min(data.length - off, ch.remoteMax), ch.remoteWindow);
                if (chunk <= 0) {
                    dispatch(readPacket());
                    continue;
                }
                writePacket(new W().u8(MSG_CHANNEL_DATA).u32(ch.remote).u32(chunk).raw(Arrays.copyOfRange(data, off, off + (int) chunk)).bytes());
                ch.remoteWindow -= chunk;
                off += (int) chunk;
            }
        }

        // ---------------- SFTP

        private final class SftpErr extends Exception {
            final int code;

            SftpErr(int code, String msg) {
                super(msg);
                this.code = code;
            }
        }

        private final class FileH {
            File file;
            RandomAccessFile raf;
            boolean append;
            boolean writable;
        }

        private final class DirH {
            List<String> names;
            File dir;
            int pos;
        }

        private final class Sftp {
            private final Channel ch;
            private final Map<String, Object> handles = new HashMap<String, Object>();
            private int nextHandle = 1;

            Sftp(Channel ch) {
                this.ch = ch;
            }

            void closeAll() {
                for (Object o : handles.values()) {
                    if (o instanceof FileH) {
                        try {
                            ((FileH) o).raf.close();
                        } catch (IOException ignored) {
                        }
                    }
                }
                handles.clear();
            }

            private void reply(byte[] body) throws Exception {
                byte[] framed = new W().u32(body.length).raw(body).bytes();
                sendChannel(ch, framed);
            }

            private void status(long id, int code, String msg) throws Exception {
                reply(new W().u8(FXP_STATUS).u32(id).u32(code).str(msg).str("en").bytes());
            }

            void process(byte[] pkt) throws Exception {
                R r = new R(pkt);
                int type = r.u8();
                if (type == FXP_INIT) {
                    W w = new W().u8(FXP_VERSION).u32(3);
                    w.str("posix-rename@openssh.com").str("1");
                    w.str("statvfs@openssh.com").str("2");
                    w.str("fsync@openssh.com").str("1");
                    reply(w.bytes());
                    return;
                }
                long id = r.u32();
                try {
                    handle(type, id, r);
                } catch (SftpErr e) {
                    status(id, e.code, e.getMessage() == null ? "error" : e.getMessage());
                } catch (IOException e) {
                    if (e.getMessage() != null && (e.getMessage().equals("bad packet") || e.getMessage().equals("channel closed"))) {
                        if (e.getMessage().equals("channel closed")) throw e;
                        status(id, FX_BAD_MESSAGE, "bad message");
                    } else {
                        status(id, FX_FAILURE, String.valueOf(e.getMessage()));
                    }
                } catch (SecurityException e) {
                    status(id, FX_PERMISSION_DENIED, "permission denied");
                }
            }

            private void denyIfReadOnly() throws SftpErr {
                if (readOnly) throw new SftpErr(FX_PERMISSION_DENIED, "read-only server");
            }

            private String vpath(String arg) {
                ArrayList<String> parts = new ArrayList<String>();
                for (String s : arg.split("/")) {
                    if (s.isEmpty() || s.equals(".")) continue;
                    if (s.equals("..")) {
                        if (!parts.isEmpty()) parts.remove(parts.size() - 1);
                    } else {
                        parts.add(s);
                    }
                }
                StringBuilder sb = new StringBuilder();
                for (String s : parts) sb.append('/').append(s);
                return sb.length() == 0 ? "/" : sb.toString();
            }

            private File resolve(String arg) throws SftpErr {
                String v = vpath(arg);
                File f = v.equals("/") ? root : new File(root, v.substring(1));
                try {
                    String c = f.getCanonicalPath();
                    if (!(c.equals(rootCanonical) || c.startsWith(rootCanonical + File.separator))) {
                        throw new SftpErr(FX_PERMISSION_DENIED, "outside of root");
                    }
                } catch (IOException e) {
                    throw new SftpErr(FX_FAILURE, "bad path");
                }
                return f;
            }

            private String newHandle(Object o) {
                String id = Integer.toString(nextHandle++);
                handles.put(id, o);
                return id;
            }

            private Object handleOf(R r) throws Exception {
                String h = new String(r.str(), StandardCharsets.US_ASCII);
                Object o = handles.get(h);
                if (o == null) throw new SftpErr(FX_FAILURE, "invalid handle");
                return o;
            }

            private void handle(int type, long id, R r) throws Exception {
                switch (type) {
                    case FXP_OPEN:
                        open(id, r);
                        return;
                    case FXP_CLOSE: {
                        String h = new String(r.str(), StandardCharsets.US_ASCII);
                        Object o = handles.remove(h);
                        if (o == null) throw new SftpErr(FX_FAILURE, "invalid handle");
                        if (o instanceof FileH) ((FileH) o).raf.close();
                        status(id, FX_OK, "OK");
                        return;
                    }
                    case FXP_READ: {
                        Object o = handleOf(r);
                        long off = r.u64();
                        long len = r.u32();
                        if (!(o instanceof FileH)) throw new SftpErr(FX_FAILURE, "not a file");
                        FileH fh = (FileH) o;
                        int want = (int) Math.min(len, MAX_PACKET);
                        byte[] buf = new byte[want];
                        int got = 0;
                        fh.raf.seek(off);
                        while (got < want) {
                            int n = fh.raf.read(buf, got, want - got);
                            if (n < 0) break;
                            got += n;
                        }
                        if (got == 0) {
                            status(id, FX_EOF, "EOF");
                        } else {
                            bytesSent.addAndGet(got);
                            reply(new W().u8(FXP_DATA).u32(id).str(got == want ? buf : Arrays.copyOf(buf, got)).bytes());
                        }
                        return;
                    }
                    case FXP_WRITE: {
                        Object o = handleOf(r);
                        long off = r.u64();
                        byte[] data = r.str();
                        if (!(o instanceof FileH)) throw new SftpErr(FX_FAILURE, "not a file");
                        FileH fh = (FileH) o;
                        if (!fh.writable) throw new SftpErr(FX_PERMISSION_DENIED, "opened read-only");
                        fh.raf.seek(fh.append ? fh.raf.length() : off);
                        fh.raf.write(data);
                        bytesReceived.addAndGet(data.length);
                        status(id, FX_OK, "OK");
                        return;
                    }
                    case FXP_LSTAT:
                    case FXP_STAT: {
                        File f = resolve(r.string());
                        if (!f.exists()) throw new SftpErr(FX_NO_SUCH_FILE, "no such file");
                        reply(new W().u8(FXP_ATTRS).u32(id).raw(attrs(f)).bytes());
                        return;
                    }
                    case FXP_FSTAT: {
                        Object o = handleOf(r);
                        File f = o instanceof DirH ? ((DirH) o).dir : ((FileH) o).file;
                        reply(new W().u8(FXP_ATTRS).u32(id).raw(attrs(f)).bytes());
                        return;
                    }
                    case FXP_SETSTAT: {
                        denyIfReadOnly();
                        File f = resolve(r.string());
                        if (!f.exists()) throw new SftpErr(FX_NO_SUCH_FILE, "no such file");
                        applyAttrs(f, null, r);
                        status(id, FX_OK, "OK");
                        return;
                    }
                    case FXP_FSETSTAT: {
                        denyIfReadOnly();
                        Object o = handleOf(r);
                        if (o instanceof FileH) applyAttrs(null, (FileH) o, r);
                        status(id, FX_OK, "OK");
                        return;
                    }
                    case FXP_OPENDIR: {
                        File f = resolve(r.string());
                        if (!f.exists()) throw new SftpErr(FX_NO_SUCH_FILE, "no such directory");
                        if (!f.isDirectory()) throw new SftpErr(FX_FAILURE, "not a directory");
                        String[] list = f.list();
                        if (list == null) throw new SftpErr(FX_PERMISSION_DENIED, "cannot list");
                        Arrays.sort(list, String.CASE_INSENSITIVE_ORDER);
                        DirH d = new DirH();
                        d.dir = f;
                        d.names = new ArrayList<String>();
                        d.names.add(".");
                        d.names.add("..");
                        d.names.addAll(Arrays.asList(list));
                        reply(new W().u8(FXP_HANDLE).u32(id).str(newHandle(d)).bytes());
                        return;
                    }
                    case FXP_READDIR:
                        readdir(id, r);
                        return;
                    case FXP_REMOVE: {
                        denyIfReadOnly();
                        File f = resolve(r.string());
                        if (!f.exists()) throw new SftpErr(FX_NO_SUCH_FILE, "no such file");
                        if (f.isDirectory()) throw new SftpErr(FX_FAILURE, "is a directory");
                        if (!f.delete()) throw new SftpErr(FX_FAILURE, "cannot delete");
                        say("delete " + vpath(pathOf(f)));
                        status(id, FX_OK, "OK");
                        return;
                    }
                    case FXP_MKDIR: {
                        denyIfReadOnly();
                        File f = resolve(r.string());
                        if (f.exists()) throw new SftpErr(FX_FAILURE, "already exists");
                        File parent = f.getParentFile();
                        if (parent != null && !parent.isDirectory()) throw new SftpErr(FX_NO_SUCH_FILE, "no such directory");
                        if (!f.mkdir()) throw new SftpErr(FX_FAILURE, "cannot create directory");
                        status(id, FX_OK, "OK");
                        return;
                    }
                    case FXP_RMDIR: {
                        denyIfReadOnly();
                        File f = resolve(r.string());
                        if (!f.exists()) throw new SftpErr(FX_NO_SUCH_FILE, "no such directory");
                        if (!f.isDirectory()) throw new SftpErr(FX_FAILURE, "not a directory");
                        String[] kids = f.list();
                        if (kids != null && kids.length > 0) throw new SftpErr(FX_FAILURE, "directory not empty");
                        if (f.equals(root)) throw new SftpErr(FX_PERMISSION_DENIED, "cannot remove root");
                        if (!f.delete()) throw new SftpErr(FX_FAILURE, "cannot remove directory");
                        status(id, FX_OK, "OK");
                        return;
                    }
                    case FXP_REALPATH: {
                        String v = vpath(r.string());
                        W w = new W().u8(FXP_NAME).u32(id).u32(1).str(v).str(v).u32(0);
                        reply(w.bytes());
                        return;
                    }
                    case FXP_RENAME: {
                        denyIfReadOnly();
                        rename(id, r.string(), r.string(), false);
                        return;
                    }
                    case FXP_READLINK:
                    case FXP_SYMLINK:
                        throw new SftpErr(FX_OP_UNSUPPORTED, "symbolic links are not supported");
                    case FXP_EXTENDED: {
                        String name = r.string();
                        if (name.equals("posix-rename@openssh.com")) {
                            denyIfReadOnly();
                            rename(id, r.string(), r.string(), true);
                        } else if (name.equals("statvfs@openssh.com")) {
                            resolve(r.string());
                            long total = root.getTotalSpace();
                            long free = root.getFreeSpace();
                            long usable = root.getUsableSpace();
                            long bs = 4096;
                            W w = new W().u8(FXP_EXTENDED_REPLY).u32(id);
                            w.u64(bs).u64(bs).u64(total / bs).u64(free / bs).u64(usable / bs);
                            w.u64(0).u64(0).u64(0).u64(0).u64(readOnly ? 1 : 0).u64(255);
                            reply(w.bytes());
                        } else if (name.equals("fsync@openssh.com")) {
                            Object o = handleOf(r);
                            if (o instanceof FileH) ((FileH) o).raf.getFD().sync();
                            status(id, FX_OK, "OK");
                        } else {
                            throw new SftpErr(FX_OP_UNSUPPORTED, "unsupported extension");
                        }
                        return;
                    }
                    default:
                        throw new SftpErr(FX_OP_UNSUPPORTED, "unsupported operation");
                }
            }

            private String pathOf(File f) {
                String p = f.getAbsolutePath();
                String base = root.getAbsolutePath();
                return p.startsWith(base) ? p.substring(base.length()) : p;
            }

            private void open(long id, R r) throws Exception {
                String path = r.string();
                int fl = (int) r.u32();
                skipAttrs(r);
                File f = resolve(path);
                boolean read = (fl & 1) != 0;
                boolean write = (fl & 2) != 0;
                boolean append = (fl & 4) != 0;
                boolean creat = (fl & 8) != 0;
                boolean trunc = (fl & 0x10) != 0;
                boolean excl = (fl & 0x20) != 0;
                boolean modifies = write || append || creat || trunc;
                if (modifies) denyIfReadOnly();
                if (f.isDirectory()) throw new SftpErr(FX_FAILURE, "is a directory");
                if (!f.exists()) {
                    if (!creat) throw new SftpErr(FX_NO_SUCH_FILE, "no such file");
                    File parent = f.getParentFile();
                    if (parent == null || !parent.isDirectory()) throw new SftpErr(FX_NO_SUCH_FILE, "no such directory");
                } else if (creat && excl) {
                    throw new SftpErr(FX_FAILURE, "already exists");
                }
                boolean canWrite = write || append || trunc || creat;
                RandomAccessFile raf = new RandomAccessFile(f, canWrite ? "rw" : "r");
                if (trunc) raf.setLength(0);
                FileH fh = new FileH();
                fh.file = f;
                fh.raf = raf;
                fh.append = append;
                fh.writable = canWrite;
                say((canWrite ? "upload " : "download ") + vpath(path));
                reply(new W().u8(FXP_HANDLE).u32(id).str(newHandle(fh)).bytes());
            }

            private void readdir(long id, R r) throws Exception {
                Object o = handleOf(r);
                if (!(o instanceof DirH)) throw new SftpErr(FX_FAILURE, "not a directory handle");
                DirH d = (DirH) o;
                if (d.pos >= d.names.size()) {
                    status(id, FX_EOF, "EOF");
                    return;
                }
                W entries = new W();
                int count = 0;
                while (d.pos < d.names.size() && count < 64 && entries.size() < 20000) {
                    String name = d.names.get(d.pos++);
                    File f = name.equals(".") ? d.dir : name.equals("..") ? d.dir.getParentFile() : new File(d.dir, name);
                    if (f == null) f = d.dir;
                    entries.str(name).str(longName(f, name)).raw(attrs(f));
                    count++;
                }
                reply(new W().u8(FXP_NAME).u32(id).u32(count).raw(entries.bytes()).bytes());
            }

            private void rename(long id, String from, String to, boolean overwrite) throws Exception {
                File a = resolve(from);
                File b = resolve(to);
                if (!a.exists()) throw new SftpErr(FX_NO_SUCH_FILE, "no such file");
                if (a.equals(root)) throw new SftpErr(FX_PERMISSION_DENIED, "cannot rename root");
                if (b.exists() && !overwrite) throw new SftpErr(FX_FAILURE, "target exists");
                File parent = b.getParentFile();
                if (parent == null || !parent.isDirectory()) throw new SftpErr(FX_NO_SUCH_FILE, "no such directory");
                boolean ok;
                if (overwrite && b.exists()) {
                    try {
                        Files.move(a.toPath(), b.toPath(), StandardCopyOption.REPLACE_EXISTING);
                        ok = true;
                    } catch (IOException e) {
                        ok = false;
                    }
                } else {
                    ok = a.renameTo(b);
                }
                if (!ok) throw new SftpErr(FX_FAILURE, "rename failed");
                say("rename " + vpath(from) + " -> " + vpath(to));
                status(id, FX_OK, "OK");
            }

            private void skipAttrs(R r) throws IOException {
                parseAttrs(r);
            }

            /** [0] = размер (или -1), [1] = время изменения в секундах (или -1). */
            private long[] parseAttrs(R r) throws IOException {
                long flags = r.u32();
                long size = -1;
                long mtime = -1;
                if ((flags & 0x1) != 0) size = r.u64();
                if ((flags & 0x2) != 0) {
                    r.u32();
                    r.u32();
                }
                if ((flags & 0x4) != 0) r.u32();
                if ((flags & 0x8) != 0) {
                    r.u32();
                    mtime = r.u32();
                }
                if ((flags & 0x80000000L) != 0) {
                    long n = r.u32();
                    for (long i = 0; i < n; i++) {
                        r.str();
                        r.str();
                    }
                }
                return new long[]{size, mtime};
            }

            private void applyAttrs(File f, FileH fh, R r) throws Exception {
                long[] a = parseAttrs(r);
                if (a[0] >= 0) {
                    if (fh != null) {
                        fh.raf.setLength(a[0]);
                    } else if (f != null && f.isFile()) {
                        RandomAccessFile raf = new RandomAccessFile(f, "rw");
                        try {
                            raf.setLength(a[0]);
                        } finally {
                            raf.close();
                        }
                    }
                }
                if (a[1] >= 0 && f != null) {
                    // права и владельца на карте памяти менять нельзя, а время — можно
                    f.setLastModified(a[1] * 1000L);
                }
            }

            private byte[] attrs(File f) {
                boolean dir = f.isDirectory();
                long mode = dir ? (040000 | (readOnly ? 0555 : 0755)) : (0100000 | (readOnly ? 0444 : 0644));
                long mtime = f.lastModified() / 1000L;
                return new W().u32(0x1 | 0x4 | 0x8).u64(dir ? 4096 : f.length()).u32(mode).u32(mtime).u32(mtime).bytes();
            }

            private String longName(File f, String name) {
                boolean dir = f.isDirectory();
                String perm = dir ? (readOnly ? "dr-xr-xr-x" : "drwxr-xr-x") : (readOnly ? "-r--r--r--" : "-rw-r--r--");
                long ms = f.lastModified();
                boolean recent = Math.abs(System.currentTimeMillis() - ms) < 180L * 24 * 3600 * 1000;
                SimpleDateFormat fmt = new SimpleDateFormat(recent ? "MMM dd HH:mm" : "MMM dd  yyyy", Locale.US);
                return String.format(Locale.US, "%s %3d %-8s %-8s %8d %s %s", perm, 1, "user", "user",
                        dir ? 4096L : f.length(), fmt.format(new Date(ms)), name);
            }
        }
    }
}
