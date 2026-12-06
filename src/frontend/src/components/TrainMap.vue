<template>
  <svg :viewBox="`0 0 ${map.width} ${map.height}`" class="train-map" :class="{ thumbnail }" xmlns="http://www.w3.org/2000/svg"
       role="img" :aria-label="`Railway map of ${map.title}`">
    <defs>
      <filter :id="uid + '-paper'" x="0" y="0" width="100%" height="100%">
        <feTurbulence type="fractalNoise" baseFrequency="0.9" numOctaves="2" seed="3" result="noise"/>
        <feColorMatrix type="saturate" values="0" in="noise" result="mono"/>
        <feComponentTransfer in="mono" result="grain"><feFuncA type="table" tableValues="0 0.07"/></feComponentTransfer>
        <feComposite in="grain" in2="SourceGraphic" operator="in" result="g2"/>
        <feMerge><feMergeNode in="SourceGraphic"/><feMergeNode in="g2"/></feMerge>
      </filter>
      <filter :id="uid + '-shadow'" x="-5%" y="-5%" width="110%" height="110%">
        <feGaussianBlur in="SourceAlpha" stdDeviation="6"/>
        <feOffset dx="0" dy="3" result="blur"/>
        <feFlood flood-color="#5b4a2f" flood-opacity="0.25"/>
        <feComposite in2="blur" operator="in"/>
        <feMerge><feMergeNode/><feMergeNode in="SourceGraphic"/></feMerge>
      </filter>
    </defs>

    <rect x="0" y="0" :width="map.width" :height="map.height" fill="#dfe6e3"/>
    <g :filter="`url(#${uid}-shadow)`">
      <path v-for="(p, i) in map.outline" :key="'o' + i" :d="pathD(p)" fill="#f3ead3" stroke="#a08f6c" stroke-width="1.5"
            stroke-dasharray="6 3" stroke-linejoin="round" fill-rule="evenodd"/>
    </g>
    <g :filter="`url(#${uid}-paper)`">
      <path v-for="(p, i) in map.outline" :key="'of' + i" :d="pathD(p)" fill="#f3ead3" opacity="0.6"/>
    </g>

    <g class="lakes">
      <path v-for="(p, i) in lakePaths" :key="'l' + i" :d="p" fill="#9fc6d6" stroke="#6e9fb4" stroke-width="0.8"/>
    </g>

    <g class="peaks" v-if="!thumbnail">
      <path v-for="(p, i) in map.peaks" :key="'p' + i"
            :d="`M${p.x - peakSize(p)} ${p.y + peakSize(p) * 0.6}L${p.x} ${p.y - peakSize(p)}L${p.x + peakSize(p)} ${p.y + peakSize(p) * 0.6}Z`"
            fill="#c9b99a" stroke="#a6957a" stroke-width="0.6" opacity="0.75"/>
    </g>

    <g class="routes">
      <g v-for="(r, i) in map.routes" :key="r.id" class="route" :class="{ clickable: interactive, fresh: fresh === r.id, glow: glowing.has(r.id), hinted: hinted === r.id, planned: planned.has(r.id) && hinted !== r.id }"
         @click="interactive && $emit('route-click', r)">
        <title>{{ map.stations[r.from].name }} – {{ map.stations[r.to].name }}: {{ r.length }} {{ r.color.toLowerCase() }}{{ r.tunnel ? ' (tunnel)' : '' }}</title>
        <line v-if="interactive && cars[i].length" class="hit" :x1="cars[i][0].x" :y1="cars[i][0].y"
              :x2="cars[i][cars[i].length - 1].x" :y2="cars[i][cars[i].length - 1].y"
              :stroke-width="cars[i][0].h * 2.2 + cars[i][0].w * 0.2"/>
        <rect v-for="(c, j) in cars[i]" :key="j"
              :x="c.x - c.w / 2" :y="c.y - c.h / 2" :width="c.w" :height="c.h" rx="1.8"
              :transform="`rotate(${c.angle} ${c.x} ${c.y})`"
              :fill="claimed[r.id] || colorOf(r.color)"
              :stroke="claimed[r.id] ? '#111' : r.tunnel ? '#2b2b2b' : '#4a4a4a'"
              :stroke-width="claimed[r.id] ? 2.4 : r.tunnel ? 1.6 : 0.9"
              :stroke-dasharray="r.tunnel && !claimed[r.id] ? '3 1.6' : null"
              :opacity="dim(r) ? 0.35 : 1"/>
      </g>
    </g>

    <g class="focus" v-if="focusStations.length">
      <circle v-for="id in focusStations" :key="'f' + id" :cx="map.stations[id].x" :cy="map.stations[id].y" r="13" class="focus-ring"/>
    </g>

    <g class="stations">
      <circle v-for="s in map.stations" :key="'s' + s.id" :cx="s.x" :cy="s.y" :r="s.population >= bigPop ? 7.5 : 5.5"
              :fill="highlighted.has(s.id) ? '#ffd84d' : '#fffdf6'" stroke="#2f2f33" :stroke-width="s.population >= bigPop ? 2.6 : 2"/>
    </g>

    <g class="labels" v-if="!thumbnail">
      <text v-for="s in map.stations" :key="'t' + s.id" :x="labels[s.id].x" :y="labels[s.id].y" :text-anchor="labels[s.id].anchor"
            :font-size="labels[s.id].size" :font-weight="labels[s.id].big ? 700 : 600"
            class="label">{{ s.name }}</text>
    </g>

    <text v-if="!thumbnail" :x="map.width - 8" :y="map.height - 8" text-anchor="end" font-size="10" fill="#6d6455">{{ map.attribution }}</text>
  </svg>
