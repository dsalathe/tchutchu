<template>
  <div v-if="!connected" class="conn-banner" role="status"><span class="spinner"></span>Connection lost. Reconnecting…</div>
  <header class="site-header">
    <router-link to="/" class="brand" aria-label="TchuTchu home">
      <svg class="brand-mark" viewBox="0 0 48 32" aria-hidden="true">
        <rect x="2" y="8" width="30" height="16" rx="4" fill="#da291c"/>
        <rect x="30" y="4" width="14" height="20" rx="3" fill="#1d1b18"/>
        <rect x="33" y="8" width="8" height="6" rx="1.5" fill="#ffc94a"/>
        <rect x="7" y="12" width="7" height="6" rx="1.5" fill="#fffaf1"/>
        <rect x="18" y="12" width="7" height="6" rx="1.5" fill="#fffaf1"/>
        <circle cx="10" cy="27" r="3.4" fill="#1d1b18"/><circle cx="24" cy="27" r="3.4" fill="#1d1b18"/><circle cx="38" cy="27" r="3.4" fill="#1d1b18"/>
      </svg>
      <span class="brand-name">TchuTchu</span>
    </router-link>
    <nav class="nav-links">
      <router-link to="/">Play</router-link>
      <router-link to="/maps">Maps</router-link>
      <router-link to="/rules">How to play</router-link>
      <router-link to="/technical">Behind the scenes</router-link>
    </nav>
    <a class="hub-link" href="https://dsalathe.dev" title="David Salathé's other projects">dsalathe.dev <span aria-hidden="true">↗</span></a>
    <div class="nav-auth">
      <dsalathe-badge-long
        v-if="isAuthenticated && user"
        :user-id="user.id"
        :user-name="user.name || ''"
        :user-email="user.email || ''"
        :user-picture="user.picture || ''"
        :user-tier="userTier"
        current-app="tchutchu"
        :environment="isDev ? 'dev' : 'prod'"
      ></dsalathe-badge-long>
      <button v-else @click="login" class="btn btn-small login-btn">
        Sign in
      </button>
    </div>
  </header>
  <router-view
    :sendRequest="sendRequest"
    :inGame="inGame"
    :messages="messages"
    :ownId="ownId"
    :player1Name="player1Name"
    :player2Name="player2Name"
    :player1Picture="player1Picture"
    :player2Picture="player2Picture"
    :ticketsCount="ticketsCount"
    :currentPlayerId="currentPlayerId"
    :lastPlayerId="lastPlayerId"
    :faceUpCards="faceUpCards"
    :deckSize="deckSize"
    :discardSize="discardSize"
    :ticketsCountP1="ticketsCountP1"
    :cardsCountP1="cardsCountP1"
    :routesP1="routesP1"
    :ticketsCountP2="ticketsCountP2"
    :cardsCountP2="cardsCountP2"
    :routesP2="routesP2"
    :ownTickets="ownTickets"
    :ownCards="ownCards"
    :ownRoutes="ownRoutes"
    :setupState="setupState"
    :setupGameName="setupGameName"
    :possibleTickets="possibleTickets"
    :onTicketsChosen="onTicketsChosen"
    :additionalCardsOptions="additionalCardsOptions"
    :onCardsForTunnelChosen="onCardsForTunnelChosen"
    :updatedStateCount="updatedState"
    :isGameOver="isGameOver"
    :generatedMap="generatedMap"
    :winnerId="winnerId"
    :summary="summary"
    :spectating="spectating"
    :hint="hint"
    :askHint="askHint"
    @dismiss-hint="hint = null" />
  <footer class="site-footer">
    <span>TchuTchu is a non-profit, open-source railway board game, first built as a learning project on the EPFL CS-108 <em>tCHu</em> course material.</span>
    <span>Map data © <a href="https://www.openstreetmap.org/copyright">OpenStreetMap contributors</a> and <a href="https://www.wikidata.org">Wikidata</a> · <a href="https://github.com/dsalathe/tchutchu">Source on GitHub</a> · Part of <a href="https://dsalathe.dev">dsalathe.dev</a></span>
  </footer>
  <Debug
  v-if="isDev"
  :connected="connected"
  :connect="connect"
  :disconnect="disconnect"
  :sendRequest="sendRequest"
  :messages="messages"
  />
