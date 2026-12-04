#!/usr/bin/env python3
"""
Automated EFL Championship Live Intelligence Collector.
Runs via GitHub Actions every 6 hours (and on demand) to produce pc-html/live_intel.json,
consumed automatically by BOTH the GitHub Pages web app and the Java Android APK:
  - Live 24-club standings & official deductions (ESPN eng.2)
  - All played 2026/27 match results (all 24 team schedules)
  - All remaining scheduled 2026/27 fixtures with exact dates through May 2027 (for monthly predicted tables!)
  - Upcoming round fixtures + live DraftKings decimal bookmaker odds
  - Automatic injuries, suspensions, overturned appeals & manager changes parsed from BBC Sport Championship
    RSS + all 24 BBC Sport per-club RSS feeds + ESPN Championship news
"""
import datetime as dt
import html as html_lib
import json
import os
import re
import urllib.request
import xml.etree.ElementTree as ET
from concurrent.futures import ThreadPoolExecutor

ESPN_V2 = "https://site.api.espn.com/apis/v2/sports/soccer/eng.2"
ESPN_SITE = "https://site.api.espn.com/apis/site/v2/sports/soccer/eng.2"

CLUBS = [
    {"id": "birmingham", "espnId": "392", "name": "Birmingham City", "bbc": "birmingham-city", "lat": 52.4757, "lon": -1.8682, "aliases": ["birmingham", "blues"], "manager": "Chris Davies", "mgrGames": 64, "pressure": False},
    {"id": "blackburn", "espnId": "365", "name": "Blackburn Rovers", "bbc": "blackburn-rovers", "lat": 53.7286, "lon": -2.4892, "aliases": ["blackburn", "rovers"], "manager": "Tony Mowbray", "mgrGames": 18, "pressure": False},
    {"id": "bolton", "espnId": "358", "name": "Bolton Wanderers", "bbc": "bolton-wanderers", "lat": 53.5806, "lon": -2.5356, "aliases": ["bolton", "trotters"], "manager": "Steven Schumacher", "mgrGames": 42, "pressure": False},
    {"id": "bristol_city", "espnId": "333", "name": "Bristol City", "bbc": "bristol-city", "lat": 51.4400, "lon": -2.6203, "aliases": ["bristol city", "robins"], "manager": "Michael Skubala", "mgrGames": 18, "pressure": False},
    {"id": "burnley", "espnId": "379", "name": "Burnley", "bbc": "burnley", "lat": 53.7890, "lon": -2.2302, "aliases": ["burnley", "clarets"], "manager": "Fabio Celestini", "mgrGames": 6, "pressure": False},
    {"id": "cardiff", "espnId": "347", "name": "Cardiff City", "bbc": "cardiff-city", "lat": 51.4728, "lon": -3.2031, "aliases": ["cardiff", "bluebirds"], "manager": "Brian Barry-Murphy", "mgrGames": 50, "pressure": False},
    {"id": "charlton", "espnId": "372", "name": "Charlton Athletic", "bbc": "charlton-athletic", "lat": 51.4865, "lon": 0.0365, "aliases": ["charlton", "addicks"], "manager": "Nathan Jones", "mgrGames": 62, "pressure": False},
    {"id": "derby", "espnId": "374", "name": "Derby County", "bbc": "derby-county", "lat": 52.9150, "lon": -1.4472, "aliases": ["derby", "rams"], "manager": "John Eustace", "mgrGames": 36, "pressure": True},
    {"id": "lincoln", "espnId": "314", "name": "Lincoln City", "bbc": "lincoln-city", "lat": 53.2183, "lon": -0.5408, "aliases": ["lincoln", "imps"], "manager": "Stuart Pearson (Interim)", "mgrGames": 2, "pressure": True},
    {"id": "middlesbrough", "espnId": "369", "name": "Middlesbrough", "bbc": "middlesbrough", "lat": 54.5783, "lon": -1.2169, "aliases": ["middlesbrough", "boro"], "manager": "Kim Hellberg", "mgrGames": 28, "pressure": False},
    {"id": "millwall", "espnId": "391", "name": "Millwall", "bbc": "millwall", "lat": 51.4859, "lon": -0.0509, "aliases": ["millwall", "lions"], "manager": "Alex Neil", "mgrGames": 48, "pressure": True},
    {"id": "norwich", "espnId": "381", "name": "Norwich City", "bbc": "norwich-city", "lat": 52.6222, "lon": 1.3092, "aliases": ["norwich", "canaries"], "manager": "Philippe Clement", "mgrGames": 26, "pressure": False},
    {"id": "portsmouth", "espnId": "385", "name": "Portsmouth", "bbc": "portsmouth", "lat": 50.7964, "lon": -1.0639, "aliases": ["portsmouth", "pompey"], "manager": "John Mousinho", "mgrGames": 96, "pressure": False},
    {"id": "preston", "espnId": "394", "name": "Preston North End", "bbc": "preston-north-end", "lat": 53.7722, "lon": -2.6881, "aliases": ["preston", "pne"], "manager": "Graham Alexander", "mgrGames": 24, "pressure": True},
    {"id": "qpr", "espnId": "334", "name": "Queens Park Rangers", "bbc": "queens-park-rangers", "lat": 51.5093, "lon": -0.2321, "aliases": ["qpr", "queens park"], "manager": "Julien Stephan", "mgrGames": 28, "pressure": False},
    {"id": "sheffield_utd", "espnId": "398", "name": "Sheffield United", "bbc": "sheffield-united", "lat": 53.3703, "lon": -1.4708, "aliases": ["sheffield united", "sheff utd", "blades"], "manager": "Chris Wilder", "mgrGames": 90, "pressure": False},
    {"id": "southampton", "espnId": "376", "name": "Southampton", "bbc": "southampton", "lat": 50.9058, "lon": -1.3911, "aliases": ["southampton", "saints"], "manager": "Tonda Eckert", "mgrGames": 28, "pressure": False},
    {"id": "stoke", "espnId": "336", "name": "Stoke City", "bbc": "stoke-city", "lat": 52.9884, "lon": -2.1754, "aliases": ["stoke", "potters"], "manager": "Mark Robins", "mgrGames": 46, "pressure": False},
    {"id": "swansea", "espnId": "318", "name": "Swansea City", "bbc": "swansea-city", "lat": 51.6428, "lon": -3.9347, "aliases": ["swansea", "swans"], "manager": "Freyr Alexandersson", "mgrGames": 1, "pressure": False},
    {"id": "watford", "espnId": "395", "name": "Watford", "bbc": "watford", "lat": 51.6498, "lon": -0.4015, "aliases": ["watford", "hornets"], "manager": "Edward Iordanescu", "mgrGames": 2, "pressure": False},
    {"id": "west_brom", "espnId": "383", "name": "West Bromwich Albion", "bbc": "west-bromwich-albion", "lat": 52.5090, "lon": -1.9639, "aliases": ["west brom", "baggies", "albion"], "manager": "James Morrison", "mgrGames": 22, "pressure": False},
    {"id": "west_ham", "espnId": "371", "name": "West Ham United", "bbc": "west-ham-united", "lat": 51.5387, "lon": -0.0166, "aliases": ["west ham", "hammers"], "manager": "Scott Parker", "mgrGames": 3, "pressure": False},
    {"id": "wolves", "espnId": "380", "name": "Wolverhampton Wanderers", "bbc": "wolverhampton-wanderers", "lat": 52.5903, "lon": -2.1304, "aliases": ["wolves", "wolverhampton"], "manager": "Cesar Peixoto", "mgrGames": 18, "pressure": False},
    {"id": "wrexham", "espnId": "352", "name": "Wrexham", "bbc": "wrexham", "lat": 53.0520, "lon": -3.0038, "aliases": ["wrexham", "red dragons"], "manager": "Phil Parkinson", "mgrGames": 150, "pressure": False},
]

