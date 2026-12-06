<template>
  <div class="maps">
    <p class="eyebrow">Map generator</p>
    <h1>Any corner of the world,<br/>as a railway board.</h1>
    <p class="intro">
      Type a region. Its outline comes from OpenStreetMap and its towns and peaks from OpenStreetMap or Wikidata.
      The generator then picks well-spread towns, links them into a network without crossings, and balances route
      lengths, colors, tunnels and tickets so the game plays fair.
    </p>

    <form class="generator" @submit.prevent="go">
      <label>Region
        <input v-model.trim="region" required maxlength="100" placeholder="e.g. Bretagne, Tyrol, Hokkaido, Scotland"/>
      </label>
      <label>Cities: {{ cities }}
        <input type="range" v-model.number="cities" min="24" max="50"/>
      </label>
      <label>Seed
        <span class="seed">
          <input type="number" v-model.number="seed" min="0"/>
          <button type="button" class="btn btn-small" @click="seed = randomSeed()" title="Random seed">🎲</button>
        </span>
      </label>
      <button type="submit" class="btn btn-primary">Generate</button>
    </form>

    <h2>Gallery</h2>
    <p v-if="error" class="error">{{ error }}</p>
    <p v-else-if="!entries.length">No maps yet. Generate the first one!</p>
    <div class="grid">
      <router-link v-for="e in entries" :key="e.id" :to="linkFor(e)" class="card">
        <TrainMap v-if="thumbnails[e.id]" :map="thumbnails[e.id]" thumbnail/>
        <div v-else class="placeholder">…</div>
        <div class="caption">
          <strong>{{ e.title }}</strong>
          <span>{{ thumbnails[e.id] ? thumbnails[e.id].stations.length : e.cities }} towns · {{ e.routes }} routes · seed {{ e.seed }}</span>
          <span v-if="e.curated" class="badge chip">curated</span>
        </div>
      </router-link>
    </div>
  </div>
</template>

<script>
import TrainMap from '@/components/TrainMap.vue'
import { fetchGallery, fetchMap, randomSeed } from '@/maps/api'

export default {
  name: 'MapsView',
  components: { TrainMap },
  data () {
    return { region: '', cities: 36, seed: randomSeed(), entries: [], thumbnails: {}, error: '' }
  },
  async mounted () {
    try {
      this.entries = await fetchGallery()
      for (const e of this.entries) {
        fetchMap(e.id).then(m => { this.thumbnails = { ...this.thumbnails, [e.id]: m } }).catch(() => {})
      }
    } catch (e) {
      this.error = e.message
    }
  },
  methods: {
    randomSeed,
    go () {
      this.$router.push({ name: 'map', query: { region: this.region, cities: this.cities, seed: this.seed } })
    },
    linkFor (e) {
      return { name: 'map', query: { region: e.region, cities: e.cities, seed: e.seed } }
    }
  }
}
</script>

<style scoped>
.maps { max-width: 1140px; margin: 0 auto; padding: 16px 28px 40px; text-align: left; }
h1 { font-size: clamp(30px, 3.6vw, 50px); margin: 6px 0 12px; }
h2 { font-size: 26px; margin: 34px 0 14px; }
.intro { max-width: 720px; font-size: 17px; color: var(--ink-2); }
.generator { display: flex; flex-wrap: wrap; gap: 18px; align-items: flex-end; padding: 18px 20px; margin-top: 20px;
  background: var(--card); border: 2px solid var(--ink); border-radius: var(--radius); box-shadow: 4px 4px 0 var(--ink); }
.generator label { display: flex; flex-direction: column; gap: 6px; font-weight: 600; font-size: 13px; color: var(--ink-2); }
.generator input[type=range] { padding: 0; width: 180px; }
.generator label:first-child { flex: 1 1 280px; }
.seed { display: flex; gap: 6px; align-items: center; }
.seed input { width: 110px; }
.grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(250px, 1fr)); gap: 18px; }
.card { display: flex; flex-direction: column; text-decoration: none; color: inherit; border: 2px solid var(--ink); border-radius: var(--radius);
  overflow: hidden; background: var(--card); box-shadow: 4px 4px 0 var(--ink); transition: transform .12s ease, box-shadow .12s ease; }
.card:hover { transform: translate(-2px, -2px); box-shadow: 6px 6px 0 var(--signal); color: inherit; }
.card :deep(svg) { display: block; aspect-ratio: 4 / 3; width: 100%; height: auto; border-bottom: 2px solid var(--ink); }
.placeholder { aspect-ratio: 4 / 3; background: var(--paper-2); }
.caption { display: flex; flex-direction: column; padding: 10px 12px; font-size: 13px; gap: 3px; color: var(--muted); }
.caption strong { font-family: var(--font-display); font-size: 16px; color: var(--ink); }
.badge { align-self: flex-start; color: var(--signal); margin-top: 4px; }
.error { color: var(--signal-dark); }
</style>
