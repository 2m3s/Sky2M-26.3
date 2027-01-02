package com.epic60869.sky2m.features.mining.extras;

import java.util.List;
import static com.epic60869.sky2m.features.mining.extras.ShaftValues.*;

/** Run with java -ea after compiling alongside ShaftValues.java. */
public final class ShaftValuesTest {
    public static void main(String[] args) {
        var mine = new Sample("JASP_1", 60, 120, 100, 2100, 900, 100, 100);
        var skip = new Sample("AMET_1", 60, 120, 100, 300, 900, 100, 100);
        var tie = new Sample("PERI_C", 60, 120, 100, 1100, 900, 100, 100);
        var runs = List.of(mine, mine, skip, skip, tie, tie);
        assert mine.net() == 2800;
        assert estimate(runs, "JASP_1").verdict().equals("Mine");
        assert estimate(runs, "JASP_1").advantage() == 1000;
        assert estimate(runs, "AMET_1").verdict().equals("Skip");
        assert estimate(runs, "PERI_C").verdict().equals("Your call");
        assert estimate(runs, "PERI_1").verdict().equals("Learning");
        assert estimate(List.of(mine), "JASP_1").verdict().equals("Learning");
        assert spawn(runs) == 60;
        assert upgrade(List.of(mine),8400,10).paybackHours() == 2;
        assert upgrade(List.of(),100,10).perHour() == 0;
        System.out.println("Mineshaft calculator checks passed");
    }
}
