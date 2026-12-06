<template>
  <div class="selector" id="selector">
    <div class="item-head" @mousedown="dragMouseDown">
      <h3><slot>Select items</slot></h3>
    </div>
    <div class="item-body">
      <button v-for="(item, i) in items" :key="i"
      :class="{itemChoice: true, selected: isSelected(item.id)}"
      @click="triggerItem(item.id)">{{displayItem(item.display)}}
      <span v-for="card in listOfCards(i)" :key="card"> <GameCard :color="card" class="smallCard" /> </span></button>
    </div>
    <div class="item-footer">
      <button class="confirmer" @click="onConfirm" :disabled="!isThereEnoughItems">Confirm</button>
    </div>
  </div>
</template>

<script>

import GameCard from '@/components/GameCard.vue'

export default {
  props: ['items', 'confirmChoice', 'minItems', 'maxItems', 'areCards', 'addPossibleDestination', 'removePossibleDestination', 'clearPossibleDestinations'],
  components: {
    GameCard
  },
  data () {
    return {
      selectedItems: new Set(),
      pos1: 0,
      pos2: 0,
      pos3: 0,
      pos4: 0
    }
  },
  methods: {
    triggerItem (item) {
      if (this.maxItems === 1) {
        if (this.selectedItems.has(item)) {
          if (!this.areCards) {
            this.removePossibleDestination(item)
          }
          this.selectedItems.delete(item)
        } else {
          if (!this.areCards) {
            this.addPossibleDestination(item)
          }
          this.selectedItems = new Set()
          this.selectedItems.add(item)
        }
      } else {
        if (this.selectedItems.has(item)) {
          if (!this.areCards) {
            this.removePossibleDestination(item)
          }
          this.selectedItems.delete(item)
        } else {
          if (!this.areCards) {
            this.addPossibleDestination(item)
          }
          this.selectedItems.add(item)
        }
      }
    },
    onConfirm () {
      if (this.isThereEnoughItems) {
        this.clearPossibleDestinations()
        this.confirmChoice([...this.selectedItems])
      }
    },
    isSelected (item) {
      return this.selectedItems.has(item)
    },
    displayItem (item) { // TODO find a better way to display cards than special logic here
      if (this.areCards) {
        return ''
      }
      return item
    },
    listOfCards (i) {
      return this.areCards ? this.items[i].display.split('|') : []
    },
    dragMouseDown (e) {
      e.preventDefault()
      this.pos3 = e.clientX
      this.pos4 = e.clientY
      document.onmouseup = this.closeDragElement
      document.onmousemove = this.elementDrag
    },
    elementDrag (e) {
      e.preventDefault()
      this.pos1 = this.pos3 - e.clientX
      this.pos2 = this.pos4 - e.clientY
      this.pos3 = e.clientX
      this.pos4 = e.clientY
      const elmnt = document.getElementById('selector')
      elmnt.style.top = (elmnt.offsetTop - this.pos2) + 'px'
      elmnt.style.left = (elmnt.offsetLeft - this.pos1) + 'px'
    },
    closeDragElement () {
      document.onmouseup = null
      document.onmousemove = null
    }
  },
  computed: {
    isThereEnoughItems () {
      const min = parseInt(this.minItems)
      const max = parseInt(this.maxItems)
      return (min === -1 || this.selectedItems.size >= min) && (max === -1 || this.selectedItems.size <= max)
    }
  }
}
</script>

<style scoped>
.selector {
  display: flex;
  flex-direction: column;
  width: 440px;
  max-height: 72vh;
  position: absolute;
  z-index: 999;
  top: 24px;
  left: 24px;
  background: var(--card);
  border: 2px solid var(--ink);
  border-radius: 14px;
  box-shadow: 6px 6px 0 var(--ink), 0 30px 60px -20px rgba(0, 0, 0, .45);
  overflow: hidden;
  resize: both;
  animation: pop .18s ease-out;
}
@keyframes pop { from { opacity: 0; transform: scale(.96); } to { opacity: 1; transform: none; } }

.item-head {
  cursor: grab;
  background: var(--ink);
  color: var(--paper);
  padding: 10px 16px;
}
.item-head:active { cursor: grabbing; }
.item-head h3 {
  margin: 0;
  color: var(--paper);
  font-size: 16px;
  font-weight: 700;
}

.item-body {
  display: flex;
  flex-direction: column;
  gap: 8px;
  overflow-y: auto;
  padding: 14px;
}

.itemChoice {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 6px;
  text-align: left;
  font-family: var(--font-mono);
  font-size: 14px;
  color: var(--ink);
  background: var(--paper);
  border: 2px solid var(--line);
  border-radius: 10px;
  padding: 10px 12px;
  cursor: pointer;
  transition: border-color .12s ease, background-color .12s ease;
}
.itemChoice:hover { border-color: var(--ink-2); background: #fff; }
.itemChoice.selected {
  border-color: var(--signal);
  background: #fff3ef;
  box-shadow: inset 4px 0 0 var(--signal);
}

.item-footer {
  display: flex;
  justify-content: flex-end;
  padding: 0 14px 14px;
}

.confirmer {
  font-family: var(--font-display);
  font-weight: 700;
  font-size: 15px;
  padding: .55em 1.5em;
  border: 2px solid var(--ink);
  border-radius: 999px;
  background: var(--signal);
  color: #fff;
  cursor: pointer;
  box-shadow: 3px 3px 0 var(--ink);
}
.confirmer:hover { background: var(--signal-dark); }
.confirmer:active { transform: translate(3px, 3px); box-shadow: none; }
.confirmer:disabled { background: #cfc7b8; color: #6f675c; cursor: not-allowed; transform: none; box-shadow: 3px 3px 0 var(--ink); }

.smallCard {
  height: 54px;
  width: 36px;
  rotate: 90deg;
  margin: -12px 6px;
}

@media (max-width: 1200px) {
  .selector { width: 220px; top: 6px; left: 6px; }
  .item-head { padding: 4px 8px; }
  .item-head h3 { font-size: 10px; }
  .item-body { gap: 3px; padding: 6px; }
  .itemChoice { font-size: 10px; padding: 4px 6px; }
  .item-footer { padding: 0 6px 6px; }
  .confirmer { font-size: 10px; padding: .3em .9em; }
  .smallCard { height: 17px; width: 11px; margin: -5px 5px -6px 5px; }
}
@media (max-width: 760px) {
  .selector { position: fixed; top: auto; left: 8px; right: 8px; bottom: 8px; width: auto; max-height: 55vh; resize: none; }
  .item-head { padding: 8px 12px; }
  .item-head h3 { font-size: 14px; }
  .item-body { gap: 6px; padding: 10px; }
  .itemChoice { font-size: 13px; padding: 8px 10px; }
  .item-footer { padding: 0 10px 10px; }
  .confirmer { font-size: 14px; padding: .45em 1.2em; }
  .smallCard { height: 24px; width: 16px; margin: -4px 4px; }
}
</style>
