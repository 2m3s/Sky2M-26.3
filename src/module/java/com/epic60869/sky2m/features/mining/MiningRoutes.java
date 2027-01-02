package com.epic60869.sky2m.features.mining;

import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;

final class MiningRoutes {
    private static final Map<String,List<BlockPos>> BUILT_IN = loadRoutes();

    private static Map<String,List<BlockPos>> loadRoutes() {
        Map<String,List<BlockPos>> routes = new LinkedHashMap<>();
        try (var reader = new InputStreamReader(Objects.requireNonNull(
                MiningRoutes.class.getResourceAsStream("/assets/sky2m/mining/routes.json")), StandardCharsets.UTF_8)) {
            for (var route : JsonParser.parseReader(reader).getAsJsonObject().entrySet()) {
                List<BlockPos> points = new ArrayList<>();
                for (var entry : route.getValue().getAsJsonArray()) {
                    var p = entry.getAsJsonArray();
                    points.add(new BlockPos(p.get(0).getAsInt(), p.get(1).getAsInt(), p.get(2).getAsInt()));
                }
                if (!points.isEmpty()) routes.put(route.getKey(), List.copyOf(points));
            }
        } catch (Exception e) {
            System.err.println("[Sky2M] Could not load built-in mining routes: " + e);
        }
        return Collections.unmodifiableMap(routes);
    }

    static Set<String> names() { return BUILT_IN.keySet(); }

    static List<BlockPos> pack(String code) {
        String key = switch (code) {
            case "JASP_C", "RUBY_C", "OPAL_C", "ONYX_C", "PERI_C", "CITR_C", "AQUA_C" -> "CRYSTAL";
            default -> code;
        };
        return BUILT_IN.getOrDefault(key, List.of());
    }

    static String category(String code) {
        if (code.endsWith("_C")) return "crystal";
        return switch (code) {
            case "TUNG_1" -> "tungsten_shaft";
            case "JASP_1" -> "jasper";
            default -> "";
        };
    }

    // SCT's public Kotlin API, without a hard mod dependency or borrowing its API credentials.
    static List<BlockPos> sct(String code) {
        String category = category(code);
        if (category.isEmpty()) return List.of();
        try {
            Class<?> api = Class.forName("io.github.chindeaone.collectiontracker.utils.world.WaypointsUtils",
                false, Minecraft.class.getClassLoader());
            var result = api.getMethod("getWaypointsForCategory", String.class).invoke(api.getField("INSTANCE").get(null), category);
            List<BlockPos> out = new ArrayList<>();
            if (result instanceof List<?> points) for (Object pair : points) {
                if (pair.getClass().getMethod("getSecond").invoke(pair) instanceof BlockPos p) out.add(p);
            }
            return out;
        } catch (ReflectiveOperationException | LinkageError ignored) { return List.of(); }
    }
}
