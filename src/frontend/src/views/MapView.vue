<template>
  <div class="map-view">
    <router-link :to="{ name: 'maps' }" class="back">← Map generator</router-link>
    <div v-if="loading" class="status">
      <p>Fetching OpenStreetMap data for <strong>{{ $route.query.region }}</strong> and building the network…</p>
      <p class="hint">A new region can take up to a minute.</p>
    </div>
    <p v-else-if="error" class="status error">{{ error }}</p>
    <template v-else-if="map">
      <h1>{{ map.title }}</h1>
      <div class="layout">
        <div class="board">
          <TrainMap :map="map" :highlightStations="highlight" :focusRoutes="null"/>
        </div>
        <aside>
          <div class="actions">
            <button class="play" @click="play">Play on this map</button>
            <button @click="reroll">New seed</button>
            <button @click="copyLink">{{ copied ? 'Link copied' : 'Copy share link' }}</button>
            <button @click="downloadSvg">Download SVG</button>
          </div>
          <h3>Balance</h3>
          <ul class="stats">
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
          <ul class="tickets">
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
      const svg = this.$el.querySelector('.board svg')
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
.map-view { max-width: 1400px; margin: 0 auto; padding: 0 16px 40px; text-align: left; }
.back { color: #AA291C; text-decoration: none; }
h1 { color: #AA291C; margin: 8px 0 12px; }
.layout { display: flex; flex-wrap: wrap; gap: 20px; align-items: flex-start; }
.board { flex: 1 1 640px; min-width: 0; }
aside { flex: 1 1 260px; max-width: 360px; font-size: 14px; }
.actions { display: flex; flex-wrap: wrap; gap: 6px; }
button { cursor: pointer; border: 1px solid #aaa; background: white; border-radius: 4px; padding: 6px 10px; }
button.play { background: #AA291C; color: white; border-color: #AA291C; }
.stats { padding-left: 18px; margin: 4px 0; }
.bars { display: flex; flex-direction: column; gap: 3px; }
.bar-row { display: grid; grid-template-columns: 14px 1fr 28px; gap: 6px; align-items: center; }
.swatch { width: 12px; height: 12px; border: 1px solid #555; border-radius: 2px; }
.bar { height: 10px; border: 1px solid #777; border-radius: 2px; }
.num { text-align: right; }
.tickets { list-style: none; padding: 0; max-height: 360px; overflow: auto; columns: 1; }
.tickets li { padding: 2px 4px; cursor: default; border-radius: 3px; }
.tickets li:hover { background: #ffe9a8; }
.params { color: #777; font-size: 12px; }
.status { padding: 40px 0; }
.hint { color: #777; }
.error { color: #b00020; }
</style>
