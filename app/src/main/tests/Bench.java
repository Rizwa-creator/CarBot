import com.carbot.app.engine.*;
import com.carbot.app.routing.*;
import com.carbot.app.vehicle.*;
import java.util.*;

public class Bench {
    public static void main(String[] a) throws Exception {
        int N = 220;                                          // 220 x 220 = 48,400 junctions, ~190k directed edges
        OsmData d = new OsmData();
        for (int r = 0; r < N; r++) for (int c = 0; c < N; c++) d.nodes.put((long) r * 1000 + c + 1, new double[]{31.40 + r * 0.0009, 74.20 + c * 0.0009});
        long id = 1; Random rnd = new Random(1);
        for (int r = 0; r < N; r++) { long[] ids = new long[N]; for (int c = 0; c < N; c++) ids[c] = (long) r * 1000 + c + 1;
            Map<String,String> t = new HashMap<>(); t.put("highway", r % 12 == 0 ? "primary" : r % 5 == 0 ? "secondary" : "residential"); t.put("name", "Row " + r);
            d.ways.add(new OsmData.Way(id++, ids, t)); }
        for (int c = 0; c < N; c++) { long[] ids = new long[N]; for (int r = 0; r < N; r++) ids[r] = (long) r * 1000 + c + 1;
            Map<String,String> t = new HashMap<>(); t.put("highway", c % 12 == 0 ? "primary" : c % 5 == 0 ? "secondary" : "residential"); t.put("name", "Col " + c);
            d.ways.add(new OsmData.Way(id++, ids, t)); }
        EngineConfig cfg = EngineConfig.defaults();
        long t0 = System.nanoTime();
        RoadGraph g = OsmGraphBuilder.build(d, cfg);
        long t1 = System.nanoTime();
        System.out.printf("graph: %d nodes, %d edges, built in %d ms%n", g.nodeCount, g.edgeCount, (t1 - t0) / 1_000_000);
        TrafficModel tm = TrafficModel.neutral();
        LatLon from = new LatLon(31.4005, 74.2005), to = new LatLon(31.4 + (N - 2) * 0.0009, 74.2 + (N - 2) * 0.0009);
        for (VehicleKind k : new VehicleKind[]{VehicleKind.CAR, VehicleKind.BIKE, VehicleKind.TRUCK}) {
            long s = System.nanoTime();
            List<EngineRoute> rs = RouteEngine.compute(g, from, to, VehicleRules.from(k, null), tm, new TrafficModel.Conditions(8, false, false), cfg);
            System.out.printf("%s: %d routes in %d ms (%.1f km, %.1f km, ...)%n", k, rs.size(), (System.nanoTime() - s) / 1_000_000, rs.get(0).meters / 1000, rs.size() > 1 ? rs.get(1).meters / 1000 : 0);
        }
    }
}