</template>

<script>

import Stomp from 'webstomp-client'
import JSConfetti from 'js-confetti'
import { mapGetters, mapActions } from 'vuex'
import { logout } from '@/services/keycloak'

import Debug from '@/components/DebugPanel.vue'

export default {
  name: 'App',
  components: {
    Debug
  },
  computed: {
    ...mapGetters('auth', ['isAuthenticated', 'user', 'userName', 'userPicture', 'userTier', 'isPremium']),
    authInitialized () {
      return this.$store.getters['auth/isInitialized']
    },
    isDev () {
      return process.env.NODE_ENV === 'development'
    }
  },
  data () {
    return {
      stompClient: undefined,
      messages: this.retrieve('messages', [{ messageId: 'CHAT', data: 'V0VMQ09NRQ== V2VsY29tZSB0byBUY2h1VGNodSEgSWYgeW91IGV4cGVyaWVuY2UgYW55IGNvbm5lY3Rpb24gaXNzdWVzLCB0cnkgdG8gcmVsb2FkIHRoZSBwYWdlLg==' }]),
      metaAction: '',
      playAction: 'NOTHING',
      dataMsg: '',
      connected: true,
      retries: 0,
      attempt: 0,
      leaving: false,
      userId: this.retrieve('userId', ''),
      // GAME STATE DATA
      inGame: this.retrieve('inGame', false),
      ownId: this.retrieve('ownId', -1),
      player1Name: this.retrieve('player1Name', 'Player 1'),
      player2Name: this.retrieve('player2Name', 'Player 2'),
      player1Picture: this.retrieve('player1Picture', ''),
      player2Picture: this.retrieve('player2Picture', ''),
      ticketsCount: this.retrieve('ticketsCount', 0),
      currentPlayerId: this.retrieve('currentPlayerId', -2),
      lastPlayerId: this.retrieve('lastPlayerId', undefined),
      faceUpCards: this.retrieve('faceUpCards', []),
      deckSize: this.retrieve('deckSize', 0),
      discardSize: this.retrieve('discardSize', 0),
      ticketsCountP1: this.retrieve('ticketsCountP1', 0),
      cardsCountP1: this.retrieve('cardsCountP1', 0),
      routesP1: this.retrieve('routesP1', []),
      ticketsCountP2: this.retrieve('ticketsCountP2', 0),
      cardsCountP2: this.retrieve('cardsCountP2', 0),
      routesP2: this.retrieve('routesP2', []),
      ownTickets: this.retrieve('ownTickets', []),
      ownCards: this.retrieve('ownCards', []),
      ownRoutes: this.retrieve('ownRoutes', []),
      // SETUP GAME DATA
      setupState: this.retrieve('setupState', ''),
      setupGameName: this.retrieve('setupGameName', ''),
      // Choosing initial or in-game tickets
      possibleTickets: this.retrieve('possibleTickets', []),
      // TUNNEL CLAIMING CARDS
      additionalCardsOptions: this.retrieve('additionalCardsOptions', []),
      // Generated board for this game (null = classic Swiss board)
      generatedMap: this.retrieve('generatedMap', null),
      // turn tracking
      updatedState: this.retrieve('updatedState', 0),
      isGameOver: this.retrieve('isGameOver', false),
      winnerId: this.retrieve('winnerId', null),
      // final scoreboard of both players, sent by the server just before the result
      summary: null,
      // true when watching two computers play (we sit behind player 1 and cannot move)
      spectating: this.retrieve('spectating', false),
      // advice asked from the server for the current position; cleared by the next state
      hint: null
    }
  },
  methods: {
    retrieve (key, defaultValue) {
      return JSON.parse(sessionStorage.getItem(key)) ?? defaultValue
    },
    persist (key, value) {
      sessionStorage.setItem(key, JSON.stringify(value))
      return value
    },
    addMessage (msg) {
      this.messages.push(msg)
      this.persist('messages', this.messages.slice(-50))
      // sessionStorage.setItem('messages', JSON.stringify(this.messages))
    },
    connect () {
      // Use native WebSocket instead of SockJS to avoid deprecated unload event warnings
      const wsProtocol = window.location.protocol === 'https:' ? 'wss:' : 'ws:'
      const wsUrl = this.isDev
        ? 'ws://localhost:8081/game-ws'
        : `${wsProtocol}//${window.location.host}/game-ws`
      const socket = new WebSocket(wsUrl)
      // heartbeats keep proxies from closing a quiet socket while somebody thinks about a move
      const client = Stomp.over(socket, { protocols: ['v12.stomp'], heartbeat: { outgoing: 20000, incoming: 10000 } })
      this.stompClient = client
      const attempt = ++this.attempt
      client.connect({}, frame => {
        this.connected = true
        this.retries = 0
        console.log('Connected: ' + frame)
        this.stompClient.subscribe('/topic/tchu-events', notification => {
          this.addMessage(JSON.parse(notification.body))
        }, { id: 'topic' })
        this.stompClient.subscribe('/user/queue/tchu-events', notification => {
          const msg = JSON.parse(notification.body)
          if (msg.messageId === 'SUMMARY') {
            try { this.summary = JSON.parse(msg.data) } catch (e) { this.summary = null }
            return
          }
          if (msg.messageId === 'SPECTATE') {
            this.spectating = this.persist('spectating', true)
            return
          }
          if (msg.messageId === 'HINT') {
            try { this.hint = JSON.parse(msg.data) } catch (e) { this.hint = null }
            return
          }
          if (msg.messageId === 'MAP') {
            this.generatedMap = this.persist('generatedMap', msg.data ? JSON.parse(msg.data) : null)
            return
          }
          this.addMessage(msg)
          if (msg.messageId === 'INIT_PLAYERS') {
            this.unsubscribeGeneral()
            this.inGame = this.persist('inGame', true)
            const [ownIdStr, encodedInfos] = msg.data.split(' ')
            this.ownId = this.persist('ownId', parseInt(ownIdStr))
            const [player1Info64, player2Info64] = encodedInfos.split(',')
            // Parse "name|picture" format from each player info
            const player1Info = decodeURIComponent(escape(atob(player1Info64)))
            const player2Info = decodeURIComponent(escape(atob(player2Info64)))
            const [player1Name, player1Picture = ''] = player1Info.split('|')
            const [player2Name, player2Picture = ''] = player2Info.split('|')
            this.player1Name = this.persist('player1Name', player1Name)
            this.player2Name = this.persist('player2Name', player2Name)
            this.player1Picture = this.persist('player1Picture', player1Picture)
            this.player2Picture = this.persist('player2Picture', player2Picture)
          } else if (msg.messageId === 'UPDATE_STATE') {
            this.hint = null
            this.updatedState = this.persist('updatedState', this.updatedState + 1)
            const [publicGS, ownState] = msg.data.split(' ')
            const [ticketsCountStr, publicCardState, currentPlayerIdStr, publicPS1, publicPS2, lastPlayerStr] = publicGS.split(':')
            this.ticketsCount = this.persist('ticketsCount', parseInt(ticketsCountStr))
            this.currentPlayerId = this.persist('currentPlayerId', parseInt(currentPlayerIdStr))
            if (lastPlayerStr !== '') {
              this.lastPlayerId = this.persist('lastPlayerId', parseInt(lastPlayerStr))
            }
            const [faceUpCards, deckSizeStr, discardSizeStr] = publicCardState.split(';')
            const faceUpCardsSplitted = faceUpCards.split(',')
            if (faceUpCards !== '' && faceUpCardsSplitted.length > 0) {
              this.faceUpCards = this.persist('faceUpCards', faceUpCardsSplitted.map(e => parseInt(e)))
            }
            this.deckSize = this.persist('deckSize', parseInt(deckSizeStr))
            this.discardSize = this.persist('discardSize', parseInt(discardSizeStr))
            const [ticketsCountP1Str, cardsCountP1Str, routesP1] = publicPS1.split(';')
            this.ticketsCountP1 = this.persist('ticketsCountP1', parseInt(ticketsCountP1Str))
            this.cardsCountP1 = this.persist('cardsCountP1', parseInt(cardsCountP1Str))
            const routesP1Splitted = this.persist('routesP1Splitted', routesP1.split(','))
            if (routesP1 !== '' && routesP1Splitted.length > 0) {
              this.routesP1 = this.persist('routesP1', routesP1Splitted.map(e => parseInt(e)))
            }
            const [ticketsCountP2Str, cardsCountP2Str, routesP2] = publicPS2.split(';')
            this.ticketsCountP2 = this.persist('ticketsCountP2', parseInt(ticketsCountP2Str))
            this.cardsCountP2 = this.persist('cardsCountP2', parseInt(cardsCountP2Str))
            const routesP2Splitted = routesP2.split(',')
            if (routesP2 !== '' && routesP2Splitted.length > 0) {
              this.routesP2 = this.persist('routesP2', routesP2Splitted.map(e => parseInt(e)))
            }
            const [ownTickets, ownCards, ownRoutes] = ownState.split(';')
            this.ownTickets = ownTickets === '' ? this.ownTickets : this.persist('ownTickets', ownTickets.split(',').map(e => parseInt(e)))
            this.ownCards = ownCards === '' ? this.ownCards : this.persist('ownCards', ownCards.split(',').map(e => parseInt(e)))
            this.ownRoutes = ownRoutes === '' ? this.ownRoutes : this.persist('ownRoutes', ownRoutes.split(',').map(e => parseInt(e)))
          } else if (msg.messageId === 'USER_ID') {
            this.userId = this.persist('userId', msg.data)
          } else if (msg.messageId === 'GAME_ID') {
            const [state, gameName] = msg.data.split(' ')
            this.setupState = this.persist('setupState', state)
            this.setupGameName = this.persist('setupGameName', gameName)
          } else if (msg.messageId === 'SET_INITIAL_TICKETS' || msg.messageId === 'CHOOSE_TICKETS') {
            this.possibleTickets = this.persist('possibleTickets', msg.data.split(',').map(e => parseInt(e)))
          } else if (msg.messageId === 'CHOOSE_ADDITIONAL_CARDS') {
            this.additionalCardsOptions = this.persist('additionalCardsOptions', msg.data.split(';').map(l => l.split(',').map(e => parseInt(e))))
          } else if (msg.messageId === 'CONGRATULATE') {
            this.isGameOver = true
            this.winnerId = msg.data === '' ? -1 : parseInt(msg.data)
            sessionStorage.clear()
            if (this.winnerId === this.ownId && !this.spectating) {
              const confetti = new JSConfetti()
              ;[0, 150, 300, 1800, 3600].forEach(t => setTimeout(() => confetti.addConfetti(), t))
            }
          } else if (msg.messageId === 'RECONNECT') {
            sessionStorage.clear()
            location.reload()
          }
        })
        if (this.userId !== '') {
          this.sendRequest('RECONNECT', 'NOTHING', '')
          this.unsubscribeGeneral()
        }
      }, () => this.onConnectionLost(attempt))
    },
    /** The socket dropped (network change, proxy timeout, a deploy): try again, the server resends the game state. */
    onConnectionLost (attempt) {
      if (attempt !== this.attempt || this.leaving) return
      this.connected = false
      const wait = Math.min(8000, 500 * 2 ** this.retries++)
      setTimeout(() => { if (attempt === this.attempt && !this.connected) this.connect() }, wait)
    },
    disconnect () {
      if (this.stompClient !== undefined) {
        this.stompClient.disconnect()
      }
      this.leaving = true
      this.connected = false
      console.log('Disconnected')
    },
    sendRequest (metaAction, playAction, data) {
      const userId = this.userId
      if (!this.stompClient || !this.stompClient.connected) return // the reconnect resends the state; the move can be made again then
      this.stompClient.send('/app/tchu',
        JSON.stringify({ metaAction, playAction, data, userId }), {})
    },
    askHint () {
      this.sendRequest('HINT', 'NOTHING', '')
    },
    unsubscribeGeneral () {
      this.stompClient.unsubscribe('topic')
      console.log('Topic was unsubscribed')
    },
    onTicketsChosen (tickets) {
      const playAction = this.possibleTickets.length === 5 ? 'INITIAL_TICKETS_CHOSEN' : 'ADDITIONAL_TICKETS_CHOSEN'
      this.possibleTickets = this.persist('possibleTickets', [])
      this.sendRequest('PLAY', playAction, tickets + '')
    },
    onCardsForTunnelChosen (cards) {
      this.additionalCardsOptions = this.persist('additionalCardsOptions', [])
      this.sendRequest('PLAY', 'ADDITIONAL_CARDS_CHOSEN', cards)
    },
    ...mapActions('auth', ['initAuth']),
    login () {
      this.$store.dispatch('auth/login')
    },
    handleLogout () {
      logout()
    },
    loadBadgeScript () {
      if (!document.querySelector('script[src*="static.dsalathe.dev"]')) {
        const script = document.createElement('script')
        script.src = 'https://static.dsalathe.dev/banner/components.js'
        script.defer = true
        document.head.appendChild(script)
      }
    }
  },
  mounted () {
    console.log('Mounted!')
    this.connect()
    console.log('Subscribing to websockets topics and queues...')

    // Initialize Keycloak auth silently (check-sso)
    this.initAuth()

    // Load shared badge component script
    this.loadBadgeScript()

    // Listen for logout events from shared component
    document.addEventListener('logout', () => {
      this.handleLogout()
    })

    // Listen for Single Logout (SLO) events from Keycloak
    // This fires when user logs out from another app in the realm
    window.addEventListener('keycloak-logout', () => {
      console.log('SLO detected: user logged out from another app')
      this.$store.commit('auth/SET_USER', null)
      // Optionally reload to reflect the logged-out state
      // location.reload()
    })
  }
}

