<template>
  <div class="tab-wrap">

    <input @click="scrolldown" type="radio" id="tab1" name="tabGroup1" class="tab" :checked="!isInGame">
    <label for="tab1">{{isInGame ? 'Chat' : 'General'}}</label>

    <input @click="scrolldown" type="radio" id="tab2" name="tabGroup1" class="tab">
    <label for="tab2">Game</label>

    <input @click="scrolldown" type="radio" id="tab3" name="tabGroup1" class="tab" :checked="isInGame">
    <label for="tab3">All</label>

    <div class="tab__content">
      <div v-for="(msg, i) in generalMessages" :key="i">
        <tr><td :class="msg.style"> <span :class="msg.style">{{msg.author}}</span>
          <span v-for="(chunk,i) in splitContent(msg.content)" :key="i" class="msg-word"><Card v-if="isColor(chunk)" :color="getColor(chunk)" class="smallCard" /><template v-else>{{ chunk }}</template></span> </td></tr>
      </div>
    </div>

    <div class="tab__content">
      <div v-for="(msg, i) in gameMessage" :key="i">
        <tr><td :class="msg.style"> <span :class="msg.style">{{msg.author}}</span>
          <span v-for="(chunk,i) in splitContent(msg.content)" :key="i" class="msg-word"><Card v-if="isColor(chunk)" :color="getColor(chunk)" class="smallCard" /><template v-else>{{ chunk }}</template></span> </td></tr>
      </div>
    </div>

    <div class="tab__content">
      <div v-for="(msg, i) in displayedMessages" :key="i">
        <tr><td :class="msg.style"> <span :class="msg.style">{{msg.author}}</span>
          <span v-for="(chunk,i) in splitContent(msg.content)" :key="i" class="msg-word"><Card v-if="isColor(chunk)" :color="getColor(chunk)" class="smallCard" /><template v-else>{{ chunk }}</template></span> </td></tr>
      </div>
    </div>
    <form class="form-inline">
      <input class="text-message" v-model="sendingMsg" type="text" placeholder="Say hi… (try :RED or :LOCOMOTIVE)">
      <button class="send-button" @click.prevent="send" aria-label="Send">➜</button>
    </form>
  </div>
</template>

<script>
import Card from '@/components/GameCard.vue'

export default {
  name: 'ChatPanel',
  components: {
    Card
  },
  data () {
    return {
      sendingMsg: ''
    }
  },
  props: ['displayedMessages', 'sendChatMessage', 'isInGame'],
  computed: {
    generalMessages () {
      return this.displayedMessages.filter(m => m.style === 'chatMsg')
    },
    gameMessage () {
      return this.displayedMessages.filter(m => m.style === 'infoMsg')
    }
  },
  methods: {
    send () {
      if (this.sendingMsg.trim() !== '') {
        this.sendChatMessage(this.sendingMsg)
        this.sendingMsg = ''
      }
    },
    scrolldown () {
      const elements = document.getElementsByClassName('tab__content')
      for (let i = 0; i < elements.length; i++) {
        elements.item(i).scrollTop = elements.item(i).scrollHeight
      }
    },
    splitContent (s) {
      return s.split(' ')
    },
    getColor (chunk) {
      if (chunk === ':BLACK') {
        return 'BLACK'
      } else if (chunk === ':VIOLET') {
        return 'VIOLET'
      } else if (chunk === ':BLUE') {
        return 'BLUE'
      } else if (chunk === ':GREEN') {
        return 'GREEN'
      } else if (chunk === ':YELLOW') {
        return 'YELLOW'
      } else if (chunk === ':ORANGE') {
        return 'ORANGE'
      } else if (chunk === ':RED') {
        return 'RED'
      } else if (chunk === ':WHITE') {
        return 'WHITE'
      } else if (chunk === ':LOCOMOTIVE') {
        return 'LOCOMOTIVE'
      } else {
        return 'normal'
      }
    },
    isColor (chunk) {
      return this.getColor(chunk) !== 'normal'
    }
  },
  updated () {
    this.scrolldown()
  }
}
</script>

<style scoped>
.tab-wrap {
  display: flex;
  flex-wrap: wrap;
  align-content: flex-start;
  position: relative;
  height: 100%;
  box-sizing: border-box;
  padding: 8px;
  background: var(--board);
  border-radius: var(--radius);
  border: 2px solid var(--ink);
  overflow: hidden;
}

.tab { display: none; }

.tab + label {
  flex: 1;
  text-align: center;
  cursor: pointer;
  user-select: none;
  font-family: var(--font-mono);
  font-size: 12px;
  letter-spacing: .1em;
  text-transform: uppercase;
  color: #9fa9a8;
  padding: 6px 4px;
  border-radius: 6px;
  transition: background-color .15s ease, color .15s ease;
}
.tab + label:hover { color: #fff; }
.tab:checked + label { background: var(--board-2); color: var(--amber); }

.tab__content {
  position: absolute;
  left: 8px;
  right: 8px;
  top: 44px;
  bottom: 50px;
  overflow-y: auto;
  padding: 4px 6px;
  opacity: 0;
  z-index: -1;
  font-family: var(--font-mono);
  font-size: 13px;
  line-height: 1.55;
  color: #e9e4d8;
  scrollbar-width: thin;
  scrollbar-color: #4b5a60 transparent;
}
.tab:checked:nth-of-type(1) ~ .tab__content:nth-of-type(1),
.tab:checked:nth-of-type(2) ~ .tab__content:nth-of-type(2),
.tab:checked:nth-of-type(3) ~ .tab__content:nth-of-type(3) {
  opacity: 1;
  z-index: 1;
  transition: opacity .25s ease;
}
.tab__content tr { display: block; padding: 2px 0; border-bottom: 1px dashed rgba(255, 255, 255, .07); }
.tab__content td { display: block; }

.msg-word { display: inline-block; margin-left: .5ch; }
span.infoMsg { color: var(--amber); font-weight: 600; }
td.infoMsg { color: #e9e4d8; }
span.chatMsg { color: #7fd3e0; font-weight: 600; }
td.chatMsg { color: #cfd6d4; }

.form-inline {
  position: absolute;
  left: 8px;
  right: 8px;
  bottom: 8px;
  display: flex;
  gap: 6px;
}
.text-message {
  flex: 1;
  min-width: 0;
  background: var(--board-2);
  color: #fff;
  border: 1.5px solid #4b5a60;
  font-size: 13px;
  padding: 7px 10px;
}
.text-message::placeholder { color: #8b9696; }
.send-button {
  flex: none;
  width: 38px;
  border: none;
  border-radius: 8px;
  background: var(--signal);
  color: #fff;
  font-size: 16px;
  cursor: pointer;
}
.send-button:hover { background: var(--signal-dark); }

.smallCard {
  height: 30px;
  width: 18px;
  rotate: 90deg;
  margin: -7px 5px -12px 5px;
}

@media (max-width: 1200px) {
  .tab__content { font-size: 10px; top: 34px; bottom: 40px; }
  .tab + label { font-size: 9px; padding: 3px; }
  .text-message { font-size: 11px; padding: 4px 6px; }
  .smallCard { height: 17px; width: 10px; margin: -3px 2px -7px 2px; }
}
@media (max-width: 760px) {
  .tab__content { font-size: 12px; }
  .text-message { font-size: 13px; }
  .tab + label { font-size: 11px; padding: 5px 3px; }
}
</style>
