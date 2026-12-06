import com.carbot.app.data.*;
import com.carbot.app.engine.*;
import com.carbot.app.routing.*;
import com.carbot.app.vehicle.*;

import java.io.File;
import java.nio.file.Files;
import java.util.*;

public class TestEngine {
    static int fails = 0, checks = 0;
    static void check(boolean ok, String name) { checks++; if (!ok) { fails++; System.out.println("FAIL: " + name); } }
    static void near(double a, double b, double tol, String name) { check(Math.abs(a - b) <= tol, name + " (" + a + " vs " + b + ")"); }

    // ---------- helpers
    static RoadGraph grid(int rows, int cols, long seed, int accessAll) {
        Random rnd = new Random(seed);
        RoadGraph.Builder b = RoadGraph.builder();
        int[][] id = new int[rows][cols];
        for (int r = 0; r < rows; r++) for (int c = 0; c < cols; c++) id[r][c] = b.addNode(31.50 + r * 0.002, 74.30 + c * 0.002);
        for (int r = 0; r < rows; r++) for (int c = 0; c < cols; c++) {
            if (c + 1 < cols) both(b, id[r][c], id[r][c + 1], rnd, accessAll);
            if (r + 1 < rows) both(b, id[r][c], id[r + 1][c], rnd, accessAll);
        }
        return b.build();
    }
    static void both(RoadGraph.Builder b, int u, int v, Random rnd, int access) {
        // two directions, lengths may differ a little; length is always >= the straight line (needed for the heuristic)
        double chord = 222 * (1 + rnd.nextDouble() * 0.4);
        RoadClass[] cls = {RoadClass.PRIMARY, RoadClass.SECONDARY, RoadClass.RESIDENTIAL};
        RoadClass c = cls[rnd.nextInt(3)];
        b.addEdge(u, v, chord, c.defaultKmh, c, access, "", null, null);
        b.addEdge(v, u, chord * (1 + rnd.nextDouble() * 0.1), c.defaultKmh, c, access, "", null, null);
    }
    static CostModel costTime(RoadGraph g, VehicleRules r) {
        return CostModel.time(g, r, TrafficModel.neutral(), new TrafficModel.Conditions(3, false, false), EngineConfig.defaults());
    }

    // brute force: every simple path cost from s to t
    static void dfs(RoadGraph g, double[] cost, boolean[] allowed, int u, int t, boolean[] vis, double acc, List<Double> out) {
        if (u == t) { out.add(acc); return; }
        vis[u] = true;
        for (int i = g.outStart[u]; i < g.outStart[u + 1]; i++) {
            int e = g.outEdges[i];
            if (!allowed[e] || vis[g.to[e]]) continue;
            dfs(g, cost, allowed, g.to[e], t, vis, acc + cost[e], out);
        }
        vis[u] = false;
    }

    public static void main(String[] a) throws Exception {
        testSearch();
        testYenBruteForce();
        testAccessAndAlternatives();
        testOsmBuilder();
        testEngineEndToEnd();
        testTraffic();
        testVehicles();
        testJsonAndQueries();
        testProviders();
        System.out.println(checks + " checks, " + fails + " failed");
        System.exit(fails == 0 ? 0 : 1);
    }

    // ------------------------------------------------------------------ A*, Dijkstra, reverse Dijkstra
    static void testSearch() {
        RoadGraph g = grid(12, 12, 7, Access.ALL);
        VehicleRules car = VehicleRules.from(VehicleKind.CAR, null);
        for (int pass = 0; pass < 2; pass++) {
            CostModel cm = pass == 0 ? CostModel.distance(g, car.accessBit) : costTime(g, car);
            Search s = new Search(g);
            Random rnd = new Random(11);
            int bad = 0;
            for (int i = 0; i < 60; i++) {
                int src = rnd.nextInt(g.nodeCount), dst = rnd.nextInt(g.nodeCount);
                Path d = s.dijkstra(src, dst, cm.cost, cm.allowed);
                double[] tbl = s.distancesTo(dst, cm.cost, cm.allowed);
                Path geo = s.astar(src, dst, cm.cost, cm.allowed, Heuristic.geo(g, dst, cm.minCostPerMeter), null, null);
                Path both = s.astar(src, dst, cm.cost, cm.allowed, Heuristic.max(Heuristic.table(tbl), Heuristic.geo(g, dst, cm.minCostPerMeter)), null, null);
                if (d == null || geo == null || both == null) { bad++; continue; }
                if (Math.abs(d.cost - geo.cost) > 1e-6 || Math.abs(d.cost - both.cost) > 1e-6 || Math.abs(d.cost - tbl[src]) > 1e-6) bad++;
                // path is connected and costs what it says
                int at = src; double sum = 0;
                for (int e : geo.edges) { if (g.from[e] != at) bad++; at = g.to[e]; sum += cm.cost[e]; }
                if (at != dst || Math.abs(sum - geo.cost) > 1e-6) bad++;
            }
            check(bad == 0, "A* (geo / exact table / both), Dijkstra and reverse Dijkstra agree on 60 random trips (mode " + pass + ")");
        }
        // blocked edges and nodes are respected; unreachable returns null
        CostModel cm = CostModel.distance(g, Access.CAR);
        Search s = new Search(g);
        Path base = s.dijkstra(0, g.nodeCount - 1, cm.cost, cm.allowed);
        boolean[] be = new boolean[g.edgeCount];
        for (int e : base.edges) be[e] = true;
        Path other = s.astar(0, g.nodeCount - 1, cm.cost, cm.allowed, Heuristic.ZERO, be, null);
        boolean disjoint = true; for (int e : other.edges) if (be[e]) disjoint = false;
        check(other != null && disjoint && other.cost >= base.cost, "blocked edges are never used");
        boolean[] bn = new boolean[g.nodeCount]; int[] bnodes = base.nodes(g); for (int i = 1; i <= 3 && i < bnodes.length - 1; i++) bn[bnodes[i]] = true;
        Path viaBlocked = s.astar(0, g.nodeCount - 1, cm.cost, cm.allowed, Heuristic.ZERO, null, bn);
        boolean avoids = true; for (int n : viaBlocked.nodes(g)) if (bn[n]) avoids = false;
        check(avoids, "blocked nodes are never visited");
        boolean[] none = new boolean[g.edgeCount];
        check(s.dijkstra(0, 5, cm.cost, none) == null, "unreachable target returns null");
        check(s.dijkstra(3, 3, cm.cost, cm.allowed).edges.length == 0, "source == target gives an empty path");
    }

