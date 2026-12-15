#!/usr/bin/env python3
"""
Automated Locked-Before-Kickoff Live Prediction Ledger (pc-html/prediction_ledger.json).

How it works:
  1. Reads pc-html/live_intel.json (live 2026/27 standings, Elo, 216+ played results with real
     weather, 54 live injuries, 94 live club news headlines, managers & upcoming fixtures/odds).
  2. Fetches live Open-Meteo forecasts for upcoming matchday stadiums.
  3. For every upcoming fixture whose kickoff is still in the future (now < kickoffIso),
     computes and locks full 18-factor predictions for ALL 6 competing models with a UTC
     lockedAtIso timestamp and context snapshot (weather, injuries, odds).
  4. Once kickoff passes (now >= kickoffIso), the locked predictions are IMMUTABLE (never edited).
  5. As soon as ESPN records the full-time result in seasonResults, automatically grades all 6
     models (outcome hit, exact score, close score, Brier error) and updates liveModelSummary.
  6. Also locks a Live Projected Final Table snapshot once per round so future months can audit
     exact real-time table forecasts saved before kickoff!
"""
import datetime as dt
import json
import math
import os
import urllib.request

ROOT_DIR = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
INTEL_PATH = os.path.join(ROOT_DIR, "pc-html", "live_intel.json")
LEDGER_PATH = os.path.join(ROOT_DIR, "pc-html", "prediction_ledger.json")

LEAGUE_AVG_HOME = 1.44
LEAGUE_AVG_AWAY = 1.12
RHO = -0.065

# Club tactical & stadium traits mirroring ChampionshipSeedData.java / pc-html/engine.js
CLUB_META = {
    "birmingham":    {"name": "Birmingham City",         "short": "BIR", "lat": 52.4757, "lon": -1.8682, "exp": 0.58, "pq": 0.80, "poss": 0.66, "wet": 0.60, "wind": 0.62, "sp": 0.66, "depth": 0.74, "rivals": ["west_brom", "wolves"]},
    "blackburn":     {"name": "Blackburn Rovers",        "short": "BLA", "lat": 53.7286, "lon": -2.4892, "exp": 0.74, "pq": 0.72, "poss": 0.56, "wet": 0.72, "wind": 0.70, "sp": 0.66, "depth": 0.60, "rivals": ["burnley", "preston", "bolton"]},
    "bolton":        {"name": "Bolton Wanderers",        "short": "BOL", "lat": 53.5806, "lon": -2.5356, "exp": 0.76, "pq": 0.76, "poss": 0.62, "wet": 0.66, "wind": 0.62, "sp": 0.60, "depth": 0.56, "rivals": ["blackburn", "preston", "burnley"]},
    "bristol_city":  {"name": "Bristol City",            "short": "BRI", "lat": 51.4400, "lon": -2.6203, "exp": 0.60, "pq": 0.82, "poss": 0.58, "wet": 0.62, "wind": 0.60, "sp": 0.64, "depth": 0.60, "rivals": ["cardiff"]},
    "burnley":       {"name": "Burnley",                 "short": "BUR", "lat": 53.7890, "lon": -2.2302, "exp": 0.88, "pq": 0.78, "poss": 0.62, "wet": 0.76, "wind": 0.74, "sp": 0.70, "depth": 0.76, "rivals": ["blackburn", "preston", "bolton"]},
    "cardiff":       {"name": "Cardiff City",            "short": "CAR", "lat": 51.4728, "lon": -3.2031, "exp": 0.70, "pq": 0.74, "poss": 0.56, "wet": 0.70, "wind": 0.68, "sp": 0.66, "depth": 0.58, "rivals": ["swansea", "bristol_city"]},
    "charlton":      {"name": "Charlton Athletic",       "short": "CHA", "lat": 51.4865, "lon":  0.0365, "exp": 0.54, "pq": 0.75, "poss": 0.44, "wet": 0.74, "wind": 0.76, "sp": 0.74, "depth": 0.56, "rivals": ["millwall", "qpr", "west_ham"]},
    "derby":         {"name": "Derby County",            "short": "DER", "lat": 52.9150, "lon": -1.4472, "exp": 0.62, "pq": 0.80, "poss": 0.48, "wet": 0.74, "wind": 0.74, "sp": 0.72, "depth": 0.56, "rivals": ["sheffield_utd"]},
    "lincoln":       {"name": "Lincoln City",            "short": "LIN", "lat": 53.2183, "lon": -0.5408, "exp": 0.78, "pq": 0.70, "poss": 0.46, "wet": 0.76, "wind": 0.76, "sp": 0.76, "depth": 0.48, "rivals": ["derby"]},
    "middlesbrough": {"name": "Middlesbrough",           "short": "MID", "lat": 54.5783, "lon": -1.2169, "exp": 0.86, "pq": 0.82, "poss": 0.72, "wet": 0.66, "wind": 0.64, "sp": 0.66, "depth": 0.76, "rivals": ["sheffield_utd"]},
    "millwall":      {"name": "Millwall",                "short": "MIL", "lat": 51.4859, "lon": -0.0509, "exp": 0.66, "pq": 0.70, "poss": 0.40, "wet": 0.82, "wind": 0.84, "sp": 0.84, "depth": 0.56, "rivals": ["west_ham", "charlton", "qpr"]},
    "norwich":       {"name": "Norwich City",            "short": "NOR", "lat": 52.6222, "lon":  1.3092, "exp": 0.68, "pq": 0.84, "poss": 0.70, "wet": 0.58, "wind": 0.58, "sp": 0.64, "depth": 0.70, "rivals": []},
    "portsmouth":    {"name": "Portsmouth",              "short": "POR", "lat": 50.7964, "lon": -1.0639, "exp": 0.78, "pq": 0.72, "poss": 0.54, "wet": 0.72, "wind": 0.74, "sp": 0.68, "depth": 0.58, "rivals": ["southampton"]},
    "preston":       {"name": "Preston North End",       "short": "PNE", "lat": 53.7722, "lon": -2.6881, "exp": 0.76, "pq": 0.74, "poss": 0.45, "wet": 0.78, "wind": 0.78, "sp": 0.76, "depth": 0.56, "rivals": ["blackburn", "burnley", "bolton"]},
    "qpr":           {"name": "Queens Park Rangers",     "short": "QPR", "lat": 51.5093, "lon": -0.2321, "exp": 0.52, "pq": 0.74, "poss": 0.64, "wet": 0.60, "wind": 0.58, "sp": 0.64, "depth": 0.62, "rivals": ["millwall", "charlton", "west_ham"]},
    "sheffield_utd": {"name": "Sheffield United",        "short": "SHU", "lat": 53.3703, "lon": -1.4708, "exp": 0.72, "pq": 0.80, "poss": 0.60, "wet": 0.76, "wind": 0.78, "sp": 0.78, "depth": 0.78, "rivals": ["derby", "middlesbrough"]},
    "southampton":   {"name": "Southampton",             "short": "SOU", "lat": 50.9058, "lon": -1.3911, "exp": 0.68, "pq": 0.88, "poss": 0.76, "wet": 0.58, "wind": 0.58, "sp": 0.66, "depth": 0.84, "rivals": ["portsmouth"]},
    "stoke":         {"name": "Stoke City",              "short": "STK", "lat": 52.9884, "lon": -2.1754, "exp": 0.94, "pq": 0.74, "poss": 0.58, "wet": 0.88, "wind": 0.92, "sp": 0.82, "depth": 0.68, "rivals": ["wolves", "west_brom"]},
    "swansea":       {"name": "Swansea City",            "short": "SWA", "lat": 51.6428, "lon": -3.9347, "exp": 0.80, "pq": 0.84, "poss": 0.72, "wet": 0.64, "wind": 0.62, "sp": 0.62, "depth": 0.64, "rivals": ["cardiff"]},
    "watford":       {"name": "Watford",                 "short": "WAT", "lat": 51.6498, "lon": -0.4015, "exp": 0.54, "pq": 0.80, "poss": 0.58, "wet": 0.62, "wind": 0.60, "sp": 0.65, "depth": 0.62, "rivals": ["qpr"]},
    "west_brom":     {"name": "West Bromwich Albion",    "short": "WBA", "lat": 52.5090, "lon": -1.9639, "exp": 0.76, "pq": 0.80, "poss": 0.62, "wet": 0.74, "wind": 0.74, "sp": 0.76, "depth": 0.74, "rivals": ["wolves", "birmingham", "stoke"]},
    "west_ham":      {"name": "West Ham United",         "short": "WHU", "lat": 51.5387, "lon": -0.0166, "exp": 0.72, "pq": 0.90, "poss": 0.68, "wet": 0.64, "wind": 0.64, "sp": 0.78, "depth": 0.86, "rivals": ["millwall", "charlton", "qpr"]},
    "wolves":        {"name": "Wolverhampton Wanderers", "short": "WOL", "lat": 52.5903, "lon": -2.1304, "exp": 0.70, "pq": 0.86, "poss": 0.68, "wet": 0.66, "wind": 0.66, "sp": 0.72, "depth": 0.86, "rivals": ["west_brom", "birmingham", "stoke"]},
    "wrexham":       {"name": "Wrexham",                 "short": "WRE", "lat": 53.0520, "lon": -3.0038, "exp": 0.74, "pq": 0.76, "poss": 0.48, "wet": 0.82, "wind": 0.82, "sp": 0.84, "depth": 0.68, "rivals": ["cardiff", "swansea"]},
}

