package com.epic60869.sky2m.features.mining;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** Run with -ea on the module classpath. An optional output path captures native waypoint JSON. */
public final class MiningRoutesTest {
    public static void main(String[] args) throws Exception {
        var convert = OrderedWaypoints.class.getDeclaredMethod("waypoints", List.class);
        var parse = OrderedWaypoints.class.getDeclaredMethod("coleweight", String.class);
        convert.setAccessible(true);
        parse.setAccessible(true);
        var gson = new Gson();
        var result = new JsonObject();
        int total = 0;
        assert MiningRoutes.names().size() == 19;
        for (var name : MiningRoutes.names()) {
            var points = MiningRoutes.pack(name);
            assert !points.isEmpty() : name;
            JsonArray waypoints = gson.toJsonTree(convert.invoke(null, points)).getAsJsonArray();
            assert waypoints.size() == points.size();
            for (int i = 0; i < points.size(); i++) {
                var wp = waypoints.get(i).getAsJsonObject();
                var p = points.get(i);
                assert wp.get("x").getAsInt() == p.getX();
                assert wp.get("y").getAsInt() == p.getY();
                assert wp.get("z").getAsInt() == p.getZ();
                assert wp.get("number").getAsInt() == i + 1;
                assert wp.getAsJsonObject("options").get("name").getAsString().equals(String.valueOf(i + 1));
            }
            assert gson.toJsonTree(parse.invoke(null, waypoints.toString())).equals(waypoints) : name;
            result.add(name, waypoints);
            total += points.size();
        }
        for (String gem : List.of("JASP","RUBY","OPAL","ONYX","PERI","CITR","AQUA"))
            assert MiningRoutes.pack(gem + "_C").equals(MiningRoutes.pack("CRYSTAL"));
        assert MiningRoutes.pack("SAPP_1").size() == 50;
        assert MiningRoutes.pack("TUNG_1").isEmpty();
        assert MiningRoutes.pack("PERIDOT").size() == 24;
        assert total == 1387;
        if (args.length > 0) Files.writeString(Path.of(args[0]), result.toString());
        System.out.println("Passed: " + result.size() + " routes, " + total + " waypoints, 7 crystal aliases");
    }
}