    // ------------------------------------------------------------------ Yen vs brute force
    static void testYenBruteForce() {
        int mismatches = 0, sortedBad = 0, loopBad = 0, dupBad = 0;
        for (int seed = 1; seed <= 25; seed++) {
            RoadGraph g = grid(3, 4, seed, Access.ALL);                // 12 nodes: all simple paths can be listed
            CostModel cm = CostModel.distance(g, Access.CAR);
            Search s = new Search(g);
            int src = 0, dst = g.nodeCount - 1;
            List<Double> all = new ArrayList<>();
            dfs(g, cm.cost, cm.allowed, src, dst, new boolean[g.nodeCount], 0, all);
            Collections.sort(all);
            int K = Math.min(8, all.size());
            double[] tbl = s.distancesTo(dst, cm.cost, cm.allowed);
            List<Path> ps = Yen.kShortest(g, s, cm.cost, cm.allowed, src, dst, K, Heuristic.max(Heuristic.table(tbl), Heuristic.geo(g, dst, 1)), Long.MAX_VALUE);
            if (ps.size() != K) { mismatches++; continue; }
            Set<Path> uniq = new HashSet<>(ps);
            if (uniq.size() != ps.size()) dupBad++;
            for (int i = 0; i < K; i++) {
                if (Math.abs(ps.get(i).cost - all.get(i)) > 1e-6) mismatches++;
                if (i > 0 && ps.get(i).cost < ps.get(i - 1).cost - 1e-9) sortedBad++;
                Set<Integer> seen = new HashSet<>();
                for (int n : ps.get(i).nodes(g)) if (!seen.add(n)) loopBad++;
            }
        }
        check(mismatches == 0, "Yen's K cheapest costs equal brute-force enumeration on 25 random graphs");
        check(sortedBad == 0 && dupBad == 0 && loopBad == 0, "Yen's paths are sorted, distinct and loop-free");
        // a deadline stops the search early but still returns what it has
        RoadGraph g = grid(10, 10, 3, Access.ALL); CostModel cm = CostModel.distance(g, Access.CAR); Search s = new Search(g);
        List<Path> early = Yen.kShortest(g, s, cm.cost, cm.allowed, 0, 99, 50, Heuristic.geo(g, 99, 1), System.nanoTime());
        check(early.size() >= 1 && early.size() < 50, "deadline in the past returns a partial list");
    }