MODEL_PROFILES = [
    ("ADAPTIVE_LEARNER", "Adaptive Self-Learner",         {"elo": 0.42, "form": 0.44, "venue": 0.42, "h2h": 0.28, "inj": 0.36, "mgr": 0.26, "news": 0.22, "weather": 0.28, "travel": 0.18, "sp": 0.16, "bookie": 0.25, "learn": True,  "tempo": 1.00}),
    ("BALANCED",         "Balanced 18-Factor Hybrid",     {"elo": 0.42, "form": 0.44, "venue": 0.42, "h2h": 0.28, "inj": 0.36, "mgr": 0.26, "news": 0.22, "weather": 0.28, "travel": 0.18, "sp": 0.16, "bookie": 0.25, "learn": False, "tempo": 1.00}),
    ("FORM_MOMENTUM",    "Form & Momentum Hunter",        {"elo": 0.22, "form": 0.76, "venue": 0.48, "h2h": 0.14, "inj": 0.36, "mgr": 0.32, "news": 0.28, "weather": 0.18, "travel": 0.14, "sp": 0.12, "bookie": 0.20, "learn": False, "tempo": 1.02}),
    ("ELO_POWER",        "Elo & Pure Class",              {"elo": 0.78, "form": 0.18, "venue": 0.28, "h2h": 0.32, "inj": 0.32, "mgr": 0.14, "news": 0.12, "weather": 0.14, "travel": 0.08, "sp": 0.12, "bookie": 0.25, "learn": False, "tempo": 1.00}),
    ("FORTRESS_TRAVEL",  "Home Fortress & Travel Grind",  {"elo": 0.30, "form": 0.30, "venue": 0.74, "h2h": 0.20, "inj": 0.30, "mgr": 0.22, "news": 0.18, "weather": 0.32, "travel": 0.44, "sp": 0.20, "bookie": 0.20, "learn": False, "tempo": 1.00}),
    ("WEATHER_GRIT",     "Weather, Set-Pieces & Grit",    {"elo": 0.26, "form": 0.30, "venue": 0.34, "h2h": 0.20, "inj": 0.32, "mgr": 0.22, "news": 0.16, "weather": 0.64, "travel": 0.22, "sp": 0.46, "bookie": 0.15, "learn": False, "tempo": 0.95}),
]


