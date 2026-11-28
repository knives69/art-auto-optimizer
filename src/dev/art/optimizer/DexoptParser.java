package dev.art.optimizer;

import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parser eficiente para `dumpsys package dexopt` y `dumpsys package <pkg>`.
 * Soporta multi-ABI (toma el filtro más bajo para evitar falsos positivos),
 * ignora estados internos kOat* y corta antes de dex secundarios.
 */
public class DexoptParser {

    private static final Pattern STATUS_PATTERN = Pattern.compile("status=([A-Za-z-]+)");
    private static final Pattern FILTER_PATTERN = Pattern.compile("compilation_filter=([a-z-]+)");
    private static final String SECONDARY_MARKER = "known secondary dex files";

    public static class PackageDexState {
        public final String filter;
        public final boolean isSpeed;
        public final boolean isSpeedProfile;
        public final boolean isCmdlineVerify;

        public PackageDexState(String filter, boolean isSpeed, boolean isSpeedProfile, boolean isCmdlineVerify) {
            this.filter = filter;
            this.isSpeed = isSpeed;
            this.isSpeedProfile = isSpeedProfile;
            this.isCmdlineVerify = isCmdlineVerify;
        }

        public boolean satisfiesTarget(String targetMode) {
            if ("speed-profile".equals(targetMode)) {
                return isSpeed || isSpeedProfile;
            }
            return isSpeed;
        }
    }

    public static Map<String, PackageDexState> parseAll(String dexoptDump) {
        Map<String, PackageDexState> result = new HashMap<>();
        if (dexoptDump == null || dexoptDump.isEmpty()) return result;

        String[] lines = dexoptDump.split("\n");
        for (int i = 0; i < lines.length; i++) {
            String trimmed = lines[i].trim();
            if (trimmed.length() > 2 && trimmed.startsWith("[") && trimmed.endsWith("]")) {
                String pkg = trimmed.substring(1, trimmed.length() - 1);
                if (!pkg.contains(" ") && pkg.contains(".")) {
                    PackageDexState parsed = parseBlock(lines, i);
                    if (parsed != null && !result.containsKey(pkg)) {
                        result.put(pkg, parsed);
                    }
                }
            }
        }
        return result;
    }

    public static PackageDexState parseSingle(String packageDump, String packageName) {
        if (packageDump == null || packageDump.isEmpty() || packageName == null) {
            return new PackageDexState("desconocido", false, false, false);
        }

        String[] lines = packageDump.split("\n");
        String header = "[" + packageName + "]";
        for (int i = 0; i < lines.length; i++) {
            if (header.equals(lines[i].trim())) {
                PackageDexState parsed = parseBlock(lines, i);
                if (parsed != null) return parsed;
            }
        }
        return new PackageDexState("sin optimizar", false, false, false);
    }

    private static PackageDexState parseBlock(String[] lines, int startIndex) {
        int headerIndent = indentOf(lines[startIndex]);
        boolean mentioned = false;
        boolean unresolved = false;
        boolean cmdlineVerify = false;
        String lowestFilter = null;
        int lowestRank = Integer.MAX_VALUE;

        for (int i = startIndex + 1; i < lines.length; i++) {
            String line = lines[i];
            String trimmedStart = trimStart(line);
            if (trimmedStart.startsWith("[") && indentOf(line) == headerIndent) {
                break;
            }
            String lower = line.toLowerCase();
            if (lower.contains(SECONDARY_MARKER)) {
                break;
            }
            if (!lower.contains("status=") && !lower.contains("compilation_filter")) {
                continue;
            }

            mentioned = true;
            String filter = extractFilter(lower);
            if (filter == null) {
                unresolved = true;
                continue;
            }

            if ("verify".equals(filter) && lower.contains("reason=cmdline")) {
                cmdlineVerify = true;
            }

            int r = rank(filter);
            if (r < lowestRank) {
                lowestRank = r;
                lowestFilter = filter;
            }
        }

        if (!mentioned) return null;
        if (unresolved || lowestFilter == null) {
            return new PackageDexState("desconocido", false, false, false);
        }

        return new PackageDexState(
            lowestFilter,
            "speed".equals(lowestFilter),
            "speed-profile".equals(lowestFilter),
            cmdlineVerify && "verify".equals(lowestFilter)
        );
    }

    private static String extractFilter(String lowerLine) {
        Matcher m = STATUS_PATTERN.matcher(lowerLine);
        while (m.find()) {
            String token = m.group(1);
            if (token != null && !token.startsWith("k")) {
                return token;
            }
        }
        Matcher fm = FILTER_PATTERN.matcher(lowerLine);
        if (fm.find()) {
            return fm.group(1);
        }
        return null;
    }

    private static int rank(String filter) {
        if ("speed".equals(filter)) return 2;
        if ("speed-profile".equals(filter)) return 1;
        return 0;
    }

    private static int indentOf(String line) {
        int count = 0;
        while (count < line.length() && Character.isWhitespace(line.charAt(count))) {
            count++;
        }
        return count;
    }

    private static String trimStart(String s) {
        int i = indentOf(s);
        return i >= s.length() ? "" : s.substring(i);
    }
}