    // ------------------------------------------------------------------ access filtering, diversity
    static void testAccessAndAlternatives() {
        // two parallel routes A->B: a short motorway and a longer ordinary road
        RoadGraph.Builder b = RoadGraph.builder();
        int a = b.addNode(31.50, 74.30), m = b.addNode(31.50, 74.33), n = b.addNode(31.52, 74.31), z = b.addNode(31.50, 74.36);
        int motorway = Access.ALL & ~(Access.TWO_WHEELER | Access.THREE_WHEELER);
        b.addEdge(a, m, 2800, 100, RoadClass.MOTORWAY, motorway, "M-2", null, null);
        b.addEdge(m, z, 2800, 100, RoadClass.MOTORWAY, motorway, "M-2", null, null);
        b.addEdge(a, n, 3500, 50, RoadClass.SECONDARY, Access.ALL, "Canal Road", null, null);
        b.addEdge(n, z, 5200, 50, RoadClass.SECONDARY, Access.ALL, "Canal Road", null, null);
        RoadGraph g = b.build();
        for (VehicleKind k : new VehicleKind[]{VehicleKind.CAR, VehicleKind.BIKE, VehicleKind.RICKSHAW}) {
            VehicleRules r = VehicleRules.from(k, null);
            CostModel cm = CostModel.distance(g, r.accessBit);
            Path p = new Search(g).dijkstra(a, z, cm.cost, cm.allowed);
            boolean onMotorway = false; for (int e : p.edges) if (g.roadClassOf(e) == RoadClass.MOTORWAY) onMotorway = true;
            check(onMotorway == (k == VehicleKind.CAR), k + (k == VehicleKind.CAR ? " takes" : " avoids") + " the motorway");
        }
        // a truck-only ban (hgv=no) on the short road
        RoadGraph.Builder b2 = RoadGraph.builder();
        int s0 = b2.addNode(31.5, 74.3), s1 = b2.addNode(31.5, 74.32), s2 = b2.addNode(31.51, 74.31);
        b2.addEdge(s0, s1, 2000, 50, RoadClass.PRIMARY, Access.ALL & ~Access.HGV, "Short", null, null);
        b2.addEdge(s0, s2, 1500, 50, RoadClass.PRIMARY, Access.ALL, "Long", null, null);
        b2.addEdge(s2, s1, 1500, 50, RoadClass.PRIMARY, Access.ALL, "Long", null, null);
        RoadGraph g2 = b2.build();
        CostModel tr = CostModel.distance(g2, VehicleRules.from(VehicleKind.TRUCK, null).accessBit);
        check(new Search(g2).dijkstra(s0, s1, tr.cost, tr.allowed).edges.length == 2, "truck is routed around an hgv=no road");
        CostModel cr = CostModel.distance(g2, Access.CAR);
        check(new Search(g2).dijkstra(s0, s1, cr.cost, cr.allowed).edges.length == 1, "car uses the same road");

        // diversity: identical-overlap paths are rejected, distinct ones kept
        RoadGraph gg = grid(8, 8, 5, Access.ALL);
        CostModel cm = CostModel.distance(gg, Access.CAR); Search s = new Search(gg);
        double[] tbl = s.distancesTo(63, cm.cost, cm.allowed);
        List<Path> many = Yen.kShortest(gg, s, cm.cost, cm.allowed, 0, 63, 30, Heuristic.table(tbl), Long.MAX_VALUE);
        List<Alternatives.Candidate> pool = new ArrayList<>();
        for (Path p : many) pool.add(new Alternatives.Candidate(p, p.lengthMeters(gg), p.cost / 10));
        List<Alternatives.Candidate> chosen = Alternatives.select(gg, pool, 3, 0.8, 1.6);
        boolean okOverlap = true;
        for (int i = 0; i < chosen.size(); i++) for (int j = 0; j < i; j++) if (Alternatives.overlap(gg, chosen.get(i).path, chosen.get(j).path) > 0.8) okOverlap = false;
        check(chosen.size() >= 2 && okOverlap, "selected routes are genuinely different (overlap <= 80%)");
        check(chosen.get(0).meters <= many.get(0).lengthMeters(gg) + 1e-6, "first selected route is the shortest by distance");
        List<Path> pen = Alternatives.penaltyPaths(gg, s, cm.cost, cm.allowed, 0, 63, Heuristic.table(tbl), List.of(many.get(0)), 1.5, 3);
        check(!pen.isEmpty() && !pen.get(0).equals(many.get(0)), "penalty method finds a different route");
        for (Path p : pen) near(p.cost, p.withCost(cm.cost).cost, 1e-9, "penalty paths carry real cost");
    }

    // ------------------------------------------------------------------ OSM -> graph
    static OsmData.Way way(long id, Map<String, String> tags, long... nodes) { return new OsmData.Way(id, nodes, tags); }
    static Map<String, String> tags(String... kv) { Map<String, String> m = new HashMap<>(); for (int i = 0; i < kv.length; i += 2) m.put(kv[i], kv[i + 1]); return m; }

    static void testOsmBuilder() {
        OsmData d = new OsmData();
        // 1---2---3---4   main road (named), node 2 and 3 are shape-only on this way except 3 is a junction
        //         |
        //         5---6   side street, oneway
        double[][] xy = {{31.500, 74.300}, {31.500, 74.301}, {31.500, 74.302}, {31.500, 74.303}, {31.501, 74.302}, {31.501, 74.303}};
        for (int i = 0; i < xy.length; i++) d.nodes.put((long) (i + 1), xy[i]);
        d.ways.add(way(10, tags("highway", "primary", "name", "Canal Road", "maxspeed", "60"), 1, 2, 3, 4));
        d.ways.add(way(11, tags("highway", "residential", "oneway", "yes"), 3, 5, 6));
        d.ways.add(way(12, tags("highway", "footway"), 1, 5));                     // ignored
        d.ways.add(way(13, tags("highway", "service", "access", "private"), 4, 6));   // closed to everyone
        RoadGraph g = OsmGraphBuilder.build(d, EngineConfig.defaults());
        check(g.nodeCount == 4, "junctions only become nodes (1,3,4,5-or-6 ends) -> " + g.nodeCount);
        // main road: 1-3 and 3-4 each both ways = 4 edges; side street 3-6 oneway (5 is shape-only) = 1 edge
        check(g.edgeCount == 5, "edges: 4 two-way + 1 oneway = 5, got " + g.edgeCount);
        int cnt = 0; for (int e = 0; e < g.edgeCount; e++) if (g.names[g.nameId[e]].equals("Canal Road")) cnt++;
        check(cnt == 4, "road name kept on its edges");
        int found = -1; for (int e = 0; e < g.edgeCount; e++) if (g.names[g.nameId[e]].equals("Canal Road") && g.length[e] > 150) found = e;
        List<LatLon> pts = new ArrayList<>(); g.appendEdgePoints(found, pts, true);
        check(pts.size() == 3, "edge 1->3 keeps the shape point of node 2 (3 points), got " + pts.size());
        near(g.length[found], com.carbot.app.routing.GeoMath.distance(31.5, 74.300, 31.5, 74.302), 0.5, "edge length is the sum of its segments");
        near(g.baseSpeed[found], 60, 1e-6, "maxspeed tag used");
        // oneway: no edge from the side-street end back to the junction
        int back = 0; for (int e = 0; e < g.edgeCount; e++) if (g.roadClassOf(e) == RoadClass.RESIDENTIAL) { back++; }
        check(back == 1, "oneway street has a single direction");

        // parsing helpers
        near(OsmGraphBuilder.parseMaxspeed("40 mph"), 64.37, 0.01, "mph converted");
        check(Double.isNaN(OsmGraphBuilder.parseMaxspeed("signals")) && Double.isNaN(OsmGraphBuilder.parseMaxspeed("none")) && Double.isNaN(OsmGraphBuilder.parseMaxspeed("0")), "unusable maxspeed ignored");
        near(OsmGraphBuilder.parseMaxspeed("50;30"), 50, 1e-9, "first value of a list");
        EngineConfig cfg = EngineConfig.defaults();
        int mw = OsmGraphBuilder.accessMask(tags("highway", "motorway"), RoadClass.MOTORWAY, cfg);
        check((mw & Access.TWO_WHEELER) == 0 && (mw & Access.THREE_WHEELER) == 0 && (mw & Access.CAR) != 0, "motorway: no two/three-wheelers, cars ok");
        cfg.motorwayBansSlowVehicles = false;
        check((OsmGraphBuilder.accessMask(tags("highway", "motorway"), RoadClass.MOTORWAY, cfg) & Access.TWO_WHEELER) != 0, "motorway rule can be switched off");
        cfg.motorwayBansSlowVehicles = true;
        int m2 = OsmGraphBuilder.accessMask(tags("highway", "primary", "motor_vehicle", "no", "bus", "yes", "hgv", "destination"), RoadClass.PRIMARY, cfg);
        check(m2 == (Access.BUS | Access.HGV), "motor_vehicle=no with bus/hgv exceptions -> only bus + hgv");
        check(OsmGraphBuilder.accessMask(tags("highway", "residential", "motorcycle", "no"), RoadClass.RESIDENTIAL, cfg) == (Access.ALL & ~Access.TWO_WHEELER), "motorcycle=no");
        check(OsmGraphBuilder.accessMask(tags("highway", "residential", "access", "private"), RoadClass.RESIDENTIAL, cfg) == 0, "access=private closes the road");
        check(OsmGraphBuilder.onewayDirection(tags("highway", "primary", "junction", "roundabout"), RoadClass.PRIMARY) == 1, "roundabout is one-way");
        check(OsmGraphBuilder.onewayDirection(tags("highway", "primary", "oneway", "-1"), RoadClass.PRIMARY) == -1, "oneway=-1 reverses");
        check(OsmGraphBuilder.onewayDirection(tags("highway", "motorway_link"), RoadClass.MOTORWAY) == 1, "motorway links are one-way");
        // a way that leaves the downloaded area is cut, not crashed on
        OsmData cut = new OsmData(); cut.nodes.put(1L, new double[]{31.5, 74.3}); cut.nodes.put(3L, new double[]{31.5, 74.302});
        cut.ways.add(way(1, tags("highway", "primary"), 1, 2, 3));
        check(OsmGraphBuilder.build(cut, EngineConfig.defaults()).edgeCount == 0, "missing nodes cut the way safely");
    }