def clamp(v, lo=-1.0, hi=1.0):
    return max(lo, min(hi, v))


def haversine_km(lat1, lon1, lat2, lon2):
    r = 6371.0
    p1, p2 = math.radians(lat1), math.radians(lat2)
    dp, dl = math.radians(lat2 - lat1), math.radians(lon2 - lon1)
    a = math.sin(dp / 2) ** 2 + math.cos(p1) * math.cos(p2) * math.sin(dl / 2) ** 2
    return r * 2 * math.atan2(math.sqrt(a), math.sqrt(1 - a))


def is_harsh_tag(tag):
    return str(tag or "").upper() in ("WET", "WET_WINDY", "WINDY", "COLD", "HEAVY_RAIN")


def poisson_compute(lh, la):
    lh = max(0.25, min(4.2, lh))
    la = max(0.20, min(4.0, la))
    lf = [0.0]
    for i in range(1, 8):
        lf.append(lf[-1] + math.log(i))

    def pmf(k, lam):
        return math.exp(k * math.log(lam) - lam - lf[k])

    def tau(h, a):
        if h == 0 and a == 0:
            return max(0.5, 1.0 - lh * la * RHO)
        if h == 0 and a == 1:
            return max(0.5, 1.0 + lh * RHO)
        if h == 1 and a == 0:
            return max(0.5, 1.0 + la * RHO)
        if h == 1 and a == 1:
            return max(0.5, 1.0 - RHO)
        return 1.0

    mat = [[0.0] * 8 for _ in range(8)]
    tot = 0.0
    for h in range(8):
        ph = pmf(h, lh)
        for a in range(8):
            p = max(0.0, ph * pmf(a, la) * tau(h, a))
            mat[h][a] = p
            tot += p

    hp = dp = ap = 0.0
    best_p, best_h, best_a = -1.0, 1, 1
    for h in range(8):
        for a in range(8):
            p = mat[h][a] / tot if tot > 0 else 0.0
            if h > a:
                hp += p
            elif h == a:
                dp += p
            else:
                ap += p
            if p > best_p:
                best_p, best_h, best_a = p, h, a
    return hp, dp, ap, best_h, best_a


def compute_form(tid, results, max_g=8, home_only=False, away_only=False):
    rel = []
    for r in results:
        is_h = r["homeTeamId"] == tid
        is_a = r["awayTeamId"] == tid
        if home_only and not is_h:
            continue
        if away_only and not is_a:
            continue
        if is_h or is_a:
            rel.append(r)
    rel.sort(key=lambda x: x.get("dateIso", ""))
    rel = rel[-max_g:]
    if not rel:
        return {"score": 0.0, "gs": 1.25, "ga": 1.25}
    wp = wg = ws = gf = ga = 0.0
    for i, r in enumerate(rel):
        rec = 0.86 ** (len(rel) - 1 - i)
        is_h = r["homeTeamId"] == tid
        sc = r["homeGoals"] if is_h else r["awayGoals"]
        co = r["awayGoals"] if is_h else r["homeGoals"]
        pts = 3 if sc > co else (1 if sc == co else 0)
        gf += sc
        ga += co
        wp += pts * rec
        wg += max(-3, min(3, sc - co)) * rec
        ws += rec
    sc_val = 0.65 * (((wp / ws) - 1.35) / 1.65) + 0.35 * ((wg / ws) / 2.2)
    return {"score": sc_val, "gs": gf / len(rel), "ga": ga / len(rel)}


def fetch_upcoming_weather(fixtures):
    """Fetches real Open-Meteo 7-day forecast for each upcoming match's home stadium."""
    if not fixtures:
        return {}
    lats, lons, valid = [], [], []
    for f in fixtures:
        m = CLUB_META.get(f["homeTeamId"])
        if m:
            lats.append(f"{m['lat']:.4f}")
            lons.append(f"{m['lon']:.4f}")
            valid.append(f)
    if not valid:
        return {}
    url = (
        "https://api.open-meteo.com/v1/forecast"
        f"?latitude={','.join(lats)}&longitude={','.join(lons)}"
        "&daily=weather_code,temperature_2m_max,precipitation_sum,wind_speed_10m_max"
        "&timezone=Europe%2FLondon&forecast_days=10"
    )
    out = {}
    try:
        req = urllib.request.Request(url, headers={"User-Agent": "ChampionshipPredictor/1.0"})
        with urllib.request.urlopen(req, timeout=20) as resp:
            raw = json.loads(resp.read().decode("utf-8"))
        entries = raw if isinstance(raw, list) else [raw]
        for f, entry in zip(valid, entries):
            daily = entry.get("daily") or {}
            times = daily.get("time") or []
            d_str = (f.get("kickoffIso") or "")[:10]
            idx = times.index(d_str) if d_str in times else 0
            temp = float((daily.get("temperature_2m_max") or [8.0])[idx] or 8.0)
            rain = float((daily.get("precipitation_sum") or [0.0])[idx] or 0.0)
            wind = float((daily.get("wind_speed_10m_max") or [16.0])[idx] or 16.0)
            wmo = int((daily.get("weather_code") or [3])[idx] or 3)
            if rain >= 6.0 and wind >= 28.0:
                summary = "Heavy Rain & Gusty Winds"
            elif rain >= 2.0 or (51 <= wmo <= 67) or (80 <= wmo <= 82):
                summary = "Rain Showers"
            elif wind >= 30.0:
                summary = "High Gusty Winds"
            elif temp <= 5.0:
                summary = "Cold & Crisp"
            else:
                summary = "Mild / Overcast" if wmo >= 2 else "Clear & Dry"
            out[f["id"]] = {"tempC": round(temp, 1), "rainMm": round(rain, 1), "windKmh": round(wind, 1), "summary": summary}
    except Exception:
        pass
    return out


