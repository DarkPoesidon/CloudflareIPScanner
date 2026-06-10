package com.cleanip.scanner;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

final class ScanController {
    interface UiListener {
        void onStateChanged();
    }

    static final int SORT_SPEED = 0;
    static final int SORT_LATENCY = 1;
    static final int SORT_LOSS = 2;

    private static final ScanController INSTANCE = new ScanController();

    final ArrayList<ScanResult> results = new ArrayList<>();
    final HashSet<String> selectedIps = new HashSet<>();
    ScanConfig config = new ScanConfig();
    boolean running;
    boolean darkMode;
    boolean showSettings;
    int sortMode;
    int done;
    int total;
    int available;
    int speedDone;
    int speedTotal;
    String status = "Ready. Open the menu for settings.";
    String invalidInput = "";

    private final ArrayList<UiListener> listeners = new ArrayList<>();
    private ScannerEngine engine;
    private Thread worker;
    private long lastNotify;
    private boolean resultsDirty;

    static ScanController get() {
        return INSTANCE;
    }

    synchronized void attach(UiListener listener) {
        if (!listeners.contains(listener)) listeners.add(listener);
    }

    synchronized void detach(UiListener listener) {
        listeners.remove(listener);
    }

    synchronized void start(Context context, ScanConfig newConfig) {
        if (running) return;
        config = newConfig;
        results.clear();
        selectedIps.clear();
        invalidInput = "";
        done = 0;
        total = 0;
        available = 0;
        speedDone = 0;
        speedTotal = 0;
        status = "Preparing targets...";
        running = true;
        engine = new ScannerEngine(context.getApplicationContext());
        worker = new Thread(() -> engine.run(config, listener(context.getApplicationContext())), "clean-ip-scan");
        worker.start();
        notifyNow();
    }

    synchronized void stop() {
        if (engine != null) engine.cancel();
        status = "Stopping scan...";
        notifyNow();
    }

    synchronized void setSortMode(int mode) {
        if (sortMode == mode) return;
        sortMode = mode;
        resultsDirty = true;
        sortResults();
        notifyNow();
    }

    synchronized void toggleSelection(String ip) {
        if (selectedIps.contains(ip)) selectedIps.remove(ip);
        else selectedIps.add(ip);
        notifyNow();
    }

    synchronized void selectAll() {
        selectedIps.clear();
        for (ScanResult result : results) selectedIps.add(result.ip);
        notifyNow();
    }

    synchronized void clearSelection() {
        selectedIps.clear();
        notifyNow();
    }

    synchronized List<ScanResult> snapshotResults() {
        if (resultsDirty) sortResults();
        return new ArrayList<>(results);
    }

    synchronized Set<String> snapshotSelection() {
        return new HashSet<>(selectedIps);
    }

    synchronized void save(Context context) {
        try {
            SharedPreferences.Editor editor = prefs(context).edit();
            editor.putBoolean("darkMode", darkMode);
            editor.putBoolean("showSettings", showSettings);
            editor.putInt("sortMode", sortMode);
            editor.putString("status", status);
            editor.putInt("done", done);
            editor.putInt("total", total);
            editor.putInt("available", available);
            editor.putInt("speedDone", speedDone);
            editor.putInt("speedTotal", speedTotal);
            editor.putString("invalidInput", invalidInput);
            editor.putString("config", configToJson(config).toString());
            JSONArray rows = new JSONArray();
            for (ScanResult result : results) {
                JSONObject row = new JSONObject();
                row.put("ip", result.ip);
                row.put("sent", result.sent);
                row.put("received", result.received);
                row.put("latencyMs", result.latencyMs);
                row.put("speedMbps", result.speedMbps);
                row.put("speedTested", result.speedTested);
                row.put("speedFailed", result.speedFailed);
                row.put("speedTesting", result.speedTesting);
                rows.put(row);
            }
            editor.putString("results", rows.toString());
            editor.apply();
        } catch (Exception ignored) {
        }
    }

    synchronized void load(Context context) {
        try {
            SharedPreferences p = prefs(context);
            darkMode = p.getBoolean("darkMode", false);
            showSettings = p.getBoolean("showSettings", false);
            sortMode = p.getInt("sortMode", SORT_SPEED);
            status = p.getString("status", status);
            done = p.getInt("done", done);
            total = p.getInt("total", total);
            available = p.getInt("available", available);
            speedDone = p.getInt("speedDone", speedDone);
            speedTotal = p.getInt("speedTotal", speedTotal);
            invalidInput = p.getString("invalidInput", invalidInput);
            String configJson = p.getString("config", "");
            if (!configJson.isEmpty()) config = configFromJson(new JSONObject(configJson));
            String savedResults = p.getString("results", "");
            if (!savedResults.isEmpty()) {
                results.clear();
                JSONArray rows = new JSONArray(savedResults);
                for (int i = 0; i < rows.length(); i++) {
                    JSONObject row = rows.getJSONObject(i);
                    ScanResult result = new ScanResult(
                            row.getString("ip"),
                            row.getInt("sent"),
                            row.getInt("received"),
                            row.getLong("latencyMs"));
                    result.speedMbps = row.optDouble("speedMbps", 0);
                    result.speedTested = row.optBoolean("speedTested", false);
                    result.speedFailed = row.optBoolean("speedFailed", false);
                    result.speedTesting = row.optBoolean("speedTesting", false);
                    results.add(result);
                }
                resultsDirty = true;
                sortResults();
                if (total == 0 && !results.isEmpty()) {
                    total = results.size();
                    done = results.size();
                    available = results.size();
                }
            }
        } catch (Exception ignored) {
        }
    }

