<template>
  <div v-if="!inGame" class="lobby-layout">
    <div id="game-setup">
      <GameSetup :sendSetupGame="sendSetupGame" :state="setupState" :chosenGameName="setupGameName" :canPlayBot="true" />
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
          <StateInfo :player1="player1" :player2="player2" :ownId="ownId" :currentPlayerId="currentPlayerId" :isGameOver="isGameOver" :spectating="spectating" />
          <div v-if="canGiveUp" class="give-up" :class="{ asking: confirmGiveUp }">
            <template v-if="confirmGiveUp">
              <span>Give up? {{ rivalName }} wins.</span>
              <button type="button" class="btn btn-small" @click="confirmGiveUp = false">Keep playing</button>
              <button type="button" class="btn btn-small btn-danger" @click="giveUp">Give up</button>
            </template>
            <button v-else type="button" class="give-up-link" @click="confirmGiveUp = true" title="End the game now; your rival wins">Give up</button>
          </div>
        </div>
        <div id="chat"><Chat :displayedMessages="displayedMessages" :sendChatMessage="sendChatMessage" :isInGame="inGame" /></div>
      </div>
      <div id="board">
        <Board :displayedTickets="displayedTickets" :onTicketsSelected="onTicketsChosen" :dataMap="dataMap"
        :isDisabled="isDisabled" :cards="ownCardsColor" :seizeRoute="seizeRoute" :isDrawing="isFirstCardDrawn"
        :takenRoutesP1="routesP1" :takenRoutesP2="routesP2" :tunnelAdditonalCards="additionalCardsOptions" :seizeTunnel="seizeTunnel"
        :wagons="ownWagons" :tickets="ownTickets" :freshRoute="freshRoute" :glowRoutes="glowRoutes"
        :hintRoute="hint ? hint.route : -1" :planRoutes="hint ? hint.plan : []" :focusTicket="focusTicket" />
        <button v-if="hint && !isGameOver" class="hint-toast" type="button" @click="$emit('dismiss-hint')" title="Click to hide">
          <span class="hint-label">Conductor</span>{{ hint.text }}
        </button>
      </div>
      <div id="deck"><Deck :cards="faceUpCardsColor" :deckTicketsSize="ticketsCount"
        :deckCardsSize="deckSize" :deckDiscardSize="discardSize" :isDisabled="isDisabled"
        :drawFirst="drawFirstCard" :drawSecond="drawSecondCard" :drawTickets="drawTickets" :hintSlot="hint ? hint.slot : -2" /></div>
    </div>
    <div class="bottom">
      <div id="player-state"><PlayerState :tickets="ownDisplayedTickets" :cards="ownCardsColor" :focused="focusTicket" @focus-ticket="focusTicket = $event"
        :canHint="!spectating && !isGameOver && updatedStateCount >= 3" @hint="askHint" :owner="spectating ? spectatedName : ''" /></div>
    </div>
    <div v-if="isGameOver && !dismissed" class="game-over" role="dialog" aria-modal="true" aria-labelledby="go-title">
      <div class="game-over-card panel">
        <p class="eyebrow">Terminus</p>
        <h2 id="go-title">{{ resultTitle }}</h2>
        <p class="go-line" v-if="resultLine">{{ resultLine }}</p>
        <template v-if="scoreboard">
          <table class="go-score board">
            <thead><tr><th></th><th v-for="c in scoreboard.columns" :key="c.id" :class="'p' + (c.id + 1)">{{ c.name }}</th></tr></thead>
            <tbody>
              <tr><th>Routes</th><td v-for="c in scoreboard.columns" :key="c.id">{{ c.routePoints }}</td></tr>
              <tr><th>Tickets</th><td v-for="c in scoreboard.columns" :key="c.id">{{ signed(c.ticketPoints) }} <small>{{ c.done }}/{{ c.tickets.length }}</small></td></tr>
              <tr><th>Longest trail</th><td v-for="c in scoreboard.columns" :key="c.id">{{ c.bonus ? '+' + c.bonus : '–' }} <small>{{ c.trailLength }} long</small></td></tr>
              <tr class="total"><th>Total</th><td v-for="c in scoreboard.columns" :key="c.id">{{ c.total }}</td></tr>
            </tbody>
          </table>
          <ScoreTimeline v-if="timeline.length > 2" :samples="timeline" class="go-timeline" />
          <div class="go-tabs" role="tablist">
            <button v-for="c in scoreboard.columns" :key="c.id" role="tab" :aria-selected="ticketTab === c.id"
                    :class="{ active: ticketTab === c.id }" @click="ticketTab = c.id">{{ c.id === ownId && !spectating ? 'Your tickets' : c.name + '\'s tickets' }}</button>
          </div>
          <ul class="go-tickets">
            <li v-for="(t, i) in scoreboard.columns.find(c => c.id === ticketTab).tickets" :key="i" :class="{ done: t.points > 0 }">
              <span class="mark" aria-hidden="true">{{ t.points > 0 ? '✓' : '✗' }}</span>
              <span class="what">{{ t.label }}</span>
              <span class="pts">{{ signed(t.points) }}</span>
            </li>
          </ul>
        </template>
        <template v-else>
          <dl class="go-figures board">
            <div><dt>Route points</dt><dd>{{ ownId === 0 ? player1Points : player2Points }}</dd></div>
            <div><dt>Tickets done</dt><dd>{{ ticketsDone }} / {{ ownTickets.length }}</dd></div>
            <div><dt>Wagons left</dt><dd>{{ ownWagons }}</dd></div>
          </dl>
          <ul class="go-tickets" v-if="ticketResults.length">
            <li v-for="t in ticketResults" :key="t.id" :class="{ done: t.done }">
              <span class="mark" aria-hidden="true">{{ t.done ? '✓' : '✗' }}</span>
              <span class="what">{{ t.label }}</span>
              <span class="pts">{{ t.points > 0 ? '+' : '' }}{{ t.points }}</span>
            </li>
          </ul>
        </template>
        <div class="go-actions">
          <button class="btn" @click="dismissed = true">See the board</button>
          <button class="btn" :class="{ 'btn-primary': !canRematch }" @click="playAgain">{{ canRematch ? 'Lobby' : 'Play again' }}</button>
          <button v-if="canRematch" class="btn btn-primary" @click="rematch">Rematch</button>
        </div>
      </div>
    </div>
    <div v-if="spectating && !isGameOver" class="final-bar board" role="status">
      <span><span class="dot-live"></span> Watching · you see {{ spectatedName }}'s hand and tickets</span>
      <button class="btn btn-small" @click="playAgain">Leave</button>
    </div>
    <div v-if="isGameOver && dismissed" class="final-bar board" role="status">
      <span v-if="scoreboard">Final <strong>{{ scoreboard.columns[0].total }}</strong> – <strong>{{ scoreboard.columns[1].total }}</strong> · longest trails are lit</span>
      <span v-else>Game over</span>
      <button class="btn btn-small" @click="dismissed = false">Result</button>
      <button class="btn btn-small btn-primary" @click="playAgain">Play again</button>
    </div>
  </div>