APP_LAUNCH_DATE_ISO = "2026-12-02"
APP_LAUNCH_ROUND = 19


def is_post_launch_match(m):
    return int(m.get("round") or 0) >= APP_LAUNCH_ROUND or (m.get("dateIso") or m.get("kickoffIso") or "") >= APP_LAUNCH_DATE_ISO


def compute_learning_residuals(results):
    """Walk-forward self-learning residual calibration strictly from post-launch played results (02/12/2026, Round 19+)."""
    ordered = sorted(results, key=lambda x: x.get("dateIso", ""))
    if len(ordered) < 12:
        return {}, 0.0, 1.0
    has_post_launch = any(is_post_launch_match(m) for m in ordered)
    elo = {tid: 1500.0 for tid in CLUB_META}
    rpts = {tid: [] for tid in CLUB_META}
    hpts = {tid: [] for tid in CLUB_META}
    apts = {tid: [] for tid in CLUB_META}
    cstats = {tid: [0.0, 0.0, 0] for tid in CLUB_META}
    ev = 0
    s_ph = s_ah = s_pg = s_ag = 0.0

    for idx, m in enumerate(ordered):
        hid, aid = m["homeTeamId"], m["awayTeamId"]
        if hid not in elo or aid not in elo:
            continue
        should_eval = is_post_launch_match(m) if has_post_launch else (idx >= 48)
        if should_eval:
            e_s = clamp((elo[hid] - elo[aid]) / 200.0)
            hf = ((sum(rpts[hid]) / len(rpts[hid])) - 1.35) / 1.65 if rpts[hid] else 0.0
            af = ((sum(rpts[aid]) / len(rpts[aid])) - 1.35) / 1.65 if rpts[aid] else 0.0
            hv = ((sum(hpts[hid]) / len(hpts[hid])) - 1.55) / 1.60 if hpts[hid] else 0.0
            av = ((sum(apts[aid]) / len(apts[aid])) - 1.15) / 1.60 if apts[aid] else 0.0
            net = e_s * 0.42 + clamp((hf - af) * 0.95) * 0.44 + clamp((hv - av) * 0.90 + 0.14) * 0.40
            lh = max(0.40, min(3.1, LEAGUE_AVG_HOME * math.exp(net * 0.48)))
            la = max(0.32, min(2.8, LEAGUE_AVG_AWAY * math.exp(-net * 0.48)))
            hp, dp, ap, _, _ = poisson_compute(lh, la)
            ev += 1
            s_ph += hp
            s_ah += 1.0 if m["homeGoals"] > m["awayGoals"] else 0.0
            s_pg += (lh + la)
            s_ag += (m["homeGoals"] + m["awayGoals"])
            ahp = 3 if m["homeGoals"] > m["awayGoals"] else (1 if m["homeGoals"] == m["awayGoals"] else 0)
            aap = 3 if m["awayGoals"] > m["homeGoals"] else (1 if m["homeGoals"] == m["awayGoals"] else 0)
            cstats[hid][0] += ahp
            cstats[hid][1] += 3.0 * hp + dp
            cstats[hid][2] += 1
            cstats[aid][0] += aap
            cstats[aid][1] += 3.0 * ap + dp
            cstats[aid][2] += 1

        hp_v = 3 if m["homeGoals"] > m["awayGoals"] else (1 if m["homeGoals"] == m["awayGoals"] else 0)
        ap_v = 3 if m["awayGoals"] > m["homeGoals"] else (1 if m["homeGoals"] == m["awayGoals"] else 0)
        rpts[hid] = (rpts[hid] + [hp_v])[-8:]
        rpts[aid] = (rpts[aid] + [ap_v])[-8:]
        hpts[hid] = (hpts[hid] + [hp_v])[-8:]
        apts[aid] = (apts[aid] + [ap_v])[-8:]
        exp_h = 1.0 / (1.0 + 10.0 ** ((elo[aid] - (elo[hid] + 35.0)) / 400.0))
        d_elo = 24.0 * ((1.0 if hp_v == 3 else (0.5 if hp_v == 1 else 0.0)) - exp_h)
        elo[hid] += d_elo
        elo[aid] -= d_elo

    if ev == 0:
        return {}, 0.0, 1.0
    home_corr = max(-0.18, min(0.18, ((s_ah - s_ph) / ev) * 0.85))
    tempo = max(0.88, min(1.14, 0.55 + 0.45 * (s_ag / s_pg))) if s_pg > 0 else 1.0
    club_adj = {}
    min_games = 2 if has_post_launch else 4
    shrink_denom = 6.0 if has_post_launch else 14.0
    for tid, cs in cstats.items():
        if cs[2] >= min_games:
            res_ppg = (cs[0] - cs[1]) / cs[2]
            club_adj[tid] = max(-0.24, min(0.24, res_ppg * 0.28 * min(1.0, cs[2] / shrink_denom)))
    return club_adj, home_corr, tempo


