<template>
<div class="player-state">
  <div class="tickets-container board">
    <div class="tickets-head"><span>{{ owner ? owner + '\'s' : 'Your' }} tickets · {{ doneCount }}/{{ tickets.length }} done</span>
      <button v-if="canHint" type="button" class="hint-btn" @click="$emit('hint')" title="What would the computer do in your seat?">💡 Hint</button>
      <span>pts</span></div>
    <div v-for="t in parsedTickets" :key="t.id" class="ticket" :class="{ done: t.done, focused: focused === t.id }" :title="t.done ? 'Connected!' : 'Not connected yet'"
         @mouseenter="$emit('focus-ticket', t.id)" @mouseleave="$emit('focus-ticket', null)" @click="$emit('focus-ticket', focused === t.id ? null : t.id)">
      <span v-if="t.from" class="route-name"><span class="check">{{ t.done ? '✓' : '·' }}</span>{{ t.from }} <span class="arrow">→</span> {{ t.to }}</span>
      <span v-else class="route-name"><span class="check">{{ t.done ? '✓' : '·' }}</span>{{ t.display }}</span>
      <span v-if="t.points" class="pts">{{ t.points }}</span>
    </div>
    <p v-if="!tickets.length" class="empty">No tickets yet</p>
  </div>
  <div class="cards-container">
    <div v-for="h in hand" :key="h.color" class="card">
      <Card :color="h.color" />
      <span v-if="h.count > 1" class="number">×{{ h.count }}</span>
    </div>
    <p v-if="!hand.length" class="empty-hand">No cards in hand</p>
  </div>
</div>
</template>

<script>
import Card from '@/components/GameCard.vue'

export default {
  props: ['tickets', 'cards', 'focused', 'canHint', 'owner'],
  emits: ['focus-ticket', 'hint'],
  components: {
    Card
  },
  computed: {
    doneCount () {
      return this.tickets.filter(t => t.done).length
    },
    parsedTickets () {
      return this.tickets.map(t => {
        const m = /^(.*) - (.*) \((\d+)\)$/.exec(t.display)
        return m ? { id: t.id, from: m[1], to: m[2], points: m[3], done: t.done } : { id: t.id, display: t.display, done: t.done }
      })
    },
    hand () {
      return ['BLACK', 'VIOLET', 'BLUE', 'GREEN', 'YELLOW', 'ORANGE', 'RED', 'WHITE', 'LOCOMOTIVE']
        .map(color => ({ color, count: this.cards.filter(c => c === color).length }))
        .filter(h => h.count > 0)
    }
  }
}
</script>

<style scoped>
.player-state {
  display: flex;
  gap: 18px;
  height: 128px;
}
.tickets-container {
  flex: 0 0 420px;
  padding: 8px 12px;
  overflow-y: auto;
  scrollbar-width: thin;
  scrollbar-color: #4b5a60 transparent;
}
.tickets-head {
  display: flex;
  justify-content: space-between;
  font-size: 10px;
  letter-spacing: .14em;
  text-transform: uppercase;
  color: #9fa9a8;
  padding-bottom: 4px;
  border-bottom: 1px solid rgba(255, 255, 255, .12);
  margin-bottom: 2px;
}
.ticket {
  display: flex;
  justify-content: space-between;
  gap: 10px;
  padding: 3px 0;
  border-bottom: 1px dashed rgba(255, 255, 255, .08);
}
.tickets-head { align-items: center; gap: 8px; }
.tickets-head span:first-child { flex: 1; }
.hint-btn { font: inherit; font-size: 10px; letter-spacing: .1em; text-transform: uppercase; color: var(--board); background: var(--amber); border: 0; border-radius: 999px; padding: 2px 9px; cursor: pointer; }
.hint-btn:hover { background: #ffd874; }
.ticket { cursor: pointer; }
.ticket.focused { background: rgba(255, 201, 74, .14); }
.route-name { color: #f4efe3; }
.check { display: inline-block; width: 1.4em; color: #6f7c7c; }
.ticket.done .check { color: #7ee08a; font-weight: 600; }
.ticket.done .route-name { color: #b9e8be; }
.ticket.done .pts { color: #7ee08a; }
.arrow { color: var(--signal); font-weight: 600; }
.pts { color: var(--amber); font-weight: 600; min-width: 2ch; text-align: right; }
.empty, .empty-hand { color: var(--muted); font-size: 13px; margin: 8px 0; }

.cards-container {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 14px;
  padding-left: 6px;
}
.card {
  position: relative;
  transition: transform .15s ease;
}
.card:hover { transform: translateY(-6px); }
.number {
  position: absolute;
  right: -6px;
  top: -6px;
  min-width: 26px;
  padding: 2px 6px;
  border-radius: 999px;
  background: var(--ink);
  color: var(--amber);
  font-family: var(--font-mono);
  font-weight: 600;
  font-size: 14px;
  text-align: center;
  border: 2px solid var(--paper);
}

@media (max-width: 1200px) {
  .player-state { height: 70px; gap: 6px; }
  .tickets-container { flex-basis: 220px; padding: 3px 6px; font-size: 9px; }
  .cards-container { gap: 6px; }
  .number { font-size: 9px; min-width: 16px; padding: 0 3px; }
}
@media (max-width: 760px) {
  .player-state { flex-direction: column-reverse; height: auto; gap: 10px; }
  .tickets-container { flex: none; max-height: 168px; font-size: 13px; padding: 8px 10px; }
  .cards-container { gap: 10px; padding: 4px 4px 0; min-height: 56px; }
  .number { font-size: 11px; min-width: 20px; }
}
</style>
