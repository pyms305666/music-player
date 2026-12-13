package app.musicplayer.lyrics;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.Strictness;
import com.google.gson.stream.JsonReader;

import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/** 歌词渠道共用的 Gson 安全解析辅助，避免重复空值与类型判断。 */
final class GsonHelper {
    private static final Pattern TRAILING_COMMA = Pattern.compile(",\\s*([}\\]])");

    private GsonHelper() {}

    static JsonObject parseObject(String json) {
        JsonElement parsed = parseLenient(json);
        return parsed != null && parsed.isJsonObject() ? parsed.getAsJsonObject() : null;
    }

    static JsonArray parseArray(String json) {
        JsonElement parsed = parseLenient(json);
        return parsed != null && parsed.isJsonArray() ? parsed.getAsJsonArray() : null;
    }

    private static JsonElement parseLenient(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return readLenient(json);
        } catch (RuntimeException firstError) {
            try {
                return readLenient(TRAILING_COMMA.matcher(json).replaceAll("$1"));
            } catch (RuntimeException ignored) {
                return null;
            }
        }
    }

    private static JsonElement readLenient(String json) {
        JsonReader reader = new JsonReader(new StringReader(json));
        reader.setStrictness(Strictness.LENIENT);
        return JsonParser.parseReader(reader);
    }

    static JsonObject obj(JsonObject parent, String key) {
        if (parent == null || key == null) {
            return null;
        }
        JsonElement el = parent.get(key);
        return el != null && el.isJsonObject() ? el.getAsJsonObject() : null;
    }

    static JsonArray arr(JsonObject parent, String key) {
        if (parent == null || key == null) {
            return null;
        }
        JsonElement el = parent.get(key);
        return el != null && el.isJsonArray() ? el.getAsJsonArray() : null;
    }

    static String str(JsonObject parent, String... keys) {
        if (parent == null || keys == null) {
            return null;
        }
        for (String key : keys) {
            JsonElement el = parent.get(key);
            if (el != null && el.isJsonPrimitive()) {
                String text = el.getAsString();
                if (text != null && !text.isBlank()) {
                    return text;
                }
            }
        }
        return null;
    }

    static long num(JsonObject parent, String... keys) {
        if (parent == null || keys == null) {
            return 0L;
        }
        for (String key : keys) {
            JsonElement el = parent.get(key);
            if (el != null && el.isJsonPrimitive()) {
                try {
                    return Math.round(Double.parseDouble(el.getAsString()));
                } catch (NumberFormatException ignored) {
                }
            }
        }
        return 0L;
    }

    static String joinNames(JsonArray array, String field) {
        if (array == null || array.isEmpty()) {
            return "";
        }
        List<String> names = new ArrayList<>();
        for (JsonElement element : array) {
            if (!element.isJsonObject()) {
                continue;
            }
            String name = str(element.getAsJsonObject(), field);
            if (name != null && !name.isBlank()) {
                names.add(name.trim());
            }
        }
        return String.join(" / ", names);
    }

    static String readableName(String trackName, String artistName) {
        if (trackName == null || trackName.isBlank()) {
            return "搜索结果";
        }
        if (artistName == null || artistName.isBlank()) {
            return trackName;
        }
        return artistName + " - " + trackName;
    }
}