</template>

<script>

import Chat from '@/components/Chat.vue'
import { record, lastSetup } from '@/travelLog'
import Board from '@/components/BoardGame.vue'
import StateInfo from '@/components/StateInfo.vue'
import GameSetup from '@/components/GameSetup.vue'
import Deck from '@/components/DeckHandler.vue'
import PlayerState from '@/components/PlayerState.vue'
import ScoreTimeline from '@/components/ScoreTimeline.vue'
import chMap from '@/chMap.json'
import { toDataMap } from '@/maps/gameMap'

export default {
  name: 'GameView',
  emits: ['dismiss-hint'],
  components: {
    Chat,
    Board,
    StateInfo,
    GameSetup,
    Deck,
    PlayerState,
    ScoreTimeline
  },
  data () {
    return {
      metaAction: '',
      playAction: 'NOTHING',
      dataMsg: '',
      isFirstCardDrawn: false,
      dismissed: false,
      confirmGiveUp: false,
      freshRoute: -1,
      freshTimer: null,
      ticketTab: 0,
      focusTicket: null,
      // route points of both players after each turn, for the chart on the result card
      timeline: JSON.parse(sessionStorage.getItem('timeline') || '[]')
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
      return this.spectating || this.possibleTickets.length || this.ownId !== this.currentPlayerId || this.updatedStateCount < 3 || this.isGameOver
    },
    /** Both players' final figures, own column first; null until the server sent the summary. */
    scoreboard () {
      if (!this.summary || !this.summary.players || this.summary.players.length < 2) return null
      const names = [this.player1Name, this.player2Name].map(n => this.stripPictureFromName(n))
      const columns = this.summary.players.map((p, id) => ({
        ...p, id, name: id === this.ownId && !this.spectating ? 'You' : names[id], done: p.tickets.filter(t => t.points > 0).length
      }))
      return { columns: this.ownId === 1 ? [columns[1], columns[0]] : columns }
    },
    /** Once the result card is closed, the longest trail of each player is lit on the board. */
    glowRoutes () {
      if (!this.isGameOver || !this.dismissed || !this.summary) return []
      return this.summary.players.flatMap(p => p.trail || [])
    },
    canRematch () {
      const setup = lastSetup()
      return !this.spectating && !!setup && setup.mode === 'PLAY_BOT'
    },
    spectatedName () {
      return this.stripPictureFromName(this.ownId === 1 ? this.player2Name : this.player1Name)
    },
    /** Who gave up, or -1: then the result card says so instead of comparing scores. */
    forfeitId () {
      return this.summary && Number.isInteger(this.summary.forfeit) ? this.summary.forfeit : -1
    },
    canGiveUp () {
      return this.inGame && !this.spectating && !this.isGameOver
    },
    rivalName () {
      return this.stripPictureFromName(this.ownId === 0 ? this.player2Name : this.player1Name)
    },
    resultTitle () {
      if (this.forfeitId >= 0 && !this.spectating) return this.forfeitId === this.ownId ? 'You gave up' : `${this.rivalName} gave up`
      if (this.winnerId === null || this.winnerId === undefined || this.winnerId < 0) return 'It\'s a draw!'
      return this.winnerId === this.ownId && !this.spectating ? 'You won!' : `${this.stripPictureFromName(this.winnerId === 0 ? this.player1Name : this.player2Name)} wins`
    },
    resultLine () {
      const infos = this.messages.filter(m => m.messageId === 'RECEIVE_INFO').map(m => this.buildInfoMessage(m).content)
      return infos.slice(-1)[0] || ''
    },
    yourTurnTitle () {
      return this.inGame && !this.spectating && !this.isGameOver && !this.isOtherTurn && this.updatedStateCount >= 3
    },
    isOtherTurn () {
      return this.ownId !== this.currentPlayerId
    },
    ownRouteIndices () {
      return this.ownId === 0 ? this.routesP1 : this.routesP2
    },
    /** Union-find over the stations joined by my own routes. */
    ownComponents () {
      const parent = {}
      const find = x => { while (parent[x] !== undefined && parent[x] !== x) x = parent[x]; return x }
      this.ownRouteIndices.forEach(i => {
        const r = this.dataMap.routes[i]
        if (r.from === undefined) return
        const a = find(r.from)
        const b = find(r.to)
        parent[a] = a
        if (a !== b) parent[b] = a
      })
      return find
    },
    ownDisplayedTickets () {
      return this.ownTickets.map(t => ({ id: t, display: this.displayTicket(t), done: this.isTicketDone(t) }))
    },
    /** Own tickets with what they scored: the best connected destination, or minus the cheapest one. */
    ticketResults () {
      const find = this.ownComponents
      return this.ownTickets.map(id => {
        const t = this.dataMap.tickets[id]
        const dests = t.to.slice(0, t.points.length).map((to, i) => ({ to, pts: t.points[i] }))
        const reached = dests.filter(d => t.from.some(f => find(f.id) === find(d.to.id)))
        const done = reached.length > 0
        const best = done ? reached.reduce((a, b) => (b.pts > a.pts ? b : a)) : null
        const label = t.from[0].name + ' → ' + (done ? best.to.name : dests.length > 1 ? dests.map(d => d.to.name).join(' / ') : dests[0].to.name)
        return { id, done, label, points: done ? best.pts : -Math.min(...dests.map(d => d.pts)) }
      }).sort((a, b) => b.points - a.points)
    },
    ticketsDone () {
      return this.ownDisplayedTickets.filter(t => t.done).length
    },
    displayedTickets () {
      return this.possibleTickets.map(t => ({ id: t, display: this.displayTicket(t) }))
    }
  },
  watch: {
    routesP1 (now, before) { this.markFresh(now, before) },
    routesP2 (now, before) { this.markFresh(now, before) },
    currentPlayerId () { this.sampleTimeline() },
    isGameOver (over) { if (over) { this.sampleTimeline(); this.ticketTab = this.ownId; this.logJourney() } },
    summary () { this.logJourney() },
    yourTurnTitle: { immediate: true, handler (mine) { document.title = mine ? '● Your turn · TchuTchu' : 'TchuTchu' } }
  },
  beforeUnmount () {
    document.title = 'TchuTchu'
    clearTimeout(this.freshTimer)
  },
  methods: {
    /** Flashes the route just claimed, so a move made while you looked away doesn't go unnoticed. */
    markFresh (now, before) {
      const added = (now || []).filter(i => !(before || []).includes(i))
      if (!added.length) return
      this.freshRoute = added[added.length - 1]
      clearTimeout(this.freshTimer)
      this.freshTimer = setTimeout(() => { this.freshRoute = -1 }, 4500)
    },
    sampleTimeline () {
      if (!this.inGame) return
      this.timeline.push([this.player1Points, this.player2Points])
      if (!this.isGameOver) sessionStorage.setItem('timeline', JSON.stringify(this.timeline))
    },
    signed (n) {
      return (n > 0 ? '+' : n < 0 ? '−' : '') + Math.abs(n)
    },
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
    isTicketDone (ticket) {
      const t = this.dataMap.tickets[ticket]
      const find = this.ownComponents
      return t.from.some(f => t.to.some(to => find(f.id) === find(to.id)))
    },
    giveUp () {
      this.confirmGiveUp = false
      this.sendRequest('FORFEIT', 'NOTHING', '')
    },
    playAgain () {
      sessionStorage.clear()
      window.location.href = '/'
    },
    rematch () {
      sessionStorage.clear()
      sessionStorage.setItem('rematch', '1')
      window.location.href = '/'
    },
    /** Writes the finished game into the travel log of this browser, once. */
    logJourney () {
      if (!this.isGameOver || !this.scoreboard || this.spectating || sessionStorage.getItem('logged')) return
      sessionStorage.setItem('logged', '1')
      const [me, rival] = this.scoreboard.columns
      const setup = lastSetup()
      record({
        at: Date.now(),
        board: this.generatedMap ? this.generatedMap.title.split(',')[0] : 'Switzerland',
        opponent: this.stripPictureFromName(this.ownId === 0 ? this.player2Name : this.player1Name),
        level: setup && setup.mode === 'PLAY_BOT' ? setup.botLevel : null,
        mine: me.total,
        theirs: rival.total,
        won: this.winnerId === this.ownId,
        draw: this.winnerId === null || this.winnerId === undefined || this.winnerId < 0,
        done: me.done,
        tickets: me.tickets.length,
        trail: me.trailLength
      })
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
    'isGameOver', 'generatedMap', 'winnerId', 'summary', 'hint', 'askHint', 'spectating']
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

.game-over {
  position: fixed;
  inset: 0;
  z-index: 2000;
  display: grid;
  place-items: center;
  background: rgba(29, 27, 24, .45);
  backdrop-filter: blur(2px);
  animation: fade .3s ease-out;
}
@keyframes fade { from { opacity: 0; } to { opacity: 1; } }
.game-over-card {
  width: min(560px, 94vw);
  max-height: 94vh;
  overflow-y: auto;
  box-sizing: border-box;
  padding: 22px 28px;
  text-align: left;
  animation: drop .45s cubic-bezier(.2, 1.4, .4, 1);
}
@keyframes drop { from { transform: translateY(-30px) scale(.96); opacity: 0; } to { transform: none; opacity: 1; } }
.game-over-card h2 { font-size: 42px; margin: 4px 0 8px; }
.go-line { color: var(--ink-2); margin: 0 0 16px; }
.go-figures { display: grid; grid-template-columns: repeat(3, 1fr); gap: 6px; padding: 12px; margin: 0 0 20px; }
.go-figures div { text-align: center; }
.go-figures dt { font-size: 10px; letter-spacing: .12em; text-transform: uppercase; color: #9fa9a8; }
.go-figures dd { margin: 4px 0 0; font-size: 24px; font-weight: 600; color: var(--amber); }
.go-actions { display: flex; justify-content: flex-end; gap: 12px; }
.go-score { width: 100%; border-collapse: collapse; margin: 0 0 14px; overflow: hidden; }
.go-score th, .go-score td { padding: 7px 12px; text-align: right; font-weight: 400; }
.go-score tbody th { text-align: left; color: #9fa9a8; font-size: 11px; letter-spacing: .12em; text-transform: uppercase; }
.go-score thead th { font-size: 12px; letter-spacing: .06em; padding-top: 10px; }
.go-score thead th.p1 { color: var(--p1); }
.go-score thead th.p2 { color: var(--p2); }
.go-score td { font-size: 16px; color: #e9e4d8; }
.go-score td small { color: #9fa9a8; font-size: 11px; margin-left: 4px; }
.go-score tr.total td { font-size: 24px; font-weight: 600; color: var(--amber); }
.go-score tr.total th, .go-score tr.total td { border-top: 1px dashed rgba(255, 255, 255, .18); padding-bottom: 10px; }
.go-timeline { margin: 0 0 14px; }
.go-tabs { display: flex; gap: 6px; margin: 0 0 14px; }
.go-tabs button { font: inherit; font-size: 12px; font-family: var(--font-mono); letter-spacing: .06em; text-transform: uppercase; padding: 4px 10px;
  border: 1.5px solid var(--line); border-radius: 999px; background: transparent; color: var(--ink-2); cursor: pointer; }
.go-tabs button.active { background: var(--ink); border-color: var(--ink); color: var(--paper); }
.dot-live { display: inline-block; width: 8px; height: 8px; margin-right: 6px; border-radius: 50%; background: var(--signal); animation: live 1.2s ease-in-out infinite; }
@keyframes live { 50% { opacity: .25; } }
.final-bar { position: fixed; right: 16px; bottom: 16px; z-index: 1500; display: flex; align-items: center; gap: 10px; padding: 10px 14px; }
.go-tickets { list-style: none; margin: -8px 0 18px; padding: 0; max-height: 150px; overflow-y: auto; font-family: var(--font-mono); font-size: 13px; }
.go-tickets li { display: grid; grid-template-columns: 1.4em 1fr auto; gap: 6px; padding: 5px 2px; border-bottom: 1px dashed var(--line); }
.go-tickets .mark { color: var(--signal); font-weight: 600; }
.go-tickets .pts { color: var(--signal); font-weight: 600; }
.go-tickets li.done .mark, .go-tickets li.done .pts { color: #2e7d32; }

#player-state {
  width: 100%;
}
.give-up { display: flex; flex-wrap: wrap; align-items: center; justify-content: flex-end; gap: 6px; margin-top: 4px; font-size: 13px; }
.give-up.asking { justify-content: flex-start; padding: 8px 10px; border: 1.5px dashed var(--signal); border-radius: var(--radius); background: #fff3ef; }
.give-up.asking span { flex-basis: 100%; color: var(--ink); font-weight: 600; }
.give-up-link { font: inherit; font-size: 12px; color: var(--muted); background: none; border: 0; padding: 2px 4px; cursor: pointer; text-decoration: underline dotted; text-underline-offset: 3px; }
.give-up-link:hover { color: var(--signal); }
.btn-danger { background: var(--signal); border-color: var(--signal); color: #fff; }
.btn-danger:hover { background: var(--signal-dark); border-color: var(--signal-dark); color: #fff; }
#board { position: relative; }
.hint-toast {
  position: absolute;
  left: 12px;
  bottom: 12px;
  z-index: 20;
  max-width: min(440px, calc(100% - 24px));
  padding: 9px 14px;
  text-align: left;
  font: inherit;
  font-size: 14px;
  line-height: 1.35;
  color: var(--ink);
  background: #fff6d8;
  border: 2px solid var(--ink);
  border-radius: var(--radius);
  box-shadow: 3px 3px 0 var(--amber);
  cursor: pointer;
  animation: drop .3s ease-out;
}
.hint-label { display: block; font-family: var(--font-mono); font-size: 10px; letter-spacing: .14em; text-transform: uppercase; color: var(--signal-dark); }

@media (max-width: 1200px) {
  .lobby-layout { grid-template-columns: minmax(0, 1fr); padding: 0 8px; }
  .lounge { display: none; }
  .game { padding: 0 4px 4px; gap: 4px; }
  .top { gap: 4px; }
  .hint-toast { font-size: 11px; padding: 5px 8px; left: 6px; bottom: 6px; }
}

@media (max-width: 760px) {
  .lobby-layout { padding: 0 4px; }
  .game { padding: 0 6px 12px; gap: 10px; }
  .top, .top-left { display: contents; }
  #stats { order: 1; }
  #board { order: 2; align-self: stretch; box-shadow: 3px 3px 0 var(--ink); }
  .ownturn #board { box-shadow: 3px 3px 0 var(--signal), 0 0 0 3px rgba(218, 41, 28, .18); }
  #deck { order: 3; flex: none; }
  .bottom { order: 4; flex: none; }
  .hint-toast { position: static; display: block; box-sizing: border-box; width: calc(100% - 12px); max-width: none; margin: 6px; font-size: 13px; box-shadow: none; animation: none; }
  #chat { order: 5; flex: none; height: 240px; }
  .game-over-card { padding: 20px; }
  .game-over-card h2 { font-size: 32px; }
  .go-figures dd { font-size: 20px; }
  .go-score th, .go-score td { padding: 5px 8px; }
  .go-score tr.total td { font-size: 20px; }
  .final-bar { left: 8px; right: 8px; bottom: 8px; flex-wrap: wrap; }
}
</style>
