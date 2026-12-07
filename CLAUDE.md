# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project Overview

TchuTchu is an original multiplayer railway route-building board game written in Scala 3, played on a map of Switzerland. Do not name or reference other commercial board games in the product. It's a full-stack web application with a Spring Boot 4 (Java 25, Jackson 3) backend, Vue.js 3 frontend, and real-time WebSocket multiplayer support.

## Build & Run Commands

JDK 25 is required: `export JAVA_HOME=/usr/lib/jvm/java-25-openjdk-amd64` (and put `$JAVA_HOME/bin` on `PATH` for `make run-local`).

```bash
make verify        # THE check, same as PR CI: frontend build, Scala/Java compile, JUnit + ScalaTest, fat JAR (~2 min)
make test-backend  # backend tests only, frontend not rebuilt (~40 s)
make jar-fast      # repackage the JAR without tests or frontend rebuild (~10 s); reuses src/frontend/dist
make run-local     # run target/tchutchu.jar on http://localhost:8081 with an instant computer opponent
make e2e           # headless browser plays a whole game vs the computer against the running server
make sim           # bot-versus-bot balance report (see "Balance simulator")
```

Frontend only (from `src/frontend/`): `npm run build`, `npm run lint`. After a frontend change run `npm run build`
then `make jar-fast` to get it into the JAR (Spring serves the frontend from inside the JAR only).

## Working loop for agents

1. Change code. Backend only: `make test-backend`. Frontend: `(cd src/frontend && npm run build) && make jar-fast`.
2. `make run-local &` then `make e2e` (or `node scripts/e2e-bot-game.cjs --board bretagne-36-1 --level sharp --shots /tmp/shots`).
   The script plays through the real UI and exits non-zero on a page error or an unfinished game. `--turns N` stops
   mid-game, `--mobile` uses a phone viewport, `--shots <dir>` saves screenshots of lobby, tickets, mid-game and result.
3. `make verify` before pushing. PR CI runs the same; merging to `main` deploys to Cloud Run within minutes.
4. After a deploy, `https://tchutchu.dsalathe.dev/buildInfo` shows the live commit; `make e2e ARGS="--url https://tchutchu.dsalathe.dev"` smoke-tests it.

Things that bite:
- The sandbox cannot reach Nominatim/Overpass/Wikidata, so generating a new region only works on the live site.
  `RegenerateCuratedTest` rebuilds curated boards offline. Curated ids win over live generation, so a changed curated board needs a new seed.
- Scala 3 Spring annotations need named arrays: `@GetMapping(path = Array("/x"))`.
- Routes and tickets travel as indices into the game's map (`MapSerdes`). Never reorder `GameMap.routes`/`tickets` or `chMap.json`.
- Game state lives in memory only (24 h cache); a deploy ends running games.
- The page reconnects by itself when its socket drops (`App.vue` `onConnectionLost`, then `RECONNECT` resends the state); `--drop-at N` in the e2e script cuts the socket to prove it. STOMP heartbeats keep quiet sockets open.
- Game randomness uses the global `scala.util.Random`; `Simulate` seeds it, so simulations are reproducible only single-threaded.

## Balance simulator

`sim/GameRunner` plays a whole bot-versus-bot game without Spring; `sim/Simulate` aggregates many games.

```bash
make sim                                                    # every board, sharp vs sharp, 40 games each
make sim ARGS="--map classic --games 200 --p1 sharp --p2 relaxed"
make sim ARGS="--map tyrol-36-2 --games 100 --routes --tickets"   # dead routes, impossible or free tickets
make sim ARGS="--help"
```

Read it like this: `first wins` far from 50% means the starting player has an edge; `P1 done` is the share of kept tickets
that were finished (below ~60% the board is too tight or tickets too long); routes claimed in 0% of games are dead weight;
`fairness` (0-100) folds win split and first-player edge into one number for comparing boards. Use it before and after any
change to `BotBrain`, `MapGenerator` or the scoring constants, and quote the numbers in the PR.

Board rules that came out of it (`MapGenerator`): a route whose loss forces a detour of 6 cars or more (or cuts a town
off) gets a second track, and routes of length 6 take any color. `make upgrade-maps` applies the current rules to the
curated boards in place (`MapGenerator.rebalance`: stations, lengths and tickets stay, so share links keep working).
`GET /api/maps/{id}/playtest` runs 30 expert games on a board; the map page shows the result and a traffic view.

