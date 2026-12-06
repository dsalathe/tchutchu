<template>
  <div class="maps">
    <h1>Map generator</h1>
    <p class="intro">
      Turn any region into a railway board: towns and peaks come from OpenStreetMap, then the generator picks well-spread
      cities, links them into a planar network, and balances route lengths, colors, tunnels and tickets.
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
          <button type="button" @click="seed = randomSeed()" title="Random seed">🎲</button>
        </span>
      </label>
      <button type="submit" class="primary">Generate</button>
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
          <span>{{ e.cities }} cities · {{ e.routes }} routes · seed {{ e.seed }}</span>
          <span v-if="e.curated" class="badge">curated</span>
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
.maps { max-width: 1100px; margin: 0 auto; padding: 0 16px 40px; text-align: left; }
h1 { color: #AA291C; }
.intro { max-width: 760px; }
.generator { display: flex; flex-wrap: wrap; gap: 16px; align-items: flex-end; background: #f6f1e4; padding: 16px; border-radius: 8px; }
.generator label { display: flex; flex-direction: column; gap: 4px; font-weight: 600; font-size: 14px; }
.generator input { padding: 6px 8px; border: 1px solid #bbb; border-radius: 4px; font-size: 15px; }
.generator input[type=range] { padding: 0; width: 180px; }
.generator label:first-child input { width: 300px; max-width: 70vw; }
.seed { display: flex; gap: 4px; }
.seed input { width: 110px; }
button { cursor: pointer; border: 1px solid #aaa; background: white; border-radius: 4px; padding: 6px 10px; font-size: 15px; }
button.primary { background: #AA291C; color: white; border-color: #AA291C; padding: 8px 18px; }
.grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(240px, 1fr)); gap: 16px; }
.card { display: flex; flex-direction: column; text-decoration: none; color: inherit; border: 1px solid #ddd; border-radius: 8px; overflow: hidden; background: #fff; }
.card:hover { box-shadow: 0 2px 10px rgba(0,0,0,0.15); }
.placeholder { height: 160px; background: #eee; }
.caption { display: flex; flex-direction: column; padding: 8px 10px; font-size: 13px; gap: 2px; }
.badge { align-self: flex-start; background: #AA291C; color: #fff; border-radius: 3px; padding: 0 6px; font-size: 11px; }
.error { color: #b00020; }
</style>