    // ------------------------------------------------------------------ end-to-end on an OSM-style city
    static OsmData city() {
        // 9x9 grid of streets 220 m apart: row 4 = "Canal Road" (primary), column 4 = "Mall Road" (secondary),
        // everything else residential; a motorway along the north edge with one ramp at each end
        OsmData d = new OsmData();
        for (int r = 0; r < 9; r++) for (int c = 0; c < 9; c++) d.nodes.put((long) (r * 100 + c + 1), new double[]{31.50 + r * 0.002, 74.30 + c * 0.002});
        long wid = 1;
        for (int r = 0; r < 9; r++) {
            long[] ids = new long[9]; for (int c = 0; c < 9; c++) ids[c] = r * 100 + c + 1;
            d.ways.add(way(wid++, r == 4 ? tags("highway", "primary", "name", "Canal Road", "maxspeed", "60") : tags("highway", "residential", "name", "Street " + r), ids));
        }
        for (int c = 0; c < 9; c++) {
            long[] ids = new long[9]; for (int r = 0; r < 9; r++) ids[r] = r * 100 + c + 1;
            d.ways.add(way(wid++, c == 4 ? tags("highway", "secondary", "name", "Mall Road") : tags("highway", "residential", "name", "Lane " + c), ids));
        }
        // motorway: shape-only nodes between two ramps, fast shortcut from the south-west to the south-east corner
        d.nodes.put(9001L, new double[]{31.4985, 74.300}); d.nodes.put(9002L, new double[]{31.4985, 74.316});
        d.nodes.put(9003L, new double[]{31.4985, 74.308});
        d.ways.add(way(wid++, tags("highway", "motorway", "name", "M-2", "maxspeed", "100", "oneway", "yes"), 9001, 9003, 9002));
        d.nodes.put(9004L, new double[]{31.4992, 74.300});
        d.ways.add(way(wid++, tags("highway", "motorway_link", "oneway", "no"), 1, 9004, 9001));
        d.nodes.put(9005L, new double[]{31.4992, 74.316});
        d.ways.add(way(wid++, tags("highway", "motorway_link", "oneway", "no"), 9002, 9005, 9));
        return d;
    }

