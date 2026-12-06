package ch.coachdave.tchutchu.sim

import ch.coachdave.tchutchu.ai.BotLevel
import ch.coachdave.tchutchu.game.{GameMap, PlayerId, Route, Ticket}
import ch.coachdave.tchutchu.mapgen.{MapService, RegionSourceUnavailableException}

/** Numbers from many simulated games of one pairing on one board. */
final case class Report(map: String, level1: BotLevel, level2: BotLevel, outcomes: List[Outcome], mapRoutes: List[Route], mapTickets: List[Ticket]):
  private val n = outcomes.size.max(1).toDouble
  private def seatsOf(id: PlayerId) = outcomes.map(_.seats(id))
  private def avg(xs: Iterable[Int]): Double = if xs.isEmpty then 0 else xs.sum / xs.size.toDouble

  def games: Int = outcomes.size
  def winRate(id: PlayerId): Double = outcomes.count(_.winner.contains(id)) / n
  def drawRate: Double = outcomes.count(_.winner.isEmpty) / n
  /** How often the player who moved first won, among decided games: 0.5 means going first is no advantage. */
  def firstPlayerWinRate: Double =
    val decided = outcomes.filter(_.winner.isDefined)
    if decided.isEmpty then 0.5 else decided.count(o => o.winner.contains(o.firstPlayer)) / decided.size.toDouble
  def avgTotal(id: PlayerId): Double = avg(seatsOf(id).map(_.total))
  def avgRoutePoints(id: PlayerId): Double = avg(seatsOf(id).map(_.routePoints))
  def avgTicketPoints(id: PlayerId): Double = avg(seatsOf(id).map(_.ticketPoints))
  def avgTicketsKept(id: PlayerId): Double = avg(seatsOf(id).map(_.ticketsKept))
  def ticketCompletion(id: PlayerId): Double =
    val all = seatsOf(id).flatMap(_.tickets)
    if all.isEmpty then 0 else all.count(_._2) / all.size.toDouble
  def avgMargin: Double = avg(outcomes.map(o => math.abs(o.seats(PlayerId.PLAYER_1).total - o.seats(PlayerId.PLAYER_2).total)))
  def avgTurns: Double = avg(outcomes.map(_.turns))
  def unfinished: Int = outcomes.count(!_.finished)
  def fallbacks: Int = outcomes.map(_.fallbacks).sum

  /** Share of games in which each route was claimed by anyone, least used first. */
  def routeUsage: List[(Route, Double)] =
    val counts = outcomes.flatMap(o => o.seats.values.flatMap(_.routes)).groupMapReduce(identity)(_ => 1)(_ + _)
    mapRoutes.map(r => r -> counts.getOrElse(r, 0) / n).sortBy(_._2)

  /** Per ticket: how often it was kept, and how often it was finished once kept. Hardest first. */
  def ticketStats: List[(Ticket, Int, Double)] =
    val kept = outcomes.flatMap(_.seats.values.flatMap(_.tickets)).groupBy(_._1)
    mapTickets.distinct.map { t =>
      val ks = kept.getOrElse(t, Nil)
      (t, ks.size, if ks.isEmpty then Double.NaN else ks.count(_._2) / ks.size.toDouble)
    }.sortBy(x => if x._3.isNaN then 2.0 else x._3)

  /**
   * One number for "is this pairing on this board a fair game": 100 when wins split evenly, going first
   * does not matter and most kept tickets get finished. Meant for comparing boards, not as an absolute truth.
   */
  def fairness: Int =
    val split = 1 - math.abs(winRate(PlayerId.PLAYER_1) - winRate(PlayerId.PLAYER_2))
    val first = 1 - 2 * math.abs(firstPlayerWinRate - 0.5)
    math.round(100 * (0.6 * split + 0.4 * first)).toInt

/**
 * Command-line balance check: plays bot-versus-bot games and prints win rates, scores and (optionally)
 * which routes and tickets are too strong, too weak or dead.
 *
 * {{{
 * make sim                                      # every board, sharp vs sharp, 40 games each
 * make sim ARGS="--map classic --games 200 --p1 sharp --p2 relaxed --routes --tickets"
 * }}}
 */
