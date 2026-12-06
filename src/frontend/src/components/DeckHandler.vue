<template>
  <div class="deck-view">
    <button class="pile tickets-pile" @click="drawTickets" :disabled="isTicketDisabled" title="Draw 3 tickets, keep at least 1">
      <span class="pile-label">Tickets</span>
      <span class="pile-count">{{ deckTicketsSize }}</span>
      <progress :value="deckTicketsSize" max="46">{{ deckTicketsSize }}</progress>
    </button>
    <p class="deck-caption">Face up</p>
    <button class="card" :class="{ hinted: hintSlot === i }" v-for="(card, i) in cards" :key="i" @click="onDraw(i)" :disabled="areCardsDisabled" :title="'Take this ' + card.toLowerCase() + ' card'">
      <Card :color="card" />
    </button>
    <button class="pile cards-pile" :class="{ hinted: hintSlot === -1 }" @click="onDraw(-1)" :disabled="areCardsDisabled" title="Draw a hidden card">
      <span class="pile-label">Deck</span>
      <span class="pile-count">{{ deckCardsSize }}</span>
      <progress :value="deckCardsSize" max="110">{{ deckCardsSize }}</progress>
    </button>
  </div>
</template>

<script>
import Card from '@/components/GameCard.vue'

export default {
  props: ['cards', 'deckTicketsSize', 'deckCardsSize', 'deckDiscardSize', 'isDisabled', 'drawFirst', 'drawSecond', 'drawTickets', 'hintSlot'],
  components: {
    Card
  },
  data () {
    return {
      isFirst: true
    }
  },
  methods: {
    onDraw (index) {
      if (this.isFirst) {
        this.drawFirst(index)
      } else {
        this.drawSecond(index)
      }
      this.isFirst = !this.isFirst
    }
  },
  computed: {
    isTicketDisabled () {
      return this.isDisabled || this.deckTicketsSize < 3 || !this.isFirst
    },
    areCardsDisabled () {
      return this.isDisabled || (this.deckCardsSize + this.deckDiscardSize) < 2
    }
  }
}
</script>

<style scoped>
.hinted { outline: 3px solid var(--amber); outline-offset: 3px; border-radius: 8px; animation: hinted 1s ease-in-out infinite; }
@keyframes hinted { 50% { outline-offset: 6px; } }
.deck-view {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 8px;
  max-height: min(42vw, 760px);
  overflow-y: auto;
  padding: 4px 6px 8px;
  scrollbar-width: thin;
}

.deck-caption {
  margin: 4px 0 -2px;
  font-family: var(--font-mono);
  font-size: 10px;
  letter-spacing: .14em;
  text-transform: uppercase;
  color: var(--muted);
}

.card {
  padding: 0;
  border: none;
  background: none;
  cursor: pointer;
  transition: transform .12s ease;
}
.card:not(:disabled):hover { transform: translateY(-4px) rotate(-2deg); }
.card :deep(.game-card) { height: 78px; width: 52px; }
.card:disabled { cursor: default; filter: saturate(.75); }

.pile {
  display: grid;
  grid-template-columns: 1fr auto;
  align-items: baseline;
  gap: 2px 8px;
  width: 100%;
  max-width: 120px;
  padding: 8px 10px;
  border: 2px solid var(--ink);
  border-radius: 10px;
  background: var(--board);
  color: #e9e4d8;
  cursor: pointer;
  box-shadow: 3px 3px 0 var(--ink);
  font: inherit;
  text-align: left;
}
.pile:not(:disabled):hover { background: var(--board-2); }
.pile:not(:disabled):active { transform: translate(3px, 3px); box-shadow: none; }
.pile:disabled { opacity: .55; cursor: default; }
.pile-label { font-family: var(--font-mono); font-size: 11px; letter-spacing: .12em; text-transform: uppercase; }
.pile-count { font-family: var(--font-mono); font-weight: 600; color: var(--amber); }
.pile progress {
  grid-column: 1 / 3;
  width: 100%;
  height: 5px;
  appearance: none;
  border: none;
  border-radius: 3px;
  background: #3b494e;
  overflow: hidden;
}
.pile progress::-webkit-progress-bar { background: #3b494e; }
.pile progress::-webkit-progress-value { background: var(--amber); }
.pile progress::-moz-progress-bar { background: var(--amber); }

@media (max-width: 1200px) {
  .deck-view { gap: 3px; padding-top: 2px; max-height: 42vw; }
  .pile { padding: 3px 4px; max-width: 60px; }
  .pile-label { font-size: 7px; }
  .pile-count { font-size: 9px; }
  .deck-caption { display: none; }
}
@media (max-width: 760px) {
  .deck-view { flex-direction: row; justify-content: space-between; max-height: none; overflow: visible; gap: 4px; padding: 2px 0 4px; }
  .card :deep(.game-card) { height: 60px; width: 40px; margin: 0; }
  .pile { max-width: 64px; padding: 5px 6px; gap: 2px 4px; box-shadow: 2px 2px 0 var(--ink); }
  .pile-label { font-size: 8px; letter-spacing: .06em; }
  .pile-count { font-size: 13px; }
}
</style>