</script>

<style>
body {
  overscroll-behavior: contain;
}
#app {
  margin: 0 auto;
  max-width: 1720px;
  min-height: 100vh;
  display: flex;
  flex-direction: column;
}

#app > * {
  box-sizing: border-box;
  width: 100%;
}

.site-header {
  display: flex;
  align-items: center;
  gap: 24px;
  padding: 14px 28px;
}

.brand {
  display: inline-flex;
  align-items: center;
  gap: 10px;
  text-decoration: none;
  color: var(--ink);
}
.brand:hover { color: var(--ink); }
.brand-mark { width: 44px; height: 30px; transition: transform .3s ease; }
.brand:hover .brand-mark { transform: translateX(4px); }
.brand-name {
  font-family: var(--font-display);
  font-weight: 800;
  font-size: 24px;
  letter-spacing: -0.03em;
}

.nav-links {
  flex: 1;
  display: flex;
  justify-content: center;
  gap: 4px;
}
.nav-links a {
  font-family: var(--font-display);
  font-weight: 700;
  font-size: 15px;
  color: var(--ink-2);
  text-decoration: none;
  padding: 7px 14px;
  border-radius: 999px;
  transition: background-color .15s ease, color .15s ease;
}
.nav-links a:hover { background: var(--paper-2); color: var(--ink); }
.nav-links a.router-link-exact-active {
  background: var(--ink);
  color: var(--paper);
}

