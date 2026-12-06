package com.carbot.app.vehicle;

import java.util.ArrayList;
import java.util.List;

/** Minimal RFC 4180 CSV reader (quoted fields, doubled quotes, CRLF). */
public final class CsvReader {
    private CsvReader() { }

    public static List<String[]> parse(String text) {
        List<String[]> rows = new ArrayList<>();
        if (text == null) return rows;
        if (text.startsWith("\uFEFF")) text = text.substring(1);
        List<String> row = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean inQuotes = false;
        boolean any = false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < text.length() && text.charAt(i + 1) == '"') {
                        cur.append('"');
                        i++;
                    } else {
                        inQuotes = false;
                    }
                } else {
                    cur.append(c);
                }
            } else if (c == '"') {
                inQuotes = true;
                any = true;
            } else if (c == ',') {
                row.add(cur.toString());
                cur.setLength(0);
                any = true;
            } else if (c == '\n' || c == '\r') {
                if (c == '\r' && i + 1 < text.length() && text.charAt(i + 1) == '\n') i++;
                if (any || cur.length() > 0) {
                    row.add(cur.toString());
                    rows.add(row.toArray(new String[0]));
                }
                row = new ArrayList<>();
                cur.setLength(0);
                any = false;
            } else {
                cur.append(c);
                any = true;
            }
        }
        if (any || cur.length() > 0) {
            row.add(cur.toString());
            rows.add(row.toArray(new String[0]));
        }
        return rows;
    }
}