    static void testEngineEndToEnd() throws Exception {
        EngineConfig cfg = EngineConfig.defaults();
        RoadGraph g = OsmGraphBuilder.build(city(), cfg);
        TrafficModel tm = TrafficModel.fromJson(new String(Files.readAllBytes(new File("/mnt/user-data/outputs/carbot_engine/assets/traffic_model.json").toPath()), "UTF-8"));
        LatLon from = new LatLon(31.5004, 74.3004), to = new LatLon(31.5156, 74.3156);          // opposite corners
        TrafficModel.Conditions off = new TrafficModel.Conditions(3, false, false), peak = new TrafficModel.Conditions(8, false, false);

        List<EngineRoute> car = RouteEngine.compute(g, from, to, VehicleRules.from(VehicleKind.CAR, null), tm, off, cfg);
        check(!car.isEmpty() && car.size() <= 3, "car gets 1-3 routes, got " + car.size());
        double minM = Double.MAX_VALUE; for (EngineRoute r : car) minM = Math.min(minM, r.meters);
        check(car.get(0).meters <= minM + 1e-6, "first route is the shortest by distance");
        for (EngineRoute r : car) { check(r.points.size() >= 3 && r.points.get(0).equals(from) && r.points.get(r.points.size() - 1).equals(to), "route points start and end at the exact trip points"); near(r.points.get(0).lat(), from.lat(), 1e-12, "start"); }
        // all routes are distinct
        Set<String> sig = new HashSet<>(); for (EngineRoute r : car) sig.add(Arrays.toString(r.edges)); check(sig.size() == car.size(), "routes are distinct");

        List<EngineRoute> carPeak = RouteEngine.compute(g, from, to, VehicleRules.from(VehicleKind.CAR, null), tm, peak, cfg);
        check(carPeak.get(0).seconds > car.get(0).seconds, "same trip takes longer at 8:00 than at 3:00 (traffic profile) " + (int) carPeak.get(0).seconds + "s vs " + (int) car.get(0).seconds + "s");

        List<EngineRoute> bike = RouteEngine.compute(g, from, to, VehicleRules.from(VehicleKind.BIKE, null), tm, off, cfg);
        boolean bikeOnMotorway = false; for (EngineRoute r : bike) if (r.via.equals("M-2")) bikeOnMotorway = true;
        for (EngineRoute r : bike) for (int e : r.edges) if (g.roadClassOf(e) == RoadClass.MOTORWAY) bikeOnMotorway = true;
        check(!bike.isEmpty() && !bikeOnMotorway, "a bike is never routed on the motorway");
        boolean carMotorway = false; for (EngineRoute r : car) for (int e : r.edges) if (g.roadClassOf(e) == RoadClass.MOTORWAY) carMotorway = true;
        check(carMotorway, "the motorway shortcut is used by a car (fastest route)");
        // heavy vehicle prefers main roads over residential streets
        List<EngineRoute> truck = RouteEngine.compute(g, from, to, VehicleRules.from(VehicleKind.TRUCK, null), tm, off, cfg);
        check(!truck.isEmpty(), "truck gets a route");
        // trip too far from any road / unreachable
        try { RouteEngine.compute(g, new LatLon(40.0, 10.0), to, VehicleRules.from(VehicleKind.CAR, null), tm, off, cfg); check(false, "far away start must fail"); }
        catch (EngineException e) { check(e.kind == EngineException.Kind.OUTSIDE_COVERAGE, "start outside the map data -> OUTSIDE_COVERAGE"); }
        // via name is the dominant road
        check(!car.get(0).via.isEmpty(), "route has a via name: " + car.get(0).via);
        // a provider-level run with a fake OSM source: cache key reuse + error mapping
        OsmSource fake = spec -> city();
        LocalRouteProvider lp = new LocalRouteProvider(fake, tm, cfg);
        List<RouteCandidate> rc = lp.routes(from, to, VehicleRules.from(VehicleKind.CAR, null), 1_700_000_000_000L);
        check(!rc.isEmpty() && rc.get(0).source == RouteSource.LOCAL_ENGINE, "LocalRouteProvider returns LOCAL_ENGINE candidates");
        try { lp.routes(new LatLon(31.5, 74.3), new LatLon(33.5, 74.3), VehicleRules.from(VehicleKind.CAR, null), 0); check(false, "too long"); }
        catch (RouteException e) { check(e.kind == RouteException.Kind.UNSUPPORTED, "trip longer than the limit -> UNSUPPORTED"); }
        OsmSource failing = spec -> { throw new EngineException(EngineException.Kind.NETWORK); };
        try { new LocalRouteProvider(failing, tm, cfg).routes(from, to, VehicleRules.from(VehicleKind.CAR, null), 0); check(false, "network"); }
        catch (RouteException e) { check(e.kind == RouteException.Kind.NETWORK, "download failure -> NETWORK"); }
    }

    // ------------------------------------------------------------------ traffic model
    static void testTraffic() throws Exception {
        String json = new String(Files.readAllBytes(new File("/mnt/user-data/outputs/carbot_engine/assets/traffic_model.json").toPath()), "UTF-8");
        TrafficModel tm = TrafficModel.fromJson(json);
        TrafficModel.Conditions peak = new TrafficModel.Conditions(8, false, false), calm = new TrafficModel.Conditions(3, false, false);
        check(tm.congestion(peak) > tm.congestion(calm) + 0.2, "rush hour is more congested than 3 am in the data");
        check(tm.speedRatio(tm.congestion(peak)) < tm.speedRatio(tm.congestion(calm)), "speed ratio drops with congestion");
        double r = tm.speedRatio(5.0); check(r >= 0.44 && r <= 1.0, "speed ratio is clamped");
        double[] car = tm.classRatios(peak, 1.0), bike = tm.classRatios(peak, 0.6), truck = tm.classRatios(peak, 1.1);
        check(car[RoadClass.PRIMARY.ordinal()] < car[RoadClass.RESIDENTIAL.ordinal()], "main roads slow more than residential streets");
        check(bike[RoadClass.PRIMARY.ordinal()] > car[RoadClass.PRIMARY.ordinal()] && truck[RoadClass.PRIMARY.ordinal()] < car[RoadClass.PRIMARY.ordinal()], "bikes slip through traffic, trucks do not");
        TrafficModel n = TrafficModel.neutral();
        near(n.classRatios(peak, 1.0)[RoadClass.PRIMARY.ordinal()], 1.0, 1e-12, "neutral model has no effect");
        // Asia/Karachi local time: 2024-02-14 08:30 PKT (Wed) = 03:30 UTC ; 2024-02-17 (Sat) 12:00 PKT = 07:00 UTC
        TrafficModel.Conditions wed = TrafficModel.Conditions.at(java.time.Instant.parse("2024-02-14T03:30:00Z").toEpochMilli());
        TrafficModel.Conditions sat = TrafficModel.Conditions.at(java.time.Instant.parse("2024-02-17T07:00:00Z").toEpochMilli());
        check(wed.hour == 8 && !wed.weekend, "Wednesday 08:30 Pakistan time");
        check(sat.hour == 12 && sat.weekend, "Saturday is a weekend");
        boolean threw = false; try { TrafficModel.fromJson("{\"hourlyCongestion\":{\"weekday\":[1,2],\"weekend\":[],\"weekdayBadWeather\":[],\"weekendBadWeather\":[]},\"speedAtZeroCongestionKmh\":70,\"speedLossPerCongestionKmh\":20}"); } catch (org.json.JSONException e) { threw = true; }
        check(threw, "malformed traffic file is rejected");
    }

