# EFL Championship Intelligent Football Predictor (Android + Mirrored PC App)

A deep-dive **Java 17** football prediction suite focused on the **EFL Championship (2026/27, all 24 clubs)** with a **100% shared core prediction engine** powering both:

1. **Native Android App (`:android-app`)** — Written in Java with Material Design 3 dark analytics UI.
2. **Mirrored PC Web App (`:pc-web`)** — Lightweight local Java HTTP server that launches in your browser and mirrors the exact 5-tab layout, controls, and predictions of the Android app.

---

## Core Intelligence Factors (`:core`)

Every upcoming round fixture is analyzed across **9 distinct intelligence dimensions**, all tunable in real time:

- **Club Power Rating (Elo)** & season attack/defence strength
- **Recent Form & Shot Quality** (exponentially time-decayed points, goal difference & shots-on-target efficiency)
- **Home Fortress vs Away Form Splits**
- **Recent Head-to-Head (H2H)** history between the exact two clubs
- **Injuries & Suspensions** (position-weighted GK/DEF/MID/FWD impact, status OUT/DOUBTFUL/SUSPENDED, mitigated by squad depth — plus custom user injury injection)
- **Manager Changes & Big Club News** (empirical New Manager Bounce curve, caretaker/sack pressure, takeover/points-deduction/morale news via live BBC Sport & Sky Sports RSS feeds)
- **Weather & Team Climate Fit** (live stadium forecasts via free Open-Meteo API for all 24 real UK/Wales stadium coordinates, stadium wind/rain exposure rating, pitch quality, and each club's tactical & historical wet/windy performance)
- **Bookmaker Odds Integration** (vig-removed implied probabilities from Bet365 / Market Avg / optional The Odds API, tunable Bayesian blend 0%–65%, plus **Value Edge** & **Upset Watch** alerts)
- **Travel, Rest, Derby & Wildcard ("Possibly Non-Relevant") Factors** (Haversine away travel km, rest days, local rivalry intensity, evening floodlight effect, plus toggleable day-of-week & winter grind quirks)

### Full 24-Team League Tables & Favourite Club Hub
- **Current Full 24-Team Table**: Live standings, Home/Away points split, Last-5 form badges, Promotion / Playoffs / Relegation zones.
- **Predicted Full 24-Team Final Table**: Monte Carlo full-season simulation (default 1,500 runs) over all remaining fixtures in the 46-round Championship calendar showing projected final rank, rank delta (`▲`/`▼`), expected final points, Title %, Auto-Promotion %, Playoffs %, and Relegation %.
- **Favourite Club Hub**: Choose any of the 24 Championship clubs to highlight across both apps with a dedicated club dashboard.

---

## Zero-Config Live Feeds (+ Optional API Keys)

Works **out of the box** with no API keys required:
- **Open-Meteo** — Live stadium weather forecasts (all 24 Championship grounds)
- **football-data.co.uk (`E1.csv`)** — Championship match results, shots, cards, and Bet365/Market Avg odds
- **BBC Sport & Sky Sports RSS** — Live Championship club news & manager change headlines
- **Built-in 24-Club 2026/27 Fallback** — Works offline immediately

Optional free API keys can be added inside the **Settings** tab in either app:
- `football-data.org` token (`ELC` official scheduled fixtures)
- `The Odds API` key (`soccer_efl_champ` live multi-bookmaker UK odds)

---

## Automated Builds via GitHub Actions

Every push to `main` / `master` runs `.github/workflows/build.yml`, which:
1. Executes the JUnit 5 test suite (`:core:test`)
2. Builds the downloadable **Android Debug APK** (`ChampionshipPredictor-Android-APK`)
3. Builds the downloadable **PC Mirrored App Bundle** (`ChampionshipPredictor-PC-App`) containing the runnable JAR plus `start-pc-app.bat` (Windows) and `start-pc-app.sh` (Mac/Linux).

### Live 24/7 Web App (GitHub Pages — No PC or Java Needed)
Open the always-on HTTPS version directly from any phone, tablet, or computer:
- **Live URL:** https://tfjackson2000-sudo.github.io/championship-football-predictor/

### Running Locally / Over Wi-Fi (`pc-html/`)
Open the `pc-html/` folder (or download the **`ChampionshipPredictor-HTML-WiFi`** artifact from GitHub Actions):
- **Direct in Browser:** Double-click `pc-html/index.html` to run immediately in any browser with live Open-Meteo stadium weather.
- **Share Over Local Wi-Fi:** Double-click `pc-html/start-wifi-server.bat` (Windows) or run `python3 pc-html/wifi_server.py` (Mac/Linux). It binds to `0.0.0.0` and prints your local Wi-Fi URL (e.g. `http://192.168.x.x:8080`) so any phone, tablet, or laptop on your Wi-Fi can open it, with live BBC/Sky RSS news proxying built in.

### Running the Java PC Server (Optional)
Install Java 17+, unzip `ChampionshipPredictor-PC-App`, and double-click `start-pc-app.bat` (or run `java -jar ChampionshipPredictor-PC-1.0.0-all.jar`). It also listens on `0.0.0.0` for local Wi-Fi access.

### Installing the Android App (Direct APK Download)
Download the latest APK directly from GitHub Releases (no zip extraction needed):
- **Direct APK:** https://github.com/tfjackson2000-sudo/championship-football-predictor/releases/latest/download/ChampionshipPredictor.apk
- **Releases Page:** https://github.com/tfjackson2000-sudo/championship-football-predictor/releases/latest

Transfer/open `ChampionshipPredictor.apk` on your Android device (Android 8.0 / API 26+) to install.