BY_ESPN = {c["espnId"]: c["id"] for c in CLUBS}
BY_ID = {c["id"]: c for c in CLUBS}


def http_get(url, timeout=12):
    req = urllib.request.Request(url, headers={"User-Agent": "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36"})
    with urllib.request.urlopen(req, timeout=timeout) as r:
        return r.read().decode("utf-8", errors="replace")


def fetch_json(url):
    try:
        return json.loads(http_get(url))
    except Exception:
        return {}


def match_club_in_text(text):
    low = text.lower()
    for c in CLUBS:
        if c["name"].lower() in low:
            return c["id"]
    for c in CLUBS:
        for al in c["aliases"]:
            if re.search(r"\b" + re.escape(al) + r"\b", low):
                return c["id"]
    return None


def american_to_decimal(val):
    if not val:
        return 0.0
    s = str(val).strip().upper()
    if s in ("EVEN", "EV"):
        return 2.0
    try:
        v = float(s.replace("+", ""))
        if v > 0:
            return round(1.0 + v / 100.0, 2)
        if v < 0:
            return round(1.0 + 100.0 / abs(v), 2)
    except Exception:
        pass
    return 0.0


def fetch_bbc_rss(url, source_name, forced_team_id=None):
    out = []
    try:
        xml_text = http_get(url, timeout=10)
        root = ET.fromstring(xml_text.encode("utf-8"))
        for el in root.findall(".//item")[:20]:
            title = (el.findtext("title") or "").strip()
            desc = re.sub(r"<[^>]+>", "", (el.findtext("description") or "")).strip()
            pub = (el.findtext("pubDate") or "").strip()
            if len(title) < 16:
                continue
            # Prefer the club explicitly named in the headline so cross-tagged articles stay with the right club
            headline_club = match_club_in_text(title)
            tid = headline_club or forced_team_id or match_club_in_text(desc)
            if not tid:
                continue
            out.append({"teamId": tid, "headline": title, "summary": desc[:200], "source": source_name, "publishedIso": pub})
    except Exception:
        pass
    return out


