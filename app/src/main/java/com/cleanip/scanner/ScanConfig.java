package com.cleanip.scanner;

final class ScanConfig {
    String rangesText = "";
    int concurrency = 120;
    int pingTimes = 4;
    int port = 443;
    int downloadCount = 10;
    int downloadSeconds = 6;
    int maxLatencyMs = 9999;
    int minLatencyMs = 0;
    double maxLossRate = 1.0;
    double minSpeedMbps = 0.0;
    boolean httpMode = false;
    boolean downloadEnabled = true;
    boolean testAllIpv4 = false;
    String testUrl = "https://speed.cloudflare.com/__down?during=download&bytes=52428800";
}