    // ------------------------------------------------------------------ vehicles
    static void testVehicles() throws Exception {
        String csv = new String(Files.readAllBytes(new File("/mnt/user-data/outputs/carbot_engine/assets/vehicles.csv").toPath()), "UTF-8");
        VehicleCatalog cat = VehicleCatalog.parse(csv);
        check(cat.size() > 1100, "catalog loaded: " + cat.size() + " vehicles");
        for (VehicleKind k : VehicleKind.values()) check(!cat.all(k).isEmpty(), "every vehicle box has vehicles: " + k + " " + cat.all(k).size());
        // first letter works and only shows the selected kind
        for (VehicleKind k : VehicleKind.values()) {
            for (char ch : new char[]{'h', 't', 's', 'a'}) {
                List<VehicleSpec> r = cat.search(k, String.valueOf(ch), 20);
                boolean ok = true;
                for (VehicleSpec s : r) {
                    if (s.kind != k) ok = false;
                    boolean word = false; for (String w : (s.brand + " " + s.model).toLowerCase().split("[^\\p{L}\\p{Nd}]+")) if (w.startsWith(String.valueOf(ch))) word = true;
                    if (!word) ok = false;
                }
                check(ok, "one letter '" + ch + "' for " + k + ": only that kind, every hit has a word starting with it (" + r.size() + " hits)");
            }
        }
        List<VehicleSpec> h = cat.search(VehicleKind.BIKE, "h", 10);
        check(!h.isEmpty() && h.get(0).brand.toLowerCase().startsWith("h"), "bike search 'h' starts with Honda/Hero-type brands: " + h.get(0).displayName());
        check(cat.search(VehicleKind.BIKE, "corolla", 10).isEmpty(), "a car model never appears in a bike search");
        List<VehicleSpec> corolla = cat.search(VehicleKind.CAR, "corolla", 10);
        check(!corolla.isEmpty() && corolla.get(0).model.toLowerCase().contains("corolla"), "car search 'corolla' finds Corolla");
        List<VehicleSpec> toyCor = cat.search(VehicleKind.CAR, "toy cor", 10);
        check(!toyCor.isEmpty() && toyCor.get(0).brand.equalsIgnoreCase("Toyota"), "multi-word query 'toy cor' matches brand and model prefixes");
        check(cat.search(VehicleKind.CAR, "zzzzqq", 10).isEmpty(), "no match -> empty list");
        List<VehicleSpec> empty = cat.search(VehicleKind.CAR, "", 8);
        check(empty.size() == 8 && empty.get(0).isLocallyAssembled(), "empty query shows common (locally assembled) vehicles first");
        check(cat.search(VehicleKind.CAR, "  ToYoTa  ", 5).get(0).brand.equalsIgnoreCase("Toyota"), "case and spaces do not matter");
        VehicleSpec any = cat.all(VehicleKind.CAR).get(0);
        check(cat.find(VehicleKind.CAR, any.brand.toUpperCase(), any.model.toLowerCase()) == any, "find() is case-insensitive");
        check(cat.find(VehicleKind.BIKE, any.brand, any.model) == null, "cross-check: a car is not found among bikes");
        // profile cross-check
        VehicleProfile wrong = new VehicleProfile(VehicleType.BIKE, any, true);
        check(wrong.spec == null, "profile drops a model of another kind");
        VehicleProfile ok = new VehicleProfile(VehicleType.CAR, any, true);
        check(ok.spec == any && ok.withType(VehicleType.BIKE).spec == null, "switching type drops the chosen model");
        // rules from data
        VehicleSpec cd70 = null; for (VehicleSpec s : cat.all(VehicleKind.BIKE)) if (s.engineCc > 0 && s.engineCc <= 80) { cd70 = s; break; }
        VehicleRules small = VehicleRules.from(VehicleKind.BIKE, cd70), big = VehicleRules.from(VehicleKind.BIKE, null);
        check(cd70 != null && small.speedCapKmh == 60 && big.speedCapKmh == 80 && small.accessBit == Access.TWO_WHEELER, "small bike is capped at 60 km/h, kind default 80");
        VehicleSpec lowCar = new VehicleSpec(VehicleKind.CAR, "X", "Low", 1500, "petrol", 100, 120, "sedan", 0, "Local assembled", "medium");
        VehicleSpec suv = new VehicleSpec(VehicleKind.CAR, "X", "Tall", 1500, "petrol", 100, 210, "SUV", 0, "Local assembled", "medium");
        check(VehicleRules.from(VehicleKind.CAR, lowCar).potholeFactor > VehicleRules.from(VehicleKind.CAR, suv).potholeFactor, "low ground clearance feels potholes more than an SUV");
        VehicleSpec hiluxLike = new VehicleSpec(VehicleKind.CAR, "X", "Pick", 2400, "diesel", 150, 0, "pickup", 0, "x", "medium");
        near(VehicleRules.from(VehicleKind.CAR, hiluxLike).potholeFactor, 0.8, 1e-9, "pickup body type -> 0.8 when clearance unknown");
        VehicleRules lightTruck = VehicleRules.from(VehicleKind.TRUCK, new VehicleSpec(VehicleKind.TRUCK, "S", "Pickup", 800, "petrol", 40, 0, "commercial", 700, "x", "medium"));
        VehicleRules heavyTruck = VehicleRules.from(VehicleKind.TRUCK, new VehicleSpec(VehicleKind.TRUCK, "H", "Big", 8000, "diesel", 300, 0, "commercial", 12000, "x", "medium"));
        check(lightTruck.smallRoadMultiplier < heavyTruck.smallRoadMultiplier && lightTruck.speedCapKmh > heavyTruck.speedCapKmh && heavyTruck.accessBit == Access.HGV, "payload separates light and heavy trucks");
        check(VehicleRules.from(VehicleKind.RICKSHAW, null).accessBit == Access.THREE_WHEELER && VehicleRules.from(VehicleKind.BUS, null).accessBit == Access.BUS, "rickshaw and bus access classes");
        // CSV edge cases
        List<String[]> rows = CsvReader.parse("\uFEFFa,b,c\r\n\"x, y\",\"he said \"\"hi\"\"\",3\r\n\r\nlast,,\n");
        check(rows.size() == 3 && rows.get(1)[0].equals("x, y") && rows.get(1)[1].equals("he said \"hi\"") && rows.get(2).length == 3, "CSV: quotes, commas, CRLF, BOM, blank lines");
        check(VehicleCatalog.parse("kind,brand,model\nCAR,,Corolla\nNOPE,X,Y\nCAR,Toyota,Corolla\n").size() == 1, "malformed rows are skipped");
        // every vehicle row is usable
        int bad = 0; for (VehicleKind k : VehicleKind.values()) for (VehicleSpec s : cat.all(k)) { VehicleRules r = VehicleRules.from(k, s); if (!(r.speedCapKmh >= 30 && r.potholeFactor > 0 && r.accessBit != 0)) bad++; }
        check(bad == 0, "rules can be derived for every vehicle in the list");
    }