def extract_player_name(headline):
    # Look for possessive like "West Ham's Bowen" or "defender McLoughlin's" or capitalized player name near injury words
    m = re.search(r"(?:'s|defender|midfielder|striker|forward|keeper|goalkeeper|captain|skipper|winger)\s+([A-Z][a-zA-Z\-]+(?:\s+[A-Z][a-zA-Z\-]+)?)", headline)
    if m:
        cand = m.group(1).strip()
        if cand.lower() not in ("city", "united", "rovers", "albion", "athletic", "county", "wanderers", "boss", "head", "coach", "manager"):
            return cand
    m2 = re.search(r"([A-Z][a-zA-Z\-]+(?:\s+[A-Z][a-zA-Z\-]+)?)\s+(?:injury|injured|out|ruled|sidelined|surgery|hamstring|knee|ankle|red card|sent off|suspended|absence|lay-off|ban)", headline)
    if m2:
        cand = m2.group(1).strip()
        if cand.lower() not in ("west", "ham", "sheff", "utd", "city", "united", "burnley", "swansea", "stoke", "watford", "millwall", "norwich", "preston", "derby", "cardiff", "bolton", "lincoln", "wrexham", "wolves", "charlton", "portsmouth", "blackburn", "birmingham", "bristol", "southampton", "middlesbrough"):
            return cand
    return None


def map_tm_position(pos_str):
    low = (pos_str or "").lower()
    if "goalkeeper" in low:
        return "GK"
    if "back" in low or "defend" in low:
        return "DEF"
    if "midfield" in low:
        return "MID"
    return "FWD"


def value_to_impact(val_str):
    s = (val_str or "").lower().replace("€", "").replace("£", "").strip()
    eur_m = 0.0
    m = re.search(r"([0-9]+(?:\.[0-9]+)?)\s*(m|k)", s)
    if m:
        num = float(m.group(1))
        eur_m = num if m.group(2) == "m" else num / 1000.0
    if eur_m >= 12.0:
        return 10
    if eur_m >= 6.0:
        return 9
    if eur_m >= 3.0:
        return 8
    if eur_m >= 1.5:
        return 7
    if eur_m >= 0.7:
        return 6
    return 5


def fetch_transfermarkt_injuries():
    """Scrapes Transfermarkt's live EFL Championship (GB2) full injury table across all pages."""
    results = []
    seen_players = set()
    for page in range(1, 6):
        url = "https://www.transfermarkt.co.uk/championship/verletztespieler/wettbewerb/GB2" + (f"?page={page}" if page > 1 else "")
        try:
            body = http_get(url, timeout=15)
        except Exception:
            break
        row_blocks = re.findall(r'<tr class="(?:odd|even)">([\s\S]*?)</tr>\s*(?=<tr class="(?:odd|even)">|</tbody>)', body)
        if not row_blocks:
            break
        added_this_page = 0
        for blk in row_blocks:
            m_name = re.search(r'<td class="hauptlink">\s*<a[^>]+title="([^"]+)"', blk)
            m_pos = re.search(r'</tr>\s*<tr>\s*<td>([^<]+)</td>\s*</tr>\s*</table>', blk)
            m_club = re.search(r'<a[^>]+title="([^"]+)"[^>]*><img[^>]+class="tiny_wappen"', blk)
            m_inj = re.search(r'<td class="links">([^<]+)</td>', blk)
            m_ret = re.search(r'<td class="links">[^<]+</td>\s*<td class="zentriert">([^<]*)</td>', blk)
            m_val = re.search(r'<td class="rechts">([^<]+)</td>', blk)
            if not (m_name and m_club and m_inj):
                continue
            player = html_lib.unescape(m_name.group(1).strip())
            club_raw = html_lib.unescape(m_club.group(1).strip())
            tid = match_club_in_text(club_raw)
            if not tid:
                continue
            key = (tid, player.lower())
            if key in seen_players:
                continue
            seen_players.add(key)
            injury = html_lib.unescape(m_inj.group(1).strip())
            ret = html_lib.unescape(m_ret.group(1).strip()) if m_ret else ""
            val = html_lib.unescape(m_val.group(1).strip()) if m_val else ""
            pos = map_tm_position(html_lib.unescape(m_pos.group(1).strip()) if m_pos else "")
            impact = value_to_impact(val)
            # Boost impact for severe long-term injuries (ACL/Achilles) on senior regulars
            if any(k in injury.lower() for k in ["achilles", "cruciate", "acl"]) and impact < 7:
                impact = 7
            results.append({
                "id": f"tm_inj_{tid}_{len(results)}",
                "teamId": tid,
                "playerName": player,
                "position": pos,
                "status": "OUT",
                "impactRating": impact,
                "reason": injury + (f" • Value {val}" if val else ""),
                "expectedReturn": ret if ret else "Long-term / TBC",
            })
            added_this_page += 1
        if added_this_page == 0:
            break
    return results


