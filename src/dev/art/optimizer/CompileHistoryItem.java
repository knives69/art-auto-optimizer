package dev.art.optimizer;

import org.json.JSONException;
import org.json.JSONObject;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class CompileHistoryItem {
    public final String packageName;
    public final String label;
    public final String filter;
    public final long timestamp;
    public final boolean success;
    public final String trigger; // "install", "daily", "catchup", "manual"

    public CompileHistoryItem(String packageName, String label, String filter, long timestamp, boolean success, String trigger) {
        this.packageName = packageName != null ? packageName : "";
        this.label = (label != null && !label.isEmpty()) ? label : this.packageName;
        this.filter = filter != null ? filter : "speed";
        this.timestamp = timestamp > 0 ? timestamp : System.currentTimeMillis();
        this.success = success;
        this.trigger = trigger != null ? trigger : "auto";
    }

    public JSONObject toJsonObject() {
        JSONObject obj = new JSONObject();
        try {
            obj.put("pkg", packageName);
            obj.put("lbl", label);
            obj.put("flt", filter);
            obj.put("ts", timestamp);
            obj.put("ok", success);
            obj.put("trg", trigger);
        } catch (JSONException ignored) {}
        return obj;
    }

    public static CompileHistoryItem fromJsonObject(JSONObject obj) {
        if (obj == null) return null;
        String pkg = obj.optString("pkg", "");
        String lbl = obj.optString("lbl", pkg);
        String flt = obj.optString("flt", "speed");
        long ts = obj.optLong("ts", System.currentTimeMillis());
        boolean ok = obj.optBoolean("ok", true);
        String trg = obj.optString("trg", "auto");
        return new CompileHistoryItem(pkg, lbl, flt, ts, ok, trg);
    }

    public String getFormattedDate() {
        SimpleDateFormat sdf = new SimpleDateFormat("dd/MM HH:mm", Locale.getDefault());
        return sdf.format(new Date(timestamp));
    }

    public String getRelativeTime() {
        long diff = System.currentTimeMillis() - timestamp;
        if (diff < 60 * 1000L) {
            return "Hace un momento";
        } else if (diff < 60 * 60 * 1000L) {
            long mins = diff / (60 * 1000L);
            return "Hace " + mins + " min";
        } else if (diff < 24 * 60 * 60 * 1000L) {
            long hours = diff / (60 * 60 * 1000L);
            return "Hace " + hours + " h";
        } else {
            long days = diff / (24 * 60 * 60 * 1000L);
            return "Hace " + days + " d";
        }
    }

    public String getTriggerLabel() {
        if ("install".equalsIgnoreCase(trigger)) return "Instalación";
        if ("daily".equalsIgnoreCase(trigger)) return "Diario";
        if ("catchup".equalsIgnoreCase(trigger)) return "Al abrir";
        if ("manual".equalsIgnoreCase(trigger)) return "Manual";
        return "Auto";
    }
}