    // ------------------------------------------------------------------ JSON, queries, ranking, providers
    static void testJsonAndQueries() throws Exception {
        String ov = "{\"version\":0.6,\"elements\":[{\"type\":\"way\",\"id\":5,\"nodes\":[1,2],\"tags\":{\"highway\":\"primary\",\"name\":\"Canal Road\",\"surface\":\"asphalt\",\"oneway\":\"yes\"}},"
                + "{\"type\":\"node\",\"id\":1,\"lat\":31.5,\"lon\":74.3},{\"type\":\"node\",\"id\":2,\"lat\":31.501,\"lon\":74.301},"
                + "{\"type\":\"node\",\"id\":3,\"lat\":999,\"lon\":74.3},{\"type\":\"way\",\"id\":6,\"nodes\":[1],\"tags\":{\"highway\":\"primary\"}}]}";
        OsmData d = OverpassJson.parse(ov);
        check(d.nodes.size() == 2 && d.ways.size() == 1, "invalid node (lat 999) and one-node way dropped");
        check(d.ways.get(0).tags.size() == 3 && !d.ways.get(0).tags.containsKey("surface"), "only needed tags kept");
        try { OverpassJson.parse("{\"elements\":[],\"remark\":\"runtime error: Query timed out\"}"); check(false, "remark"); } catch (EngineException e) { check(e.kind == EngineException.Kind.SERVER, "Overpass runtime error remark -> SERVER (partial data is not trusted)"); }
        try { OverpassJson.parse("<html>busy</html>"); check(false, "html"); } catch (EngineException e) { check(e.kind == EngineException.Kind.BAD_DATA, "HTML error page -> BAD_DATA"); }
        try { OverpassJson.parse("{\"nothing\":1}"); check(false, "noel"); } catch (EngineException e) { check(e.kind == EngineException.Kind.BAD_DATA, "missing elements -> BAD_DATA"); }

        EngineConfig cfg = EngineConfig.defaults();
        OverpassQuery.Spec q = OverpassQuery.corridor(new LatLon(31.5204, 74.3587), new LatLon(31.4800, 74.3000), cfg);
        check(q.ql.startsWith("[out:json]") && q.ql.contains("around:1500") && q.ql.contains("out skel qt") && q.south < 31.48 && q.north > 31.5204, "query box covers both ends");
        OverpassQuery.Spec q2 = OverpassQuery.corridor(new LatLon(31.52041, 74.35871), new LatLon(31.48001, 74.30001), cfg);
        check(q.ql.equals(q2.ql), "nearby coordinates produce the same query (cache hit)");
        try { OverpassQuery.corridor(new LatLon(31.5, 74.3), new LatLon(33.5, 74.3), cfg); check(false, "long"); } catch (EngineException e) { check(e.kind == EngineException.Kind.TOO_LONG, "very long trip rejected"); }

        // OSRM answer validation (private parser)
        java.lang.reflect.Method m = OsrmClient.class.getDeclaredMethod("parse", String.class); m.setAccessible(true);
        String ok = "{\"code\":\"Ok\",\"routes\":[{\"distance\":5000,\"duration\":600,\"geometry\":{\"coordinates\":[[74.3,31.5],[74.31,31.51]]}},"
                + "{\"distance\":5000.2,\"duration\":600.5,\"geometry\":{\"coordinates\":[[74.3,31.5],[74.31,31.51]]}},"
                + "{\"distance\":-3,\"duration\":10,\"geometry\":{\"coordinates\":[[74.3,31.5],[74.31,31.51]]}},"
                + "{\"distance\":900,\"duration\":60,\"geometry\":{\"coordinates\":[[74.3,131.5],[74.31,31.51]]}}]}";
        @SuppressWarnings("unchecked") List<RouteCandidate> parsed = (List<RouteCandidate>) m.invoke(null, ok);
        check(parsed.size() == 1 && parsed.get(0).source == RouteSource.ONLINE_SERVICE, "OSRM parser drops duplicates, negative distances and invalid coordinates");
        try { m.invoke(null, "{\"code\":\"NoRoute\"}"); check(false, "noroute"); } catch (java.lang.reflect.InvocationTargetException e) { check(((RouteException) e.getCause()).kind == RouteException.Kind.NO_ROUTE, "OSRM NoRoute -> NO_ROUTE"); }

        // ranking with the vehicle's pothole factor
        RouteCandidate A = cand(5.0, 12, 2), B = cand(5.8, 13, 0);   // B: +0.8 km, 2 fewer potholes
        RoutePrefs pot = RoutePrefs.DEFAULT.withFewerPotholes(true);
        check(RouteRanker.rank(List.of(A, B), pot, 0.8).recommended == 0, "SUV (0.8): 2 potholes are not worth +0.8 km");
        check(RouteRanker.rank(List.of(A, B), pot, 2.0).recommended == 1, "bike (2.0): 2 potholes ARE worth +0.8 km");
        check(RouteRanker.rank(List.of(A, cand(5.8, 11, 0)), RoutePrefs.DEFAULT, 1.0).fastest == 1, "fastest route is identified");
    }
    static RouteCandidate cand(double km, double min, int potholes) throws Exception {
        List<LatLon> pts = new ArrayList<>(); for (int i = 0; i <= 20; i++) pts.add(new LatLon(31.40, 73.10 + (km / 95.0) * i / 20));
        RouteCandidate rc = new RouteCandidate(pts, km * 1000, min * 60);
        List<Hazard> hz = new ArrayList<>(); for (int i = 0; i < potholes; i++) hz.add(new Hazard("p" + System.nanoTime() + i, Hazard.Type.POTHOLE, 31.40, 73.10 + (i + 1) * 0.001, 0, Hazard.Source.COMMUNITY));
        java.lang.reflect.Method m = RouteCandidate.class.getDeclaredMethod("setHazards", HazardSummary.class); m.setAccessible(true);
        m.invoke(rc, RouteAnalyzer.analyze(pts, hz)); return rc;
    }