def club_weather_ppg(tid, results, harsh):
    pts = cnt = 0
    for r in results:
        if r["homeTeamId"] != tid and r["awayTeamId"] != tid:
            continue
        if is_harsh_tag(r.get("weatherTag")) != harsh:
            continue
        is_h = r["homeTeamId"] == tid
        sc = r["homeGoals"] if is_h else r["awayGoals"]
        co = r["awayGoals"] if is_h else r["homeGoals"]
        pts += 3 if sc > co else (1 if sc == co else 0)
        cnt += 1
    return (pts / cnt, cnt) if cnt else (0.0, 0)


def predict_all_models_for_fixture(f, intel, weather, club_adj, home_corr, learn_tempo):
    hid, aid = f["homeTeamId"], f["awayTeamId"]
    hm, am = CLUB_META[hid], CLUB_META[aid]
    results = intel.get("seasonResults", [])
    elos = intel.get("eloRatings", {})
    mgrs = intel.get("managers", {})
    injuries = intel.get("injuries", [])
    news = intel.get("newsItems", [])

    h_elo = float(elos.get(hid, 1500))
    a_elo = float(elos.get(aid, 1500))
    hf = compute_form(hid, results, 8)
    af = compute_form(aid, results, 8)
    hh = compute_form(hid, results, 8, home_only=True)
    aa = compute_form(aid, results, 8, away_only=True)

    # H2H
    h2h = [r for r in results if {r["homeTeamId"], r["awayTeamId"]} == {hid, aid}]
    h2h_delta = 0.0
    if h2h:
        last = h2h[-1]
        same = last["homeTeamId"] == hid
        hg = last["homeGoals"] if same else last["awayGoals"]
        ag = last["awayGoals"] if same else last["homeGoals"]
        h2h_delta = 0.65 if hg > ag else (-0.65 if ag > hg else 0.0)

    # Injuries
    def inj_cost(tid):
        tot = 0.0
        for i in injuries:
            if i["teamId"] != tid:
                continue
            pos_m = 1.25 if i.get("position") == "GK" else (1.15 if i.get("position") == "FWD" else (1.10 if i.get("position") == "DEF" else 1.0))
            st_m = 0.45 if i.get("status") == "DOUBTFUL" else 1.0
            tot += (float(i.get("impactRating", 7)) / 10.0) * st_m * pos_m
        return tot * (1.25 - 0.50 * CLUB_META[tid]["depth"])

    inj_delta = clamp((inj_cost(aid) - inj_cost(hid)) / 2.2)

    # Manager bounce
    def mgr_sc(tid):
        m = mgrs.get(tid, {})
        g = int(m.get("managerMatchesInCharge", 25))
        pres = bool(m.get("caretakerOrUnderPressure", False))
        sc = 0.0
        if 1 <= g <= 6 and not pres:
            sc += 0.36 * (1.0 - (g - 1) / 7.0)
        if pres:
            sc -= 0.24
        return sc

    mgr_delta = clamp((mgr_sc(hid) - mgr_sc(aid)) * 1.15)

    # News sentiment
    hn = sum(float(n.get("sentimentImpact", 0)) * 0.35 for n in news if n["teamId"] == hid)
    an = sum(float(n.get("sentimentImpact", 0)) * 0.35 for n in news if n["teamId"] == aid)
    news_delta = clamp(hn - an)

    # Live weather + empirical 2026/27 team weather PPG
    rain = weather.get("rainMm", 0.0)
    wind = weather.get("windKmh", 16.0)
    temp = weather.get("tempC", 9.0)
    sev = min(1.0, 0.45 * min(1.0, rain / 12.0) + 0.40 * min(1.0, max(0.0, (wind - 15.0) / 35.0)) + 0.15 * (min(1.0, (4.0 - temp) / 8.0) if temp < 4.0 else 0.0))
    eff_sev = min(1.0, sev * (0.72 + 0.50 * hm["exp"]))
    harsh_fc = sev >= 0.35

    def w_suit(tid):
        t = CLUB_META[tid]
        tact = 0.45 * t["wet"] + 0.35 * t["wind"] + 0.20 * t["sp"] - 0.18 * t["poss"] * max(min(1.0, rain / 8.0), min(1.0, max(0.0, (wind - 15.0) / 30.0)))
        ppg, cnt = club_weather_ppg(tid, results, harsh_fc)
        if cnt >= 2:
            ew = min(0.45, cnt * 0.09)
            return (1.0 - ew) * tact + ew * (ppg / 3.0)
        return tact

    w_delta = (w_suit(hid) - w_suit(aid)) * eff_sev + eff_sev * hm["exp"] * 0.14
    if eff_sev < 0.22:
        w_delta += (hm["poss"] - am["poss"]) * hm["pq"] * 0.12
    w_delta = clamp(w_delta)
    w_goals_mult = max(0.84, min(1.04, 1.0 - eff_sev * 0.13))

    travel_km = haversine_km(hm["lat"], hm["lon"], am["lat"], am["lon"])
    travel_delta = clamp(((travel_km - 200.0) / 260.0) * 0.35) if travel_km > 200.0 else 0.0
    sp_delta = clamp((hm["sp"] - am["sp"]) * 1.15)
    elo_delta = clamp((h_elo - a_elo) / 240.0)
    form_delta = clamp((hf["score"] - af["score"]) * 0.95)
    venue_delta = clamp((hh["score"] - aa["score"]) * 0.90 + 0.14)

    # Bookmaker implied probabilities if available
    odds = f.get("odds")
    imp = None
    if isinstance(odds, dict) and float(odds.get("homeWinOdds", 0)) > 1.01 and float(odds.get("drawOdds", 0)) > 1.01 and float(odds.get("awayWinOdds", 0)) > 1.01:
        rh = 1.0 / float(odds["homeWinOdds"])
        rd = 1.0 / float(odds["drawOdds"])
        ra = 1.0 / float(odds["awayWinOdds"])
        s = rh + rd + ra
        imp = (rh / s, rd / s, ra / s)

    h_atk = 0.45 * max(0.55, min(1.65, hh["gs"] / LEAGUE_AVG_HOME)) + 0.55
    h_def = 0.45 * max(0.55, min(1.65, hh["ga"] / LEAGUE_AVG_AWAY)) + 0.55
    a_atk = 0.45 * max(0.55, min(1.65, aa["gs"] / LEAGUE_AVG_AWAY)) + 0.55
    a_def = 0.45 * max(0.55, min(1.65, aa["ga"] / LEAGUE_AVG_HOME)) + 0.55

    preds = {}
    for mid, _, wcfg in MODEL_PROFILES:
        net = (
            elo_delta * wcfg["elo"]
            + form_delta * wcfg["form"]
            + venue_delta * wcfg["venue"]
            + h2h_delta * wcfg["h2h"]
            + inj_delta * wcfg["inj"]
            + mgr_delta * wcfg["mgr"]
            + news_delta * wcfg["news"]
            + w_delta * wcfg["weather"]
            + travel_delta * wcfg["travel"]
            + sp_delta * wcfg["sp"]
        )
        t_scale = wcfg["tempo"]
        if wcfg["learn"]:
            net += (club_adj.get(hid, 0.0) - club_adj.get(aid, 0.0)) + home_corr
            t_scale *= learn_tempo

        compressed_net = 1.15 * math.tanh(net / 1.15)
        lh = max(0.35, min(3.4, LEAGUE_AVG_HOME * h_atk * a_def * math.exp(compressed_net * 0.48) * w_goals_mult * t_scale))
        la = max(0.30, min(3.1, LEAGUE_AVG_AWAY * a_atk * h_def * math.exp(-compressed_net * 0.48) * w_goals_mult * t_scale))
        hp, dp, ap, bh, ba = poisson_compute(lh, la)
        if imp and wcfg["bookie"] > 0:
            mb = wcfg["bookie"]
            hp = (1 - mb) * hp + mb * imp[0]
            dp = (1 - mb) * dp + mb * imp[1]
            ap = (1 - mb) * ap + mb * imp[2]
            nrm = hp + dp + ap
            hp, dp, ap = hp / nrm, dp / nrm, ap / nrm

        top_is_draw = (bh == ba)
        is_draw = (dp >= hp and dp >= ap) or (abs(hp - ap) <= 0.11 and dp >= 0.25) or (top_is_draw and abs(hp - ap) <= 0.15 and dp >= 0.245)
        out = "D" if is_draw else ("H" if hp >= ap else "A")
        if out == "H" and bh <= ba:
            bh = max(1, round(lh))
            ba = max(0, bh - 1)
        elif out == "A" and ba <= bh:
            ba = max(1, round(la))
            bh = max(0, ba - 1)
        elif out == "D" and bh != ba:
            bh = ba = round((lh + la) / 2.0)

        preds[mid] = {
            "predHomeGoals": int(bh),
            "predAwayGoals": int(ba),
            "predictedOutcome": out,
            "homeProb": round(hp, 3),
            "drawProb": round(dp, 3),
            "awayProb": round(ap, 3),
        }
    return preds


