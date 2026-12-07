<template>
  <div class="lobby">
    <section class="hero">
      <p class="eyebrow">A two-player railway game · Switzerland and beyond</p>
      <h1>Lay the tracks.<br/><span class="accent">Beat the timetable.</span></h1>
      <p class="lede">
        Collect wagon cards, claim routes between towns and finish your secret tickets before your rival does.
        Play on the classic Swiss board or on a map generated from any region of the world.
      </p>

      <div class="modes" role="group" aria-label="How do you want to play?">
        <button type="button" class="mode" :class="{ active: chosenMode === 'INIT_GAME' }" @click="createCustom">
          <span class="mode-icon" aria-hidden="true">＋</span>
          <span class="mode-title">Create a game</span>
          <span class="mode-sub">Pick a board, share its name with a friend</span>
        </button>
        <button type="button" class="mode" :class="{ active: chosenMode === 'JOIN_SPECIFIC_GAME' }" @click="joinCustom">
          <span class="mode-icon" aria-hidden="true">⇄</span>
          <span class="mode-title">Join by name</span>
          <span class="mode-sub">A friend gave you a game name</span>
        </button>
        <button type="button" class="mode" :class="{ active: chosenMode === 'JOIN_ANY_GAME' }" @click="joinAny">
          <span class="mode-icon" aria-hidden="true">⚡</span>
          <span class="mode-title">Quick match</span>
          <span class="mode-sub">Play the next person who shows up</span>
        </button>
        <button v-if="canPlayBot" type="button" class="mode" :class="{ active: chosenMode === 'PLAY_BOT' }" @click="playBot">
          <span class="mode-icon" aria-hidden="true">⚙</span>
          <span class="mode-title">Play the computer</span>
          <span class="mode-sub">Start right away against a bot</span>
        </button>
        <button v-if="canPlayBot" type="button" class="mode" :class="{ active: chosenMode === 'WATCH_BOTS' }" @click="watchBots">
          <span class="mode-icon" aria-hidden="true">👁</span>
          <span class="mode-title">Watch a match</span>
          <span class="mode-sub">Two computers play, you look over a shoulder</span>
        </button>
      </div>
    </section>

    <form v-if="isFormNeeded" class="setup panel" @submit.prevent="sendForm">
      <div class="fields">
        <label v-if="chosenMode !== 'WATCH_BOTS'" class="field">
          <span>Your name</span>
          <input v-model.trim="name" type="text" id="nameInput" autocomplete="off" placeholder="e.g. Ada" maxlength="25" required />
        </label>
        <label v-if="isShortNameRequired" class="field">
          <span>Game name</span>
          <input v-model.trim="gameName" type="text" id="shortNameInput" autocomplete="off"
                 :placeholder="chosenMode === 'INIT_GAME' ? 'e.g. gotthard' : 'Name your friend shared'" maxlength="15" required />
        </label>
      </div>

      <div v-if="chosenMode === 'PLAY_BOT'" class="levels" role="radiogroup" aria-label="Opponent">
        <p class="eyebrow">Opponent</p>
        <div class="level-row">
          <button v-for="l in levels" :key="l.id" type="button" role="radio" :aria-checked="botLevel === l.id"
                  class="level" :class="{ selected: botLevel === l.id }" @click="botLevel = l.id">
            <strong>{{ l.name }}</strong><span>{{ l.sub }}</span>
          </button>
        </div>
      </div>

      <template v-if="chosenMode === 'WATCH_BOTS'">
        <div v-for="seat in [0, 1]" :key="seat" class="levels" role="radiogroup" :aria-label="'Player ' + (seat + 1)">
          <p class="eyebrow">Player {{ seat + 1 }}<template v-if="seat === 0"> · you see this hand</template></p>
          <div class="level-row">
            <button v-for="l in levels" :key="l.id" type="button" role="radio" :aria-checked="watchLevels[seat] === l.id"
                    class="level" :class="{ selected: watchLevels[seat] === l.id }" @click="watchLevels[seat] = l.id">
              <strong>{{ l.name }}</strong><span>{{ l.sub }}</span>
            </button>
          </div>
        </div>
        <div class="levels" role="radiogroup" aria-label="Speed">
          <p class="eyebrow">Speed</p>
          <div class="level-row">
            <button v-for="sp in speeds" :key="sp.id" type="button" role="radio" :aria-checked="watchSpeed === sp.id"
                    class="level" :class="{ selected: watchSpeed === sp.id }" @click="watchSpeed = sp.id">
              <strong>{{ sp.name }}</strong><span>{{ sp.sub }}</span>
            </button>
          </div>
        </div>
      </template>

      <div v-if="choosesBoard" class="boards">
        <p class="eyebrow">Board</p>
        <div class="board-grid">
          <button type="button" class="board-option" :class="{ selected: board === 'classic' }" @click="board = 'classic'">
            <img src="/img/game/map.png" alt="" class="board-thumb classic"/>
            <span class="board-name">Switzerland <em>classic</em></span>
          </button>
          <button v-for="m in curatedMaps" :key="m.id" type="button" class="board-option"
                  :class="{ selected: board === m.id }" @click="board = m.id">
            <TrainMap v-if="thumbs[m.id]" :map="thumbs[m.id]" thumbnail class="board-thumb"/>
            <span v-else class="board-thumb placeholder"></span>
            <span class="board-name">{{ shortTitle(m.title) }} <em v-if="shortTitle(m.title) === 'Switzerland'">from OpenStreetMap</em></span>
          </button>
          <button type="button" class="board-option custom" :class="{ selected: board === 'generated' }" @click="board = 'generated'">
            <span class="board-thumb placeholder globe" aria-hidden="true">🌍</span>
            <span class="board-name">Any region…</span>
          </button>
        </div>
        <div v-if="board === 'generated'" class="generated-fields">
          <label class="field grow"><span>Region</span>
            <input v-model.trim="mapRegion" placeholder="e.g. Bretagne, Tyrol, Hokkaido" maxlength="100" required/>
          </label>
          <label class="field"><span>Towns</span>
            <input v-model.number="mapCities" type="number" min="24" max="50" class="small"/>
          </label>
          <label class="field"><span>Seed</span>
            <input v-model.number="mapSeed" type="number" min="0" class="small"/>
          </label>
          <router-link :to="{ name: 'maps' }" class="browse">Preview maps →</router-link>
          <p class="hint">A new region takes up to two minutes to generate the first time.</p>
        </div>
      </div>

      <div class="actions">
        <input id="send" class="btn btn-primary" type="submit" :value="actionName"/>
      </div>
    </form>

    <div v-if="statusLines.length" class="status board" role="status">
      <div class="status-head"><span class="dot-live"></span>{{ statusTitle }}</div>
      <p v-for="(l, i) in statusLines" :key="i" v-html="l"></p>
    </div>

    <section v-if="travel.games && !dataSent" class="travel panel" aria-label="Your travel log">
      <div class="travel-head">
        <p class="eyebrow">Your travel log</p>
        <button v-if="canRematch && !hasChosenMode" type="button" class="btn btn-small" @click="rematch">Play {{ last.boardTitle }} again</button>
      </div>
      <dl class="travel-figures board">
        <div><dt>Games</dt><dd>{{ travel.games }}</dd></div>
        <div><dt>Won</dt><dd>{{ travel.wins }}</dd></div>
        <div><dt>Best score</dt><dd>{{ travel.best }}</dd></div>
        <div><dt>Tickets finished</dt><dd>{{ travel.ticketsDone }}<small>/{{ travel.ticketsKept }}</small></dd></div>
        <div><dt>Winning streak</dt><dd>{{ travel.streak.current }}<small> best {{ travel.streak.best }}</small></dd></div>
        <div v-for="v in travel.vs" :key="v.level"><dt>vs {{ v.level }}</dt><dd>{{ v.wins }}<small>/{{ v.games }}</small></dd></div>
      </dl>
      <ul class="stamps">
        <li v-for="s in travel.stamps" :key="s.id" :class="{ earned: s.earned }" :title="s.how">
          <strong>{{ s.name }}</strong><span>{{ s.how }}</span>
        </li>
      </ul>
      <table class="journeys">
        <tbody>
          <tr v-for="(g, i) in recentGames" :key="i" :class="{ won: g.won }">
            <td class="when">{{ day(g.at) }}</td>
            <td>{{ g.board }}</td>
            <td class="rival">{{ g.opponent }}</td>
            <td class="score">{{ g.mine }} – {{ g.theirs }}</td>
            <td class="res">{{ g.won ? 'won' : g.draw ? 'draw' : 'lost' }}</td>
          </tr>
        </tbody>
      </table>
      <p class="hint">Kept in this browser only.</p>
    </section>

    <div class="rail" aria-hidden="true">
      <div class="sleepers"></div>
      <div class="loco" :class="{ leaving: dataSent }">
        <svg viewBox="0 0 220 60">
          <rect x="4" y="16" width="56" height="30" rx="6" fill="#2b383d"/>
          <rect x="64" y="16" width="56" height="30" rx="6" fill="#da291c"/>
          <rect x="124" y="10" width="70" height="36" rx="8" fill="#da291c"/>
          <path d="M194 14h14a8 8 0 0 1 8 8v24h-22z" fill="#1d1b18"/>
          <rect x="12" y="22" width="12" height="10" rx="2" fill="#ffc94a"/><rect x="30" y="22" width="12" height="10" rx="2" fill="#ffc94a"/>
          <rect x="72" y="22" width="12" height="10" rx="2" fill="#fffaf1"/><rect x="90" y="22" width="12" height="10" rx="2" fill="#fffaf1"/>
          <rect x="134" y="18" width="16" height="12" rx="2" fill="#fffaf1"/><rect x="156" y="18" width="16" height="12" rx="2" fill="#fffaf1"/>
          <rect x="198" y="20" width="10" height="10" rx="2" fill="#ffc94a"/>
          <g fill="#1d1b18"><circle cx="18" cy="50" r="6"/><circle cx="46" cy="50" r="6"/><circle cx="78" cy="50" r="6"/><circle cx="106" cy="50" r="6"/><circle cx="140" cy="50" r="6"/><circle cx="178" cy="50" r="6"/><circle cx="204" cy="50" r="6"/></g>
        </svg>
      </div>
    </div>
  </div>
