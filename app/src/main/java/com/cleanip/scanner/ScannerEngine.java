package com.cleanip.scanner;

import android.content.Context;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.math.BigInteger;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import javax.net.ssl.SNIHostName;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

final class ScannerEngine {
    interface Listener {
        void onTargetsReady(int count, List<String> invalidLines);
        void onStatus(String status);
        void onProgress(int done, int total, int available);
        void onSpeedProgress(int done, int total);
        void onResult(ScanResult result);
        void onFinished(List<ScanResult> results);
        void onCancelled(List<ScanResult> results);
        void onError(String message);
    }

    private final Context context;
    private final SecureRandom random = new SecureRandom();
    private volatile boolean cancelled;

    ScannerEngine(Context context) {
        this.context = context.getApplicationContext();
    }

    void cancel() {
        cancelled = true;
    }

    void run(ScanConfig config, Listener listener) {
        cancelled = false;
        try {
            TargetBuild targetBuild = buildTargets(config);
            listener.onTargetsReady(targetBuild.ips.size(), targetBuild.invalidLines);
            if (targetBuild.ips.isEmpty()) {
                listener.onError("No IP ranges were available to scan.");
                return;
            }
            List<String> ips = targetBuild.ips;
            listener.onStatus("Latency scan started: " + ips.size() + " targets");
            List<ScanResult> latency = runLatency(config, ips, listener);
            if (cancelled) {
                listener.onCancelled(latency);
                return;
            }
            filterAndSort(config, latency);
            if (config.downloadEnabled && !latency.isEmpty()) {
                runDownloads(config, latency, listener);
            }
            if (cancelled) {
                listener.onCancelled(latency);
                return;
            }
            sortFinal(latency);
            listener.onFinished(latency);
        } catch (Exception e) {
            listener.onError(e.getMessage() == null ? e.toString() : e.getMessage());
        }
    }

    private List<ScanResult> runLatency(ScanConfig config, List<String> ips, Listener listener) throws InterruptedException {
        int workers = Math.max(1, Math.min(256, config.concurrency));
        ExecutorService executor = Executors.newFixedThreadPool(workers);
        List<ScanResult> results = Collections.synchronizedList(new ArrayList<>());
        AtomicInteger done = new AtomicInteger();
        AtomicInteger available = new AtomicInteger();
        for (String ip : ips) {
            executor.execute(() -> {
                if (cancelled) {
                    listener.onProgress(done.incrementAndGet(), ips.size(), available.get());
                    return;
                }
                ScanResult result = testLatency(config, ip);
                if (result.received > 0) {
                    results.add(result);
                    available.incrementAndGet();
                    listener.onResult(result);
                }
                listener.onProgress(done.incrementAndGet(), ips.size(), available.get());
            });
        }
        executor.shutdown();
        while (!executor.awaitTermination(200, TimeUnit.MILLISECONDS)) {
            if (cancelled) executor.shutdownNow();
        }
        return results;
    }

    private ScanResult testLatency(ScanConfig config, String ip) {
        int received = 0;
        long total = 0;
        for (int i = 0; i < Math.max(1, config.pingTimes) && !cancelled; i++) {
            long delay = config.httpMode ? httpProbe(config, ip, 0) : tcpProbe(ip, config.port);
            if (delay > 0) {
                received++;
                total += delay;
            }
        }
        long average = received == 0 ? 0 : total / received;
        return new ScanResult(ip, Math.max(1, config.pingTimes), received, average);
    }

