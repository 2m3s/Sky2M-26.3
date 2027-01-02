package com.epic60869.sky2m.features.mining.extras;

import com.google.gson.JsonParser;
import net.minecraft.core.BlockPos;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

final class CorpseLocations {
    private static final Map<String,List<BlockPos>> spots = new HashMap<>();

    private static BufferedReader data(String name) {
        return new BufferedReader(new InputStreamReader(Objects.requireNonNull(
            CorpseLocations.class.getResourceAsStream("/assets/sky2m/mining/" + name)), StandardCharsets.UTF_8));
    }

    private static void add(String id, double x, double y, double z) {
        var list = spots.computeIfAbsent(id, k -> new ArrayList<>());
        BlockPos p = BlockPos.containing(x,y,z);
        if (list.stream().noneMatch(q -> q.distSqr(p) <= 4)) list.add(p);
    }

    static List<BlockPos> forLayout(String id) {
        if (spots.isEmpty()) {
            try (var file = data("corpse_spots.txt")) {
                for (String line : file.lines().toList()) {
                    String[] row = line.split("#",2)[0].split(" = ");
                    if (row.length != 2 || row[0].equals("complete")) continue;
                    for (String point : row[1].split(",")) {
                        String[] p = point.trim().split("\\s+");
                        add(row[0], Double.parseDouble(p[0]), Double.parseDouble(p[1]), Double.parseDouble(p[2]));
                    }
                }
            } catch (Exception e) { System.err.println("[Sky2M] Corpse positions: " + e); }
            try (var file = data("corpse_spawns.json")) {
                for (var type : JsonParser.parseReader(file).getAsJsonObject().entrySet()) {
                    for (var variant : type.getValue().getAsJsonObject().entrySet()) {
                        String key = type.getKey() + "_" + switch (variant.getKey()) {
                            case "CRYSTAL" -> "C";
                            case "TWO" -> "2";
                            default -> type.getKey().equals("LITT") ? "L" : "1";
                        };
                        for (var point : variant.getValue().getAsJsonArray()) {
                            String[] p = point.getAsString().split(",");
                            add(key, Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2]));
                        }
                    }
                }
            } catch (Exception e) { System.err.println("[Sky2M] Extra corpse positions: " + e); }
        }
        if (id.endsWith("_C")) for (var p : spots.getOrDefault("*_C", List.of()))
            add(id, p.getX(), p.getY(), p.getZ());
        return new ArrayList<>(spots.getOrDefault(id, List.of()));
    }
}