</template>

<script>
import { mapGetters } from 'vuex'
import TrainMap from '@/components/TrainMap.vue'
import { encodeMapSpec } from '@/maps/gameMap'
import { fetchGallery, fetchMap } from '@/maps/api'
import { readLog, stats, lastSetup, saveSetup } from '@/travelLog'

export default {
  components: { TrainMap },
  props: ['sendSetupGame', 'state', 'chosenGameName', 'canPlayBot'],
  data () {
    return {
      botLevel: 'relaxed',
      levels: [
        { id: 'relaxed', name: 'Relaxed', sub: 'Keeps few tickets, plays loosely' },
        { id: 'sharp', name: 'Sharp', sub: 'Plans every route, takes more tickets' },
        { id: 'expert', name: 'Expert', sub: 'Secures key routes first, wastes nothing' }
      ],
      watchLevels: ['expert', 'sharp'],
      watchSpeed: 'fast',
      speeds: [
        { id: 'normal', name: 'Normal', sub: 'About a move per second' },
        { id: 'fast', name: 'Fast', sub: 'A whole game in a minute or two' }
      ],
      chosenMode: '',
      name: '',
      gameName: '',
      actionName: '',
      dataSent: false,
      board: 'classic',
      mapRegion: '',
      mapCities: 36,
      mapSeed: 1,
      curatedMaps: [],
      thumbs: {},
      log: readLog(),
      last: lastSetup()
    }
  },
  computed: {
    ...mapGetters('auth', ['userName', 'userPicture', 'isAuthenticated']),
    travel () {
      return stats(this.log)
    },
    recentGames () {
      return this.log.slice(-5).reverse()
    },
    canRematch () {
      return !!(this.last && this.last.mode === 'PLAY_BOT' && this.last.name)
    },
    hasChosenMode () {
      return this.chosenMode !== ''
    },
    isFormNeeded () {
      return this.hasChosenMode && (!this.dataSent || this.chosenMode === 'JOIN_SPECIFIC_GAME')
    },
    isShortNameRequired () {
      return this.chosenMode === 'INIT_GAME' || this.chosenMode === 'JOIN_SPECIFIC_GAME'
    },
    choosesBoard () {
      return this.chosenMode === 'INIT_GAME' || this.chosenMode === 'PLAY_BOT' || this.chosenMode === 'WATCH_BOTS'
    },
    isWaiting () {
      return this.dataSent && (this.chosenMode === 'JOIN_ANY_GAME' || (this.chosenMode === 'INIT_GAME' && this.chosenGameName === ''))
    },
    isWaitingError () {
      return this.dataSent && this.chosenMode === 'JOIN_SPECIFIC_GAME'
    },
    statusTitle () {
      if (this.state === 'ok' || this.state === 'nok') return 'Game created'
      if (this.isWaitingError) return 'Not found'
      return 'Waiting on platform 1'
    },
    statusLines () {
      const name = this.escape(this.chosenGameName)
      if (this.state === 'ok') return [`Game name: <strong>${name}</strong>`, 'Share it with a friend. The game starts as soon as they join.']
      if (this.state === 'nok') return [`That name was taken, so your game is <strong>${name}</strong>.`, 'Share it with a friend. The game starts as soon as they join.']
      if (this.isWaitingError) return ['No game with that name is waiting. Check the spelling and try again.']
      if (this.dataSent && this.chosenMode === 'WATCH_BOTS') return ['Both engines are warming up…']
      if (this.isWaiting && this.chosenMode === 'PLAY_BOT') return ['Your opponent is warming up the engine…']
      if (this.isWaiting) return ['Looking for a courageous player…']
      return []
    }
  },
  watch: {
    // Pre-fill name from auth when mode is chosen
    hasChosenMode (newVal) {
      if (newVal && this.isAuthenticated && this.userName && this.name === '') {
        this.name = this.userName
      }
    }
  },
  mounted () {
    // Pre-fill name from auth if already authenticated
    if (this.isAuthenticated && this.userName) {
      this.name = this.userName
    }
    // settings of the last game: name and opponent are remembered, "Rematch" on the result card starts right away
    if (this.last) {
      if (!this.name && this.last.name) this.name = this.last.name
      if (this.levels.some(l => l.id === this.last.botLevel)) this.botLevel = this.last.botLevel
    }
    if (sessionStorage.getItem('rematch')) {
      sessionStorage.removeItem('rematch')
      if (this.canRematch) this.rematch()
    }
    // "Play this map" from the map generator lands here with the map in the query
    const { region, cities, seed } = this.$route.query
    if (region) {
      this.board = 'generated'
      this.mapRegion = region
      this.mapCities = Number(cities) || 36
      this.mapSeed = Number(seed) || 1
      this.createCustom()
    }
    this.loadCurated()
  },
  methods: {
    async loadCurated () {
      try {
        this.curatedMaps = (await fetchGallery()).filter(e => e.curated)
        for (const e of this.curatedMaps) {
          fetchMap(e.id).then(m => { this.thumbs = { ...this.thumbs, [e.id]: m } }).catch(() => {})
        }
        // A "play this map" link for a curated map selects its card
        const match = this.curatedMaps.find(e => this.board === 'generated' && e.region === this.mapRegion && e.cities === this.mapCities && e.seed === this.mapSeed)
        if (match) this.board = match.id
      } catch (e) {
        this.curatedMaps = []
      }
    },
    /** Same board, same opponent as last time, as soon as the socket is up. */
    rematch () {
      const { name, spec, botLevel } = this.last
      this.chosenMode = 'PLAY_BOT'
      this.name = name
      this.botLevel = botLevel
      this.dataSent = true
      const playerData = this.userPicture ? `${name}|${this.userPicture}` : name
      const data = btoa(unescape(encodeURIComponent(playerData))) + ' ' + spec + ' ' + botLevel
      let tries = 0
      const go = () => {
        const client = this.$root.stompClient
        if (client && client.connected) this.sendSetupGame('PLAY_BOT', data)
        else if (tries++ < 60) setTimeout(go, 150)
        else this.dataSent = false
      }
      go()
    },
    boardTitle () {
      if (this.board === 'classic') return 'Switzerland'
      const curated = this.curatedMaps.find(m => m.id === this.board)
      return curated ? this.shortTitle(curated.title) : this.mapRegion
    },
    day (at) {
      return new Date(at).toLocaleDateString(undefined, { day: 'numeric', month: 'short' })
    },
    shortTitle (title) {
      return title.split(',')[0]
    },
    escape (s) {
      return String(s || '').replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]))
    },
    createCustom () {
      this.chosenMode = 'INIT_GAME'
      this.actionName = 'Create game'
    },
    joinCustom () {
      this.chosenMode = 'JOIN_SPECIFIC_GAME'
      this.actionName = 'Join game'
    },
    joinAny () {
      this.chosenMode = 'JOIN_ANY_GAME'
      this.actionName = 'Find a match'
    },
    playBot () {
      this.chosenMode = 'PLAY_BOT'
      this.actionName = 'Start'
    },
    watchBots () {
      this.chosenMode = 'WATCH_BOTS'
      this.actionName = 'Start the match'
    },
    mapSpec () {
      if (this.board === 'generated' && this.mapRegion !== '') {
        return encodeMapSpec({ region: this.mapRegion, cities: this.mapCities, seed: this.mapSeed })
      }
      const curated = this.curatedMaps.find(m => m.id === this.board)
      return curated ? encodeMapSpec({ region: curated.region, cities: curated.cities, seed: curated.seed }) : ''
    },
    sendForm () {
      if (this.chosenMode === 'WATCH_BOTS') {
        this.sendSetupGame('WATCH_BOTS', [this.mapSpec(), this.watchLevels[0], this.watchLevels[1], this.watchSpeed].join(' '))
        this.dataSent = true
        return
      }
      if (this.name !== '' && (!this.isShortNameRequired || this.gameName !== '')) {
        // Send player data as "name|pictureUrl" if picture is available
        const playerData = this.userPicture ? `${this.name}|${this.userPicture}` : this.name
        const encoded = btoa(unescape(encodeURIComponent(playerData)))
        let data = (encoded + ' ' + this.gameName).trim()
        if (this.chosenMode === 'INIT_GAME') {
          const spec = this.mapSpec()
          if (spec) data += ' ' + spec
        } else if (this.chosenMode === 'PLAY_BOT') {
          data = encoded + ' ' + this.mapSpec() + ' ' + this.botLevel
        }
        saveSetup({ mode: this.chosenMode, name: this.name, botLevel: this.botLevel, spec: this.mapSpec(), boardTitle: this.boardTitle() })
        this.sendSetupGame(this.chosenMode, data)
        this.dataSent = true
      }
    }
  }
}
</script>

