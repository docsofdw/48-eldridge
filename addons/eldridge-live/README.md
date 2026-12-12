# Eldridge Live

The next trains, the next rain and a new fact every minute, in the panel under the clock on Home, for an apartment on
Eldridge Street on the Lower East Side. For the [Clean Your TV](../../README.md) launcher it uses the launcher's `game_day` key
([`docs/modules.md`](../../docs/modules.md)) to hand Home one short line at a time, and declares a
[module card](../../docs/modules.md) ("Eldridge Live", where OK opens its settings). On any other Android TV home
it is an ordinary app with its settings screen.

![A mockup of Home with Eldridge Live in the panel under the clock](screenshot.jpg)

*The picture is a mockup of Home drawn to the launcher's own sizes, not a screenshot from a TV yet: see
[Status](#status).*

## What Home shows

One turn for the fact, one per station and one for the weather, 10 seconds each, with the launcher's dots:

| Turn | Top line | Headline |
|---|---|---|
| Fact | `MONEY · ON THIS DAY, 1930 · DELANCEY ST` | Crowds lined Delancey St as a bank failed |
| Grand St (B, D) | `B D · GRAND ST · BROOKLYN 6, 13 MIN` | Uptown D in 4 min |
| East Broadway (F) | `F · EAST BROADWAY · BROOKLYN 3, 11 MIN` | Uptown F in 7 min |
| Bowery (J, Z) | `J Z · BOWERY · DOWNTOWN 5 MIN` | Brooklyn J in 2 min |
| Weather | `48° · CLEAR` | Sunset in 3h 35m |

- **The facts** change every minute: one at a time about Eldridge Street, Orchard Street and the Lower East Side,
  from a deck of 352 that ships with the add-on (see [The fact deck](#the-fact-deck)). Each day starts, from the
  first time Home shows the panel, with the facts from this day in history; then the minutes take crime, money, law
  and the block in turn, so any four minutes in a row hold all four. The top line gives the tag, the year and the
  place; the card's screen shows the fact in full with its source. With the launcher's `advanced_effects`, a new
  fact, like every new turn, fades in.
- **The headline** is the next train in the station's main direction within 90 minutes (uptown for the B, D and
  F, Brooklyn for the J and Z), with the line's own colour on the bar. The top line gives the next two the
  other way. No train the main way: the other direction takes the headline. No train either way: the station
  skips its turn.
- **Service alerts** take the place of the other direction on the top line while the MTA lists one for that line
  or station: `B D · GRAND ST · UPTOWN DELAYS`, `J Z · BOWERY · PART SUSPENDED`, `BROOKLYN-BOUND STOPS SKIPPED`.
  The worst live alert wins (suspended, then delays, then reroutes, skipped stops and reduced service); planned
  work counts only while it is in effect and never outranks a live alert.
- **Rain in the next hour** turns the weather row blue: `LIGHT RAIN FROM 12:45 · 46°` with "Rain in 25 min", or
  `SNOW FROM 12:30 · 31°` with "Snow in 10 min". While it rains: `RAIN NOW · 45°` with "Dry in 40 min". Otherwise
  the temperature and the sky, counting down to the next sunset or sunrise.

Delancey St (F) and Essex St (J, M, Z) are in the settings, off at first. The M stops at Essex St, not at Bowery.
In the settings, OK on a station goes from on, to on with the other direction first, to off; the screen shows what
Home will show, when each feed last came in, and a Refresh button.

## The fact deck

[`app/src/main/assets/facts.tsv`](app/src/main/assets/facts.tsv) holds 352 facts, each with the page it was
checked against, leaning toward crime, money and law:

| Tag | Facts | For example |
|---|---|---|
| crime | 89 | The Eastman gang, Kid Twist, Marm Mandelbaum's fence on Clinton Street, Lepke and Gurrah, Operation Pressure Point |
| money | 99 | The Jarmulowsky and Bank of United States failures, the Bowery Savings Bank, the Hebrew Free Loan Society, Orchard Street's shops |
| law | 92 | The Ludlow Street Jail, the Rosenbergs, the tenement laws, the rent strikes, LES judges and politicians |
| block | 72 | Eldridge Street's name, the Eldridge Street Synagogue, 97 Orchard Street, the streets' namesakes, the bridges |

55 of them carry the day of the year they happened, for "On this day". Each fact was checked when it was added:
the passage behind it was found word for word on its page, and every number in the row appears there; a fact
that could not be checked was left out. To add one, give it a page whose text states it, a headline of at most 44
characters and a text of at most 160; `DeckTest` holds the deck to those rules and refuses a repeated fact.

Write each headline so it makes sense on its own, even when it appears between train arrivals.
Choose a detail from the longer text that is easy to picture. For example, “Inmates smuggled in a gift
for the warden” leaves the silver cup for the full story. Keep the year and street in the smaller line
when the headline works without them.

The fact depends only on the minute, and for the first ones of the day on the minute Home first showed the panel
that day, which is all the add-on stores for it; nothing is fetched. Each tag shows all its facts before one comes back.

## Turning it on

Set the launcher's `game_day` key to `io.github.docsofdw.eldridgelive`, in `config.xml` or a theme's
`config.json`:

```json
"game_day": "io.github.docsofdw.eldridgelive"
```

The panel and the launcher's own F1 panel (`race_calendar`) share the space under the clock; with both on, the
F1 weekend joins the rotation as one more turn.

**The facts need this repo's launcher** from the change that added the optional `headline` column to the
`game_day` contract ([`docs/modules.md`](../../docs/modules.md)). An older launcher shows the fact's top line with
"Live now" in place of the fact. The fact can be switched off on the add-on's screen.

**With the sunrise and sunset wallpapers.** The launcher's `wallpaper_moods` (morning, evening and night
pictures) and its time-of-day sky (`sky_intensity`) follow the real sun once `latitude` and `longitude` are set
in `config.xml`. They stay empty in the repo, as for every TV, so set them in your own build before installing
the launcher, `40.71` and `-74.01` for New York; evening then starts at the real sunset rather than 18:30:

```xml
<string name="latitude" translatable="false">40.71</string>
<string name="longitude" translatable="false">-74.01</string>
```

The sky and the moods are worked out on the TV with no network and do not depend on this add-on, and the panel
sits over them without changing them. The weather turn counts down to the same sunset and sunrise, worked out by Open-Meteo for
the same place.

## Where the data comes from

| Data | Source | Key |
|---|---|---|
| Arrivals, B D F M | MTA GTFS-realtime, `api-endpoint.mta.info/…/nyct%2Fgtfs-bdfm` | None |
| Arrivals, J Z | MTA GTFS-realtime, `…/nyct%2Fgtfs-jz` | None |
| Service alerts | MTA GTFS-realtime alerts, `…/camsys%2Fsubway-alerts` | None |
| Weather, rain, sunrise and sunset | [Open-Meteo](https://open-meteo.com/) forecast API, 15-minute precipitation | None |
| The facts | The deck in the APK; nothing is fetched | None |

The feeds are read only when Home asks for the panel, and each is fetched only once its copy is old: trains
after 45 seconds, alerts after 5 minutes, the weather after 10 minutes. A failed fetch keeps the last good copy
and is not tried again for a minute (trains) or five (the rest). The J/Z feed is fetched only while Bowery or Essex
St is on. Nothing is written to storage but the settings and the minute Home first showed the panel each day.
While Home shows the panel, the add-on tells it once a minute that the next fact is there; once Home is off screen
that stops too. The launcher's clock screensaver (with `mono_home`) asks for the fact alone, which fetches nothing.
Nothing runs in the background, and Home only
reads while it is on screen. The weather uses the city's coordinates, not an address.

Subway data is provided by the MTA under its [data feed terms](https://www.mta.info/developers); weather data by
Open-Meteo.com under [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/).

## Build and install

JDK 17 and Android SDK platform 34 with build-tools 34.0.0, as for the launcher. The build runs the unit tests
(GTFS-realtime and Open-Meteo parsing against synthetic fixtures, the panel lines and the refresh timing) first:

```bash
cd addons/eldridge-live && ./gradlew assembleRelease && cd ../..
TV_HOST=<tv ip> tools/venv/bin/python -I tools/tv.py --push addons/eldridge-live/app/build/outputs/apk/release/app-release.apk /data/local/tmp/addon.apk
TV_HOST=<tv ip> tools/venv/bin/python -I tools/tv.py 'pm install -r /data/local/tmp/addon.apk; rm -f /data/local/tmp/addon.apk'
```

Press Home: the launcher asks once whether to show the card.

## Permissions

| Permission | Why |
|---|---|
| `INTERNET` | Only to fetch the MTA feeds and the Open-Meteo forecast listed above. Nothing else goes online. |

No account, no key, no telemetry, no ads, no background service. What Home reads (a top line, a headline or a
countdown word, a time and a colour) is shared through a read-only provider; a fact's source link stays in the
add-on. Nothing is backed up.

## Status

Not yet run on a TV. The parsing and the panel lines are covered by the unit tests, and the feed URLs were checked
by hand against the live MTA and Open-Meteo services; the first run on the TV replaces the mockup above with a
screenshot.

## Maintainer

[@docsofdw](https://github.com/docsofdw)