def build_projected_table_snapshot(intel, club_adj, home_corr, learn_tempo):
    """Computes a clean deterministic projected final table for the round snapshot."""
    results = intel.get("seasonResults", [])
    remaining = intel.get("remainingFixtures", [])
    elos = intel.get("eloRatings", {})
    deds = intel.get("pointDeductions", {})

    pts = {tid: 0.0 for tid in CLUB_META}
    gd = {tid: 0.0 for tid in CLUB_META}
    for r in results:
        hid, aid = r["homeTeamId"], r["awayTeamId"]
        if hid not in pts or aid not in pts:
            continue
        gd[hid] += (r["homeGoals"] - r["awayGoals"])
        gd[aid] += (r["awayGoals"] - r["homeGoals"])
        if r["homeGoals"] > r["awayGoals"]:
            pts[hid] += 3.0
        elif r["homeGoals"] < r["awayGoals"]:
            pts[aid] += 3.0
        else:
            pts[hid] += 1.0
            pts[aid] += 1.0
    for tid, d in deds.items():
        if tid in pts:
            pts[tid] = max(0.0, pts[tid] - abs(d))

    for f in remaining:
        hid, aid = f["homeTeamId"], f["awayTeamId"]
        if hid not in pts or aid not in pts:
            continue
        e_diff = (float(elos.get(hid, 1500)) - float(elos.get(aid, 1500))) / 240.0
        net = e_diff * 0.55 + 0.14 + (club_adj.get(hid, 0.0) - club_adj.get(aid, 0.0)) + home_corr
        lh = max(0.45, min(3.1, LEAGUE_AVG_HOME * math.exp(net * 0.48) * learn_tempo))
        la = max(0.35, min(2.8, LEAGUE_AVG_AWAY * math.exp(-net * 0.48) * learn_tempo))
        hp, dp, ap, _, _ = poisson_compute(lh, la)
        pts[hid] += 3.0 * hp + dp
        pts[aid] += 3.0 * ap + dp
        gd[hid] += (lh - la)
        gd[aid] += (la - lh)

    ranked = sorted(CLUB_META.keys(), key=lambda t: (-pts[t], -gd[t], CLUB_META[t]["name"]))
    return [
        {
            "position": i + 1,
            "teamId": tid,
            "teamName": CLUB_META[tid]["name"],
            "shortName": CLUB_META[tid]["short"],
            "projectedPoints": round(pts[tid], 1),
        }
        for i, tid in enumerate(ranked)
    ]