<style scoped>
.travel { padding: 18px 22px; max-width: 860px; }
.travel-head { display: flex; align-items: center; justify-content: space-between; gap: 12px; margin-bottom: 10px; }
.travel-head .eyebrow { margin: 0; }
.travel-figures { display: flex; flex-wrap: wrap; gap: 6px 26px; padding: 12px 18px; margin: 0 0 14px; }
.travel-figures dt { font-size: 10px; letter-spacing: .12em; text-transform: uppercase; color: #9fa9a8; }
.travel-figures dd { margin: 2px 0 0; font-size: 22px; font-weight: 600; color: var(--amber); }
.travel-figures dd small { font-size: 12px; font-weight: 400; color: #9fa9a8; }
.stamps { list-style: none; display: flex; flex-wrap: wrap; gap: 8px; margin: 0 0 14px; padding: 0; }
.stamps li { display: flex; flex-direction: column; padding: 6px 12px; border: 1.5px dashed var(--line); border-radius: 8px; color: var(--ink-2); opacity: .55; max-width: 190px; }
.stamps li strong { font-family: var(--font-mono); font-size: 12px; letter-spacing: .08em; text-transform: uppercase; }
.stamps li span { font-size: 11px; }
.stamps li.earned { opacity: 1; border-style: solid; border-color: var(--signal); color: var(--signal); transform: rotate(-1.2deg); background: rgba(218, 41, 28, .05); }
.stamps li.earned:nth-child(even) { transform: rotate(1deg); }
.journeys { width: 100%; border-collapse: collapse; font-family: var(--font-mono); font-size: 13px; }
.journeys td { padding: 5px 8px 5px 0; border-bottom: 1px dashed var(--line); }
.journeys .when, .journeys .rival { color: var(--ink-2); }
.journeys .score, .journeys .res { text-align: right; white-space: nowrap; }
.journeys .res { color: var(--signal); font-weight: 600; }
.journeys tr.won .res { color: #2e7d32; }
@media (max-width: 640px) { .journeys .rival { display: none; } }

.lobby {
  position: relative;
  display: flex;
  flex-direction: column;
  gap: 22px;
  padding: 26px 34px 120px;
  min-height: 100%;
  box-sizing: border-box;
  overflow: hidden;
}

.hero h1 {
  font-size: clamp(34px, 4.2vw, 64px);
  margin: 6px 0 12px;
}
.hero .accent { color: var(--signal); }
.lede { max-width: 640px; color: var(--ink-2); font-size: 17px; margin: 0 0 22px; }

.modes {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(168px, 1fr));
  gap: 12px;
  max-width: 1120px;
}
.mode {
  display: grid;
  grid-template-columns: auto 1fr;
  grid-template-rows: auto auto;
  column-gap: 12px;
  text-align: left;
  padding: 14px 16px;
  background: var(--card);
  border: 2px solid var(--ink);
  border-radius: var(--radius);
  box-shadow: 4px 4px 0 var(--ink);
  cursor: pointer;
  color: var(--ink);
  font: inherit;
  transition: transform .08s ease, box-shadow .08s ease, background-color .15s ease;
}
.mode:hover { background: #fff; transform: translate(-1px, -1px); box-shadow: 5px 5px 0 var(--ink); }
.mode:active { transform: translate(3px, 3px); box-shadow: 1px 1px 0 var(--ink); }
.mode.active { background: var(--ink); color: var(--paper); box-shadow: 4px 4px 0 var(--signal); }
.mode.active .mode-sub { color: #cfc6b6; }
.mode-icon {
  grid-row: 1 / 3;
  display: grid;
  place-items: center;
  width: 38px;
  height: 38px;
  border-radius: 50%;
  background: var(--signal);
  color: #fff;
  font-size: 18px;
  font-weight: 700;
}
.mode-title { font-family: var(--font-display); font-weight: 800; font-size: 17px; }
.mode-sub { font-size: 13px; color: var(--muted); }

.setup {
  max-width: 980px;
  padding: 20px 22px;
  display: flex;
  flex-direction: column;
  gap: 18px;
  animation: rise .25s ease-out;
}
@keyframes rise { from { opacity: 0; transform: translateY(8px); } to { opacity: 1; transform: none; } }

.fields { display: flex; flex-wrap: wrap; gap: 16px; }
.field { display: flex; flex-direction: column; gap: 4px; font-size: 13px; font-weight: 600; color: var(--ink-2); }
.field.grow { flex: 1 1 220px; }
.field input { min-width: 0; }
.fields .field { flex: 1 1 240px; }
.small { width: 90px; }

.boards .eyebrow, .levels .eyebrow { margin: 0 0 8px; }
.level-row { display: flex; flex-wrap: wrap; gap: 10px; }
.level {
  flex: 1 1 200px;
  display: flex;
  flex-direction: column;
  gap: 2px;
  text-align: left;
  padding: 10px 14px;
  border: 2px solid var(--line);
  border-radius: 10px;
  background: var(--paper);
  color: var(--ink);
  font: inherit;
  cursor: pointer;
  transition: border-color .15s ease;
}
.level strong { font-family: var(--font-display); font-size: 15px; }
.level span { font-size: 13px; color: var(--muted); }
.level:hover { border-color: var(--ink-2); }
.level.selected { border-color: var(--signal); background: #fff; box-shadow: 0 0 0 3px rgba(218, 41, 28, .18); }
.board-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(130px, 1fr));
  gap: 12px;
}
.board-option {
  display: flex;
  flex-direction: column;
  gap: 6px;
  padding: 6px;
  border: 2px solid var(--line);
  border-radius: 10px;
  background: var(--paper);
  cursor: pointer;
  font: inherit;
  color: var(--ink);
  transition: border-color .15s ease, transform .15s ease;
}
.board-option:hover { border-color: var(--ink-2); transform: translateY(-2px); }
.board-option.selected { border-color: var(--signal); box-shadow: 0 0 0 3px rgba(218, 41, 28, .18); background: #fff; }
.board-thumb { width: 100%; aspect-ratio: 4 / 3; object-fit: cover; border-radius: 6px; display: block; background: #dfe6e3; }
.board-thumb.placeholder { display: grid; place-items: center; font-size: 34px; }
.board-name { font-family: var(--font-display); font-weight: 700; font-size: 14px; text-align: left; padding: 0 2px; }
.board-name em { font-style: normal; color: var(--muted); font-weight: 500; }

.generated-fields { display: flex; flex-wrap: wrap; align-items: flex-end; gap: 12px; margin-top: 14px; }
.browse { font-weight: 600; padding-bottom: 10px; }
.hint { flex-basis: 100%; margin: 0; font-size: 13px; color: var(--muted); }

.actions { display: flex; justify-content: flex-end; }
.actions .btn { font-size: 17px; padding: .65em 1.6em; }

.status {
  max-width: 560px;
  padding: 16px 20px;
  animation: rise .25s ease-out;
}
.status-head {
  display: flex;
  align-items: center;
  gap: 10px;
  color: var(--amber);
  text-transform: uppercase;
  letter-spacing: .12em;
  font-weight: 600;
  margin-bottom: 6px;
}
.status p { margin: 4px 0; font-size: 15px; }
.status :deep(strong) { font-size: 22px; letter-spacing: .06em; }
.dot-live { width: 9px; height: 9px; border-radius: 50%; background: var(--amber); animation: pulse 1.2s ease-in-out infinite; }
@keyframes pulse { 50% { opacity: .25; } }

.rail {
  position: absolute;
  left: 0;
  right: 0;
  bottom: 18px;
  height: 64px;
  pointer-events: none;
}
.sleepers {
  position: absolute;
  left: 0;
  right: 0;
  bottom: 4px;
  height: 10px;
  border-top: 3px solid var(--ink-2);
  background: repeating-linear-gradient(90deg, var(--ink-2) 0 6px, transparent 6px 22px);
  opacity: .55;
}
.loco {
  position: absolute;
  bottom: 8px;
  width: 240px;
  animation: arrive 2.4s cubic-bezier(.2, .8, .2, 1) both;
  left: calc(100% - 300px);
}
.loco svg { width: 100%; display: block; }
.loco.leaving { animation: depart 2.2s cubic-bezier(.6, 0, .9, .4) forwards; }
@keyframes arrive { from { transform: translateX(-120vw); } to { transform: none; } }
@keyframes depart { to { transform: translateX(120vw); } }

@media (max-width: 1200px) {
  .lobby { padding: 12px 14px 90px; gap: 14px; }
  .lede { font-size: 14px; }
  .loco { width: 160px; left: calc(100% - 190px); }
}
@media (max-width: 760px) {
  .lobby { padding: 8px 10px 90px; }
  .hero h1 { font-size: 36px; }
  .lede { margin-bottom: 12px; }
  .modes { grid-template-columns: 1fr 1fr; gap: 10px; }
  .mode { grid-template-columns: 1fr; padding: 10px 12px; row-gap: 4px; }
  .mode-icon { grid-row: auto; width: 30px; height: 30px; font-size: 15px; }
  .mode-title { font-size: 15px; }
  .mode-sub { font-size: 12px; }
  .setup { padding: 14px; }
  .board-grid { grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 8px; }
  .board-name { font-size: 12px; }
  .actions .btn { width: 100%; }
}
</style>
