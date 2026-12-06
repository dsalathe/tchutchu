package ch.coachdave.tchutchu.ai

import ch.coachdave.tchutchu.SortedBag
import ch.coachdave.tchutchu.game.*
import ch.coachdave.tchutchu.game.UserAction.*

import scala.jdk.CollectionConverters.*

/**
 * Decides what a computer player does, from the public state plus its own hand and tickets.
 * It plans the cheapest unclaimed paths for its open tickets, claims routes on those paths,
 * draws the colors those routes need, and takes more tickets once its tickets are done.
 */
/** How hard the computer plays. Relaxed keeps fewer tickets, never asks for more, and plays a bit loosely. */
enum BotLevel:
  case Relaxed, Sharp

object BotLevel:
  def parse(s: String): BotLevel = values.find(_.toString.equalsIgnoreCase(s.trim)).getOrElse(Sharp)

class BotBrain(map: GameMap, level: BotLevel = BotLevel.Sharp, rnd: scala.util.Random = scala.util.Random()):
  private val relaxed = level == BotLevel.Relaxed

  /** A planned move, in the vocabulary of Game.updateGame (action + domain payload). */
  enum Move:
    case ChooseInitialTickets(kept: SortedBag[Ticket])
    case ChooseTickets(kept: SortedBag[Ticket])
    case DrawCard(slot: Int)
    case DrawSecond(slot: Int)
    case Claim(route: Route, cards: SortedBag[Card])
    case AskTickets
    case AdditionalCards(cards: SortedBag[Card])

  /** Extra path cost per card the hand still lacks for a route: a mild nudge in normal planning... */
  private val MissingCardCost = 0.3
  /** ...and a strong one once the hand is big, to find a detour it can pay for now. */
  private val DetourCost = 3.0
  /** Hand sizes from which the bot detours, then claims routes next to its network, then claims anything. */
  private val HandPressure = 18
  private val HandPanic = HandPressure + 6

  private val stationCount = map.stations.map(_.id).maxOption.getOrElse(0) + 1

  /** What this player sees: own state, routes owned by the rival, and the public card state. */
  case class View(own: PlayerState, rivalRoutes: Set[Route], rivalCars: Int, faceUp: List[Card], deckSize: Int, discards: Int, ticketsLeft: Int):
    val ownRoutes: Set[Route] = own.routes.toSet
    val claimed: Set[Route] = ownRoutes ++ rivalRoutes
    def endgame: Boolean = own.carCount <= 7 || rivalCars <= 5

  def view(gs: PublicGameState, ownId: PlayerId, own: PlayerState): View =
    val rival = gs.playerState(ownId.next).get
    View(own, rival.routes.toSet, rival.carCount, gs.cardState.faceUpCards, gs.cardState.deckSize, gs.cardState.discardsSize, gs.ticketsCount)

  // ---------- paths ----------

  private def partition(routes: Iterable[Route]): StationPartition =
    val b = new StationPartition.Builder(stationCount)
    routes.foreach(r => b.connect(r.station1, r.station2))
    b.build

  def isDone(ticket: Ticket, ownRoutes: Set[Route]): Boolean =
    val p = partition(ownRoutes)
    ticket.trips.exists(t => p.connected(t.from, t.to))

  /** Cheapest path between two stations: own routes are free, rival routes are blocked. Returns the unclaimed routes on it. */
  def cheapestPath(from: Station, to: Station, ownRoutes: Set[Route], claimed: Set[Route], extra: Route => Double = _ => 0.0): Option[(Double, List[Route])] =
    val dist = Array.fill(stationCount)(Double.PositiveInfinity)
    val via = Array.fill[Option[Route]](stationCount)(None)
    val done = Array.fill(stationCount)(false)
    dist(from.id) = 0
    var continue = true
    while continue do
      var u = -1
      for i <- 0 until stationCount if !done(i) && dist(i) < Double.PositiveInfinity && (u == -1 || dist(i) < dist(u)) do u = i
      if u == -1 || u == to.id then continue = false
      else
        done(u) = true
        for r <- map.routes if r.station1.id == u || r.station2.id == u do
          val v = if r.station1.id == u then r.station2.id else r.station1.id
          val cost =
            if ownRoutes.contains(r) then 0.0
            else if claimed.contains(r) then Double.PositiveInfinity
            else r.length + (if r.level == Route.Level.UNDERGROUND then 0.6 else 0.0) + extra(r)
          if dist(u) + cost < dist(v) then
            dist(v) = dist(u) + cost
            via(v) = Some(r)
    if dist(to.id).isInfinite then None
    else
      var path = List.empty[Route]
      var at = to.id
      while at != from.id do
        val r = via(at).get
        if !ownRoutes.contains(r) then path = r :: path
        at = if r.station1.id == at then r.station2.id else r.station1.id
      Some((dist(to.id), path))

  /** Best trip of a ticket to aim for: highest points per remaining car. */
  private def ticketPlan(ticket: Ticket, v: View, extra: Route => Double = _ => 0.0): Option[(Int, List[Route])] =
    ticket.trips.flatMap(t => cheapestPath(t.from, t.to, v.ownRoutes, v.claimed, extra).map(p => (t.points, p)))
      .sortBy { case (pts, (cost, _)) => -(pts / (cost + 1.0)) }
      .headOption.map { case (pts, (_, routes)) => (pts, routes) }

  /** The unclaimed routes this player would build for one open ticket, or None if the ticket is done or blocked. */
  def planFor(ticket: Ticket, v: View): Option[List[Route]] =
    if isDone(ticket, v.ownRoutes) then None
    else ticketPlan(ticket, v, r => MissingCardCost * missing(r, v)).map(_._2)

  /** Cards still missing to claim a route with the current hand (best color for gray routes). */
  def missing(r: Route, v: View): Int =
    val locos = if r.level == Route.Level.UNDERGROUND then v.own.cards.countOf(Card.LOCOMOTIVE) else 0
    val colors = r.color.map(List(_)).getOrElse(Color.ALL)
    colors.map(c => math.max(0, r.length - v.own.cards.countOf(Card.of(c)) - locos)).min

  /**
   * Unclaimed routes on the planned paths of all open tickets. Routes the hand can't pay for yet
   * cost a little more, so the bot goes around a color it lacks instead of waiting for it.
   */
  def plan(v: View, missingCost: Double = MissingCardCost): List[Route] =
    val extra = (r: Route) => missingCost * missing(r, v)
    v.own.tickets.toList.asScala.toList
      .filterNot(isDone(_, v.ownRoutes))
      .flatMap(t => ticketPlan(t, v, extra).map(_._2).getOrElse(Nil))
      .distinct

  // ---------- tickets ----------

  /** Keeps the subset of tickets (at least `min`) with the best expected value given the cars left. */
  def chooseTickets(options: List[Ticket], min: Int, v: View): SortedBag[Ticket] =
    val budget = math.max(0, v.own.carCount - 2)
    val already = plan(v).map(_.length).sum
    val candidates = (if relaxed then options.combinations(min).toList else (min to options.size).flatMap(options.combinations).toList)
    def score(subset: List[Ticket]): Double =
      val plans = subset.map(t => t -> (if isDone(t, v.ownRoutes) then Some((t.trips.map(_.points).max, Nil)) else ticketPlan(t, v)))
      val reachable = plans.collect { case (t, Some((pts, routes))) => (pts, routes) }
      val unreachable = plans.collect { case (t, None) => t.trips.map(_.points).min }.sum
      val routes = reachable.flatMap(_._2).distinct
      val cars = routes.map(_.length).sum + already
      val points = reachable.map(_._1).sum + routes.map(_.claimPoints).sum * 0.3
      val overload = math.max(0.0, cars - 0.8 * budget)
      points - 2.2 * overload - 2 * unreachable
    // relaxed: any small hand of tickets will do
    val best = if relaxed then candidates(rnd.nextInt(candidates.size)) else candidates.maxBy(score)
    SortedBag.of(best.asJava)

  // ---------- turns ----------

  def decideTurn(v: View): Move =
    val target = plan(v)
    val openTickets = v.own.tickets.toList.asScala.count(t => !isDone(t, v.ownRoutes))
    def claimable(rs: Iterable[Route]) = rs.filter(r => !v.claimed.contains(r) && v.own.canClaimRoute(r))
    val canDraw = v.deckSize + v.discards >= 2

    val onPlan = claimable(target).toList
    // a relaxed player sometimes keeps collecting instead of building straight away
    val dawdles = relaxed && canDraw && v.own.cards.size < 12 && rnd.nextDouble() < 0.45
    if onPlan.nonEmpty && !dawdles then
      // relaxed builds the easy short hops first and leaves the high-scoring long lines for later
      val r = if relaxed then onPlan.minBy(_.length) else onPlan.maxBy(r => (r.length, r.level == Route.Level.OVERGROUND))
      return Move.Claim(r, cheapestCards(r, v, target))

    val anywhere = claimable(map.routes).toList
    if !relaxed && v.endgame && anywhere.nonEmpty then
      val r = anywhere.filter(_.length <= v.own.carCount).maxBy(r => (r.length, r.level == Route.Level.OVERGROUND))
      return Move.Claim(r, cheapestCards(r, v, target))

    // Don't sit on a big hand: cards only score once they are on the board.
    val hand = v.own.cards.size
    if hand >= HandPressure then
      // Replan around the colors the hand lacks, and build what it can pay for now.
      val detour = claimable(plan(v, DetourCost)).toList
      if detour.nonEmpty then
        val r = detour.maxBy(r => (r.length, r.level == Route.Level.OVERGROUND))
        return Move.Claim(r, cheapestCards(r, v, target))
    if hand >= HandPanic && anywhere.nonEmpty then
      val planStations = (target ++ v.ownRoutes).flatMap(r => List(r.station1.id, r.station2.id)).toSet
      def useful(r: Route) = planStations.contains(r.station1.id) || planStations.contains(r.station2.id)
      val pool = anywhere.filter(r => r.length <= v.own.carCount && (useful(r) || hand >= HandPanic + 4))
      if pool.nonEmpty then
        val r = pool.maxBy(r => (useful(r), r.length, r.level == Route.Level.OVERGROUND))
        return Move.Claim(r, cheapestCards(r, v, target))

    if !relaxed && openTickets == 0 && v.ticketsLeft >= 3 && v.own.carCount >= 14 then return Move.AskTickets

    if openTickets == 0 || target.isEmpty then
      // Nothing to build toward: score long routes, keep cards flowing.
      val long = anywhere.filter(_.length >= 3)
      if long.nonEmpty then
        val r = if relaxed then long(rnd.nextInt(long.size)) else long.maxBy(_.length)
        return Move.Claim(r, cheapestCards(r, v, target))

    if canDraw then Move.DrawCard(pickCard(v, target, first = true))
    else if anywhere.nonEmpty then
      val r = anywhere.maxBy(_.length)
      Move.Claim(r, cheapestCards(r, v, target))
    else if v.ticketsLeft >= 3 then Move.AskTickets
    else Move.DrawCard(pickCard(v, target, first = true))

  def decideSecondCard(v: View): Move = Move.DrawSecond(pickCard(v, plan(v), first = false))

  /** Pays the extra tunnel cards when the route is part of the plan (or late in the game), otherwise gives up. */
  def decideAdditional(options: List[SortedBag[Card]], route: Option[Route], v: View): Move =
    val wanted = route.exists(r => plan(v).contains(r)) || v.endgame || route.exists(_.length >= 4)
    if wanted && options.nonEmpty then Move.AdditionalCards(options.head) else Move.AdditionalCards(SortedBag.of())

  /** Colors still needed by planned routes, by car count, minus the cards in hand. */
  private def needs(v: View, target: List[Route]): Map[Color, Int] =
    val hand = Color.ALL.map(c => c -> v.own.cards.countOf(Card.of(c))).toMap
    val bestSpare = Color.ALL.maxBy(hand)
    val raw = target.groupMapReduce(_.color.getOrElse(bestSpare))(_.length)(_ + _)
    Color.ALL.map(c => c -> (raw.getOrElse(c, 0) - hand(c))).toMap

  private def pickCard(v: View, target: List[Route], first: Boolean): Int =
    val need = needs(v, target)
    val wantsLoco = target.exists(_.level == Route.Level.UNDERGROUND) || v.own.cards.countOf(Card.LOCOMOTIVE) == 0 && target.isEmpty
    val scored = v.faceUp.zipWithIndex.map { case (card, slot) =>
      val s = card.color match
        case Some(c) => need.getOrElse(c, 0).toDouble
        case None => if wantsLoco then 1.5 else -1.0
      (s, slot)
    }
    val (bestScore, bestSlot) = scored.maxBy(_._1)
    val deckAvailable = v.deckSize + v.discards >= (if first then 2 else 1)
    val blind = relaxed && deckAvailable && rnd.nextDouble() < 0.6
    if (bestScore >= 1 && !blind) || !deckAvailable then bestSlot else Constants.DECK_SLOT

  /** Cheapest way to pay: fewest locomotives, then the color least needed elsewhere. */
  private def cheapestCards(route: Route, v: View, target: List[Route]): SortedBag[Card] =
    val need = needs(v, target.filterNot(_ == route))
    v.own.possibleClaimCards(route).minBy { bag =>
      val locos = bag.countOf(Card.LOCOMOTIVE)
      val color = bag.toSet.asScala.flatMap(_.color).headOption
      (locos, color.map(c => need.getOrElse(c, 0)).getOrElse(0))
    }
