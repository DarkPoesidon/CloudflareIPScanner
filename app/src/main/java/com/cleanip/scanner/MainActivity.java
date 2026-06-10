package com.cleanip.scanner;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public final class MainActivity extends Activity implements ScanController.UiListener {
    private final ScanController controller = ScanController.get();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private FrameLayout frame;
    private LinearLayout menu;
    private LinearLayout scanPanel;
    private LinearLayout settingsPanel;
    private ListView resultsList;
    private ResultsAdapter resultsAdapter;
    private TextView status;
    private TextView stats;
    private TextView bestIp;
    private TextView resultCount;
    private ProgressBar progress;
    private Button startButton;
    private Button stopButton;
    private Button sortSpeedButton;
    private Button sortLatencyButton;
    private Button sortLossButton;
    private EditText ranges;
    private EditText concurrency;
    private EditText pingTimes;
    private EditText port;
    private EditText maxLatency;
    private EditText minSpeed;
    private EditText downloadCount;
    private EditText downloadSeconds;
    private EditText testUrl;
    private Switch httpMode;
    private Switch downloadEnabled;
    private Switch testAll;

    private int bg;
    private int panel;
    private int ink;
    private int muted;
    private int line;
    private int soft;
    private int accent;
    private int danger;
    private boolean refreshPending;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        controller.load(this);
        controller.attach(this);
        buildUi();
    }

    @Override
    protected void onResume() {
        super.onResume();
        controller.attach(this);
        refreshUi();
    }

    @Override
    protected void onPause() {
        controller.config = readConfig();
        controller.save(this);
        controller.detach(this);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        controller.detach(this);
        super.onDestroy();
    }

    @Override
    public void onStateChanged() {
        if (refreshPending) return;
        refreshPending = true;
        mainHandler.post(() -> {
            refreshPending = false;
            refreshUi();
        });
    }

    private void palette() {
        accent = Color.rgb(0, 137, 147);
        danger = Color.rgb(212, 70, 82);
        if (controller.darkMode) {
            bg = Color.rgb(11, 17, 24);
            panel = Color.rgb(19, 28, 38);
            ink = Color.rgb(238, 244, 248);
            muted = Color.rgb(154, 169, 184);
            line = Color.rgb(49, 65, 79);
            soft = Color.rgb(27, 47, 55);
        } else {
            bg = Color.rgb(241, 246, 249);
            panel = Color.WHITE;
            ink = Color.rgb(18, 27, 38);
            muted = Color.rgb(95, 108, 124);
            line = Color.rgb(213, 224, 231);
            soft = Color.rgb(226, 244, 245);
        }
    }

    private void buildUi() {
        palette();
        frame = new FrameLayout(this);
        frame.setBackgroundColor(bg);
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(14), dp(14), dp(14), dp(22));
        scroll.addView(content);
        frame.addView(scroll);

        LinearLayout shell = new LinearLayout(this);
        shell.setOrientation(LinearLayout.VERTICAL);
        shell.setPadding(dp(16), dp(16), dp(16), dp(16));
        shell.setBackground(box(panel, line, 22));
        content.addView(shell, full());

        LinearLayout top = row();
        Button hamburger = button("☰", soft, ink);
        TextView title = text("Clean IP Scanner", 28, ink, Typeface.BOLD);
        top.addView(hamburger, fixed(58));
        top.addView(title, weight());
        shell.addView(top);
        shell.addView(text("Cloudflare clean IP discovery with live ranking and export.", 14, muted, Typeface.NORMAL));

        scanPanel = new LinearLayout(this);
        scanPanel.setOrientation(LinearLayout.VERTICAL);
        settingsPanel = new LinearLayout(this);
        settingsPanel.setOrientation(LinearLayout.VERTICAL);
        shell.addView(scanPanel);
        shell.addView(settingsPanel);
        buildScanPanel();
        buildSettingsPanel();

        TextView credit = text("made with love by WhisperInHeavn", 13, muted, Typeface.BOLD);
        credit.setGravity(Gravity.CENTER);
        shell.addView(credit, fullWithTop(16));

        buildMenu();
        setContentView(frame);
        hamburger.setOnClickListener(v -> toggleMenu());
        refreshUi();
    }

    private void buildMenu() {
        menu = new LinearLayout(this);
        menu.setOrientation(LinearLayout.VERTICAL);
        menu.setPadding(dp(18), dp(24), dp(18), dp(18));
        menu.setBackground(box(panel, line, 0));
        menu.setVisibility(View.GONE);
        frame.addView(menu, new FrameLayout.LayoutParams(dp(282), FrameLayout.LayoutParams.MATCH_PARENT, Gravity.START));

        menu.addView(text("Navigation", 22, ink, Typeface.BOLD));
        menu.addView(text("Clean IP Scanner", 13, muted, Typeface.NORMAL));
        Button scan = menuButton("Scan dashboard");
        Button settings = menuButton("Settings");
        Button theme = menuButton(controller.darkMode ? "Light mode" : "Dark mode");
        menu.addView(scan, fullWithTop(20));
        menu.addView(settings, fullWithTop(8));
        menu.addView(theme, fullWithTop(8));
        menu.addView(text("Settings and results are restored when the app opens again.", 12, muted, Typeface.NORMAL), fullWithTop(24));

        scan.setOnClickListener(v -> {
            controller.showSettings = false;
            controller.save(this);
            refreshUi();
            toggleMenu();
        });
        settings.setOnClickListener(v -> {
            controller.showSettings = true;
            controller.save(this);
            refreshUi();
            toggleMenu();
        });
        theme.setOnClickListener(v -> {
            controller.config = readConfig();
            controller.darkMode = !controller.darkMode;
            controller.save(this);
            buildUi();
        });
    }

    private void buildScanPanel() {
        LinearLayout actions = row();
        startButton = button("Start", accent, Color.WHITE);
        stopButton = button("Stop", danger, Color.WHITE);
        Button copySelected = button("Copy selected", Color.rgb(42, 56, 72), Color.WHITE);
        actions.addView(startButton, weight());
        actions.addView(stopButton, weight());
        actions.addView(copySelected, weight());
        scanPanel.addView(actions);

        LinearLayout copyRow = row();
        Button selectAll = button("Select all", soft, ink);
        Button clear = button("Clear", soft, ink);
        Button copyAll = button("Copy all", soft, ink);
        copyRow.addView(selectAll, weight());
        copyRow.addView(clear, weight());
        copyRow.addView(copyAll, weight());
        scanPanel.addView(copyRow);

        LinearLayout summary = card();
        summary.addView(section("Signal"));
        bestIp = text("Best IP will appear here", 26, ink, Typeface.BOLD);
        status = text("", 15, ink, Typeface.BOLD);
        stats = text("", 13, muted, Typeface.NORMAL);
        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);
        summary.addView(bestIp);
        summary.addView(status);
        summary.addView(stats);
        summary.addView(progress, fullWithTop(8));
        scanPanel.addView(summary);

        LinearLayout sortCard = card();
        sortCard.addView(section("Rank by"));
        LinearLayout sortRow = row();
        sortSpeedButton = button("Speed", soft, ink);
        sortLatencyButton = button("Latency", soft, ink);
        sortLossButton = button("Loss", soft, ink);
        sortRow.addView(sortSpeedButton, weight());
        sortRow.addView(sortLatencyButton, weight());
        sortRow.addView(sortLossButton, weight());
        sortCard.addView(sortRow);
        scanPanel.addView(sortCard);

        LinearLayout resultsCard = card();
        resultsCard.addView(section("Results"));
        resultCount = text("No results yet", 13, muted, Typeface.NORMAL);
        resultsList = new ListView(this);
        resultsList.setDivider(null);
        resultsList.setCacheColorHint(Color.TRANSPARENT);
        resultsList.setNestedScrollingEnabled(true);
        resultsAdapter = new ResultsAdapter();
        resultsList.setAdapter(resultsAdapter);
        resultsCard.addView(resultCount);
        resultsCard.addView(resultsList, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(540)));
        scanPanel.addView(resultsCard);

        startButton.setOnClickListener(v -> {
            controller.config = readConfig();
            controller.save(this);
            controller.start(this, controller.config);
        });
        stopButton.setOnClickListener(v -> controller.stop());
        copySelected.setOnClickListener(v -> copyIps(false));
        copyAll.setOnClickListener(v -> copyIps(true));
        selectAll.setOnClickListener(v -> controller.selectAll());
        clear.setOnClickListener(v -> controller.clearSelection());
        sortSpeedButton.setOnClickListener(v -> controller.setSortMode(ScanController.SORT_SPEED));
        sortLatencyButton.setOnClickListener(v -> controller.setSortMode(ScanController.SORT_LATENCY));
        sortLossButton.setOnClickListener(v -> controller.setSortMode(ScanController.SORT_LOSS));
    }

    private void buildSettingsPanel() {
        ScanConfig c = controller.config;
        LinearLayout card = card();
        card.addView(section("Performance"));
        LinearLayout first = row();
        concurrency = input("Threads", String.valueOf(c.concurrency), InputType.TYPE_CLASS_NUMBER);
        pingTimes = input("Tests/IP", String.valueOf(c.pingTimes), InputType.TYPE_CLASS_NUMBER);
        port = input("Port", String.valueOf(c.port), InputType.TYPE_CLASS_NUMBER);
        first.addView(labeledField("Threads", concurrency), weight());
        first.addView(labeledField("Tests/IP", pingTimes), weight());
        first.addView(labeledField("Port", port), weight());
        card.addView(first);

        LinearLayout second = row();
        maxLatency = input("Max latency", String.valueOf(c.maxLatencyMs), InputType.TYPE_CLASS_NUMBER);
        minSpeed = input("Min speed", String.valueOf(c.minSpeedMbps), InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        downloadCount = input("Speed samples", String.valueOf(c.downloadCount), InputType.TYPE_CLASS_NUMBER);
        downloadSeconds = input("Seconds/IP", String.valueOf(c.downloadSeconds), InputType.TYPE_CLASS_NUMBER);
        second.addView(labeledField("Max ms", maxLatency), weight());
        second.addView(labeledField("Min MB/s", minSpeed), weight());
        second.addView(labeledField("Speed tests", downloadCount), weight());
        second.addView(labeledField("Seconds/IP", downloadSeconds), weight());
        card.addView(second);
        settingsPanel.addView(card);

        LinearLayout modeCard = card();
        modeCard.addView(section("Mode"));
        LinearLayout switches = row();
        httpMode = toggle("HTTPing");
        httpMode.setChecked(c.httpMode);
        downloadEnabled = toggle("Download test");
        downloadEnabled.setChecked(c.downloadEnabled);
        testAll = toggle("All IPv4");
        testAll.setChecked(c.testAllIpv4);
        switches.addView(httpMode, weight());
        switches.addView(downloadEnabled, weight());
        switches.addView(testAll, weight());
        modeCard.addView(switches);
        testUrl = input("Speed test URL", c.testUrl, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        modeCard.addView(labeledField("Download URL", testUrl), fullWithTop(10));
        settingsPanel.addView(modeCard);

        LinearLayout rangesCard = card();
        rangesCard.addView(section("IP ranges"));
        ranges = input("Leave empty for bundled Cloudflare ranges.", c.rangesText, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        ranges.setMinLines(7);
        ranges.setGravity(Gravity.TOP | Gravity.START);
        rangesCard.addView(labeledField("Custom IP/CIDR list", ranges), fullWithTop(8));
        settingsPanel.addView(rangesCard);
    }

    private void refreshUi() {
        if (scanPanel == null) return;
        scanPanel.setVisibility(controller.showSettings ? View.GONE : View.VISIBLE);
        settingsPanel.setVisibility(controller.showSettings ? View.VISIBLE : View.GONE);
        List<ScanResult> rows = controller.snapshotResults();
        Set<String> selected = controller.snapshotSelection();
        startButton.setEnabled(!controller.running);
        stopButton.setEnabled(controller.running);
        status.setText(controller.invalidInput.isEmpty() ? controller.status : controller.status + "  " + controller.invalidInput);
        int percent = controller.total == 0 ? 0 : Math.min(100, controller.done * 100 / controller.total);
        progress.setProgress(percent);
        if (controller.speedTotal > 0 && controller.running) {
            stats.setText(String.format(Locale.US, "%d/%d scanned  |  %d available  |  speed %d/%d",
                    controller.done, controller.total, controller.available, controller.speedDone, controller.speedTotal));
        } else {
            stats.setText(String.format(Locale.US, "%d/%d scanned  |  %d available", controller.done, controller.total, controller.available));
        }
        bestIp.setText(rows.isEmpty() ? "Best IP will appear here" : rows.get(0).ip);
        sortSpeedButton.setBackground(box(controller.sortMode == ScanController.SORT_SPEED ? accent : soft, controller.sortMode == ScanController.SORT_SPEED ? accent : line, 12));
        sortSpeedButton.setTextColor(controller.sortMode == ScanController.SORT_SPEED ? Color.WHITE : ink);
        sortLatencyButton.setBackground(box(controller.sortMode == ScanController.SORT_LATENCY ? accent : soft, controller.sortMode == ScanController.SORT_LATENCY ? accent : line, 12));
        sortLatencyButton.setTextColor(controller.sortMode == ScanController.SORT_LATENCY ? Color.WHITE : ink);
        sortLossButton.setBackground(box(controller.sortMode == ScanController.SORT_LOSS ? accent : soft, controller.sortMode == ScanController.SORT_LOSS ? accent : line, 12));
        sortLossButton.setTextColor(controller.sortMode == ScanController.SORT_LOSS ? Color.WHITE : ink);
        redrawResults(rows, selected);
    }

    private void redrawResults(List<ScanResult> rows, Set<String> selected) {
        resultCount.setText(String.format(Locale.US, "%d result%s  |  %d selected%s",
                rows.size(), rows.size() == 1 ? "" : "s", selected.size(), controller.running ? "  |  live preview" : ""));
        resultsAdapter.update(rows, selected);
    }

    private ScanConfig readConfig() {
        ScanConfig c = new ScanConfig();
        if (ranges != null) c.rangesText = ranges.getText().toString();
        c.concurrency = intValue(concurrency, controller.config.concurrency);
        c.pingTimes = intValue(pingTimes, controller.config.pingTimes);
        c.port = intValue(port, controller.config.port);
        c.maxLatencyMs = intValue(maxLatency, controller.config.maxLatencyMs);
        c.minSpeedMbps = doubleValue(minSpeed, controller.config.minSpeedMbps);
        c.downloadCount = intValue(downloadCount, controller.config.downloadCount);
        c.downloadSeconds = intValue(downloadSeconds, controller.config.downloadSeconds);
        c.testUrl = testUrl == null ? controller.config.testUrl : testUrl.getText().toString().trim();
        c.httpMode = httpMode != null && httpMode.isChecked();
        c.downloadEnabled = downloadEnabled == null || downloadEnabled.isChecked();
        c.testAllIpv4 = testAll != null && testAll.isChecked();
        return c;
    }

    private void copyIps(boolean all) {
        List<ScanResult> rows = controller.snapshotResults();
        Set<String> selected = controller.snapshotSelection();
        StringBuilder ips = new StringBuilder();
        for (ScanResult result : rows) {
            if (all || selected.contains(result.ip)) ips.append(result.ip).append('\n');
        }
        if (ips.length() == 0) {
            Toast.makeText(this, all ? "No IPs to copy yet." : "Select at least one IP.", Toast.LENGTH_SHORT).show();
            return;
        }
        ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        clipboard.setPrimaryClip(ClipData.newPlainText("clean-ips.txt", ips.toString().trim()));
        Toast.makeText(this, all ? "All IPs copied." : "Selected IPs copied.", Toast.LENGTH_SHORT).show();
    }

    private LinearLayout card() {
        LinearLayout v = new LinearLayout(this);
        v.setOrientation(LinearLayout.VERTICAL);
        v.setPadding(dp(14), dp(14), dp(14), dp(14));
        v.setBackground(box(panel, line, 16));
        v.setLayoutParams(fullWithTop(14));
        return v;
    }

    private Button menuButton(String label) {
        Button b = button(label, soft, ink);
        b.setGravity(Gravity.CENTER_VERTICAL);
        b.setPadding(dp(14), 0, dp(14), 0);
        return b;
    }

    private GradientDrawable box(int fill, int stroke, int radiusDp) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(fill);
        drawable.setStroke(dp(1), stroke);
        drawable.setCornerRadius(dp(radiusDp));
        return drawable;
    }

    private TextView section(String value) {
        return text(value, 18, ink, Typeface.BOLD);
    }

    private LinearLayout row() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(8), 0, 0);
        return row;
    }

    private EditText input(String hint, String value, int type) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setText(value);
        e.setTextColor(ink);
        e.setHintTextColor(muted);
        e.setSingleLine((type & InputType.TYPE_TEXT_FLAG_MULTI_LINE) == 0);
        e.setInputType(type);
        e.setTextSize(14);
        e.setPadding(dp(10), dp(8), dp(10), dp(8));
        e.setBackground(box(panel, line, 10));
        return e;
    }

    private LinearLayout labeledField(String label, View field) {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.addView(text(label, 12, muted, Typeface.BOLD));
        wrap.addView(field, fullWithTop(2));
        return wrap;
    }

    private Switch toggle(String text) {
        Switch s = new Switch(this);
        s.setText(text);
        s.setTextColor(ink);
        s.setTextSize(13);
        return s;
    }

    private Button button(String label, int bgColor, int textColor) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextColor(textColor);
        b.setTextSize(13);
        b.setAllCaps(false);
        b.setBackground(box(bgColor, bgColor, 12));
        return b;
    }

    private TextView text(String value, int sp, int color, int style) {
        TextView t = new TextView(this);
        t.setText(value);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setTypeface(Typeface.DEFAULT, style);
        t.setPadding(0, dp(4), 0, dp(4));
        return t;
    }

    private void toggleMenu() {
        menu.setVisibility(menu.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE);
    }

    private LinearLayout.LayoutParams full() {
        return new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
    }

    private LinearLayout.LayoutParams fullWithTop(int topDp) {
        LinearLayout.LayoutParams lp = full();
        lp.setMargins(0, dp(topDp), 0, 0);
        return lp;
    }

    private LinearLayout.LayoutParams weight() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
        lp.setMargins(dp(4), 0, dp(4), 0);
        return lp;
    }

    private LinearLayout.LayoutParams fixed(int widthDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(widthDp), LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(4), 0, dp(4), 0);
        return lp;
    }

    private int intValue(EditText input, int fallback) {
        try {
            return input == null ? fallback : Integer.parseInt(input.getText().toString().trim());
        } catch (Exception ignored) {
            return fallback;
        }
    }

    private double doubleValue(EditText input, double fallback) {
        try {
            return input == null ? fallback : Double.parseDouble(input.getText().toString().trim());
        } catch (Exception ignored) {
            return fallback;
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private final class ResultsAdapter extends BaseAdapter {
        private final ArrayList<ScanResult> rows = new ArrayList<>();
        private Set<String> selected = Set.of();

        void update(List<ScanResult> newRows, Set<String> newSelected) {
            rows.clear();
            rows.addAll(newRows);
            selected = newSelected;
            notifyDataSetChanged();
        }

        @Override public int getCount() {
            return rows.size();
        }

        @Override public ScanResult getItem(int position) {
            return rows.get(position);
        }

        @Override public long getItemId(int position) {
            return getItem(position).ip.hashCode();
        }

        @Override public View getView(int position, View convertView, ViewGroup parent) {
            RowHolder holder;
            if (convertView == null) {
                LinearLayout row = new LinearLayout(MainActivity.this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(10), dp(10), dp(10), dp(10));
                CheckBox box = new CheckBox(MainActivity.this);
                LinearLayout texts = new LinearLayout(MainActivity.this);
                texts.setOrientation(LinearLayout.VERTICAL);
                TextView ip = text("", 15, ink, Typeface.BOLD);
                TextView meta = text("", 12, muted, Typeface.NORMAL);
                texts.addView(ip);
                texts.addView(meta);
                row.addView(box, fixed(44));
                row.addView(texts, weight());
                holder = new RowHolder(row, box, ip, meta);
                row.setTag(holder);
                convertView = row;
            } else {
                holder = (RowHolder) convertView.getTag();
            }

            ScanResult r = getItem(position);
            boolean isSelected = selected.contains(r.ip);
            holder.ip.setText(r.ip);
            holder.box.setContentDescription("Select " + r.ip);
            holder.box.setChecked(isSelected);
            holder.meta.setText(resultMeta(r));
            convertView.setBackground(box(isSelected ? soft : (controller.darkMode ? Color.rgb(15, 24, 33) : Color.rgb(250, 252, 253)), isSelected ? accent : line, 12));
            holder.box.setOnClickListener(v -> controller.toggleSelection(r.ip));
            convertView.setOnClickListener(v -> controller.toggleSelection(r.ip));
            return convertView;
        }

        private String resultMeta(ScanResult r) {
            String speedText = r.speedTesting ? "testing speed..." : r.speedTested ? String.format(Locale.US, "%.2f MB/s", r.speedMbps) : "queued for latency only";
            if (r.speedFailed) speedText = "speed failed";
            return String.format(Locale.US, "%s  |  %d ms  |  %.0f%% loss  |  %d/%d replies",
                    speedText, r.latencyMs, r.lossRate() * 100.0, r.received, r.sent);
        }
    }

    private static final class RowHolder {
        final LinearLayout row;
        final CheckBox box;
        final TextView ip;
        final TextView meta;

        RowHolder(LinearLayout row, CheckBox box, TextView ip, TextView meta) {
            this.row = row;
            this.box = box;
            this.ip = ip;
            this.meta = meta;
        }
    }
}
