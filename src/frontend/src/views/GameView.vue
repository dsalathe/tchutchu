<template>
  <div v-if="!inGame" class="lobby-layout">
    <div id="game-setup">
      <GameSetup :sendSetupGame="sendSetupGame" :state="setupState" :chosenGameName="setupGameName" :canPlayBot="canPlayBot" />
    </div>
    <aside class="lounge">
      <p class="eyebrow">Station lounge</p>
      <div id="chat"><Chat :displayedMessages="displayedMessages" :sendChatMessage="sendChatMessage" :isInGame="inGame" /></div>
    </aside>
  </div>
  <div v-else :class="{game: true, otherturn: isOtherTurn, ownturn: !isOtherTurn}">
    <div class="top">
      <div class="top-left">
        <div id="stats">
          <StateInfo :player1="player1" :player2="player2" :ownId="ownId" :currentPlayerId="currentPlayerId" :isGameOver="isGameOver" />
        </div>
        <div id="chat"><Chat :displayedMessages="displayedMessages" :sendChatMessage="sendChatMessage" :isInGame="inGame" /></div>
      </div>
      <div id="board">
        <Board :displayedTickets="displayedTickets" :onTicketsSelected="onTicketsChosen" :dataMap="dataMap"
        :isDisabled="isDisabled" :cards="ownCardsColor" :seizeRoute="seizeRoute" :isDrawing="isFirstCardDrawn"
        :takenRoutesP1="routesP1" :takenRoutesP2="routesP2" :tunnelAdditonalCards="additionalCardsOptions" :seizeTunnel="seizeTunnel"
        :wagons="ownWagons" :tickets="ownTickets" />
      </div>
      <div id="deck"><Deck :cards="faceUpCardsColor" :deckTicketsSize="ticketsCount"
        :deckCardsSize="deckSize" :deckDiscardSize="discardSize" :isDisabled="isDisabled"
        :drawFirst="drawFirstCard" :drawSecond="drawSecondCard" :drawTickets="drawTickets" /></div>
    </div>
    <div class="bottom">
      <div id="player-state"><PlayerState :tickets="ownDisplayedTickets" :cards="ownCardsColor" /></div>
    </div>
  </div>
</template>

<script>

import Chat from '@/components/Chat.vue'
import Board from '@/components/BoardGame.vue'
import StateInfo from '@/components/StateInfo.vue'
import GameSetup from '@/components/GameSetup.vue'
import Deck from '@/components/DeckHandler.vue'
import PlayerState from '@/components/PlayerState.vue'
import chMap from '@/chMap.json'
import { toDataMap } from '@/maps/gameMap'

