package fr.terresbrisees.data;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.resources.Identifier;
import net.minecraft.util.GsonHelper;

/**
 * Expands a quest template into ordinary quest definitions.
 * Placeholders are ${name}. A string that is exactly one placeholder keeps the parameter's JSON type.
 */
final class QuestTemplate {
    private static final Pattern PARAM = Pattern.compile("\\$\\{([a-zA-Z0-9_]+)}");

    private QuestTemplate() {}

    static Map<Identifier, JsonObject> expand(JsonObject template) {
        JsonObject body = GsonHelper.getAsJsonObject(template, "quest");
        JsonObject defaults = GsonHelper.getAsJsonObject(template, "defaults", new JsonObject());
        Map<Identifier, JsonObject> out = new LinkedHashMap<>();
        if (template.has("range")) {
            JsonObject range = GsonHelper.getAsJsonObject(template, "range");
            int from = GsonHelper.getAsInt(range, "from");
            int to = GsonHelper.getAsInt(range, "to");
            String idPattern = GsonHelper.getAsString(range, "id");
            JsonObject cycle = GsonHelper.getAsJsonObject(range, "cycle", new JsonObject());
            JsonObject curves = GsonHelper.getAsJsonObject(range, "curves", new JsonObject());
            JsonObject overrides = GsonHelper.getAsJsonObject(range, "overrides", new JsonObject());
            var skip = GsonHelper.getAsJsonArray(range, "skip", new JsonArray());
            for (int level = from; level <= to; level++) {
                if (skip.contains(new JsonPrimitive(level))) {
                    continue;
                }
                JsonObject params = defaults.deepCopy();
                params.addProperty("level", level);
                for (var e : cycle.entrySet()) {
                    JsonArray values = e.getValue().getAsJsonArray();
                    params.add(e.getKey(), values.get((level - from) % values.size()));
                }
                for (var e : curves.entrySet()) {
                    JsonObject c = e.getValue().getAsJsonObject();
                    double v = GsonHelper.getAsDouble(c, "base", 0) + GsonHelper.getAsDouble(c, "per_level", 0) * (level - from);
                    params.addProperty(e.getKey(), (int) Math.min(GsonHelper.getAsInt(c, "max", Integer.MAX_VALUE), Math.round(v)));
                }
                if (overrides.has(String.valueOf(level))) {
                    for (var e : overrides.getAsJsonObject(String.valueOf(level)).entrySet()) {
                        params.add(e.getKey(), e.getValue());
                    }
                }
                Identifier id = Identifier.parse(substitute(new JsonPrimitive(idPattern), params).getAsString());
                out.put(id, substitute(body, params).getAsJsonObject());
            }
        }
        for (JsonElement el : GsonHelper.getAsJsonArray(template, "instances", new JsonArray())) {
            JsonObject inst = el.getAsJsonObject();
            JsonObject params = defaults.deepCopy();
            for (var e : GsonHelper.getAsJsonObject(inst, "params", new JsonObject()).entrySet()) {
                params.add(e.getKey(), e.getValue());
            }
            out.put(Identifier.parse(GsonHelper.getAsString(inst, "id")), substitute(body, params).getAsJsonObject());
        }
        return out;
    }

    private static JsonElement substitute(JsonElement el, JsonObject params) {
        if (el.isJsonObject()) {
            JsonObject o = new JsonObject();
            for (var e : el.getAsJsonObject().entrySet()) {
                o.add(e.getKey(), substitute(e.getValue(), params));
            }
            return o;
        }
        if (el.isJsonArray()) {
            JsonArray a = new JsonArray();
            for (JsonElement e : el.getAsJsonArray()) {
                a.add(substitute(e, params));
            }
            return a;
        }
        if (el.isJsonPrimitive() && el.getAsJsonPrimitive().isString()) {
            String s = el.getAsString();
            Matcher m = PARAM.matcher(s);
            if (m.matches()) {
                return param(params, m.group(1)).deepCopy();
            }
            m.reset();
            StringBuilder sb = new StringBuilder();
            while (m.find()) {
                m.appendReplacement(sb, Matcher.quoteReplacement(param(params, m.group(1)).getAsString()));
            }
            m.appendTail(sb);
            return new JsonPrimitive(sb.toString());
        }
        return el;
    }

    private static JsonElement param(JsonObject params, String name) {
        JsonElement v = params.get(name);
        if (v == null) {
            throw new IllegalArgumentException("paramètre de gabarit manquant " + name);
        }
        return v;
    }
}
