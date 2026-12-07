<template>
  <div class="map-view">
    <router-link :to="{ name: 'maps' }" class="back">← Map generator</router-link>
    <div v-if="loading" class="status">
      <p><span class="spinner"></span>Fetching map data for <strong>{{ $route.query.region }}</strong> and building the network…</p>
      <p class="hint">A new region can take up to two minutes the first time. After that it opens instantly.</p>
    </div>
    <p v-else-if="error" class="status error">{{ error }}</p>
    <template v-else-if="map">
      <h1>{{ map.title }}</h1>
      <div class="layout">
        <div class="map-frame">
          <TrainMap :map="map" :highlightStations="highlight" :focusRoutes="null" :claimed="traffic ? heat : {}"/>
          <div v-if="traffic" class="legend"><span>rarely claimed</span><i></i><span>almost every game</span></div>
        </div>
        <aside>
          <div class="actions">
            <button class="btn btn-primary" @click="play">Play on this map</button>
            <button class="btn btn-small" @click="reroll">New seed</button>
            <button class="btn btn-small" @click="copyLink">{{ copied ? 'Link copied' : 'Copy share link' }}</button>
            <button class="btn btn-small" @click="downloadSvg">Download SVG</button>
          </div>
          <h3>Balance</h3>
          <ul class="stats board">
            <li>{{ map.stations.length }} cities, {{ map.stats.routeCount }} routes, {{ map.stats.totalLength }} car slots</li>
            <li>{{ map.stats.doubleRoutes }} double routes, {{ map.stats.tunnels }} tunnels</li>
            <li>Average connections per city: {{ map.stats.averageDegree }}</li>
            <li>Color balance: {{ Math.round(map.stats.colorBalance * 100) }}%</li>
          </ul>
          <div class="bars">
            <div v-for="c in colorRows" :key="c.name" class="bar-row" :title="`${c.name}: ${c.value} cars`">
              <span class="swatch" :style="{ background: c.fill }"></span>
              <span class="bar" :style="{ width: (c.value / maxColor * 100) + '%', background: c.fill }"></span>
              <span class="num">{{ c.value }}</span>
            </div>
          </div>
          <h3>Playtest</h3>
          <ul v-if="playtest" class="stats board">
            <li>{{ playtest.games }} games between two {{ playtest.level }} computers</li>
            <li>Kept tickets finished: <b>{{ pct(playtest.ticketsFinished) }}</b></li>
            <li>Average score <b>{{ Math.round(playtest.averageScore) }}</b>, decided by <b>{{ Math.round(playtest.averageMargin) }}</b></li>
            <li>Whoever moves first wins <b>{{ pct(playtest.firstPlayerWins) }}</b></li>
            <li>A game lasts about <b>{{ Math.round(playtest.averageTurns / 2) }}</b> turns each</li>
            <li v-if="deadRoutes">{{ deadRoutes }} route{{ deadRoutes > 1 ? 's' : '' }} nobody ever claimed</li>
          </ul>
          <p v-else-if="playtestError" class="hint">No playtest for this map: {{ playtestError }}</p>
          <p v-else class="hint"><span class="spinner"></span>Two computers are playing this board {{ games }} times…</p>
          <button v-if="playtest" class="btn btn-small" @click="traffic = !traffic">{{ traffic ? 'Show route colors' : 'Show where games are fought' }}</button>
          <h3>Tickets ({{ map.tickets.length }})</h3>
          <ul class="tickets board">
            <li v-for="(t, i) in sortedTickets" :key="i" @mouseenter="highlight = [t.from, t.to]" @mouseleave="highlight = []">
              <span>{{ map.stations[t.from].name }} – {{ map.stations[t.to].name }}</span>
              <span><small v-if="t.done >= 0" :title="'Finished in ' + pct(t.done) + ' of the playtest games where a computer kept it'">{{ pct(t.done) }}</small> <b>{{ t.points }}</b></span>
            </li>
          </ul>
          <p class="params">Region “{{ map.region }}”, {{ map.cities }} cities, seed {{ map.seed }}</p>
        </aside>
      </div>
    </template>
  </div>
</template>

<script>
import TrainMap from '@/components/TrainMap.vue'
import { CAR_COLORS } from '@/maps/render'
import { generateMap, fetchPlaytest, randomSeed } from '@/maps/api'