export default {
  name: 'GameView',
  components: {
    Chat,
    Board,
    StateInfo,
    GameSetup,
    Deck,
    PlayerState
  },
  data () {
    return {
      metaAction: '',
      playAction: 'NOTHING',
      dataMsg: '',
      isFirstCardDrawn: false
    }
  },
  computed: {
    dataMap () {
      return this.generatedMap ? toDataMap(this.generatedMap) : chMap
    },
    displayedMessages () {
      return this.messages.filter(m => m.messageId === 'CHAT' || m.messageId === 'RECEIVE_INFO')
        .map(m => m.messageId === 'CHAT' ? this.buildChatMessage(m) : this.buildInfoMessage(m))
    },
    player1 () {
      return {
        name: this.player1Name,
        picture: this.player1Picture,
        tickets: this.ticketsCountP1,
        cards: this.cardsCountP1,
        wagons: this.player1Wagons,
        points: this.player1Points
      }
    },
    player2 () {
      return {
        name: this.player2Name,
        picture: this.player2Picture,
        tickets: this.ticketsCountP2,
        cards: this.cardsCountP2,
        wagons: this.player2Wagons,
        points: this.player2Points
      }
    },
    player1Wagons () {
      return 40 - this.routesP1.map(index => this.dataMap.routes[index].length).reduce((a, b) => a + b, 0)
    },
    player2Wagons () {
      return 40 - this.routesP2.map(index => this.dataMap.routes[index].length).reduce((a, b) => a + b, 0)
    },
    ownWagons () {
      return this.ownId === 0 ? this.player1Wagons : this.player2Wagons
    },
    player1Points () {
      return this.routesP1.map(index => this.routePoint(this.dataMap.routes[index].length)).reduce((a, b) => a + b, 0)
    },
    player2Points () {
      return this.routesP2.map(index => this.routePoint(this.dataMap.routes[index].length)).reduce((a, b) => a + b, 0)
    },
    faceUpCardsColor () {
      return this.faceUpCards.map(i => this.toCardColor(i))
    },
    ownCardsColor () {
      return this.ownCards.map(this.toCardColor)
    },
    isDisabled () {
      return this.possibleTickets.length || this.ownId !== this.currentPlayerId || this.updatedStateCount < 3 || this.isGameOver
    },
    isOtherTurn () {
      return this.ownId !== this.currentPlayerId
    },
    ownDisplayedTickets () {
      return this.ownTickets.map(t => ({ id: t, display: this.displayTicket(t) }))
    },
    displayedTickets () {
      return this.possibleTickets.map(t => ({ id: t, display: this.displayTicket(t) }))
    }
  },
  methods: {
    // Helper to strip picture URL from "name|pictureUrl" format
    stripPictureFromName (name) {
      const pipeIndex = name.indexOf('|')
      return pipeIndex >= 0 ? name.substring(0, pipeIndex) : name
    },
    buildChatMessage ({ data }) {
      const [author, content] = data.split(' ')
      const decodedAuthor = decodeURIComponent(escape(atob(author)))
      return { style: 'chatMsg', author: this.stripPictureFromName(decodedAuthor), content: decodeURIComponent(escape(atob(content))) }
    },
    buildInfoMessage ({ data }) {
      const decodedContent = decodeURIComponent(escape(atob(data)))
      // Strip any picture URLs from player names in game info messages
      const cleanContent = decodedContent.replace(/\|https?:\/\/[^\s]+/g, '')
      return { style: 'infoMsg', author: '[GAME]', content: cleanContent }
    },
    sendChatMessage (msg) {
      this.sendRequest('CHAT', 'NOTHING', btoa(unescape(encodeURIComponent(msg))))
    },
    sendSetupGame (setupMode, msg) {
      this.sendRequest(setupMode, 'NOTHING', msg)
    },
    toCardColor (index) {
      return ['BLACK', 'VIOLET', 'BLUE', 'GREEN', 'YELLOW', 'ORANGE', 'RED', 'WHITE', 'LOCOMOTIVE'][index]
    },
    drawFirstCard (index) {
      this.isFirstCardDrawn = true
      this.sendRequest('PLAY', 'PLAY_TURN', 'FIRST_CARD ' + index)
    },
    drawSecondCard (index) {
      this.isFirstCardDrawn = false
      this.sendRequest('PLAY', 'DRAW_SECOND', index)
    },
    drawTickets () {
      this.sendRequest('PLAY', 'PLAY_TURN', 'ASK_MORE_TICKETS')
    },
    displayTicket (ticket) {
      const ticketData = this.dataMap.tickets[ticket]
      if (ticketData.to.length > 1) {
        return ticketData.from[0].name + ' - {' + ticketData.to.slice(0, ticketData.points.length).map((to, i) => to.name + ' (' + ticketData.points[i] + ')').join(', ') + '}'
      }
      return ticketData.from[0].name + ' - ' + ticketData.to[0].name + ' (' + ticketData.points[0] + ')'
    },
    seizeRoute (index, arrayCards) {
      this.sendRequest('PLAY', 'PLAY_TURN', 'CLAIMING_ROUTE ' + index + ' ' + arrayCards.join(','))
    },
    seizeTunnel (item) {
      this.onCardsForTunnelChosen(item.join(','))
    },
    routePoint (length) {
      return [0, 1, 2, 4, 7, 10, 15][length]
    }
  },
  props: ['sendRequest', 'inGame', 'messages', 'ownId', 'player1Name', 'player2Name', 'player1Picture', 'player2Picture', 'ticketsCount', 'currentPlayerId', 'lastPlayerId', 'faceUpCards',
    'deckSize', 'discardSize', 'ticketsCountP1', 'cardsCountP1', 'routesP1', 'ticketsCountP2', 'cardsCountP2', 'routesP2', 'ownTickets', 'ownCards',
    'ownRoutes', 'setupState', 'setupGameName', 'possibleTickets', 'onTicketsChosen', 'additionalCardsOptions', 'onCardsForTunnelChosen', 'updatedStateCount',
    'isGameOver', 'generatedMap', 'canPlayBot']
}
</script>

<style scoped>

.lobby-layout {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 340px;
  gap: 20px;
  padding: 0 28px;
  align-items: start;
}
.lounge {
  position: sticky;
  top: 12px;
  padding-top: 32px;
}
.lounge .eyebrow { margin: 0 0 8px; }
.lounge #chat { height: min(560px, 70vh); }

.game {
  display: flex;
  flex-direction: column;
  width: 100%;
  box-sizing: border-box;
  padding: 0 14px 10px;
  gap: 10px;
}

.top {
  flex: 1 0 300px;
  display: flex;
  gap: 12px;
}

.top-left {
  flex: 3 0 150px;
  max-width: 24%;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.bottom {
  flex: 0 0 110px;
  width: 100%;
  display: flex;
}

#stats {
  flex-grow: 0;
}

#chat {
  flex-grow: 1;
  height: min(580px, calc(42vw - 150px));
}

#board {
  border-radius: var(--radius);
  overflow: hidden;
  border: 2px solid var(--ink);
  box-shadow: 4px 4px 0 var(--ink);
  transition: box-shadow .3s ease;
  align-self: flex-start;
}
.ownturn #board {
  box-shadow: 4px 4px 0 var(--signal), 0 0 0 4px rgba(218, 41, 28, .18);
}

#deck {
  flex: 1 0 50px;
}

#player-state {
  width: 100%;
}

@media (max-width: 1200px) {
  .lobby-layout { grid-template-columns: 1fr; padding: 0 8px; }
  .lounge { display: none; }
  .game { padding: 0 4px 4px; gap: 4px; }
  .top { gap: 4px; }
}

@media screen and (orientation:portrait) {
  .top-left {
    max-width: 70%;
  }
  #board {
    opacity: 0.3;
  }

  .game .top-left::after {
    position: absolute;
    top: 15%;
    font-weight: bold;
    border: 2px solid var(--ink);
    border-radius: 8px;
    padding: 8px;
    background: var(--card);
    text-align: center;
    color: var(--signal);
    content: "Turn your phone sideways to play";
  }
}

</style>