    private ScannerEngine.Listener listener(Context context) {
        return new ScannerEngine.Listener() {
            @Override public void onTargetsReady(int count, List<String> invalidLines) {
                synchronized (ScanController.this) {
                    total = count;
                    invalidInput = invalidLines.isEmpty() ? "" : String.format(Locale.US, "%d invalid input line(s) skipped.", invalidLines.size());
                    status = invalidInput.isEmpty() ? "Latency scan started." : invalidInput;
                }
                notifyThrottled();
            }

            @Override public void onStatus(String newStatus) {
                synchronized (ScanController.this) {
                    status = newStatus;
                }
                notifyThrottled();
            }

            @Override public void onProgress(int newDone, int newTotal, int newAvailable) {
                synchronized (ScanController.this) {
                    done = newDone;
                    total = newTotal;
                    available = newAvailable;
                }
                notifyThrottled();
            }

            @Override public void onSpeedProgress(int newDone, int newTotal) {
                synchronized (ScanController.this) {
                    speedDone = newDone;
                    speedTotal = newTotal;
                    status = String.format(Locale.US, "Speed test: %d / %d", speedDone, speedTotal);
                }
                notifyThrottled();
            }

            @Override public void onResult(ScanResult result) {
                synchronized (ScanController.this) {
                    upsert(result);
                }
                notifyThrottled();
            }

            @Override public void onFinished(List<ScanResult> finalResults) {
                finish(context, finalResults, "Complete: %d clean IPs found");
            }

            @Override public void onCancelled(List<ScanResult> partialResults) {
                finish(context, partialResults, "Stopped: %d clean IPs kept");
            }

            @Override public void onError(String message) {
                synchronized (ScanController.this) {
                    status = "Error: " + message;
                    running = false;
                    worker = null;
                }
                save(context);
                notifyNow();
            }
        };
    }

    private void finish(Context context, List<ScanResult> finalResults, String message) {
        synchronized (this) {
            results.clear();
            results.addAll(finalResults);
            resultsDirty = true;
            sortResults();
            running = false;
            worker = null;
            status = String.format(Locale.US, message, results.size());
        }
        save(context);
        notifyNow();
    }

    private void upsert(ScanResult result) {
        for (int i = 0; i < results.size(); i++) {
            if (results.get(i).ip.equals(result.ip)) {
                results.set(i, result);
                resultsDirty = true;
                return;
            }
        }
        results.add(result);
        resultsDirty = true;
    }

    private void sortResults() {
        if (!resultsDirty) return;
        if (sortMode == SORT_LATENCY) {
            Collections.sort(results, (a, b) -> Long.compare(a.latencyMs, b.latencyMs));
        } else if (sortMode == SORT_LOSS) {
            Collections.sort(results, (a, b) -> Double.compare(a.lossRate(), b.lossRate()));
        } else {
            Collections.sort(results, (a, b) -> {
                int tested = Boolean.compare(b.speedTested, a.speedTested);
                if (tested != 0) return tested;
                int speed = Double.compare(b.speedMbps, a.speedMbps);
                return speed != 0 ? speed : Long.compare(a.latencyMs, b.latencyMs);
            });
        }
        resultsDirty = false;
    }

    private void notifyThrottled() {
        long now = System.currentTimeMillis();
        if (now - lastNotify > 350) {
            notifyNow();
        }
    }

    private synchronized void notifyNow() {
        lastNotify = System.currentTimeMillis();
        for (UiListener listener : new ArrayList<>(listeners)) listener.onStateChanged();
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("clean_ip_scanner_state", Context.MODE_PRIVATE);
    }

    private static JSONObject configToJson(ScanConfig c) throws Exception {
        JSONObject o = new JSONObject();
        o.put("rangesText", c.rangesText);
        o.put("concurrency", c.concurrency);
        o.put("pingTimes", c.pingTimes);
        o.put("port", c.port);
        o.put("downloadCount", c.downloadCount);
        o.put("downloadSeconds", c.downloadSeconds);
        o.put("maxLatencyMs", c.maxLatencyMs);
        o.put("minLatencyMs", c.minLatencyMs);
        o.put("maxLossRate", c.maxLossRate);
        o.put("minSpeedMbps", c.minSpeedMbps);
        o.put("httpMode", c.httpMode);
        o.put("downloadEnabled", c.downloadEnabled);
        o.put("testAllIpv4", c.testAllIpv4);
        o.put("testUrl", c.testUrl);
        return o;
    }

    private static ScanConfig configFromJson(JSONObject o) {
        ScanConfig c = new ScanConfig();
        c.rangesText = o.optString("rangesText", c.rangesText);
        c.concurrency = o.optInt("concurrency", c.concurrency);
        c.pingTimes = o.optInt("pingTimes", c.pingTimes);
        c.port = o.optInt("port", c.port);
        c.downloadCount = o.optInt("downloadCount", c.downloadCount);
        c.downloadSeconds = o.optInt("downloadSeconds", c.downloadSeconds);
        c.maxLatencyMs = o.optInt("maxLatencyMs", c.maxLatencyMs);
        c.minLatencyMs = o.optInt("minLatencyMs", c.minLatencyMs);
        c.maxLossRate = o.optDouble("maxLossRate", c.maxLossRate);
        c.minSpeedMbps = o.optDouble("minSpeedMbps", c.minSpeedMbps);
        c.httpMode = o.optBoolean("httpMode", c.httpMode);
        c.downloadEnabled = o.optBoolean("downloadEnabled", c.downloadEnabled);
        c.testAllIpv4 = o.optBoolean("testAllIpv4", c.testAllIpv4);
        c.testUrl = o.optString("testUrl", c.testUrl);
        return c;
    }
}
