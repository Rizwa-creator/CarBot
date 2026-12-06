#!/usr/bin/env python3
"""Builds the two app assets from the raw datasets.

  python build_assets.py <folder with the csv files> <output assets folder>

Inputs : pakistan_vehicles_dataset.csv  (master list; the pk_*.csv and added_vehicles_only.csv files are
                                         subsets of it, so they are not needed)
         traffic_congestion_dataset.csv (Lahore corridors, 5-minute observations)
Outputs: vehicles.csv        cleaned vehicle list with the app's vehicle kind
         traffic_model.json  hourly congestion profile + speed/congestion fit
"""
import csv, json, sys, collections, os

src, out = sys.argv[1], sys.argv[2]
os.makedirs(out, exist_ok=True)

# ---------------- vehicles ----------------
SPORTS_CAR = {"supercar", "sports coupe", "roadster", "convertible", "coupe"}
VAN = {"van", "MPV/van"}


def kind_of(vtype, body):
    if vtype in ("motorcycle", "touring_bike"):
        return "BIKE"
    if vtype == "sports_bike":
        return "SPORTS_BIKE"
    if vtype == "truck":
        return "TRUCK"
    if vtype == "rickshaw":
        return "RICKSHAW"
    if vtype == "car":
        if body == "bus":
            return "BUS"
        if body == "mini truck":
            return "TRUCK"
        if body in VAN:
            return "VAN"
        if body in SPORTS_CAR:
            return "SPORTS_CAR"
        return "CAR"
    return None


def num(s, lo, hi):
    s = (s or "").strip()
    try:
        v = float(s)
    except ValueError:
        return ""
    return str(int(round(v))) if lo <= v <= hi else ""


rows, seen = [], set()
with open(os.path.join(src, "pakistan_vehicles_dataset.csv"), encoding="utf-8-sig", newline="") as fh:
    for r in csv.DictReader(fh):
        kind = kind_of(r["vehicle_type"].strip(), r["body_or_class"].strip())
        brand, model = " ".join(r["brand"].split()), " ".join(r["model"].split())
        if not kind or not brand or not model:
            continue
        key = (kind, brand.casefold(), model.casefold())
        if key in seen:
            continue
        seen.add(key)
        rows.append({
            "kind": kind, "brand": brand, "model": model,
            "engine_cc": num(r["engine_cc"], 1, 20000),          # electric cars have no engine size
            "fuel": r["fuel"].strip(), "power_hp": num(r["power_hp"], 1, 2000),
            "clearance_mm": num(r["ground_clearance_mm"], 50, 600),
            "body": r["body_or_class"].strip(), "payload_kg": num(r["payload_kg"], 1, 100000),
            "origin": r["origin"].strip(), "confidence": r["confidence"].strip(),
        })
rows.sort(key=lambda r: (r["kind"], r["brand"].casefold(), r["model"].casefold()))
cols = ["kind", "brand", "model", "engine_cc", "fuel", "power_hp", "clearance_mm", "body", "payload_kg", "origin", "confidence"]
with open(os.path.join(out, "vehicles.csv"), "w", encoding="utf-8", newline="") as fh:
    w = csv.DictWriter(fh, fieldnames=cols, lineterminator="\n")
    w.writeheader()
    w.writerows(rows)
print("vehicles.csv:", len(rows), dict(collections.Counter(r["kind"] for r in rows)))

# ---------------- traffic ----------------
with open(os.path.join(src, "traffic_congestion_dataset.csv"), encoding="utf-8-sig", newline="") as fh:
    t = list(csv.DictReader(fh))
f = lambda r, k: float(r[k])
cell = collections.defaultdict(list)
for r in t:
    cell[(int(r["hour"]), int(r["is_weekend"]), 1 if int(r["weather"]) > 0 else 0)].append(f(r, "congestion_value"))
mean = lambda v: sum(v) / len(v)
hourly = {name: [round(mean(cell[(h, wk, bad)]), 4) for h in range(24)]
          for name, wk, bad in (("weekday", 0, 0), ("weekend", 1, 0), ("weekdayBadWeather", 0, 1), ("weekendBadWeather", 1, 1))}
# least squares: speed = a - b * congestion
xs, ys = [f(r, "congestion_value") for r in t], [f(r, "avg_speed_gps") for r in t]
mx, my = mean(xs), mean(ys)
b = -sum((x - mx) * (y - my) for x, y in zip(xs, ys)) / sum((x - mx) ** 2 for x in xs)
a = my + b * mx
inc = [f(r, "congestion_value") for r in t if r["incident_reported"] == "1"]
noinc = [f(r, "congestion_value") for r in t if r["incident_reported"] == "0"]
model = {
    "source": "traffic_congestion_dataset.csv (Lahore, %s to %s, %d observations)" % (t[0]["timestamp"][:10], t[-1]["timestamp"][:10], len(t)),
    "note": "Only congestion_value shows a daily pattern in this dataset; avg speed and travel_time_index are flat by hour, so they are used only for the speed-vs-congestion fit.",
    "speedAtZeroCongestionKmh": round(a, 2), "speedLossPerCongestionKmh": round(b, 2),
    "minSpeedRatio": 0.45, "incidentCongestionBoost": round(mean(inc) - mean(noinc), 4),
    "hourlyCongestion": hourly,
}
with open(os.path.join(out, "traffic_model.json"), "w", encoding="utf-8") as fh:
    json.dump(model, fh, indent=1)
print("traffic_model.json: speed = %.1f - %.1f * congestion ; peak weekday 8h=%.2f off-peak 3h=%.2f" % (a, b, hourly["weekday"][8], hourly["weekday"][3]))