</template>

<script>
import { CAR_COLORS, pathD, routeCars, placeLabels, bigPopulation } from '@/maps/render'

let counter = 0

export default {
  name: 'TrainMap',
  props: {
    map: { type: Object, required: true },
    thumbnail: { type: Boolean, default: false },
    interactive: { type: Boolean, default: false },
    /** routeId -> fill color for claimed routes */
    claimed: { type: Object, default: () => ({}) },
    highlightStations: { type: Array, default: () => [] },
    /** when set, routes not in this list are dimmed */
    focusRoutes: { type: Array, default: null },
    fresh: { type: String, default: null },
    /** route id the hint tells the player to claim, and route ids on the way of their tickets */
    hinted: { type: String, default: null },
    plan: { type: Array, default: () => [] },
    /** station ids of the ticket the player points at */
    focusStations: { type: Array, default: () => [] },
    /** route ids to light up permanently (the longest trails at the end of a game) */
    glow: { type: Array, default: () => [] }
  },
  emits: ['route-click'],
  data () {
    counter += 1
    return { uid: 'tm' + counter }
  },
  computed: {
    bigPop () { return bigPopulation(this.map) },
    cars () { return this.map.routes.map(r => routeCars(this.map, r, this.bigPop)) },
    labels () { return placeLabels(this.map, this.cars) },
    lakePaths () { return this.map.lakes.flatMap(l => l.paths.map(pathD)) },
    planned () { return new Set(this.plan) },
    glowing () { return new Set(this.glow) },
    highlighted () { return new Set(this.highlightStations) },
    maxPeak () { return Math.max(1, ...this.map.peaks.map(p => p.elevation)) }
  },
  methods: {
    pathD,
    colorOf (c) { return CAR_COLORS[c] || CAR_COLORS.NEUTRAL },
    peakSize (p) { return 4 + 6 * (p.elevation / this.maxPeak) },
    dim (r) { return this.focusRoutes !== null && !this.focusRoutes.includes(r.id) }
  }
}
</script>

<style scoped>
.train-map {
  width: 100%;
  height: auto;
  display: block;
  font-family: 'Bricolage Grotesque', 'Trebuchet MS', 'Segoe UI', sans-serif;
  border-radius: 6px;
}
.label {
  fill: #2c2a26;
  paint-order: stroke;
  stroke: #f6efdc;
  stroke-width: 3px;
  stroke-linejoin: round;
}
.route.clickable { cursor: pointer; }
.route.planned rect { stroke: #ff9d00; stroke-width: 2.4; stroke-dasharray: 3 2; }
.route.hinted rect { stroke: #ff9d00; stroke-width: 3; animation: hinted 1s ease-in-out infinite; }
@keyframes hinted { 50% { filter: drop-shadow(0 0 5px #ffb300) drop-shadow(0 0 2px #ffb300); } }
.focus-ring { fill: rgba(255, 216, 77, .35); stroke: #da291c; stroke-width: 2.5; animation: focus 1.2s ease-in-out infinite; transform-box: fill-box; transform-origin: center; }
@keyframes focus { 50% { transform: scale(1.35); opacity: .6; } }
.route.glow rect { filter: drop-shadow(0 0 4px #ffc94a) drop-shadow(0 0 1.5px #ffc94a); }
.route.fresh rect { animation: fresh 1.1s ease-in-out 4; }
@keyframes fresh { 50% { filter: drop-shadow(0 0 5px #ffc94a) drop-shadow(0 0 2px #ffc94a); } }
.hit { stroke: transparent; stroke-linecap: round; pointer-events: stroke; }
.route.clickable:hover rect { filter: brightness(1.15); }
</style>