def parse_iso_utc(s):
    if not s:
        return None
    try:
        return dt.datetime.fromisoformat(s.replace("Z", "+00:00"))
    except Exception:
        return None


def main():
    if not os.path.exists(INTEL_PATH):
        raise SystemExit(f"Missing {INTEL_PATH}")
    with open(INTEL_PATH, "r", encoding="utf-8") as f:
        intel = json.load(f)

    now = dt.datetime.now(dt.timezone.utc)
    now_iso = now.strftime("%Y-%m-%dT%H:%M:%SZ")

    if os.path.exists(LEDGER_PATH):
        with open(LEDGER_PATH, "r", encoding="utf-8") as f:
            ledger = json.load(f)
    else:
        ledger = {
            "ledgerStartedIso": now_iso,
            "lastUpdatedIso": now_iso,
            "season": intel.get("season", "2026/27"),
            "entries": {},
            "tableSnapshots": {},
            "liveModelSummary": [],
        }

    entries = ledger.setdefault("entries", {})
    table_snaps = ledger.setdefault("tableSnapshots", {})

    results = intel.get("seasonResults", [])
    upcoming = intel.get("upcomingRoundFixtures", [])
    club_adj, home_corr, learn_tempo = compute_learning_residuals(results)
    weather_by_fix = fetch_upcoming_weather(upcoming)

    # Index played results by (home, away, dateIso) AND (home, away) within ±3 days for automatic grading
    played_by_pair = {}
    for r in results:
        played_by_pair.setdefault((r["homeTeamId"], r["awayTeamId"]), []).append(r)

    locked_new = 0
    refreshed_pre = 0
    graded_new = 0

    # 1. Lock upcoming matches: track pre-kickoff updates until 60 mins before KO, then permanently FREEZE!
    lock_cutoff = dt.timedelta(minutes=60)
    for f in upcoming:
        fid = f["id"]
        ko_dt = parse_iso_utc(f.get("kickoffIso"))
        if ko_dt is None:
            continue
        existing = entries.get(fid)
        freeze_time = ko_dt - lock_cutoff
        is_frozen_window = now >= freeze_time

        # NEVER modify once permanently frozen (<= 1h before kickoff or post-KO) or already graded!
        if existing and (existing.get("status") in ("GRADED", "LOCKED") or is_frozen_window):
            if existing.get("status") not in ("GRADED", "LOCKED") and is_frozen_window:
                existing["status"] = "LOCKED"
                existing["frozenAtIso"] = existing.get("lastPreKickoffRefreshIso") or existing.get("lockedAtIso") or now_iso
            continue
        if now >= ko_dt:
            continue

        w = weather_by_fix.get(fid, {"tempC": 8.0, "rainMm": 0.5, "windKmh": 18.0, "summary": "Forecast Pending"})
        preds = predict_all_models_for_fixture(f, intel, w, club_adj, home_corr, learn_tempo)
        h_injs = sum(1 for i in intel.get("injuries", []) if i["teamId"] == f["homeTeamId"])
        a_injs = sum(1 for i in intel.get("injuries", []) if i["teamId"] == f["awayTeamId"])

        entries[fid] = {
            "fixtureId": fid,
            "round": int(f.get("round", intel.get("currentRound", 19))),
            "kickoffIso": f["kickoffIso"],
            "homeTeamId": f["homeTeamId"],
            "homeTeamName": CLUB_META[f["homeTeamId"]]["name"],
            "awayTeamId": f["awayTeamId"],
            "awayTeamName": CLUB_META[f["awayTeamId"]]["name"],
            "lockedAtIso": existing["lockedAtIso"] if existing else now_iso,
            "lastPreKickoffRefreshIso": now_iso,
            "frozenAtIso": now_iso if is_frozen_window else None,
            "status": "LOCKED" if is_frozen_window else "PRE_MATCH_TRACKING",
            "contextSnapshot": {
                "weatherSummary": w["summary"],
                "tempC": w["tempC"],
                "windKmh": w["windKmh"],
                "rainMm": w["rainMm"],
                "homeInjuriesCount": h_injs,
                "awayInjuriesCount": a_injs,
                "odds": f.get("odds"),
            },
            "modelPredictions": preds,
        }
        if existing:
            refreshed_pre += 1
        else:
            locked_new += 1

    # 2. Automatically grade any locked entry whose full-time score now appears in seasonResults
    for fid, ent in entries.items():
        if ent.get("status") == "GRADED":
            continue
        ko_dt = parse_iso_utc(ent.get("kickoffIso"))
        if ko_dt and now >= (ko_dt - lock_cutoff) and ent.get("status") != "LOCKED":
            ent["status"] = "LOCKED"
            ent["frozenAtIso"] = ent.get("frozenAtIso") or ent.get("lastPreKickoffRefreshIso") or ent.get("lockedAtIso") or now_iso

        cands = played_by_pair.get((ent["homeTeamId"], ent["awayTeamId"]), [])
        matched = None
        for r in cands:
            r_dt = parse_iso_utc((r.get("dateIso") or "") + "T12:00:00Z")
            if ko_dt and r_dt and abs((r_dt.date() - ko_dt.date()).days) <= 4:
                matched = r
                break
        if not matched:
            continue

        hg, ag = int(matched["homeGoals"]), int(matched["awayGoals"])
        act = "H" if hg > ag else ("A" if ag > hg else "D")
        yh, yd, ya = (1.0 if act == "H" else 0.0), (1.0 if act == "D" else 0.0), (1.0 if act == "A" else 0.0)
        ent["status"] = "GRADED"
        ent["gradedAtIso"] = now_iso
        ent["actualHomeGoals"] = hg
        ent["actualAwayGoals"] = ag
        ent["actualOutcome"] = act
        ent["actualWeatherTag"] = matched.get("weatherTag", "DRY")

        grades = {}
        for mid, mp in ent.get("modelPredictions", {}).items():
            hit = mp["predictedOutcome"] == act
            exact = mp["predHomeGoals"] == hg and mp["predAwayGoals"] == ag
            close = hit and (abs(mp["predHomeGoals"] - hg) + abs(mp["predAwayGoals"] - ag) <= 1)
            brier = (mp["homeProb"] - yh) ** 2 + (mp["drawProb"] - yd) ** 2 + (mp["awayProb"] - ya) ** 2
            grades[mid] = {
                "outcomeCorrect": hit,
                "exactScoreCorrect": exact,
                "closeScoreCorrect": close,
                "brierError": round(brier, 3),
            }
        ent["modelGrades"] = grades
        graded_new += 1

    # 3. Lock a once-per-round Projected Final Table Snapshot before the round starts
    cur_rnd = int(intel.get("currentRound", 19))
    snap_key = f"R{cur_rnd}"
    if snap_key not in table_snaps:
        table_snaps[snap_key] = {
            "round": cur_rnd,
            "lockedAtIso": now_iso,
            "projectedTable": build_projected_table_snapshot(intel, club_adj, home_corr, learn_tempo),
        }

    # 4. Aggregate Live-Logged Model Leaderboard across all GRADED entries
    summary = []
    for mid, mname, _ in MODEL_PROFILES:
        n = hits = exacts = closes = 0
        brier_sum = 0.0
        for ent in entries.values():
            if ent.get("status") != "GRADED" or not is_post_launch_match(ent):
                continue
            g = ent.get("modelGrades", {}).get(mid)
            if not g:
                continue
            n += 1
            if g["outcomeCorrect"]:
                hits += 1
            if g["exactScoreCorrect"]:
                exacts += 1
            if g["closeScoreCorrect"]:
                closes += 1
            brier_sum += g["brierError"]
        summary.append({
            "modelId": mid,
            "modelName": mname,
            "gradedMatches": n,
            "outcomesCorrect": hits,
            "accuracyPercent": round((hits / n) * 100.0, 1) if n else 0.0,
            "exactScorePercent": round((exacts / n) * 100.0, 1) if n else 0.0,
            "closeScorePercent": round((closes / n) * 100.0, 1) if n else 0.0,
            "brierScore": round(brier_sum / n, 3) if n else 0.0,
        })
    if any(s["gradedMatches"] > 0 for s in summary):
        summary.sort(key=lambda x: (x["brierScore"], -x["accuracyPercent"]))

    # 5. Determine which round stays on the front page:
    #    - Keep the current round on the front page while any of its matches are ungraded
    #    - Once ALL matches of a round finish, keep the completed round visible for 24h after its last kickoff!
    by_round = {}
    for ent in entries.values():
        r_num = int(ent.get("round", cur_rnd))
        by_round.setdefault(r_num, []).append(ent)

    active_front_round = cur_rnd
    if by_round:
        ungraded_rounds = sorted(r for r, lst in by_round.items() if any(e.get("status") != "GRADED" for e in lst))
        if ungraded_rounds:
            active_front_round = ungraded_rounds[0]
        else:
            latest_r = max(by_round.keys())
            ko_times = [parse_iso_utc(e.get("kickoffIso")) for e in by_round[latest_r]]
            ko_times = [t for t in ko_times if t is not None]
            if ko_times and now < (max(ko_times) + dt.timedelta(hours=24)):
                active_front_round = latest_r

    ledger["lastUpdatedIso"] = now_iso
    ledger["activeFrontPageRound"] = active_front_round
    ledger["totalLocked"] = len(entries)
    ledger["totalGraded"] = sum(1 for e in entries.values() if e.get("status") == "GRADED")
    ledger["totalPending"] = sum(1 for e in entries.values() if e.get("status") != "GRADED")
    ledger["liveModelSummary"] = summary

    with open(LEDGER_PATH, "w", encoding="utf-8") as f:
        json.dump(ledger, f, indent=2)

    print(f"Updated {LEDGER_PATH}:")
    print(f"  Locked new: {locked_new} | Pre-kickoff refreshed: {refreshed_pre} | Graded new: {graded_new}")
    print(f"  Totals -> Locked: {ledger['totalLocked']} | Pending kickoff/FT: {ledger['totalPending']} | Graded: {ledger['totalGraded']}")
    print(f"  Table snapshots locked: {list(table_snaps.keys())}")


if __name__ == "__main__":
    main()
