package fr.terresbrisees.data;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;

/** A schematic that is only loaded when something needs it. */
public final class SchematicRef {
    private static final int CACHE_SIZE = 48;
    private static final Map<SchematicRef, Schematic> CACHE = new LinkedHashMap<>(32, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<SchematicRef, Schematic> eldest) {
            return size() > CACHE_SIZE;
        }
    };

    private final Supplier<Schematic> loader;
    private Schematic fixed;

    private SchematicRef(Supplier<Schematic> loader, Schematic fixed) {
        this.loader = loader;
        this.fixed = fixed;
    }

    public static SchematicRef lazy(Supplier<Schematic> loader) {
        return new SchematicRef(loader, null);
    }

    /** A client-side reference, empty until the server sends the blocks. */
    public static SchematicRef remote() {
        return new SchematicRef(null, null);
    }

    public void set(Schematic schematic) {
        fixed = schematic;
    }

    public void drop() {
        if (loader == null) {
            fixed = null;
        }
    }

    public boolean available() {
        return loader != null || fixed != null;
    }

    public Schematic get() {
        if (fixed != null || loader == null) {
            return fixed;
        }
        synchronized (CACHE) {
            Schematic s = CACHE.get(this);
            if (s == null) {
                s = loader.get();
                CACHE.put(this, s);
            }
            return s;
        }
    }

    public static void clearCache() {
        synchronized (CACHE) {
            CACHE.clear();
        }
    }

    public static int cached() {
        synchronized (CACHE) {
            return CACHE.size();
        }
    }
}