    static void testProviders() throws Exception {
        VehicleRules r = VehicleRules.from(VehicleKind.CAR, null);
        List<LatLon> pts = List.of(new LatLon(31.5, 74.3), new LatLon(31.51, 74.31));
        RouteProvider ok = (f, t, v, n) -> List.of(new RouteCandidate(pts, 1500, 200, "Canal Road", RouteSource.LOCAL_ENGINE));
        RouteProvider online = (f, t, v, n) -> List.of(new RouteCandidate(pts, 1600, 210));
        RouteProvider netFail = (f, t, v, n) -> { throw new RouteException(RouteException.Kind.NETWORK); };
        RouteProvider none = (f, t, v, n) -> { throw new RouteException(RouteException.Kind.NO_ROUTE); };
        LatLon a = pts.get(0), b = pts.get(1);
        check(new FallbackProvider(ok, online).routes(a, b, r, 0).get(0).source == RouteSource.LOCAL_ENGINE, "primary used when it works");
        check(new FallbackProvider(netFail, online).routes(a, b, r, 0).get(0).source == RouteSource.ONLINE_SERVICE, "network failure falls back");
        try { new FallbackProvider(none, online).routes(a, b, r, 0); check(false, "noroute"); } catch (RouteException e) { check(e.kind == RouteException.Kind.NO_ROUTE, "NO_ROUTE is final: no vehicle-blind fallback"); }
        // planner: data state, source, vehicle factor propagate
        HazardRepository empty = new HazardRepository() { public boolean isEmpty() { return true; } public List<Hazard> forArea(double a1, double b1, double c1, double d1) { return List.of(); } };
        PlanResult sample = new RoutePlanner(ok, empty, true).plan(a, b, RoutePrefs.DEFAULT, VehicleRules.from(VehicleKind.BIKE, null), 0);
        check(sample.dataState == DataState.SAMPLE && sample.source == RouteSource.LOCAL_ENGINE && sample.potholeFactor == 2.0, "planner: sample data state, engine source and bike pothole factor carried");
        check(new RoutePlanner(ok, empty, false).plan(a, b, RoutePrefs.DEFAULT, r, 0).dataState == DataState.NONE, "planner: no data -> NONE");
        check(sample.rerank(RoutePrefs.DEFAULT.withFewerPotholes(true)).potholeFactor == 2.0, "rerank keeps the vehicle factor");
        check(sample.ranking.ordered.get(0).via.equals("Canal Road"), "via name travels with the candidate");
    }
}
