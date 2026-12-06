# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project Overview

TchuTchu is an original multiplayer railway route-building board game written in Scala 3, played on a map of Switzerland. Do not name or reference other commercial board games in the product. It's a full-stack web application with a Spring Boot 4 (Java 25, Jackson 3) backend, Vue.js 3 frontend, and real-time WebSocket multiplayer support.

## Build & Run Commands

```bash
# Full build (Maven + Docker image + Helm chart)
make all

# Maven build with keystore generation
make dist

# Verify before pushing (same check PR CI runs): frontend + backend build, all tests (JUnit + ScalaTest), fat JAR
make verify   # needs JDK 25: export JAVA_HOME=/usr/lib/jvm/java-25-openjdk-amd64

# Run the application
java -jar target/tchutchu.jar
# Or via Docker:
make run

# Frontend development (from src/frontend/)
npm install
npm run serve    # Dev server with hot-reload
npm run build    # Production build
npm run lint     # ESLint check
```

## Architecture

**Communication Flow:**
```
Vue 3 Client ↔ WebSocket (STOMP/SockJS) ↔ TchuTchuController ↔ Game Engine ↔ RemotePlayerProxyWS ↔ Client
```

**Key Backend Packages** (`src/main/scala/ch/coachdave/tchutchu/`):
- `controller/` - Spring controllers; `TchuTchuController.scala` is the main WebSocket message handler
- `game/` - Core game logic: `Game.scala` orchestrates turns, `GameState.scala` manages state machine, `ChMap.scala` defines the Swiss map, `GameMap.scala` wraps the board of a game (Swiss or generated)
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

Tests cover: game entities (Card, Route, Ticket, Station), state transitions, serialization (Serdes), and controllers. Located in `src/test/scala/`.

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
