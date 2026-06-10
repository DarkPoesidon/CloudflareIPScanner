package com.cleanip.scanner;

import java.util.Locale;

final class ScanResult {
    final String ip;
    final int sent;
    final int received;
    final long latencyMs;
    double speedMbps;
    boolean speedTested;
    boolean speedTesting;
    boolean speedFailed;

    ScanResult(String ip, int sent, int received, long latencyMs) {
        this.ip = ip;
        this.sent = sent;
        this.received = received;
        this.latencyMs = latencyMs;
    }

    double lossRate() {
        if (sent <= 0) return 1.0;
        return (double) (sent - received) / (double) sent;
    }

    String toCsv() {
        return String.format(Locale.US, "%s,%d,%d,%.2f,%d,%.2f",
                ip, sent, received, lossRate(), latencyMs, speedMbps);
    }
}