def classify_historical_weather(temp_mean, temp_min, rain_mm, wind_max):
    rain = float(rain_mm or 0.0)
    wind = float(wind_max or 0.0)
    t_mean = float(temp_mean if temp_mean is not None else 11.0)
    t_min = float(temp_min if temp_min is not None else t_mean)
    if rain >= 6.0 and wind >= 30.0:
        return "WET_WINDY"
    if rain >= 4.0:
        return "WET"
    if wind >= 32.0:
        return "WINDY"
    if t_mean <= 5.0 or t_min <= 1.5:
        return "COLD"
    return "DRY"


def fetch_historical_stadium_weather(season_results):
    """Fetches real historical matchday weather from Open-Meteo Archive for every 2026/27 played match."""
    if not season_results:
        return
    dates = sorted(m["dateIso"] for m in season_results if m.get("dateIso"))
    if not dates:
        return
    start_d = dates[0]
    yesterday = (dt.datetime.now(dt.timezone.utc).date() - dt.timedelta(days=1)).isoformat()
    end_d = min(dates[-1], yesterday)
    if start_d > end_d:
        return

    lats = ",".join(f"{c['lat']:.4f}" for c in CLUBS)
    lons = ",".join(f"{c['lon']:.4f}" for c in CLUBS)
    batch_url = (
        "https://archive-api.open-meteo.com/v1/archive"
        f"?latitude={lats}&longitude={lons}"
        f"&start_date={start_d}&end_date={end_d}"
        "&daily=temperature_2m_mean,temperature_2m_min,precipitation_sum,wind_speed_10m_max"
        "&timezone=Europe%2FLondon"
    )
    by_club_date = {}
    try:
        raw = json.loads(http_get(batch_url, timeout=25))
        entries = raw if isinstance(raw, list) else [raw]
        if len(entries) == len(CLUBS):
            for c, entry in zip(CLUBS, entries):
                daily = entry.get("daily") or {}
                times = daily.get("time") or []
                t_means = daily.get("temperature_2m_mean") or []
                t_mins = daily.get("temperature_2m_min") or []
                rains = daily.get("precipitation_sum") or []
                winds = daily.get("wind_speed_10m_max") or []
                dmap = {}
                for i, d_str in enumerate(times):
                    tm = t_means[i] if i < len(t_means) else None
                    tn = t_mins[i] if i < len(t_mins) else None
                    rn = rains[i] if i < len(rains) else None
                    wn = winds[i] if i < len(winds) else None
                    if tm is None and rn is None and wn is None:
                        continue
                    dmap[d_str] = (tm, tn, rn, wn)
                by_club_date[c["id"]] = dmap
    except Exception:
        pass

    tagged = 0
    for m in season_results:
        dmap = by_club_date.get(m["homeTeamId"])
        if not dmap:
            continue
        obs = dmap.get(m["dateIso"])
        if not obs:
            continue
        tm, tn, rn, wn = obs
        m["weatherTag"] = classify_historical_weather(tm, tn, rn, wn)
        if tm is not None:
            m["weatherTempC"] = round(float(tm), 1)
        if rn is not None:
            m["weatherRainMm"] = round(float(rn), 1)
        if wn is not None:
            m["weatherWindKmh"] = round(float(wn), 1)
        tagged += 1
    return tagged


