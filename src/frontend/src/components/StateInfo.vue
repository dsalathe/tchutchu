<template>
  <div class="main-state-info">
    <div v-for="(player, i) in players" :key="i" class="player-section" :class="['p' + (i + 1), { playing: isPlaying(i), me: ownId === i }]">
      <div class="player-header">
        <span v-if="shouldShowAvatar(i)" class="avatar-wrapper" :class="getAvatarBorderClass(i)">
          <img :src="getAvatarUrl(i)" :alt="player.name" class="player-avatar" @error="handleImageError($event, i)" />
        </span>
        <span v-else :id="'dotp'+ (i+1)" class="dot">{{ initial(player.name) }}</span>
        <span class="player-name">
          <strong>{{ limit(player.name, 24) }}</strong>
          <small>{{ spectating ? 'computer' : ownId === i ? 'you' : 'rival' }}<template v-if="isPlaying(i)"> · playing</template></small>
        </span>
      </div>
      <dl class="figures">
        <div><dt>pts</dt><dd>{{ player.points }}</dd></div>
        <div><dt>wagons</dt><dd>{{ player.wagons }}</dd></div>
        <div><dt>cards</dt><dd>{{ player.cards }}</dd></div>
        <div><dt>tickets</dt><dd>{{ player.tickets }}</dd></div>
      </dl>
      <!-- plain text for tests and screen readers -->
      <span class="sr-only">{{ player.name }} - {{ player.tickets }} tickets - {{ player.cards }} cards - {{ player.wagons }} wagons - {{ player.points }} points</span>
    </div>
  </div>
</template>

<script>
import { mapGetters } from 'vuex'

export default {
  name: 'StateInfo',
  props: ['player1', 'player2', 'ownId', 'currentPlayerId', 'isGameOver', 'spectating'],
  computed: {
    ...mapGetters('auth', ['isAuthenticated', 'user', 'userPicture']),
    players () {
      return [this.player1, this.player2]
    }
  },
  methods: {
    isPlaying (i) {
      return !this.isGameOver && this.currentPlayerId === i
    },
    initial (name) {
      return (name || '?').trim().charAt(0).toUpperCase()
    },
    limit (text, maxChars) {
      return text.length <= maxChars ? text : text.substring(0, maxChars - 1) + '…'
    },
    shouldShowAvatar (playerIndex) {
      // Show avatar if the player has a picture (received from server)
      // or if this is the current authenticated user
      const player = this.players[playerIndex]
      return player.picture || (this.isAuthenticated && this.ownId === playerIndex)
    },
    getAvatarUrl (playerIndex) {
      const player = this.players[playerIndex]
      // First priority: use player's picture received from server
      if (player.picture) {
        return player.picture
      }
      // Second priority: if this is the authenticated user, use their Keycloak picture
      if (this.isAuthenticated && this.ownId === playerIndex && this.userPicture) {
        return this.userPicture
      }
      // Fallback to Dicebear avatar using player name as seed
      const seed = this.user?.id || player?.name || 'default'
      return `https://api.dicebear.com/7.x/avataaars/svg?seed=${encodeURIComponent(seed)}`
    },
    getAvatarBorderClass (playerIndex) {
      return playerIndex === 0 ? 'avatar-border-red' : 'avatar-border-blue'
    },
    handleImageError (event, playerIndex) {
      // Fallback to Dicebear if image fails to load
      const seed = this.user?.id || this.players[playerIndex]?.name || 'default'
      event.target.src = `https://api.dicebear.com/7.x/avataaars/svg?seed=${encodeURIComponent(seed)}`
    }
  }
}

</script>

<style scoped>
.main-state-info {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 8px;
}

.player-section {
  position: relative;
  background: var(--card);
  border: 2px solid var(--ink);
  border-radius: var(--radius);
  padding: 10px 10px 8px;
  overflow: hidden;
  transition: transform .2s ease, box-shadow .2s ease;
}
.player-section::before {
  content: '';
  position: absolute;
  inset: 0 0 auto 0;
  height: 6px;
  background: var(--pc);
}
.p1 { --pc: var(--p1); }
.p2 { --pc: var(--p2); }
.player-section.playing {
  box-shadow: 3px 3px 0 var(--pc);
  transform: translate(-1px, -1px);
}
.player-section.playing .player-name small { color: var(--signal); font-weight: 600; }

.player-header {
  display: flex;
  align-items: center;
  gap: 8px;
  margin: 2px 0 8px;
}
.player-name { display: flex; flex-direction: column; line-height: 1.15; min-width: 0; }
.player-name strong { font-family: var(--font-display); font-size: min(1.15vw, 18px); white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.player-name small { font-family: var(--font-mono); font-size: 11px; color: var(--muted); text-transform: uppercase; letter-spacing: .08em; }

.figures {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 2px;
  margin: 0;
  background: var(--board);
  border-radius: 6px;
  padding: 5px 4px;
}
.figures div { text-align: center; }
.figures dt { font-family: var(--font-mono); font-size: 9px; letter-spacing: .08em; text-transform: uppercase; color: #9fa9a8; }
.figures dd { margin: 0; font-family: var(--font-mono); font-weight: 600; font-size: min(1.2vw, 18px); color: var(--amber); }

.avatar-wrapper {
  display: inline-flex;
  flex: none;
  width: 30px;
  height: 30px;
  border-radius: 50%;
  overflow: hidden;
  border: 3px solid var(--pc);
}

.player-avatar {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.dot {
  flex: none;
  display: grid;
  place-items: center;
  width: 30px;
  height: 30px;
  border-radius: 50%;
  background: var(--pc);
  color: #fff;
  font-family: var(--font-display);
  font-weight: 800;
  font-size: 15px;
  border: 2px solid var(--ink);
}

.sr-only {
  position: absolute;
  width: 1px;
  height: 1px;
  overflow: hidden;
  clip: rect(0 0 0 0);
  white-space: nowrap;
}

@media (max-width: 1200px) {
  .player-section { padding: 6px 4px 4px; }
  .figures dd { font-size: 12px; }
  .figures dt { font-size: 7px; }
  .dot, .avatar-wrapper { width: 20px; height: 20px; font-size: 11px; }
}
@media (max-width: 760px) {
  .player-name strong { font-size: 14px; }
  .player-name small { font-size: 9px; }
  .figures dt { font-size: 8px; letter-spacing: .02em; }
  .figures dd { font-size: 15px; }
}
</style>
