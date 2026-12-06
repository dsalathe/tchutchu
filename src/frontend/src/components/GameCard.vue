<template>
  <svg class="game-card" :class="color" viewBox="0 0 60 90" role="img" :aria-label="label">
    <defs v-if="isLoco">
      <linearGradient :id="gid" x1="0" y1="0" x2="1" y2="1">
        <stop offset="0" stop-color="#d6433b"/><stop offset=".2" stop-color="#ee8a2e"/><stop offset=".4" stop-color="#f2cf3d"/>
        <stop offset=".6" stop-color="#4f9d4a"/><stop offset=".8" stop-color="#3d8fd6"/><stop offset="1" stop-color="#9b6bc4"/>
      </linearGradient>
    </defs>
    <rect x="1" y="1" width="58" height="88" rx="7" :fill="isLoco ? `url(#${gid})` : fill" stroke="#1d1b18" stroke-width="2"/>
    <rect x="5" y="5" width="50" height="80" rx="4" fill="none" :stroke="ink" stroke-opacity=".35" stroke-width="1"/>
    <!-- wagon / engine, drawn upright so cards read like a tall playing card -->
    <g v-if="isLoco" transform="translate(30 45)">
      <rect x="-12" y="-30" width="24" height="52" rx="6" fill="#1d1b18"/>
      <rect x="-8" y="-25" width="16" height="11" rx="2" fill="#ffc94a"/>
      <rect x="-8" y="-8" width="16" height="4" rx="1" fill="#fffaf1" opacity=".8"/>
      <rect x="-8" y="0" width="16" height="4" rx="1" fill="#fffaf1" opacity=".8"/>
      <circle cx="-6" cy="16" r="2.5" fill="#fffaf1"/><circle cx="6" cy="16" r="2.5" fill="#fffaf1"/>
    </g>
    <g v-else transform="translate(30 45)">
      <rect x="-11" y="-28" width="22" height="56" rx="4" :fill="ink" fill-opacity=".88"/>
      <rect v-for="k in 4" :key="k" x="-7" :y="-24 + (k - 1) * 12" width="14" height="8" rx="1.5" :fill="fill"/>
    </g>
  </svg>
</template>

<script>
import { CAR_COLORS } from '@/maps/render'

let counter = 0

export default {
  props: ['color'],
  data () {
    counter += 1
    return { gid: 'loco-grad-' + counter }
  },
  computed: {
    isLoco () {
      return this.color === 'LOCOMOTIVE'
    },
    fill () {
      return CAR_COLORS[this.color] || '#bdb6aa'
    },
    ink () {
      return this.color === 'BLACK' ? '#fffaf1' : '#1d1b18'
    },
    label () {
      return this.isLoco ? 'Locomotive card' : `${(this.color || '').toLowerCase()} wagon card`
    }
  }
}
</script>

<style scoped>
.game-card {
  display: inline-block;
  vertical-align: middle;
  margin: 4px;
  height: 90px;
  width: 60px;
  filter: drop-shadow(2px 2px 0 rgba(29, 27, 24, .85));
}

@media (max-width: 1200px) {
  .game-card {
    margin: 2px;
    height: 52px;
    width: 35px;
  }
}
</style>