def main():
    now_iso = dt.datetime.now(dt.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")
    pool = ThreadPoolExecutor(max_workers=10)

    # 1. Live ESPN Standings -> deductions, Elo, round
    st = fetch_json(f"{ESPN_V2}/standings")
    entries = st.get("children", [{}])[0].get("standings", {}).get("entries", [])
    deductions = {}
    elo_overrides = {}
    games_played_by_club = {}
    max_played = 18
    for e in entries:
        tid = BY_ESPN.get(str(e.get("team", {}).get("id", "")))
        if not tid:
            continue
        stats = {s["name"]: float(s.get("value") or 0) for s in e.get("stats", [])}
        gp = int(round(stats.get("gamesPlayed", 0)))
        pts = int(round(stats.get("points", 0)))
        gd = int(round(stats.get("pointDifferential", 0)))
        ded = int(round(abs(stats.get("deductions", 0))))
        games_played_by_club[tid] = gp
        if gp > max_played:
            max_played = gp
        if ded > 0:
            deductions[tid] = ded
        if gp >= 4:
            raw_ppg = (pts + ded) / gp
            gd_pg = gd / gp
            elo_overrides[tid] = int(round(max(1340, min(1720, 1500 + (raw_ppg - 1.38) * 140 + gd_pg * 35))))

    # 2. Fetch ALL played results + ALL remaining scheduled fixtures through May 2027 in parallel
    played_futs = [pool.submit(fetch_json, f"{ESPN_SITE}/teams/{c['espnId']}/schedule") for c in CLUBS]
    future_futs = [pool.submit(fetch_json, f"{ESPN_SITE}/teams/{c['espnId']}/schedule?fixture=true") for c in CLUBS]

    # 3. Fetch live Transfermarkt full Championship injury table + BBC RSS + ESPN News in parallel
    tm_inj_fut = pool.submit(fetch_transfermarkt_injuries)
    rss_futs = [pool.submit(fetch_bbc_rss, "https://feeds.bbci.co.uk/sport/football/championship/rss.xml", "BBC Sport Championship", None)]
    for c in CLUBS:
        rss_futs.append(pool.submit(fetch_bbc_rss, f"https://feeds.bbci.co.uk/sport/football/teams/{c['bbc']}/rss.xml", "BBC Sport Club RSS", c["id"]))
    espn_news_fut = pool.submit(fetch_json, f"{ESPN_SITE}/news")

    # 4. Fetch next 10 days ESPN scoreboard for live DraftKings odds
    today = dt.datetime.now(dt.timezone.utc).date()
    day_futs = [pool.submit(fetch_json, f"{ESPN_SITE}/scoreboard?dates={(today + dt.timedelta(days=d)).strftime('%Y%m%d')}") for d in range(10)]

    # Collect played matches
    played_map = {}
    last_played = {}
    for fut in played_futs:
        for ev in fut.result().get("events", []):
            eid = str(ev.get("id"))
            if eid in played_map:
                continue
            comp = ev.get("competitions", [{}])[0]
            if comp.get("status", {}).get("type", {}).get("name") != "STATUS_FULL_TIME":
                continue
            comps = comp.get("competitors", [])
            hc = next((x for x in comps if x.get("homeAway") == "home"), None)
            ac = next((x for x in comps if x.get("homeAway") == "away"), None)
            if not hc or not ac:
                continue
            hid = BY_ESPN.get(str(hc.get("team", {}).get("id", "")))
            aid = BY_ESPN.get(str(ac.get("team", {}).get("id", "")))
            if not hid or not aid:
                continue
            d_iso = (ev.get("date") or "")[:10]
            hg = int(round(float(hc.get("score", {}).get("value", 0) if isinstance(hc.get("score"), dict) else (hc.get("score") or 0))))
            ag = int(round(float(ac.get("score", {}).get("value", 0) if isinstance(ac.get("score"), dict) else (ac.get("score") or 0))))
            played_map[eid] = {
                "dateIso": d_iso, "season": "2026/27", "round": 1,
                "homeTeamId": hid, "awayTeamId": aid,
                "homeGoals": hg, "awayGoals": ag,
                "homeShotsOnTarget": hg + 3, "awayShotsOnTarget": ag + 2,
                "weatherTag": "DRY",
            }
            if hid not in last_played or d_iso > last_played[hid]:
                last_played[hid] = d_iso
            if aid not in last_played or d_iso > last_played[aid]:
                last_played[aid] = d_iso

    season_results = sorted(played_map.values(), key=lambda x: x["dateIso"])
    for idx, m in enumerate(season_results):
        m["round"] = (idx // 12) + 1
    weather_tagged = fetch_historical_stadium_weather(season_results) or 0

    # Collect ALL remaining future fixtures through May 2027 (for monthly predicted tables!)
    remaining_map = {}
    for fut in future_futs:
        for ev in fut.result().get("events", []):
            eid = str(ev.get("id"))
            if eid in remaining_map or eid in played_map:
                continue
            comp = ev.get("competitions", [{}])[0]
            st_name = comp.get("status", {}).get("type", {}).get("name", "")
            if st_name == "STATUS_FULL_TIME":
                continue
            comps = comp.get("competitors", [])
            hc = next((x for x in comps if x.get("homeAway") == "home"), None)
            ac = next((x for x in comps if x.get("homeAway") == "away"), None)
            if not hc or not ac:
                continue
            hid = BY_ESPN.get(str(hc.get("team", {}).get("id", "")))
            aid = BY_ESPN.get(str(ac.get("team", {}).get("id", "")))
            if not hid or not aid:
                continue
            ko = ev.get("date") or ""
            remaining_map[eid] = {
                "id": f"espn_{eid}",
                "dateIso": ko[:10],
                "kickoffIso": ko,
                "homeTeamId": hid,
                "awayTeamId": aid,
            }
    remaining_fixtures = sorted(remaining_map.values(), key=lambda x: x["kickoffIso"])

    # Collect upcoming round odds from 10-day scoreboard
    odds_by_id = {}
    for fut in day_futs:
        for ev in fut.result().get("events", []):
            eid = f"espn_{ev.get('id')}"
            comp = ev.get("competitions", [{}])[0]
            o_list = comp.get("odds") or []
            if not o_list:
                continue
            o0 = o_list[0]
            if not isinstance(o0, dict):
                continue
            ml = o0.get("moneyline") or {}
            oh = american_to_decimal((ml.get("home", {}).get("close") or ml.get("home", {}).get("open") or {}).get("odds"))
            od = american_to_decimal((ml.get("draw", {}).get("close") or ml.get("draw", {}).get("open") or {}).get("odds"))
            oa = american_to_decimal((ml.get("away", {}).get("close") or ml.get("away", {}).get("open") or {}).get("odds"))
            if oh > 1.01 and od > 1.01 and oa > 1.01:
                prov = (o0.get("provider", {}).get("name") or "ESPN") + " Live"
                odds_by_id[eid] = {"bookmaker": prov, "homeWinOdds": oh, "drawOdds": od, "awayWinOdds": oa, "updatedIso": now_iso}

    # Optional multi-bookie UK consensus from The Odds API if repo secret THE_ODDS_API_KEY is configured
    odds_api_key = os.environ.get("THE_ODDS_API_KEY", "").strip()
    if odds_api_key:
        try:
            oa_events = fetch_json(f"https://api.the-odds-api.com/v4/sports/soccer_efl_champ/odds/?apiKey={odds_api_key}&regions=uk&markets=h2h&oddsFormat=decimal")
            if isinstance(oa_events, list):
                for ev in oa_events:
                    hid = match_club_in_text(ev.get("home_team", ""))
                    aid = match_club_in_text(ev.get("away_team", ""))
                    if not hid or not aid:
                        continue
                    bms = ev.get("bookmakers") or []
                    s_h, s_d, s_a, cnt = 0.0, 0.0, 0.0, 0
                    for bm in bms:
                        mkts = bm.get("markets") or []
                        if not mkts:
                            continue
                        outs = mkts[0].get("outcomes") or []
                        oh = next((o["price"] for o in outs if match_club_in_text(o.get("name", "")) == hid), 0)
                        od = next((o["price"] for o in outs if o.get("name", "").lower() == "draw"), 0)
                        oa = next((o["price"] for o in outs if match_club_in_text(o.get("name", "")) == aid), 0)
                        if oh > 1.01 and od > 1.01 and oa > 1.01:
                            s_h += oh; s_d += od; s_a += oa; cnt += 1
                    if cnt > 0:
                        for rf in remaining_fixtures[:12]:
                            if rf["homeTeamId"] == hid and rf["awayTeamId"] == aid:
                                odds_by_id[rf["id"]] = {
                                    "bookmaker": f"UK Bookies Avg ({cnt} bookies)",
                                    "homeWinOdds": round(s_h / cnt, 2),
                                    "drawOdds": round(s_d / cnt, 2),
                                    "awayWinOdds": round(s_a / cnt, 2),
                                    "updatedIso": now_iso,
                                }
        except Exception:
            pass

    # Active round stays on Round R until all 12 matches of Round R finish (e.g. 216..227 played = Round 19)
    active_round = (len(season_results) // 12) + 1 if season_results else (max_played + 1)

    # Build upcoming 12-match slate from remaining_fixtures, accurately tagging current vs next round
    upcoming_round = []
    for rf in remaining_fixtures[:12]:
        ko = rf["kickoffIso"]
        def calc_rest(tid):
            lp = last_played.get(tid)
            if not lp or len(ko) < 10:
                return 6
            try:
                diff = (dt.date.fromisoformat(ko[:10]) - dt.date.fromisoformat(lp)).days
                return max(2, min(14, diff))
            except Exception:
                return 6
        h_gp = games_played_by_club.get(rf["homeTeamId"], active_round - 1)
        a_gp = games_played_by_club.get(rf["awayTeamId"], active_round - 1)
        fix_round = active_round if (h_gp < active_round and a_gp < active_round) else (active_round + 1)
        upcoming_round.append({
            "id": rf["id"],
            "round": fix_round,
            "kickoffIso": ko,
            "homeTeamId": rf["homeTeamId"],
            "awayTeamId": rf["awayTeamId"],
            "odds": odds_by_id.get(rf["id"]),
            "homeRestDays": calc_rest(rf["homeTeamId"]),
            "awayRestDays": calc_rest(rf["awayTeamId"]),
            "televisedEvening": bool(re.search(r"T(18|19|20):", ko)),
        })

    # Collect & analyze ALL live news (BBC Championship + 24 BBC club feeds + ESPN news)
    raw_news = []
    seen_titles = set()
    for fut in rss_futs:
        for item in fut.result():
            key = (item["teamId"], item["headline"].lower())
            if key not in seen_titles:
                seen_titles.add(key)
                raw_news.append(item)

    for a in espn_news_fut.result().get("articles", []):
        title = (a.get("headline") or "").strip()
        desc = (a.get("description") or "").strip()
        tid = match_club_in_text(title + " " + desc)
        if tid and (tid, title.lower()) not in seen_titles:
            seen_titles.add((tid, title.lower()))
            raw_news.append({"teamId": tid, "headline": title, "summary": desc[:200], "source": "ESPN Live", "publishedIso": a.get("published") or now_iso})

    # Automatically detect overturned appeals / returns so cleared players are NOT flagged as out!
    cleared_players = set()
    for n in raw_news:
        low = (n["headline"] + " " + n["summary"]).lower()
        if any(k in low for k in ["overturned", "win appeal", "appeal won", "back in training", "returns to fitness", "passed fit"]):
            p = extract_player_name(n["headline"])
            if p:
                cleared_players.add((n["teamId"], p.lower()))

    # Automatically start with Transfermarkt's full structured Championship injury table,
    # then merge fresh BBC/ESPN suspensions & breaking knocks (deduplicating by surname & clearing overturned appeals!)
    auto_injuries = []
    seen_inj = set()
    for tm_i in tm_inj_fut.result():
        tid = tm_i["teamId"]
        p_low = tm_i["playerName"].lower()
        is_cleared = any(ctid == tid and (cp in p_low or p_low in cp) for (ctid, cp) in cleared_players)
        if is_cleared:
            continue
        auto_injuries.append(tm_i)
        seen_inj.add((tid, p_low))
        for tok in p_low.split():
            if len(tok) >= 4:
                seen_inj.add((tid, tok))

    managers_map = {
        c["id"]: {"managerName": c["manager"], "managerMatchesInCharge": c["mgrGames"], "caretakerOrUnderPressure": c["pressure"]}
        for c in CLUBS
    }
    classified_news = []

    for idx, n in enumerate(raw_news):
        tid = n["teamId"]
        hl = n["headline"]
        low = (hl + " " + n["summary"]).lower()

        is_mgr = any(k in low for k in ["appointed", "sacked", "new head coach", "new manager", "new boss", "interim", "caretaker", "departs as boss"])
        is_inj = any(k in low for k in ["injury", "injured", "lay-off", "ruled out", "sidelined", "surgery", "hamstring", "knee", "ankle", "absence", "sent off", "red card", "suspended", "ban"])
        is_cleared = any(k in low for k in ["overturned", "win appeal", "returns", "back fit", "passed fit"])
        is_disc = any(k in low for k in ["release", "charged", "fine", "social media", "bust-up", "points deduction"])

        if is_mgr:
            cat = "MANAGER_CHANGE"
            sent = 0.48 if any(k in low for k in ["appointed", "new head coach", "new manager", "new boss"]) else -0.35
            # Auto-detect fresh appointment from headline like "Alexandersson appointed Swansea head coach"
            m_app = re.match(r"^([A-Z][a-zA-Z\-\s]{2,28})\s+appointed\b", hl)
            if m_app:
                cand = m_app.group(1).strip()
                cur_name = managers_map[tid]["managerName"]
                if cand.lower() not in cur_name.lower():
                    managers_map[tid]["managerName"] = cand
                managers_map[tid]["managerMatchesInCharge"] = 1
                managers_map[tid]["caretakerOrUnderPressure"] = False
        elif is_inj and not is_cleared:
            cat = "INJURY"
            sent = -0.35
            player = extract_player_name(hl)
            is_player_cleared = player and any(
                ctid == tid and (cp in player.lower() or player.lower() in cp)
                for (ctid, cp) in cleared_players
            )
            already_listed = player and (
                (tid, player.lower()) in seen_inj
                or any((tid, tok) in seen_inj for tok in player.lower().split() if len(tok) >= 4)
            )
            if player and not is_player_cleared and not already_listed:
                seen_inj.add((tid, player.lower()))
                status = "SUSPENDED" if any(k in low for k in ["red card", "sent off", "suspended", "ban"]) else ("DOUBTFUL" if any(k in low for k in ["doubt", "absence", "speculation", "check", "might"]) else "OUT")
                impact = 9 if any(k in low for k in ["lengthy", "captain", "bowen", "vardy", "star", "top scorer"]) else 7
                auto_injuries.append({
                    "id": f"auto_inj_{tid}_{len(auto_injuries)}",
                    "teamId": tid,
                    "playerName": player,
                    "position": "DEF" if "defender" in low else ("GK" if "keeper" in low else ("MID" if "midfielder" in low else "FWD")),
                    "status": status,
                    "impactRating": impact,
                    "reason": hl[:90],
                    "expectedReturn": "Auto-detected via live feed",
                })
        elif is_cleared:
            cat = "MORALE"
            sent = 0.28
        elif is_disc:
            cat = "DISCIPLINE"
            sent = -0.25
        else:
            cat = "MORALE"
            if any(k in low for k in ["win", "unbeaten", "praises", "masterstroke", "good", "boost", "sinks", "beat"]):
                sent = 0.22
            elif any(k in low for k in ["loss", "defeat", "slump", "crisis", "missing", "concern", "frustration"]):
                sent = -0.22
            else:
                sent = 0.04

        classified_news.append({
            "id": f"live_news_{idx}",
            "teamId": tid,
            "headline": hl,
            "summary": n["summary"],
            "source": n["source"],
            "publishedIso": n["publishedIso"] or now_iso,
            "category": cat,
            "sentimentImpact": sent,
        })

    # Keep top 4 most relevant headlines per club so every club has rich live intel without bloat
    per_club_count = {}
    trimmed_news = []
    for item in classified_news:
        tid = item["teamId"]
        cnt = per_club_count.get(tid, 0)
        if cnt < 4:
            trimmed_news.append(item)
            per_club_count[tid] = cnt + 1

    output = {
        "generatedIso": now_iso,
        "season": "2026/27",
        "currentRound": active_round,
        "pointDeductions": deductions,
        "eloRatings": elo_overrides,
        "managers": managers_map,
        "seasonResults": season_results,
        "upcomingRoundFixtures": upcoming_round,
        "remainingFixtures": remaining_fixtures,
        "injuries": auto_injuries,
        "newsItems": trimmed_news,
    }

    out_path = os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), "pc-html", "live_intel.json")
    with open(out_path, "w", encoding="utf-8") as f:
        json.dump(output, f, indent=2)

    pool.shutdown(wait=False)
    print(f"Generated {out_path}:")
    w_counts = {}
    for m in season_results:
        t = m.get("weatherTag", "DRY")
        w_counts[t] = w_counts.get(t, 0) + 1
    print(f"  Played results:      {len(season_results)} (real weather tagged: {weather_tagged}, breakdown: {w_counts})")
    print(f"  Remaining fixtures:  {len(remaining_fixtures)} (through {remaining_fixtures[-1]['dateIso'] if remaining_fixtures else 'N/A'})")
    print(f"  Upcoming round:      {len(upcoming_round)} ({len(odds_by_id)} live odds)")
    print(f"  Auto injuries:       {len(auto_injuries)} (cleared appeals: {len(cleared_players)})")
    for inj in auto_injuries:
        print(f"    - [{inj['teamId']}] {inj['playerName']} ({inj['status']}, impact {inj['impactRating']}): {inj['reason']}")
    print(f"  Live club news:      {len(trimmed_news)}")
    print(f"  Deductions:          {deductions}")


if __name__ == "__main__":
    main()