### Tuning the computer

Three levels: `Relaxed`, `Sharp`, `Expert` (`ai/BotBrain`). Expert's knobs can be overridden per run without recompiling:
`MAVEN_OPTS="-Dbot.budget=0.6 -Dbot.overload=4" make sim ARGS="--games 300 --p1 expert --p2 sharp"`
(`routeCost`, `detourCap`, `ticketCars`, `budget`, `overload`, and `sharpBudget`, `sharpOverload` for Sharp). 300 games per
board gives about ±3 points on a win rate, so compare averages over all boards before believing a difference. The ladder
to keep: Sharp wins about 59% against Relaxed, Expert about 58% against Sharp and 68% against Relaxed; a stronger or weaker level belongs in a new `BotLevel`, not in a silent change to an existing one.

## Architecture

**Communication Flow:**
```
Vue 3 Client ↔ WebSocket (STOMP/SockJS) ↔ TchuTchuController ↔ Game Engine ↔ RemotePlayerProxyWS ↔ Client
```

**Key Backend Packages** (`src/main/scala/ch/coachdave/tchutchu/`):
- `controller/` - Spring controllers; `TchuTchuController.scala` is the main WebSocket message handler
- `game/` - Core game logic: `Game.scala` orchestrates turns, `GameState.scala` manages state machine, `ChMap.scala` defines the Swiss map, `GameMap.scala` wraps the board of a game (Swiss or generated)
- `sim/` - Headless bot-versus-bot games (`GameRunner`) and the balance report CLI (`Simulate`)
- `ai/` - Computer opponent: `BotBrain` (path planning, ticket choice, card draws) and `BotPlayer` (a `Player` the controller wakes on a scheduler; `PLAY_BOT` setup action)
- `mapgen/` - OpenStreetMap map generator (`MapGenerator` balances the graph; `OsmRegionSource` fetches Nominatim/Overpass, with a Wikidata fallback for towns and peaks; `MapService` caches + gallery). Curated gallery maps: `src/main/resources/maps/`
- `net/` - Serialization layer using custom binary protocol with Base64 encoding and delimiters (`;`, `:`, `,`). Routes/tickets are sent as indices into the game's map (`MapSerdes`); a generated board is sent once as JSON in a `MAP` message
- `model/` - WebSocket message types

**Frontend** (`src/frontend/src/`):
- `store/index.js` - Vuex state management
- `components/BoardGame.vue` - Main game board
- `components/GameSetup.vue` - Lobby: game creation/joining, board picker, play vs computer
- `assets/styles/theme.css` - Design system ("alpine timetable": paper, slate boards, signal red; fonts self-hosted via @fontsource)

**State Management:**
- Immutable-style GameState with functional transformations
- Separates `PublicGameState` (visible to all) from private `PlayerState`
- Cache-based game tracking with 24-hour TTL

## Testing

```bash
make verify  # Maven: surefire runs JUnit/Spring tests, scalatest-maven-plugin runs ScalaTest suites
```

Tests cover: game entities (Card, Route, Ticket, Station), state transitions, serialization (Serdes), controllers, the map generator, and whole bot-versus-bot games (`BotPlayerTest`, `SimulateTest`). Located in `src/test/scala/`. Run one suite with `./mvnw -Dskip.npm -Dskip.installnodenpm test -Dsuites=ch.coachdave.tchutchu.sim.SimulateTest`.

## WebSocket Protocol

- STOMP over SockJS with fallbacks
- Per-user queue: `/queue/tchu-events`
- Broadcast topic: `/topic/tchu-events`
- Application prefix: `/app`

## Key Files for Understanding the Codebase

1. `TchuTchuApp.scala` - Spring Boot entry point
2. `controller/TchuTchuController.scala` - Game command orchestration
3. `game/Game.scala` - Turn management and game flow
4. `game/GameState.scala` - State machine with functional transformations
5. `game/ChMap.scala` - Swiss map definition (stations, routes, tickets)
6. `net/Serdes.scala` - Serialization/deserialization framework
