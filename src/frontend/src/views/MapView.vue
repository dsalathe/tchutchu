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
          <TrainMap :map="map" :highlightStations="highlight" :focusRoutes="null"/>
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
          <h3>Tickets ({{ map.tickets.length }})</h3>
          <ul class="tickets board">
            <li v-for="(t, i) in sortedTickets" :key="i" @mouseenter="highlight = [t.from, t.to]" @mouseleave="highlight = []">
              {{ map.stations[t.from].name }} – {{ map.stations[t.to].name }} <b>{{ t.points }}</b>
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
import { generateMap, randomSeed } from '@/maps/api'

export default {
  name: 'MapView',
  components: { TrainMap },
  data () {
    return { map: null, loading: false, error: '', highlight: [], copied: false }
  },
  computed: {
    colorRows () {
      const byColor = this.map.stats.lengthByColor
      return Object.keys(CAR_COLORS).map(name => ({ name, value: byColor[name] || 0, fill: CAR_COLORS[name] }))
    },
    maxColor () { return Math.max(1, ...this.colorRows.map(c => c.value)) },
    sortedTickets () { return [...this.map.tickets].sort((a, b) => a.points - b.points) }
  },
  watch: {
    '$route.query': { handler () { this.load() }, immediate: true }
  },
  methods: {
    async load () {
      const { region, cities, seed } = this.$route.query
      if (!region) return
      this.loading = true
      this.error = ''
      try {
        this.map = await generateMap({ region, cities: Number(cities) || 36, seed: Number(seed) || 1 })
        document.title = `${this.map.title} · TchuTchu maps`
      } catch (e) {
        this.error = e.message
        this.map = null
      } finally {
        this.loading = false
      }
    },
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
.tickets li b { color: var(--amber); }
.tickets li:hover { background: var(--board-2); }
.params { color: var(--muted); font-size: 12px; }
.status { padding: 40px 0; font-size: 17px; }
.hint { color: var(--muted); font-size: 14px; }
.error { color: var(--signal-dark); }
.spinner { display: inline-block; width: 14px; height: 14px; margin-right: 10px; border: 3px solid var(--line); border-top-color: var(--signal); border-radius: 50%; animation: spin .8s linear infinite; vertical-align: -2px; }
@keyframes spin { to { transform: rotate(360deg); } }
</style>
