<template>
  <figure class="timeline">
    <svg :viewBox="`0 0 ${W} ${H}`" role="img" aria-label="Route points of both players over the game">
      <line v-for="g in grid" :key="g.v" :x1="PAD" :x2="W - 4" :y1="g.y" :y2="g.y" class="grid"/>
      <text v-for="g in grid" :key="'t' + g.v" :x="PAD - 5" :y="g.y + 3" class="tick">{{ g.v }}</text>
      <path :d="path(0)" class="line p1"/>
      <path :d="path(1)" class="line p2"/>
      <circle v-for="p in [0, 1]" :key="p" :cx="x(samples.length - 1)" :cy="y(last[p])" r="3.2" :class="'dot p' + (p + 1)"/>
    </svg>
    <figcaption>Route points, turn by turn</figcaption>
  </figure>
</template>

<script>
// Step chart of both players' route points over the game. samples: [[p1, p2], ...], one entry per turn.
export default {
  name: 'ScoreTimeline',
  props: { samples: { type: Array, required: true } },
  data () {
    return { W: 480, H: 96, PAD: 26 }
  },
  computed: {
    max () { return Math.max(10, ...this.samples.flat()) },
    last () { return this.samples[this.samples.length - 1] },
    grid () {
      const step = this.max > 80 ? 40 : this.max > 40 ? 20 : 10
      const lines = []
      for (let v = 0; v <= this.max; v += step) lines.push({ v, y: this.y(v) })
      return lines
    }
  },
  methods: {
    x (i) { return this.PAD + (this.W - this.PAD - 8) * i / Math.max(1, this.samples.length - 1) },
    y (v) { return this.H - 8 - (this.H - 16) * v / this.max },
    path (p) {
      return this.samples.map((s, i) => (i === 0 ? `M${this.x(0)} ${this.y(s[p])}` : `H${this.x(i)}V${this.y(s[p])}`)).join('')
    }
  }
}
</script>

<style scoped>
.timeline { margin: 0; }
svg { width: 100%; height: auto; display: block; }
.grid { stroke: var(--line); stroke-width: 1; stroke-dasharray: 2 3; }
.tick { font-family: var(--font-mono); font-size: 9px; fill: var(--muted); text-anchor: end; }
.line { fill: none; stroke-width: 2.2; stroke-linejoin: round; }
.line.p1, .dot.p1 { stroke: var(--p1); }
.line.p2, .dot.p2 { stroke: var(--p2); }
.dot { fill: var(--card); stroke-width: 2; }
figcaption { font-family: var(--font-mono); font-size: 10px; letter-spacing: .12em; text-transform: uppercase; color: var(--muted); margin-top: 2px; }
</style>
