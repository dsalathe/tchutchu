<template>
  <div class="rules">
    <header class="intro">
      <p class="eyebrow">How to play · 5 minute read</p>
      <h1>Connect towns. Finish tickets.<br/>Have the most points when the wagons run out.</h1>
      <p class="lede">
        TchuTchu is a two-player railway game. Each player has <strong>40 wagons</strong> and secret <strong>tickets</strong>
        that ask them to link two towns. You claim routes with matching wagon cards, and every route scores points.
        Already know route-building train games? Jump to <a href="#surprises">the rules that may surprise you</a>.
      </p>
    </header>

    <section>
      <h2><span class="num">1</span>Setup</h2>
      <p>Each player is offered 5 tickets and keeps at least 3. The first player is chosen at random.
        Five wagon cards lie face up next to the board; the rest form the deck.</p>
    </section>

    <section>
      <h2><span class="num">2</span>On your turn, do one thing</h2>
      <div class="choices">
        <div class="choice panel">
          <h3>Draw 2 cards</h3>
          <p>Take face-up cards or blind cards from the deck, in any mix. A face-up card is replaced right away.</p>
          <div class="cards"><Card color="BLUE"/><Card color="RED"/></div>
        </div>
        <div class="choice panel">
          <h3>Claim a route</h3>
          <p>Pay one card of the route's color per segment, then place your wagons on it and score it at once.</p>
          <div class="cards"><Card color="GREEN"/><Card color="GREEN"/><Card color="GREEN"/></div>
        </div>
        <div class="choice panel">
          <h3>Draw tickets</h3>
          <p>Look at 3 new tickets and keep at least 1. More tickets mean more points, or more penalties.</p>
          <div class="tickets-mini board"><span>Bern → Lugano</span><strong>12</strong></div>
        </div>
      </div>
    </section>

    <section>
      <h2><span class="num">3</span>Cards and routes</h2>
      <p>There are eight wagon colors
        <span class="inline-cards"><Card v-for="c in colors" :key="c" :color="c" class="smallCard"/></span>
        and one special card, the locomotive <Card color="LOCOMOTIVE" class="smallCard"/>.</p>
      <ul>
        <li><strong>Colored routes</strong> need cards of exactly that color.</li>
        <li><strong>Gray routes</strong> take any color, as long as all cards are the same color.</li>
        <li><strong>Tunnels</strong> have a dashed border. You may add locomotives to pay for them. After you pay, 3 cards
          are revealed from the deck: for each one that matches your color, or is a locomotive, you must pay one more card.
          If you can't or don't want to, you get your cards back and your turn ends.</li>
      </ul>
    </section>

    <section>
      <h2><span class="num">4</span>Scoring</h2>
      <div class="scoring">
        <table class="points board">
          <thead><tr><th>Route length</th><th>Points</th></tr></thead>
          <tbody>
            <tr v-for="(p, len) in points" :key="len">
              <td><span class="seg" v-for="k in len + 1" :key="k"></span></td>
              <td><strong>{{ p }}</strong></td>
            </tr>
          </tbody>
        </table>
        <div>
          <h3>Tickets</h3>
          <p>At the end, each ticket whose towns you connected with your own routes adds its points. Each unfinished ticket
            subtracts them. On the classic board, some tickets name a country instead of a town: you score the best
            connection you made, or lose the smallest value if you made none.</p>
          <h3>Longest route</h3>
          <p>The player with the longest continuous line of routes gets <strong>10 bonus points</strong>. The line may pass
            through a town more than once, but uses each route only once.</p>
        </div>
      </div>
    </section>

    <section>
      <h2><span class="num">5</span>The last turn</h2>
      <p>When a player has 2 wagons or fewer left, every player plays one final turn. Then tickets and the longest route
        are counted and the highest score wins.</p>
    </section>

    <section id="surprises" class="surprises panel">
      <h2>Rules that may surprise you</h2>
      <ul>
        <li>You may take a face-up locomotive <Card color="LOCOMOTIVE" class="smallCard"/> and still draw a second card.</li>
        <li>Locomotives can only be spent on tunnels.</li>
        <li>More than two locomotives can stay among the five face-up cards.</li>
        <li>Both routes of a double route can be used in a two-player game, even by the same player.</li>
      </ul>
    </section>

    <section>
      <h2>Playing on a generated map</h2>
      <p>Maps from the <router-link to="/maps">map generator</router-link> follow the same rules. Tickets always link
        two towns and are worth the length of their shortest route. Every town appears on at least one ticket.</p>
    </section>
  </div>
</template>

<script>
import Card from '@/components/GameCard.vue'

export default {
  components: { Card },
  data () {
    return {
      colors: ['BLACK', 'VIOLET', 'BLUE', 'GREEN', 'YELLOW', 'ORANGE', 'RED', 'WHITE'],
      points: [1, 2, 4, 7, 10, 15]
    }
  }
}
</script>

<style scoped>
.rules {
  max-width: 920px;
  margin: 0 auto;
  padding: 16px 28px 40px;
}
.intro h1 { font-size: clamp(30px, 3.4vw, 46px); margin: 8px 0 14px; }
.lede { font-size: 17px; color: var(--ink-2); max-width: 760px; }

section { margin-top: 38px; }
h2 { display: flex; align-items: center; gap: 12px; font-size: 26px; margin: 0 0 12px; }
.num {
  display: inline-grid;
  place-items: center;
  width: 34px;
  height: 34px;
  border-radius: 50%;
  background: var(--signal);
  color: #fff;
  font-size: 17px;
}
h3 { font-size: 18px; margin: 0 0 6px; }
p, li { font-size: 16px; color: var(--ink-2); }
li { margin: 6px 0; }

.choices { display: grid; grid-template-columns: repeat(3, 1fr); gap: 16px; }
.choice { padding: 16px; display: flex; flex-direction: column; }
.choice p { font-size: 14px; flex: 1; }
.cards { display: flex; gap: 2px; }
.cards :deep(.game-card) { height: 60px; width: 40px; }
.tickets-mini { display: flex; justify-content: space-between; padding: 8px 12px; }

.inline-cards { white-space: nowrap; }
.smallCard { height: 28px; width: 19px; margin: 0 2px; }

.scoring { display: grid; grid-template-columns: 260px 1fr; gap: 28px; align-items: start; }
.points { border-collapse: separate; border-spacing: 0; width: 100%; padding: 8px 14px; }
.points th { text-align: left; font-weight: 400; font-size: 11px; letter-spacing: .12em; text-transform: uppercase; color: #9fa9a8; padding: 4px 0 8px; }
.points th:last-child, .points td:last-child { text-align: right; }
.points td { padding: 5px 0; border-top: 1px dashed rgba(255, 255, 255, .1); }
.seg { display: inline-block; width: 18px; height: 9px; margin-right: 3px; border-radius: 2px; background: var(--amber); }

.surprises { padding: 18px 22px; background: var(--card); }
.surprises h2 { font-size: 22px; }

@media (max-width: 800px) {
  .choices, .scoring { grid-template-columns: 1fr; }
}
</style>
