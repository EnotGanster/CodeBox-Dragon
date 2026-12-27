package com.example.codeboxtest;

import android.content.Context;
import android.content.res.Resources;
import java.io.IOException;
import java.io.InputStream;
import java.io.SequenceInputStream;
import java.util.Collections;
import java.util.ArrayList;

/** Read a legacy whole tool or the numbered resources packaged in Preview 10. */
final class DragonRaw {
    private DragonRaw() {}
    static int id(Context app, String name) {
        Resources res = app.getResources();
        int whole = res.getIdentifier(name, "raw", app.getPackageName());
        return whole != 0 ? whole : res.getIdentifier(name + "_chunk00", "raw", app.getPackageName());
    }
    static InputStream open(Context app, int first) throws IOException {
        Resources res = app.getResources();
        String entry = res.getResourceEntryName(first);
        if (!entry.endsWith("_chunk00")) return res.openRawResource(first);
        String base = entry.substring(0, entry.length() - 8);
        int count;
        switch (base) {
            case "dragon_tool_android": count = 7; break;
            case "dragon_tool_bundletool": count = 5; break;
            case "dragon_tool_d8_part1":
            case "dragon_tool_d8_part2": count = 8; break;
            default: throw new IOException("Неизвестный ресурс " + base);
        }
        ArrayList<InputStream> streams = new ArrayList<>();
        try {
            for (int i = 0; i < count; i++) {
                String name = base + "_chunk0" + i;
                int id = res.getIdentifier(name, "raw", app.getPackageName());
                if (id == 0) throw new IOException("Нет части " + name);
                streams.add(res.openRawResource(id));
            }
            return new SequenceInputStream(Collections.enumeration(streams));
        } catch (IOException | RuntimeException e) {
            for (InputStream stream : streams) try { stream.close(); } catch (IOException ignored) {}
            throw e;
        }
    }
}