object Simulate:

  private val Usage =
    """Usage: make sim ARGS="[options]"
      |  --map <id|classic|all>   board: classic, a curated map id (see src/main/resources/maps/index.txt) or all (default)
      |  --games <n>              games per board (default 40)
      |  --p1 <level> --p2 <level>  relaxed | sharp | expert (default sharp vs sharp)
      |  --seed <n>               seed of the random generator (default 1); same seed, same games
      |  --routes                 list the least and most used routes
      |  --tickets                list the hardest and easiest tickets
      |  --csv                    print one CSV row per board instead of the table""".stripMargin

  def boards(spec: String): List[(String, GameMap)] =
    val curated = MapService(_ => throw RegionSourceUnavailableException("offline")).curated.map(m => m.id -> GameMap.from(m))
    val all = ("classic" -> GameMap.swiss) :: curated
    spec match
      case "all" => all
      case id => all.filter(_._1 == id) match
        case Nil => sys.error(s"Unknown board '$id'. Known: ${all.map(_._1).mkString(", ")}")
        case found => found

  def run(name: String, map: GameMap, level1: BotLevel, level2: BotLevel, games: Int): Report =
    Report(name, level1, level2, List.fill(games)(GameRunner.play(map, level1, level2)), map.routes, map.tickets)

  def main(args: Array[String]): Unit =
    def opt(name: String): Option[String] = args.indexOf(name) match
      case -1 => None
      case i => args.lift(i + 1)
    System.setOut(new java.io.PrintStream(new java.io.FileOutputStream(java.io.FileDescriptor.out), true, "UTF-8"))
    if args.contains("--help") || args.contains("-h") then { println(Usage); return }
    val games = opt("--games").map(_.toInt).getOrElse(40)
    val level1 = BotLevel.parse(opt("--p1").getOrElse("sharp"))
    val level2 = BotLevel.parse(opt("--p2").getOrElse("sharp"))
    scala.util.Random.setSeed(opt("--seed").map(_.toLong).getOrElse(1L))
    val reports = boards(opt("--map").getOrElse("all")).map { case (name, map) =>
      val started = System.nanoTime()
      val r = run(name, map, level1, level2, games)
      System.err.println(f"$name: $games games in ${(System.nanoTime() - started) / 1e9}%.1f s")
      r
    }
    if args.contains("--csv") then println(csv(reports)) else println(table(reports))
    if args.contains("--routes") then reports.foreach(r => println(routes(r)))
    if args.contains("--tickets") then reports.foreach(r => println(tickets(r)))

  private val P1 = PlayerId.PLAYER_1
  private val P2 = PlayerId.PLAYER_2
  private def pct(d: Double) = f"${100 * d}%.0f%%"

  def table(reports: List[Report]): String =
    val head = reports.headOption.map(r => s"${r.level1} (P1) vs ${r.level2} (P2), ${r.games} games per board").getOrElse("")
    val rows = reports.map { r =>
      List(r.map, pct(r.winRate(P1)), pct(r.winRate(P2)), pct(r.drawRate), pct(r.firstPlayerWinRate), f"${r.avgTotal(P1)}%.0f", f"${r.avgTotal(P2)}%.0f",
        f"${r.avgMargin}%.0f", f"${r.avgTicketsKept(P1)}%.1f", pct(r.ticketCompletion(P1)), f"${r.avgTicketsKept(P2)}%.1f", pct(r.ticketCompletion(P2)),
        f"${r.avgTurns}%.0f", r.fairness.toString, r.unfinished.toString, r.fallbacks.toString)
    }
    val header = List("board", "P1 wins", "P2 wins", "draws", "first wins", "P1 pts", "P2 pts", "margin", "P1 tickets", "P1 done", "P2 tickets", "P2 done", "turns", "fairness", "unfinished", "fallbacks")
    val widths = (header :: rows).transpose.map(_.map(_.length).max)
    def line(cells: List[String]) = cells.zip(widths).map { case (c, w) => c.padTo(w, ' ') }.mkString("| ", " | ", " |")
    (head :: line(header) :: widths.map("-" * _).mkString("|-", "-|-", "-|") :: rows.map(line)).mkString("\n")

  def csv(reports: List[Report]): String =
    ("board,p1,p2,games,p1_win,p2_win,draw,first_win,p1_pts,p2_pts,margin,p1_ticket_done,p2_ticket_done,turns,fairness,unfinished,fallbacks" ::
      reports.map(r => List(r.map, r.level1, r.level2, r.games, r.winRate(P1), r.winRate(P2), r.drawRate, r.firstPlayerWinRate, r.avgTotal(P1), r.avgTotal(P2),
        r.avgMargin, r.ticketCompletion(P1), r.ticketCompletion(P2), r.avgTurns, r.fairness, r.unfinished, r.fallbacks).mkString(","))).mkString("\n")

  def routes(r: Report, n: Int = 8): String =
    def show(xs: List[(Route, Double)]) = xs.map { case (route, share) =>
      f"  ${pct(share)}%5s  ${route.station1} – ${route.station2} (${route.length} ${route.color.map(_.toString.toLowerCase).getOrElse("any")}${if route.level == Route.Level.UNDERGROUND then ", tunnel" else ""})"
    }.mkString("\n")
    val usage = r.routeUsage
    s"\n${r.map}: routes claimed least often\n${show(usage.take(n))}\n${r.map}: routes claimed most often\n${show(usage.takeRight(n).reverse)}"

  def tickets(r: Report, n: Int = 8): String =
    def show(xs: List[(Ticket, Int, Double)]) = xs.map { case (t, kept, done) => f"  ${pct(done)}%5s done, kept $kept%3d times  ${t.text}" }.mkString("\n")
    val stats = r.ticketStats.filter(_._2 > 0)
    val never = r.ticketStats.filter(_._2 == 0).map(_._1.text)
    s"\n${r.map}: hardest tickets\n${show(stats.take(n))}\n${r.map}: easiest tickets\n${show(stats.takeRight(n).reverse)}" +
      (if never.nonEmpty then s"\n${r.map}: never kept: ${never.mkString("; ")}" else "")