    private long tcpProbe(String ip, int port) {
        long start = System.nanoTime();
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(ip, port), 1000);
            return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
        } catch (IOException ignored) {
            return 0;
        }
    }

    private long httpProbe(ScanConfig config, String ip, int readSeconds) {
        long start = System.nanoTime();
        try {
            URI uri = URI.create(lightweightUrl(config.testUrl));
            boolean tls = "https".equalsIgnoreCase(uri.getScheme());
            int port = config.port > 0 ? config.port : (tls ? 443 : 80);
            try (Socket base = new Socket()) {
                base.connect(new InetSocketAddress(ip, port), 2000);
                base.setSoTimeout(readSeconds > 0 ? readSeconds * 1000 : 2000);
                Socket socket = tls ? makeTlsSocket(base, uri.getHost(), port) : base;
                String path = uri.getRawPath() == null || uri.getRawPath().isEmpty() ? "/" : uri.getRawPath();
                if (uri.getRawQuery() != null) path += "?" + uri.getRawQuery();
                OutputStreamWriter out = new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.US_ASCII);
                out.write("GET " + path + " HTTP/1.1\r\n");
                out.write("Host: " + uri.getHost() + "\r\n");
                out.write("User-Agent: CleanIPScanner/1.0 Android\r\n");
                out.write("Accept: */*\r\n");
                out.write("Connection: close\r\n\r\n");
                out.flush();
                BufferedReader reader = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.US_ASCII));
                String status = reader.readLine();
                int code = statusCode(status);
                if (code < 200 || code >= 400) {
                    return 0;
                }
                return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
            }
        } catch (Exception ignored) {
            return 0;
        }
    }

    private SSLSocket makeTlsSocket(Socket base, String host, int port) throws IOException {
        SSLSocketFactory factory = (SSLSocketFactory) SSLSocketFactory.getDefault();
        SSLSocket socket = (SSLSocket) factory.createSocket(base, host, port, true);
        SSLParameters params = socket.getSSLParameters();
        params.setServerNames(Collections.singletonList(new SNIHostName(host)));
        socket.setSSLParameters(params);
        socket.startHandshake();
        return socket;
    }

    private void filterAndSort(ScanConfig config, List<ScanResult> results) {
        results.removeIf(r -> r.latencyMs < config.minLatencyMs || r.latencyMs > config.maxLatencyMs || r.lossRate() > config.maxLossRate);
        results.sort((a, b) -> {
            int loss = Double.compare(a.lossRate(), b.lossRate());
            return loss != 0 ? loss : Long.compare(a.latencyMs, b.latencyMs);
        });
    }

    private void runDownloads(ScanConfig config, List<ScanResult> results, Listener listener) {
        int queue = Math.min(results.size(), Math.max(1, config.downloadCount));
        listener.onStatus("Download sampling started: top " + queue + " latency candidates");
        for (int i = 0; i < queue && !cancelled; i++) {
            ScanResult result = results.get(i);
            result.speedTesting = true;
            result.speedFailed = false;
            listener.onResult(result);
            result.speedMbps = downloadSpeed(config, result.ip);
            result.speedTested = true;
            result.speedTesting = false;
            result.speedFailed = result.speedMbps <= 0;
            listener.onResult(result);
            listener.onSpeedProgress(i + 1, queue);
        }
        if (config.minSpeedMbps > 0) {
            results.removeIf(r -> !r.speedTested || r.speedMbps < config.minSpeedMbps);
        }
    }

    private double downloadSpeed(ScanConfig config, String ip) {
        double primary = downloadSpeed(config.testUrl, config, ip);
        if (primary > 0 || config.testUrl.contains("speed.cloudflare.com/__down")) {
            return primary;
        }
        return downloadSpeed("https://speed.cloudflare.com/__down?during=download&bytes=52428800", config, ip);
    }

    private double downloadSpeed(String url, ScanConfig config, String ip) {
        long start = System.nanoTime();
        long deadline = System.currentTimeMillis() + Math.max(1, config.downloadSeconds) * 1000L;
        long bytes = 0;
        try {
            URI uri = URI.create(url);
            boolean tls = "https".equalsIgnoreCase(uri.getScheme());
            int port = config.port > 0 ? config.port : (tls ? 443 : 80);
            try (Socket base = new Socket()) {
                base.connect(new InetSocketAddress(ip, port), 5000);
                base.setSoTimeout(5000);
                Socket socket = tls ? makeTlsSocket(base, uri.getHost(), port) : base;
                String path = uri.getRawPath() == null || uri.getRawPath().isEmpty() ? "/" : uri.getRawPath();
                if (uri.getRawQuery() != null) path += "?" + uri.getRawQuery();
                OutputStreamWriter out = new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.US_ASCII);
                out.write("GET " + path + " HTTP/1.1\r\nHost: " + uri.getHost() + "\r\nUser-Agent: CleanIPScanner/1.0 Android\r\nAccept: */*\r\nConnection: close\r\n\r\n");
                out.flush();
                HeaderRead headerRead = readHeaders(socket);
                if (headerRead.statusCode < 200 || headerRead.statusCode >= 300) return 0.0;
                bytes += headerRead.bodyBytes;
                byte[] buf = new byte[16384];
                int read;
                while (System.currentTimeMillis() < deadline && (read = socket.getInputStream().read(buf)) != -1) {
                    if (cancelled) break;
                    bytes += read;
                }
            }
        } catch (Exception ignored) {
            return 0.0;
        }
        double seconds = Math.max(0.001, (System.nanoTime() - start) / 1_000_000_000.0);
        return (bytes / 1024.0 / 1024.0) / seconds;
    }

    private void sortFinal(List<ScanResult> results) {
        results.sort(Comparator.comparingDouble((ScanResult r) -> r.speedMbps).reversed().thenComparingLong(r -> r.latencyMs));
    }

    private TargetBuild buildTargets(ScanConfig config) throws Exception {
        ArrayList<String> lines = new ArrayList<>();
        if (config.rangesText.trim().isEmpty()) {
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(context.getAssets().open("ip.txt")))) {
                String line;
                while ((line = reader.readLine()) != null) lines.add(line);
            }
        } else {
            for (String part : config.rangesText.split("[,;\\s]+")) lines.add(part);
        }
        ArrayList<String> targets = new ArrayList<>();
        ArrayList<String> invalidLines = new ArrayList<>();
        for (String raw : lines) {
            String line = raw.trim();
            if (line.isEmpty() || line.startsWith("#")) continue;
            try {
                addCidrTargets(line, config.testAllIpv4, targets);
            } catch (Exception ignored) {
                invalidLines.add(line);
            }
        }
        Collections.shuffle(targets, random);
        if (targets.size() > 5000) targets = new ArrayList<>(targets.subList(0, 5000));
        return new TargetBuild(targets, invalidLines);
    }

    private void addCidrTargets(String cidr, boolean allIpv4, List<String> out) throws Exception {
        String[] parts = cidr.contains("/") ? cidr.split("/", 2) : new String[]{cidr, cidr.contains(":") ? "128" : "32"};
        InetAddress address = InetAddress.getByName(parts[0]);
        int prefix = Integer.parseInt(parts[1]);
        byte[] bytes = address.getAddress();
        if (bytes.length == 4) {
            long base = ipv4ToLong(bytes);
            int hostBits = Math.max(0, 32 - prefix);
            long count = hostBits >= 31 ? 1L << 24 : 1L << hostBits;
            long network = base & (0xffffffffL << hostBits);
            if (prefix == 32) {
                out.add(longToIpv4(base));
            } else if (allIpv4 && count <= 65536) {
                for (long i = 0; i < count; i++) out.add(longToIpv4(network + i));
            } else {
                long blocks = Math.max(1, count / 256);
                for (long b = 0; b < blocks; b++) out.add(longToIpv4(network + b * 256 + random.nextInt(256)));
            }
        } else {
            BigInteger value = new BigInteger(1, bytes);
            if (prefix == 128) {
                out.add(address.getHostAddress());
            } else {
                int samples = 128;
                int hostBits = Math.max(1, 128 - prefix);
                BigInteger mask = BigInteger.ONE.shiftLeft(128).subtract(BigInteger.ONE).shiftRight(hostBits).shiftLeft(hostBits);
                BigInteger network = value.and(mask);
                for (int i = 0; i < samples; i++) {
                    BigInteger suffix = new BigInteger(hostBits, random);
                    out.add(InetAddress.getByAddress(toBytes(network.or(suffix), 16)).getHostAddress());
                }
            }
        }
    }

    private static long ipv4ToLong(byte[] bytes) {
        return ((long) bytes[0] & 255) << 24 | ((long) bytes[1] & 255) << 16 | ((long) bytes[2] & 255) << 8 | ((long) bytes[3] & 255);
    }

    private static String longToIpv4(long value) {
        return String.format(Locale.US, "%d.%d.%d.%d", value >> 24 & 255, value >> 16 & 255, value >> 8 & 255, value & 255);
    }

    private static byte[] toBytes(BigInteger value, int size) {
        byte[] raw = value.toByteArray();
        byte[] out = new byte[size];
        int copy = Math.min(raw.length, size);
        System.arraycopy(raw, raw.length - copy, out, size - copy, copy);
        return out;
    }

    private String lightweightUrl(String original) {
        try {
            URI uri = URI.create(original);
            if ("speed.cloudflare.com".equalsIgnoreCase(uri.getHost()) && uri.getPath() != null && uri.getPath().contains("__down")) {
                return "https://speed.cloudflare.com/__down?bytes=0";
            }
        } catch (Exception ignored) {
        }
        return original;
    }

    private HeaderRead readHeaders(Socket socket) throws IOException {
        ArrayList<Byte> header = new ArrayList<>();
        byte[] buf = new byte[4096];
        int read;
        while ((read = socket.getInputStream().read(buf)) != -1) {
            for (int i = 0; i < read; i++) {
                header.add(buf[i]);
                int n = header.size();
                if (n >= 4 && header.get(n - 4) == '\r' && header.get(n - 3) == '\n' && header.get(n - 2) == '\r' && header.get(n - 1) == '\n') {
                    String head = new String(toByteArray(header), StandardCharsets.US_ASCII);
                    int bodyBytes = read - i - 1;
                    return new HeaderRead(statusCode(firstLine(head)), Math.max(0, bodyBytes));
                }
            }
            if (header.size() > 32768) return new HeaderRead(0, 0);
        }
        return new HeaderRead(0, 0);
    }

    private static String firstLine(String text) {
        int index = text.indexOf("\r\n");
        return index >= 0 ? text.substring(0, index) : text;
    }

    private static int statusCode(String status) {
        if (status == null || status.length() < 12) return 0;
        try {
            return Integer.parseInt(status.substring(9, 12));
        } catch (Exception ignored) {
            return 0;
        }
    }

    private static byte[] toByteArray(ArrayList<Byte> input) {
        byte[] out = new byte[input.size()];
        for (int i = 0; i < input.size(); i++) out[i] = input.get(i);
        return out;
    }

    private static final class HeaderRead {
        final int statusCode;
        final int bodyBytes;

        HeaderRead(int statusCode, int bodyBytes) {
            this.statusCode = statusCode;
            this.bodyBytes = bodyBytes;
        }
    }

    private static final class TargetBuild {
        final ArrayList<String> ips;
        final ArrayList<String> invalidLines;

        TargetBuild(ArrayList<String> ips, ArrayList<String> invalidLines) {
            this.ips = ips;
            this.invalidLines = invalidLines;
        }
    }
}