export default {
  name: 'MapView',
  components: { TrainMap },
  data () {
    return { map: null, loading: false, error: '', highlight: [], copied: false, playtest: null, playtestError: '', traffic: false, games: 30 }
  },
  computed: {
    colorRows () {
      const byColor = this.map.stats.lengthByColor
      return Object.keys(CAR_COLORS).map(name => ({ name, value: byColor[name] || 0, fill: CAR_COLORS[name] }))
    },
    maxColor () { return Math.max(1, ...this.colorRows.map(c => c.value)) },
    sortedTickets () {
      const done = this.playtest ? this.playtest.ticketsDone : []
      return this.map.tickets.map((t, i) => ({ ...t, done: done[i] === undefined ? -1 : done[i] })).sort((a, b) => a.points - b.points)
    },
    deadRoutes () { return Object.values(this.playtest.routeUsage).filter(u => u === 0).length },
    /** Route id -> color from pale (never claimed) to signal red (claimed in every game). */
    heat () {
      const colors = {}
      for (const [id, u] of Object.entries(this.playtest.routeUsage)) {
        colors[id] = `hsl(${Math.round(48 - 44 * u)} ${Math.round(40 + 50 * u)}% ${Math.round(88 - 42 * u)}%)`
      }
      return colors
    }
  },
  watch: {
    '$route.query': { handler () { this.load() }, immediate: true }
  },
  methods: {
    async load () {
      const { region, cities, seed } = this.$route.query
      if (!region) return
      this.loading = true
      this.playtest = null
      this.playtestError = ''
      this.traffic = false
      this.error = ''
      try {
        this.map = await generateMap({ region, cities: Number(cities) || 36, seed: Number(seed) || 1 })
        document.title = `${this.map.title} · TchuTchu maps`
        const id = this.map.id
        fetchPlaytest(id).then(p => { if (this.map && this.map.id === id) this.playtest = p })
          .catch(e => { this.playtestError = e.message })
      } catch (e) {
        this.error = e.message
        this.map = null
      } finally {
        this.loading = false
      }
    },
    pct (share) { return Math.round(share * 100) + '%' },
    play () {
      this.$router.push({ path: '/', query: { region: this.map.region, cities: this.map.cities, seed: this.map.seed } })
    },
    reroll () {
      this.$router.push({ name: 'map', query: { ...this.$route.query, seed: randomSeed() } })
    },
    async copyLink () {
      await navigator.clipboard.writeText(window.location.href)
      this.copied = true
      setTimeout(() => { this.copied = false }, 2000)
    },
    downloadSvg () {
      const svg = this.$el.querySelector('.map-frame svg')
      const blob = new Blob([new XMLSerializer().serializeToString(svg)], { type: 'image/svg+xml' })
      const a = document.createElement('a')
      a.href = URL.createObjectURL(blob)
      a.download = `${this.map.id}.svg`
      a.click()
      URL.revokeObjectURL(a.href)
    }
  }
}
</script>

<style scoped>
.map-view { max-width: 1440px; margin: 0 auto; padding: 8px 28px 40px; text-align: left; }
.back { font-weight: 600; text-decoration: none; }
h1 { font-size: clamp(28px, 3vw, 42px); margin: 8px 0 16px; }
h3 { font-size: 17px; margin: 20px 0 8px; }
.layout { display: flex; flex-wrap: wrap; gap: 24px; align-items: flex-start; }
.map-frame { flex: 1 1 640px; min-width: 0; border: 2px solid var(--ink); border-radius: var(--radius); overflow: hidden; box-shadow: 4px 4px 0 var(--ink); }
.map-frame :deep(svg) { display: block; }
aside { flex: 1 1 280px; max-width: 380px; font-size: 14px; }
.actions { display: flex; flex-wrap: wrap; gap: 10px; }
.stats { list-style: none; padding: 10px 14px; margin: 4px 0 10px; }
.stats li { padding: 2px 0; }
.bars { display: flex; flex-direction: column; gap: 4px; }
.bar-row { display: grid; grid-template-columns: 14px 1fr 28px; gap: 8px; align-items: center; font-family: var(--font-mono); font-size: 12px; }
.swatch { width: 12px; height: 12px; border: 1.5px solid var(--ink); border-radius: 3px; }
.bar { height: 10px; border: 1.5px solid var(--ink); border-radius: 3px; }
.num { text-align: right; }
.tickets { list-style: none; padding: 8px 10px; max-height: 380px; overflow: auto; }
.tickets li { display: flex; justify-content: space-between; padding: 3px 6px; cursor: default; border-radius: 4px; }
.tickets li b { color: var(--amber); display: inline-block; min-width: 2ch; text-align: right; }
.tickets li small { color: #9fa9a8; font-size: 11px; margin-right: 6px; }
.stats b { color: var(--amber); font-weight: 600; }
.legend { display: flex; align-items: center; gap: 10px; padding: 8px 12px; font-family: var(--font-mono); font-size: 11px; color: var(--ink-2); background: var(--card); border-top: 1.5px solid var(--ink); }
.legend i { flex: 1; min-width: 60px; height: 10px; border: 1.5px solid var(--ink); border-radius: 3px; background: linear-gradient(90deg, hsl(48 40% 88%), hsl(26 65% 67%), hsl(4 90% 46%)); }
.tickets li:hover { background: var(--board-2); }
.params { color: var(--muted); font-size: 12px; }
.status { padding: 40px 0; font-size: 17px; }
.hint { color: var(--muted); font-size: 14px; }
.error { color: var(--signal-dark); }
.spinner { display: inline-block; width: 14px; height: 14px; margin-right: 10px; border: 3px solid var(--line); border-top-color: var(--signal); border-radius: 50%; animation: spin .8s linear infinite; vertical-align: -2px; }
@keyframes spin { to { transform: rotate(360deg); } }
</style>
