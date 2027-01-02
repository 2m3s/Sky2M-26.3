package com.epic60869.sky2m.features.mining.extras;

import java.util.List;

/** All durations in seconds. Compare extra time spent mining with repeating the spawn/loot cycle. */
final class ShaftValues {
    record Sample(String code, double search, double visit, double mining, double gems, double loot, double keys,
                  double consumables) {
        double costs() { return keys + consumables; }
        double net() { return gems + loot - costs(); }
    }
    record Estimate(String verdict, int samples, double seconds, double expected, double advantage, double spawn) {}
    record Upgrade(double perHour, double paybackHours) {}

    static double spawn(List<Sample> history) {
        return history.stream().mapToDouble(Sample::search).filter(v -> v > 0).average().orElse(0);
    }

    static Estimate estimate(List<Sample> history, String code) {
        double spawn = spawn(history);
        var matches = history.stream().filter(r -> r.code.equals(code) && r.mining > 0).toList();
        int n = matches.size();
        double seconds = matches.stream().mapToDouble(Sample::mining).average().orElse(0);
        double expected = matches.stream().mapToDouble(r -> r.gems - r.consumables).average().orElse(0);
        double cycle = spawn + history.stream().mapToDouble(r -> Math.max(0, r.visit - r.mining)).average().orElse(0);
        double alternative = history.stream().mapToDouble(r -> r.loot - r.keys).average().orElse(0);
        double advantage = expected - (cycle > 0 ? seconds * alternative / cycle : 0);
        String verdict = n < 2 || spawn <= 0 || history.size() < 3 || matches.stream().noneMatch(r -> r.gems > 0) ? "Learning"
            : Math.abs(advantage) <= expected * .1 ? "Your call" : advantage > 0 ? "Mine" : "Skip";
        return new Estimate(verdict, n, seconds, expected, advantage, spawn);
    }

    static Upgrade upgrade(List<Sample> history, double cost, double percent) {
        double time = history.stream().mapToDouble(r -> r.visit + r.search).sum();
        double extra = time > 0 ? history.stream().mapToDouble(Sample::gems).sum() * 36 * percent / time : 0;
        return new Upgrade(extra, extra > 0 ? cost / extra : Double.POSITIVE_INFINITY);
    }
}