.hub-link {
  font-family: var(--font-mono);
  font-size: 12px;
  letter-spacing: .04em;
  color: var(--muted);
  text-decoration: none;
  white-space: nowrap;
}
.hub-link:hover { color: var(--signal-dark); }

.nav-auth {
  display: flex;
  align-items: center;
}

.site-footer {
  margin-top: auto;
  padding: 28px 28px 22px;
  display: flex;
  flex-wrap: wrap;
  justify-content: space-between;
  gap: 8px 24px;
  font-size: 13px;
  color: var(--muted);
  border-top: 1px dashed var(--line);
}
.site-footer a { color: var(--ink-2); }

@media (max-width: 1200px) {
  #main-content {
    display: none;
  }
  .site-footer {
    display: none;
  }
  .site-header { padding: 6px 12px; gap: 10px; }
  .brand-name { font-size: 18px; }
  .nav-links a { padding: 4px 8px; font-size: 13px; }
}
@media (max-width: 760px) {
  .site-header { flex-wrap: wrap; row-gap: 6px; padding: 8px 10px 4px; }
  .hub-link { margin-left: auto; font-size: 11px; }
  .nav-auth { margin-left: 0; }
  .nav-links { order: 3; flex-basis: 100%; justify-content: flex-start; overflow-x: auto; scrollbar-width: none; }
  .nav-links a { white-space: nowrap; padding: 5px 10px; }
}
</style>
